package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.dto.TokenRefreshResultDTO;
import com.monquiet.autogpt.entity.TokenRefreshLog;
import com.monquiet.autogpt.entity.UserAccount;
import com.monquiet.autogpt.mapper.TokenRefreshLogMapper;
import com.monquiet.autogpt.util.EncryptionUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

@Service
public class TokenRefreshService {

    @Autowired
    private TokenRefreshLogMapper tokenRefreshLogMapper;

    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private OpenAiRegistrationService openAiRegistrationService;

    @Autowired
    private UserConfigService userConfigService;

    public TokenRefreshResultDTO refreshToken(Long userId, Long accountId, String idempotentToken) {
        if (!StringUtils.hasText(idempotentToken)) {
            throw new IllegalArgumentException("idempotentToken 不能为空");
        }

        TokenRefreshLog recent = findRecentLog(userId, accountId);
        if (recent != null && recent.getCreatedAt() != null && recent.getCreatedAt().isAfter(LocalDateTime.now().minusSeconds(30))) {
            return handleExistingLog(userId, accountId, recent);
        }

        TokenRefreshLog existing = findByToken(userId, idempotentToken);
        if (existing != null) {
            return handleExistingLog(userId, accountId, existing);
        }

        TokenRefreshLog log = new TokenRefreshLog();
        log.setUserId(userId);
        log.setAccountId(accountId);
        log.setIdempotentToken(idempotentToken);
        log.setStatus("RUNNING");
        try {
            tokenRefreshLogMapper.insert(log);
        } catch (Exception ignored) {
            TokenRefreshLog retry = findByToken(userId, idempotentToken);
            if (retry != null) {
                return handleExistingLog(userId, accountId, retry);
            }
        }

        try {
            UserAccount account = userAccountService.getAccount(userId, accountId);
            if (account == null || !StringUtils.hasText(account.getTokenJsonEnc())) {
                markFailed(log.getId(), "token 不存在或为空");
                throw new IllegalArgumentException("token 不存在或为空");
            }

            String tokenJson = EncryptionUtil.decrypt(account.getTokenJsonEnc());
            String refreshToken = userAccountService.parseRefreshToken(tokenJson);
            if (!StringUtils.hasText(refreshToken)) {
                markFailed(log.getId(), "refresh_token 缺失");
                throw new IllegalArgumentException("refresh_token 缺失");
            }

            String proxyUrl = userConfigService.getProxyUrl(userId);
            String newTokenJson = openAiRegistrationService.refreshTokenJson(refreshToken, proxyUrl);
            if (!StringUtils.hasText(newTokenJson)) {
                markFailed(log.getId(), "续期失败");
                throw new IllegalArgumentException("续期失败");
            }

            userAccountService.updateToken(account, newTokenJson);
            markSuccess(log.getId());

            return TokenRefreshResultDTO.builder()
                    .accountId(accountId)
                    .expiresAt(userAccountService.parseExpiredAt(newTokenJson))
                    .build();
        } catch (RuntimeException ex) {
            if (log.getId() != null && (log.getStatus() == null || "RUNNING".equals(log.getStatus()))) {
                markFailed(log.getId(), ex.getMessage());
            }
            throw ex;
        }
    }

    private TokenRefreshLog findByToken(Long userId, String idempotentToken) {
        LambdaQueryWrapper<TokenRefreshLog> query = new LambdaQueryWrapper<>();
        query.eq(TokenRefreshLog::getUserId, userId)
                .eq(TokenRefreshLog::getIdempotentToken, idempotentToken);
        return tokenRefreshLogMapper.selectOne(query);
    }

    private TokenRefreshResultDTO handleExistingLog(Long userId, Long accountId, TokenRefreshLog log) {
        if (log.getAccountId() != null && accountId != null && !log.getAccountId().equals(accountId)) {
            throw new IllegalArgumentException("idempotentToken 已被使用");
        }
        String status = log.getStatus();
        if ("SUCCESS".equals(status)) {
            UserAccount account = userAccountService.getAccount(userId, accountId);
            String tokenJson = account != null && StringUtils.hasText(account.getTokenJsonEnc())
                    ? EncryptionUtil.decrypt(account.getTokenJsonEnc())
                    : null;
            return TokenRefreshResultDTO.builder()
                    .accountId(accountId)
                    .expiresAt(userAccountService.parseExpiredAt(tokenJson))
                    .build();
        }
        if ("RUNNING".equals(status)) {
            throw new IllegalArgumentException("续期处理中，请稍后再试");
        }
        String message = StringUtils.hasText(log.getErrorMessage()) ? log.getErrorMessage() : "续期失败";
        throw new IllegalArgumentException(message);
    }

    private void markSuccess(Long id) {
        if (id == null) {
            return;
        }
        TokenRefreshLog update = new TokenRefreshLog();
        update.setId(id);
        update.setStatus("SUCCESS");
        tokenRefreshLogMapper.updateById(update);
    }

    private void markFailed(Long id, String error) {
        if (id == null) {
            return;
        }
        TokenRefreshLog update = new TokenRefreshLog();
        update.setId(id);
        update.setStatus("FAILED");
        update.setErrorMessage(error);
        tokenRefreshLogMapper.updateById(update);
    }

    private TokenRefreshLog findRecentLog(Long userId, Long accountId) {
        LambdaQueryWrapper<TokenRefreshLog> query = new LambdaQueryWrapper<>();
        query.eq(TokenRefreshLog::getUserId, userId)
                .eq(TokenRefreshLog::getAccountId, accountId)
                .orderByDesc(TokenRefreshLog::getCreatedAt)
                .last("LIMIT 1");
        return tokenRefreshLogMapper.selectOne(query);
    }
}
