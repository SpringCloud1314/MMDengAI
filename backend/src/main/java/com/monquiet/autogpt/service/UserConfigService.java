package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.monquiet.autogpt.config.ProxyConfigProperties;
import com.monquiet.autogpt.dto.UserConfigDTO;
import com.monquiet.autogpt.entity.UserConfig;
import com.monquiet.autogpt.mapper.UserConfigMapper;
import com.monquiet.autogpt.dto.ProxyTestResponse;
import com.monquiet.autogpt.util.EncryptionUtil;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Service
public class UserConfigService {

    private static final String PROXY_SOURCE_USER = "USER_PROXY";
    private static final String PROXY_SOURCE_SERVER_POOL = "SERVER_POOL";
    private static final String PROXY_SOURCE_SERVER_DEFAULT = "SERVER_DEFAULT";
    private static final String PROXY_SOURCE_DIRECT = "DIRECT";

    private final AtomicInteger registrationProxyCursor = new AtomicInteger(ThreadLocalRandom.current().nextInt(10_000));

    @Autowired
    private UserConfigMapper userConfigMapper;

    @Autowired
    private DefaultMailPoolConfigService defaultMailPoolConfigService;

    @Autowired
    private ProxyConfigProperties proxyConfigProperties;

    @Autowired
    @Qualifier("defaultOkHttpClient")
    private OkHttpClient defaultOkHttpClient;

    /**
     * 获取当前用户的配置（脱敏展示）
     */
    public UserConfigDTO getCurrentUserConfig(Long userId) {
        LambdaQueryWrapper<UserConfig> query = new LambdaQueryWrapper<>();
        query.eq(UserConfig::getUserId, userId);
        UserConfig config = userConfigMapper.selectOne(query);

        UserConfigDTO dto = new UserConfigDTO();
        if (config == null || config.getHasCustomConfig() == 0) {
            // 没有自定义配置，返回空供前端展示默认态
            dto.setHasCustomConfig(0);
            return dto;
        }

        dto.setHasCustomConfig(1);
        dto.setMailDomain(EncryptionUtil.maskMiddle(config.getMailDomain()));
        dto.setCfMailApiBase(EncryptionUtil.maskMiddle(config.getCfMailApiBase()));
        if (StringUtils.hasText(config.getProxyUrl())) {
            dto.setProxyUrl(EncryptionUtil.maskMiddle(config.getProxyUrl()));
        }

        MailCredentials credentials = parseMailCredentials(resolveUserAdminPassword(config.getAdminPasswordsEnc()));
        if (StringUtils.hasText(credentials.adminPassword)) {
            dto.setAdminPasswords("********");
        }
        if (StringUtils.hasText(credentials.jwtToken)) {
            dto.setJwtToken("******");
        }
        dto.setIsMasked(true);

        return dto;
    }

    /**
     * 保存当前用户的配置
     */
    public void saveUserConfig(Long userId, UserConfigDTO dto) {
        LambdaQueryWrapper<UserConfig> query = new LambdaQueryWrapper<>();
        query.eq(UserConfig::getUserId, userId);
        UserConfig existingConfig = userConfigMapper.selectOne(query);

        if (existingConfig == null) {
            existingConfig = new UserConfig();
            existingConfig.setUserId(userId);
        }

        boolean maskedPayload = Boolean.TRUE.equals(dto.getIsMasked());
        if (!(maskedPayload && isMaskedPlaceholder(dto.getMailDomain()))) {
            existingConfig.setMailDomain(dto.getMailDomain());
        }
        if (!(maskedPayload && isMaskedPlaceholder(dto.getCfMailApiBase()))) {
            existingConfig.setCfMailApiBase(dto.getCfMailApiBase());
        }
        existingConfig.setHasCustomConfig(1);
        if (dto.getProxyUrl() != null) {
            if (!(maskedPayload && isMaskedPlaceholder(dto.getProxyUrl()))) {
                String proxyUrl = StringUtils.hasText(dto.getProxyUrl()) ? dto.getProxyUrl().trim() : null;
                if (proxyUrl != null) {
                    validateProxyUrl(proxyUrl);
                }
                existingConfig.setProxyUrl(proxyUrl);
            }
        }

        MailCredentials existingCredentials = parseMailCredentials(resolveUserAdminPassword(existingConfig.getAdminPasswordsEnc()));
        String adminPassword = resolveAdminPasswordInput(dto.getAdminPasswords(), maskedPayload, existingCredentials.adminPassword);
        String jwtToken = resolveJwtTokenInput(dto.getJwtToken(), maskedPayload, existingCredentials.jwtToken);
        if (!StringUtils.hasText(jwtToken)) {
            throw new IllegalArgumentException("JWT_TOKEN 不能为空，请填写后再保存");
        }

        if (StringUtils.hasText(adminPassword)) {
            existingConfig.setAdminPasswordsEnc(EncryptionUtil.encrypt(composeMailAuth(adminPassword, jwtToken)));
        }

        if (existingConfig.getId() == null) {
            userConfigMapper.insert(existingConfig);
        } else {
            userConfigMapper.updateById(existingConfig);
        }
    }

