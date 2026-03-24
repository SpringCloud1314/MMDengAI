package com.monquiet.autogpt.service;

import com.monquiet.autogpt.dto.RegistrationResult;
import com.monquiet.autogpt.dto.TokenRecoveryRequest;
import com.monquiet.autogpt.dto.TokenRecoveryResponse;
import com.monquiet.autogpt.entity.UserAccount;
import com.monquiet.autogpt.entity.UserConfig;
import com.monquiet.autogpt.mapper.UserAccountMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@Slf4j
public class TokenRecoveryService {

    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private UserConfigService userConfigService;

    @Autowired
    private OpenAiRegistrationService openAiRegistrationService;

    @Autowired
    private UserAccountMapper userAccountMapper;

    public TokenRecoveryResponse recoverToken(Long userId, TokenRecoveryRequest request) {
        UserAccount account = resolveAccount(userId, request);
        if (account == null) {
            throw new IllegalArgumentException("未找到账号记录");
        }

        if (StringUtils.hasText(account.getTokenJsonEnc())) {
            return TokenRecoveryResponse.builder()
                    .success(true)
                    .stage("ALREADY_HAS_TOKEN")
                    .message("账号已存在 token")
                    .accountRecordId(account.getId())
                    .email(account.getEmail())
                    .build();
        }

        UserConfig config = userConfigService.requireEffectiveConfig(userId);
        String password = null;
        try {
            if (StringUtils.hasText(account.getPasswordEnc())) {
                password = com.monquiet.autogpt.util.EncryptionUtil.decrypt(account.getPasswordEnc());
            }
        } catch (Exception e) {
            log.warn("failed to decrypt account password for id={}, err={}", account.getId(), e.getMessage());
        }
        RegistrationResult result = openAiRegistrationService.recoverTokenWithEmailOtp(config, account.getEmail(), password);
        if (result == null || !result.isSuccess()) {
            String message = result != null ? result.getError() : "token 恢复失败";
            String stage = result != null ? result.getStage() : "UNKNOWN";
            return TokenRecoveryResponse.builder()
                    .success(false)
                    .stage(stage)
                    .message(message)
                    .accountRecordId(account.getId())
                    .email(account.getEmail())
                    .build();
        }

        String tokenJson = result.getTokenJson();
        if (!StringUtils.hasText(tokenJson)) {
            return TokenRecoveryResponse.builder()
                    .success(false)
                    .stage("TOKEN_EXCHANGE")
                    .message("token 交换结果为空")
                    .accountRecordId(account.getId())
                    .email(account.getEmail())
                    .build();
        }

        userAccountService.updateToken(account, tokenJson);
        account.setStatus("SUCCESS");
        userAccountMapper.updateById(account);
        log.info("token recovery succeeded for account={}, email={}", account.getId(), account.getEmail());

        return TokenRecoveryResponse.builder()
                .success(true)
                .stage("RECOVER_DONE")
                .message("token 恢复成功")
                .accountRecordId(account.getId())
                .email(account.getEmail())
                .build();
    }

    private UserAccount resolveAccount(Long userId, TokenRecoveryRequest request) {
        if (request == null) {
            return null;
        }
        if (request.getAccountId() != null) {
            UserAccount account = userAccountService.getAccount(userId, request.getAccountId());
            if (account != null) {
                return account;
            }
        }
        if (StringUtils.hasText(request.getEmail())) {
            return userAccountService.getAccountByEmail(userId, request.getEmail().trim());
        }
        return null;
    }
}
