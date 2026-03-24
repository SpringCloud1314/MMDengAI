package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.config.ProxyRatioConfigProperties;
import com.monquiet.autogpt.entity.ProxyRatioConfig;
import com.monquiet.autogpt.mapper.ProxyRatioConfigMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ProxyRatioConfigService {

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String TYPE_MODEL = "MODEL";
    private static final String TYPE_COMPLETION = "COMPLETION";
    private static final String TYPE_GROUP = "GROUP";

    @Autowired
    private ProxyRatioConfigMapper proxyRatioConfigMapper;

    @Autowired
    private ProxyRatioConfigProperties proxyRatioConfigProperties;

    private final Map<String, RatioCache> cache = new ConcurrentHashMap<>();

    public RatioSnapshot resolveRatio(Long merchantUserId, String providerCode, String model) {
        RatioBundle bundle = loadBundle(merchantUserId, providerCode);
        return bundle.resolve(model);
    }

    private RatioBundle loadBundle(Long merchantUserId, String providerCode) {
        String key = (merchantUserId != null ? merchantUserId : 0L) + ":" + (StringUtils.hasText(providerCode) ? providerCode : "*");
        RatioCache cached = cache.get(key);
        long ttlMs = proxyRatioConfigProperties != null ? proxyRatioConfigProperties.getCacheTtlMs() : 30_000L;
        if (cached != null && !cached.isExpired()) {
            return cached.bundle;
        }
        LambdaQueryWrapper<ProxyRatioConfig> query = new LambdaQueryWrapper<>();
        query.eq(ProxyRatioConfig::getStatus, STATUS_ACTIVE);
        if (merchantUserId != null) {
            query.and(wrapper -> wrapper.isNull(ProxyRatioConfig::getMerchantUserId)
                    .or().eq(ProxyRatioConfig::getMerchantUserId, merchantUserId));
        } else {
            query.isNull(ProxyRatioConfig::getMerchantUserId);
        }
        if (StringUtils.hasText(providerCode)) {
            query.and(wrapper -> wrapper.isNull(ProxyRatioConfig::getProviderCode)
                    .or().eq(ProxyRatioConfig::getProviderCode, providerCode));
        } else {
            query.isNull(ProxyRatioConfig::getProviderCode);
        }
        List<ProxyRatioConfig> configs = proxyRatioConfigMapper.selectList(query);
        RatioBundle bundle = new RatioBundle(configs != null ? configs : new ArrayList<>(), merchantUserId, providerCode);
        cache.put(key, new RatioCache(bundle, ttlMs));
        return bundle;
    }

    public static final class RatioSnapshot {
        private final double modelRatio;
        private final double completionRatio;
        private final double groupRatio;

        public RatioSnapshot(double modelRatio, double completionRatio, double groupRatio) {
            this.modelRatio = modelRatio;
            this.completionRatio = completionRatio;
            this.groupRatio = groupRatio;
        }

        public double getModelRatio() {
            return modelRatio;
        }

        public double getCompletionRatio() {
            return completionRatio;
        }

        public double getGroupRatio() {
            return groupRatio;
        }
    }

    private static final class RatioBundle {
        private final List<ProxyRatioConfig> configs;
        private final Long merchantUserId;
        private final String providerCode;

        private RatioBundle(List<ProxyRatioConfig> configs, Long merchantUserId, String providerCode) {
            this.configs = configs;
            this.merchantUserId = merchantUserId;
            this.providerCode = providerCode;
        }

        private RatioSnapshot resolve(String model) {
            double modelRatio = resolveExact(TYPE_MODEL, model);
            double completionRatio = resolveExact(TYPE_COMPLETION, model);
            double groupRatio = resolveGroup(model);
            return new RatioSnapshot(modelRatio, completionRatio, groupRatio);
        }

        private double resolveExact(String type, String model) {
            RatioMatch best = null;
            for (ProxyRatioConfig config : configs) {
                if (config == null || !type.equalsIgnoreCase(config.getRatioType())) {
                    continue;
                }
                String key = config.getRatioKey();
                if (!StringUtils.hasText(key)) {
                    continue;
                }
                boolean exact = model != null && key.equalsIgnoreCase(model);
                boolean wildcard = "*".equals(key) || "default".equalsIgnoreCase(key);
                if (!exact && !wildcard) {
                    continue;
                }
                int base = exact ? 10 : 1;
                int weight = buildWeight(config, base);
                if (best == null || weight > best.weight) {
                    best = new RatioMatch(config, weight);
                }
            }
            return normalizeRatio(best != null ? best.config.getRatioValue() : null);
        }

        private double resolveGroup(String model) {
            RatioMatch best = null;
            for (ProxyRatioConfig config : configs) {
                if (config == null || !TYPE_GROUP.equalsIgnoreCase(config.getRatioType())) {
                    continue;
                }
                String key = config.getRatioKey();
                if (!StringUtils.hasText(key)) {
                    continue;
                }
                GroupMatch match = matchGroup(model, key);
                if (!match.matched) {
                    continue;
                }
                int weight = buildWeight(config, match.prefixLength);
                if (best == null || weight > best.weight) {
                    best = new RatioMatch(config, weight);
                }
            }
            return normalizeRatio(best != null ? best.config.getRatioValue() : null);
        }

        private int buildWeight(ProxyRatioConfig config, int specificity) {
            int weight = specificity;
            if (merchantUserId != null && merchantUserId.equals(config.getMerchantUserId())) {
                weight += 1000;
            }
            if (StringUtils.hasText(providerCode) && providerCode.equalsIgnoreCase(config.getProviderCode())) {
                weight += 100;
            }
            return weight;
        }

        private GroupMatch matchGroup(String model, String key) {
            if (!StringUtils.hasText(model)) {
                return new GroupMatch(false, 0);
            }
            if ("*".equals(key) || "default".equalsIgnoreCase(key)) {
                return new GroupMatch(true, 1);
            }
            if (key.endsWith("*")) {
                String prefix = key.substring(0, key.length() - 1);
                return new GroupMatch(model.startsWith(prefix), prefix.length());
            }
            return new GroupMatch(key.equalsIgnoreCase(model), key.length());
        }
    }

    private static double normalizeRatio(BigDecimal value) {
        if (value == null) {
            return 1D;
        }
        double ratio = value.doubleValue();
        return ratio > 0 ? ratio : 1D;
    }

    private static final class RatioMatch {
        private final ProxyRatioConfig config;
        private final int weight;

        private RatioMatch(ProxyRatioConfig config, int weight) {
            this.config = config;
            this.weight = weight;
        }
    }

    private static final class GroupMatch {
        private final boolean matched;
        private final int prefixLength;

        private GroupMatch(boolean matched, int prefixLength) {
            this.matched = matched;
            this.prefixLength = prefixLength;
        }
    }

    private static final class RatioCache {
        private final RatioBundle bundle;
        private final long expiresAt;

        private RatioCache(RatioBundle bundle, long ttlMs) {
            this.bundle = bundle;
            this.expiresAt = System.currentTimeMillis() + Math.max(ttlMs, 0);
        }

        private boolean isExpired() {
            return System.currentTimeMillis() >= expiresAt;
        }
    }
}