    /**
     * 恢复为默认配置
     */
    public void resetToDefault(Long userId) {
        if (buildDefaultConfig() == null) {
            throw new IllegalArgumentException("系统默认配置池为空，请联系管理员在默认配置池中添加配置");
        }
        LambdaQueryWrapper<UserConfig> query = new LambdaQueryWrapper<>();
        query.eq(UserConfig::getUserId, userId);
        UserConfig existingConfig = userConfigMapper.selectOne(query);
        
        if (existingConfig != null) {
            userConfigMapper.update(null, new LambdaUpdateWrapper<UserConfig>()
                    .eq(UserConfig::getUserId, userId)
                    .set(UserConfig::getHasCustomConfig, 0)
                    .set(UserConfig::getProxyUrl, null));
        }
    }

    /**
     * 获取有效的原文配置（供注册任务发包使用）
     */
    public UserConfig getEffectiveConfigRaw(Long userId) {
        return mergeEffectiveConfig(loadUserConfig(userId), true);
    }

    /**
     * 运行时注册配置（每个任务单独解析）：
     * 1) 用户填写 PROXY_URL => 全流程走用户代理，邮件/OTP 不绕过代理
     * 2) 用户未填写 PROXY_URL => 使用服务器代理池(或默认代理)，但邮件创建/OTP/session-reuse OTP 走直连
     */
    public UserConfig resolveRegistrationConfig(Long userId) {
        UserConfig storedConfig = loadUserConfig(userId);
        UserConfig effectiveConfig = mergeEffectiveConfig(storedConfig, false);
        if (effectiveConfig == null) {
            return null;
        }

        RegistrationProxyResolution proxyResolution = resolveRegistrationProxy(storedConfig);
        effectiveConfig.setProxyUrl(proxyResolution.proxyUrl);
        effectiveConfig.setProxySource(proxyResolution.proxySource);
        effectiveConfig.setMailOtpBypassProxy(proxyResolution.mailOtpBypassProxy);
        return effectiveConfig;
    }

    public UserConfig requireEffectiveConfig(Long userId) {
        UserConfig config = getEffectiveConfigRaw(userId);
        if (config != null && StringUtils.hasText(config.getAdminPasswordsEnc())) {
            return config;
        }
        if (buildDefaultConfig() == null) {
            throw new IllegalArgumentException("系统默认配置池为空，请先在配置中心填写专属配置，或联系管理员补充默认配置池");
        }
        throw new IllegalArgumentException("未配置有效的邮箱/接口/密码，请先通过 /api/config/save 配置");
    }

    private boolean isMaskedPlaceholder(String value) {
        return StringUtils.hasText(value) && value.contains("***");
    }

    private UserConfig buildDefaultConfig() {
        return defaultMailPoolConfigService.pickDefaultUserConfig();
    }

