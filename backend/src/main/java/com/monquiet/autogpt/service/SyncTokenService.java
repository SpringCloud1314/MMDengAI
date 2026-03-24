package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.monquiet.autogpt.dto.SyncTokenRequest;
import com.monquiet.autogpt.dto.SyncTokenResponse;
import com.monquiet.autogpt.entity.UserAccount;
import com.monquiet.autogpt.util.EncryptionUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class SyncTokenService {

    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private UserConfigService userConfigService;

    @Autowired
    private OpenAiRegistrationService openAiRegistrationService;

    @Autowired
    private ObjectMapper objectMapper;

    public SyncTokenResponse getAccessToken(Long userId, SyncTokenRequest request) {
        UserAccount account = resolveAccount(userId, request);
        if (account == null || !StringUtils.hasText(account.getTokenJsonEnc())) {
            throw new IllegalArgumentException("token 不存在或为空");
        }

        String tokenJson = EncryptionUtil.decrypt(account.getTokenJsonEnc());
        String accessToken = userAccountService.parseAccessToken(tokenJson);
        String expiresAt = userAccountService.parseExpiredAt(tokenJson);
        boolean expired = isExpired(expiresAt);
        boolean forceRefresh = request != null && Boolean.TRUE.equals(request.getForceRefresh());

        boolean refreshed = false;
        if (forceRefresh || expired || !StringUtils.hasText(accessToken)) {
            String refreshToken = userAccountService.parseRefreshToken(tokenJson);
            if (StringUtils.hasText(refreshToken)) {
                String proxyUrl = userConfigService.getProxyUrl(userId);
                String newTokenJson = openAiRegistrationService.refreshTokenJson(refreshToken, proxyUrl);
                if (StringUtils.hasText(newTokenJson)) {
                    userAccountService.updateToken(account, newTokenJson);
                    tokenJson = newTokenJson;
                    accessToken = userAccountService.parseAccessToken(tokenJson);
                    expiresAt = userAccountService.parseExpiredAt(tokenJson);
                    refreshed = true;
                } else if (forceRefresh || expired || !StringUtils.hasText(accessToken)) {
                    throw new IllegalArgumentException("续期失败");
                }
            } else if (forceRefresh || expired || !StringUtils.hasText(accessToken)) {
                throw new IllegalArgumentException("refresh_token 缺失");
            }
        }

        if (!StringUtils.hasText(accessToken)) {
            accessToken = parseAccessTokenFallback(tokenJson);
        }

        if (!StringUtils.hasText(accessToken)) {
            throw new IllegalArgumentException("access_token 缺失");
        }

        return SyncTokenResponse.builder()
                .accountId(account.getId())
                .providerAccountId(account.getAccountId())
                .email(account.getEmail())
                .accessToken(accessToken)
                .expiresAt(expiresAt)
                .refreshed(refreshed)
                .build();
    }

    private UserAccount resolveAccount(Long userId, SyncTokenRequest request) {
        if (request != null) {
            if (request.getAccountId() != null) {
                UserAccount account = userAccountService.getAccount(userId, request.getAccountId());
                if (account != null) {
                    return account;
                }
            }
            if (StringUtils.hasText(request.getEmail())) {
                UserAccount account = userAccountService.getAccountByEmail(userId, request.getEmail().trim());
                if (account != null) {
                    return account;
                }
            }
        }
        return userAccountService.getLatestTokenAccount(userId);
    }

    private String parseAccessTokenFallback(String tokenJson) {
        if (!StringUtils.hasText(tokenJson)) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(tokenJson);
            if (root.has("access_token")) {
                return root.get("access_token").asText();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private boolean isExpired(String expiresAt) {
        if (!StringUtils.hasText(expiresAt)) {
            return false;
        }
        try {
            return java.time.Instant.now().isAfter(java.time.Instant.parse(expiresAt));
        } catch (Exception ignored) {
        }
        return false;
    }
}
