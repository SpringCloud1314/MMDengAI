package com.monquiet.autogpt.service;

import com.monquiet.autogpt.dto.ProxyGatewayAuthContext;
import com.monquiet.autogpt.entity.ProxyApiKey;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class ProxyKeyAuthService {

    @Autowired
    private ProxyApiKeyService proxyApiKeyService;

    @Autowired
    private ProxyLocalCacheService proxyLocalCacheService;

    public ProxyGatewayAuthContext authenticate(HttpServletRequest request) {
        String rawKey = extractRawKey(request);
        if (!StringUtils.hasText(rawKey)) {
            return null;
        }

        ProxyApiKey key = proxyLocalCacheService.resolveActiveKey(rawKey,
                () -> proxyApiKeyService.resolveActiveKey(rawKey));
        if (key == null) {
            return null;
        }
        if (key.getQuotaRemaining() != null && key.getQuotaRemaining() <= 0) {
            throw new IllegalArgumentException("代理 key 额度不足");
        }

        return ProxyGatewayAuthContext.builder()
                .proxyApiKeyId(key.getId())
                .merchantUserId(key.getMerchantUserId())
                .providerScope(key.getProviderScope())
                .modelLimitsJson(key.getModelLimitsJson())
                .stickyStrategy(key.getStickyStrategy())
                .quotaRemaining(key.getQuotaRemaining())
                .rateLimitPerMinute(key.getRateLimitPerMinute())
                .maxConcurrency(key.getMaxConcurrency())
                .build();
    }

    public String extractRawKey(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String authorization = request.getHeader("Authorization");
        if (StringUtils.hasText(authorization) && authorization.startsWith("Bearer ")) {
            return authorization.substring(7).trim();
        }
        String apiKey = request.getHeader("X-API-Key");
        if (StringUtils.hasText(apiKey)) {
            return apiKey.trim();
        }
        return null;
    }
}