    public String getProxyUrl(Long userId) {
        UserConfig config = loadUserConfig(userId);
        if (config != null && StringUtils.hasText(config.getProxyUrl())) {
            return config.getProxyUrl();
        }
        return StringUtils.hasText(proxyConfigProperties.getUrl()) ? proxyConfigProperties.getUrl() : null;
    }

    public ProxyTestResponse testProxy(String proxyUrl) {
        if (!StringUtils.hasText(proxyUrl)) {
            throw new IllegalArgumentException("请先填写代理地址");
        }
        String trimmed = proxyUrl.trim();
        validateProxyUrl(trimmed);
        Proxy proxy = buildProxy(trimmed);

        Request request = new Request.Builder()
                .url("https://cloudflare.com/cdn-cgi/trace")
                .get()
                .build();

        OkHttpClient client = defaultOkHttpClient.newBuilder().proxy(proxy).build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                return ProxyTestResponse.failed("代理不可用，状态码: " + response.code());
            }
            if (response.body() == null) {
                return ProxyTestResponse.failed("代理不可用，响应为空");
            }
            String body = response.body().string();
            Map<String, String> trace = parseTrace(body);
            ProxyTestResponse result = new ProxyTestResponse();
            result.setOk(true);
            result.setIp(trace.getOrDefault("ip", ""));
            result.setColo(trace.getOrDefault("colo", ""));
            result.setLoc(trace.getOrDefault("loc", ""));
            result.setTs(trace.getOrDefault("ts", ""));
            result.setMessage("ok");
            return result;
        } catch (IOException e) {
            return ProxyTestResponse.failed("代理不可用，请检查代理连通性");
        }
    }

    private void validateProxyUrl(String proxyUrl) {
        try {
            URI uri = URI.create(proxyUrl);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            int port = uri.getPort();
            if (!StringUtils.hasText(scheme) || !StringUtils.hasText(host) || port <= 0) {
                throw new IllegalArgumentException();
            }
            boolean schemeOk = "http".equalsIgnoreCase(scheme)
                    || "https".equalsIgnoreCase(scheme)
                    || "socks5".equalsIgnoreCase(scheme);
            if (!schemeOk) {
                throw new IllegalArgumentException();
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("代理地址格式错误，仅支持 http(s):// 或 socks5://");
        }
    }

    private Proxy buildProxy(String proxyUrl) {
        URI uri = URI.create(proxyUrl);
        String scheme = uri.getScheme();
        String host = uri.getHost();
        int port = uri.getPort();
        if (!StringUtils.hasText(host) || port <= 0) {
            throw new IllegalArgumentException("代理地址格式错误，仅支持 http(s):// 或 socks5://");
        }
        Proxy.Type type = ("socks5".equalsIgnoreCase(scheme)) ? Proxy.Type.SOCKS : Proxy.Type.HTTP;
        return new Proxy(type, new InetSocketAddress(host, port));
    }

    private Map<String, String> parseTrace(String body) {
        Map<String, String> map = new HashMap<>();
        if (!StringUtils.hasText(body)) {
            return map;
        }
        String[] lines = body.split("\n");
        for (String line : lines) {
            int idx = line.indexOf('=');
            if (idx <= 0) {
                continue;
            }
            String key = line.substring(0, idx).trim();
            String value = line.substring(idx + 1).trim();
            if (StringUtils.hasText(key)) {
                map.put(key, value);
            }
        }
        return map;
    }

    private UserConfig loadUserConfig(Long userId) {
        LambdaQueryWrapper<UserConfig> query = new LambdaQueryWrapper<>();
        query.eq(UserConfig::getUserId, userId);
        return userConfigMapper.selectOne(query);
    }

    private UserConfig mergeEffectiveConfig(UserConfig storedConfig, boolean fillProxyFromDefault) {
        UserConfig defaultConfig = buildDefaultConfig();
        if (storedConfig == null || storedConfig.getHasCustomConfig() == 0) {
            return defaultConfig;
        }

        UserConfig merged = new UserConfig();
        merged.setId(storedConfig.getId());
        merged.setUserId(storedConfig.getUserId());
        merged.setHasCustomConfig(storedConfig.getHasCustomConfig());
        merged.setMailDomain(trimToNull(storedConfig.getMailDomain()));
        merged.setCfMailApiBase(trimToNull(storedConfig.getCfMailApiBase()));
        merged.setAdminPasswordsEnc(resolveUserAdminPassword(storedConfig.getAdminPasswordsEnc()));
        merged.setProxyUrl(trimToNull(storedConfig.getProxyUrl()));

        if (defaultConfig != null) {
            if (!StringUtils.hasText(merged.getMailDomain())) {
                merged.setMailDomain(defaultConfig.getMailDomain());
            }
            if (!StringUtils.hasText(merged.getCfMailApiBase())) {
                merged.setCfMailApiBase(defaultConfig.getCfMailApiBase());
            }
            if (!StringUtils.hasText(merged.getAdminPasswordsEnc())) {
                merged.setAdminPasswordsEnc(defaultConfig.getAdminPasswordsEnc());
            }
            if (fillProxyFromDefault && !StringUtils.hasText(merged.getProxyUrl())) {
                merged.setProxyUrl(defaultConfig.getProxyUrl());
            }
        }

        if (!StringUtils.hasText(merged.getMailDomain())
                || !StringUtils.hasText(merged.getCfMailApiBase())
                || !StringUtils.hasText(merged.getAdminPasswordsEnc())) {
            return null;
        }
        return merged;
    }

    private String resolveUserAdminPassword(String adminPasswordsEnc) {
        String raw = trimToNull(adminPasswordsEnc);
        if (!StringUtils.hasText(raw) || "********".equals(raw)) {
            return null;
        }
        try {
            return EncryptionUtil.decrypt(raw);
        } catch (Exception ex) {
            // 兼容历史明文/异常格式，避免因单条脏数据导致任务中断
            return raw;
        }
    }

    private String resolveAdminPasswordInput(String input, boolean maskedPayload, String existingValue) {
        if (maskedPayload && isPasswordMasked(input)) {
            return trimToNull(existingValue);
        }
        return trimToNull(input);
    }

    private String resolveJwtTokenInput(String input, boolean maskedPayload, String existingValue) {
        if (maskedPayload && isJwtMasked(input)) {
            return trimToNull(existingValue);
        }
        return trimToNull(input);
    }

    private boolean isPasswordMasked(String value) {
        return "********".equals(trimToNull(value));
    }

    private boolean isJwtMasked(String value) {
        String trimmed = trimToNull(value);
        if (!StringUtils.hasText(trimmed)) {
            return false;
        }
        return "******".equals(trimmed) || trimmed.contains("***");
    }

    private String composeMailAuth(String adminPassword, String jwtToken) {
        String admin = trimToNull(adminPassword);
        String jwt = trimToNull(jwtToken);
        if (!StringUtils.hasText(admin)) {
            return null;
        }
        if (!StringUtils.hasText(jwt)) {
            return admin;
        }
        return admin + "||" + jwt;
    }

    private MailCredentials parseMailCredentials(String raw) {
        String value = trimToNull(raw);
        if (!StringUtils.hasText(value)) {
            return new MailCredentials(null, null);
        }

        String admin = value;
        String jwt = null;
        String trimmed = value.trim();

        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            try {
                com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                com.fasterxml.jackson.databind.JsonNode json = mapper.readTree(trimmed);
                admin = firstText(json, "password", "pass", "admin_password", "admin");
                jwt = firstText(json, "token", "jwt", "access_token");
            } catch (Exception ignored) {
            }
        } else if (trimmed.contains("||")) {
            String[] parts = trimmed.split("\\|\\|", 2);
            admin = trimToNull(parts[0]);
            jwt = parts.length > 1 ? trimToNull(parts[1]) : null;
        } else if (trimmed.contains("::")) {
            String[] parts = trimmed.split("::", 2);
            admin = trimToNull(parts[0]);
            jwt = parts.length > 1 ? trimToNull(parts[1]) : null;
        } else if (trimmed.contains("|")) {
            String[] parts = trimmed.split("\\|", 2);
            admin = trimToNull(parts[0]);
            jwt = parts.length > 1 ? trimToNull(parts[1]) : null;
        }

        return new MailCredentials(trimToNull(admin), trimToNull(jwt));
    }

    private String firstText(com.fasterxml.jackson.databind.JsonNode node, String... fields) {
        if (node == null || fields == null) {
            return null;
        }
        for (String field : fields) {
            if (node.has(field) && StringUtils.hasText(node.get(field).asText())) {
                return node.get(field).asText();
            }
        }
        return null;
    }

    private RegistrationProxyResolution resolveRegistrationProxy(UserConfig storedConfig) {
        boolean userProxyProvided = storedConfig != null
                && Integer.valueOf(1).equals(storedConfig.getHasCustomConfig())
                && StringUtils.hasText(storedConfig.getProxyUrl());
        if (userProxyProvided) {
            String userProxy = storedConfig.getProxyUrl().trim();
            validateProxyUrl(userProxy);
            return new RegistrationProxyResolution(userProxy, PROXY_SOURCE_USER, false);
        }

        String selectedPoolProxy = pickRegistrationPoolProxy();
        if (StringUtils.hasText(selectedPoolProxy)) {
            return new RegistrationProxyResolution(selectedPoolProxy, PROXY_SOURCE_SERVER_POOL, true);
        }

        if (StringUtils.hasText(proxyConfigProperties.getUrl())) {
            String defaultProxy = proxyConfigProperties.getUrl().trim();
            validateProxyUrl(defaultProxy);
            return new RegistrationProxyResolution(defaultProxy, PROXY_SOURCE_SERVER_DEFAULT, true);
        }

        return new RegistrationProxyResolution(null, PROXY_SOURCE_DIRECT, true);
    }

    private String pickRegistrationPoolProxy() {
        List<String> pool = parseRegistrationPool(proxyConfigProperties.getRegistrationPool());
        if (pool.isEmpty()) {
            return null;
        }
        int idx = Math.floorMod(registrationProxyCursor.getAndIncrement(), pool.size());
        return pool.get(idx);
    }

    private List<String> parseRegistrationPool(String rawPool) {
        List<String> pool = new ArrayList<>();
        if (!StringUtils.hasText(rawPool)) {
            return pool;
        }
        String[] parts = rawPool.split(",");
        for (String part : parts) {
            String candidate = trimToNull(part);
            if (!StringUtils.hasText(candidate)) {
                continue;
            }
            try {
                validateProxyUrl(candidate);
                pool.add(candidate);
            } catch (Exception ex) {
                log.warn("忽略无效代理池地址: {}", redactProxy(candidate));
            }
        }
        return pool;
    }

    private String redactProxy(String proxyUrl) {
        if (!StringUtils.hasText(proxyUrl)) {
            return "";
        }
        try {
            URI uri = URI.create(proxyUrl);
            String host = uri.getHost();
            int port = uri.getPort();
            String scheme = uri.getScheme();
            if (!StringUtils.hasText(host) || port <= 0) {
                return proxyUrl;
            }
            String normalizedScheme = StringUtils.hasText(scheme) ? scheme : "http";
            return normalizedScheme + "://***:***@" + host + ":" + port;
        } catch (Exception ex) {
            return proxyUrl;
        }
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }

    private static class RegistrationProxyResolution {
        private final String proxyUrl;
        private final String proxySource;
        private final boolean mailOtpBypassProxy;

        private RegistrationProxyResolution(String proxyUrl, String proxySource, boolean mailOtpBypassProxy) {
            this.proxyUrl = proxyUrl;
            this.proxySource = proxySource;
            this.mailOtpBypassProxy = mailOtpBypassProxy;
        }
    }

    private static class MailCredentials {
        private final String adminPassword;
        private final String jwtToken;

        private MailCredentials(String adminPassword, String jwtToken) {
            this.adminPassword = adminPassword;
            this.jwtToken = jwtToken;
        }
    }

}
