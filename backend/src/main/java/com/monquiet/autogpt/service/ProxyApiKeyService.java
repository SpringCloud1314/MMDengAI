package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.dto.ProxyApiKeyCreateResult;
import com.monquiet.autogpt.entity.ProxyApiKey;
import com.monquiet.autogpt.mapper.ProxyApiKeyMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

@Service
public class ProxyApiKeyService {

    private static final int KEY_BYTES = 32;
    private static final int KEY_PREFIX_LENGTH = 16;

    @Autowired
    private ProxyApiKeyMapper proxyApiKeyMapper;

    public ProxyApiKeyCreateResult createKey(Long merchantUserId,
                                             String name,
                                             LocalDateTime expiresAt,
                                             Long quotaTotal,
                                             String providerScope,
                                             String modelLimitsJson,
                                             Integer rateLimitPerMinute,
                                             Integer maxConcurrency) {
        if (merchantUserId == null) {
            throw new IllegalArgumentException("merchantUserId 不能为空");
        }
        if (!StringUtils.hasText(name)) {
            throw new IllegalArgumentException("name 不能为空");
        }

        String rawKey = generateKey();
        ProxyApiKey entity = new ProxyApiKey();
        entity.setMerchantUserId(merchantUserId);
        entity.setName(name.trim());
        entity.setKeyHash(sha256Hex(rawKey));
        entity.setKeyPrefix(buildKeyPrefix(rawKey));
        entity.setStatus("ACTIVE");
        entity.setPoolStatus("HEALTHY");
        entity.setProviderScope(trimToNull(providerScope));
        entity.setStickyStrategy("KEY_MODEL");
        entity.setExpiresAt(expiresAt);
        entity.setQuotaTotal(normalizeQuota(quotaTotal));
        entity.setQuotaUsed(0L);
        entity.setQuotaRemaining(normalizeQuota(quotaTotal));
        entity.setQuotaCurrency("CREDIT");
        entity.setModelLimitsJson(trimToNull(modelLimitsJson));
        entity.setRateLimitPerMinute(rateLimitPerMinute);
        entity.setMaxConcurrency(maxConcurrency);
        proxyApiKeyMapper.insert(entity);

        return ProxyApiKeyCreateResult.builder()
                .id(entity.getId())
                .rawKey(rawKey)
                .keyPrefix(entity.getKeyPrefix())
                .status(entity.getStatus())
                .poolStatus(entity.getPoolStatus())
                .quotaTotal(entity.getQuotaTotal())
                .quotaRemaining(entity.getQuotaRemaining())
                .expiresAt(entity.getExpiresAt())
                .build();
    }

    public List<ProxyApiKey> listByMerchantUserId(Long merchantUserId) {
        if (merchantUserId == null) {
            return Collections.emptyList();
        }
        return proxyApiKeyMapper.selectList(new LambdaQueryWrapper<ProxyApiKey>()
                .eq(ProxyApiKey::getMerchantUserId, merchantUserId)
                .orderByDesc(ProxyApiKey::getId));
    }

    public ProxyApiKey getById(Long merchantUserId, Long id) {
        if (merchantUserId == null || id == null) {
            return null;
        }
        return proxyApiKeyMapper.selectOne(new LambdaQueryWrapper<ProxyApiKey>()
                .eq(ProxyApiKey::getMerchantUserId, merchantUserId)
                .eq(ProxyApiKey::getId, id)
                .last("LIMIT 1"));
    }

    public ProxyApiKey resolveActiveKey(String rawKey) {
        if (!StringUtils.hasText(rawKey)) {
            return null;
        }
        String keyHash = sha256Hex(rawKey.trim());
        ProxyApiKey key = proxyApiKeyMapper.selectOne(new LambdaQueryWrapper<ProxyApiKey>()
                .eq(ProxyApiKey::getKeyHash, keyHash)
                .last("LIMIT 1"));
        if (key == null) {
            return null;
        }
        if (StringUtils.hasText(key.getStatus()) && !"ACTIVE".equalsIgnoreCase(key.getStatus())) {
            return null;
        }
        if (key.getExpiresAt() != null && key.getExpiresAt().isBefore(LocalDateTime.now())) {
            return null;
        }
        return key;
    }

    public void disable(Long merchantUserId, Long id) {
        ProxyApiKey key = requireOwnedKey(merchantUserId, id);
        key.setStatus("DISABLED");
        proxyApiKeyMapper.updateById(key);
    }

    public void enable(Long merchantUserId, Long id) {
        ProxyApiKey key = requireOwnedKey(merchantUserId, id);
        key.setStatus("ACTIVE");
        proxyApiKeyMapper.updateById(key);
    }

    public ProxyApiKey updateKey(Long merchantUserId,
                                 Long id,
                                 String name,
                                 LocalDateTime expiresAt,
                                 Long quotaTotal,
                                 String providerScope,
                                 String modelLimitsJson,
                                 Integer rateLimitPerMinute,
                                 Integer maxConcurrency) {
        ProxyApiKey key = requireOwnedKey(merchantUserId, id);
        if (name != null) {
            if (!StringUtils.hasText(name)) {
                throw new IllegalArgumentException("name 不能为空");
            }
            key.setName(name.trim());
        }
        if (expiresAt != null) {
            key.setExpiresAt(expiresAt);
        }
        if (quotaTotal != null) {
            Long normalizedQuota = normalizeQuota(quotaTotal);
            key.setQuotaTotal(normalizedQuota);
            if (key.getQuotaUsed() == null) {
                key.setQuotaUsed(0L);
            }
            long quotaUsed = Math.max(key.getQuotaUsed(), 0L);
            key.setQuotaRemaining(Math.max(normalizedQuota - quotaUsed, 0L));
        }
        if (providerScope != null) {
            key.setProviderScope(trimToNull(providerScope));
        }
        if (modelLimitsJson != null) {
            key.setModelLimitsJson(trimToNull(modelLimitsJson));
        }
        if (rateLimitPerMinute != null) {
            key.setRateLimitPerMinute(rateLimitPerMinute);
        }
        if (maxConcurrency != null) {
            key.setMaxConcurrency(maxConcurrency);
        }
        proxyApiKeyMapper.updateById(key);
        return key;
    }

    public void updatePoolStatus(Long merchantUserId, Long id, String poolStatus) {
        if (!StringUtils.hasText(poolStatus)) {
            return;
        }
        ProxyApiKey key = requireOwnedKey(merchantUserId, id);
        key.setPoolStatus(poolStatus.trim());
        proxyApiKeyMapper.updateById(key);
    }

    public ProxyApiKey requireOwnedKey(Long merchantUserId, Long id) {
        ProxyApiKey key = getById(merchantUserId, id);
        if (key == null) {
            throw new IllegalArgumentException("代理 key 不存在或无权限访问");
        }
        return key;
    }

    private String generateKey() {
        byte[] bytes = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(bytes);
        return "pk_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String buildKeyPrefix(String rawKey) {
        int endIndex = Math.min(rawKey.length(), KEY_PREFIX_LENGTH);
        return rawKey.substring(0, endIndex);
    }

    private Long normalizeQuota(Long quotaTotal) {
        if (quotaTotal == null || quotaTotal < 0) {
            return 0L;
        }
        return quotaTotal;
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("proxy key hash failed", e);
        }
    }
}
