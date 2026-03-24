package com.monquiet.autogpt.service;

import com.monquiet.autogpt.dto.RegistrationResult;
import com.monquiet.autogpt.dto.PaymentCheckoutResponse;
import com.monquiet.autogpt.entity.UserConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class RegistrationTaskRunner {

    @Autowired
    private RegistrationTaskService registrationTaskService;

    @Autowired
    private OpenAiRegistrationService openAiRegistrationService;

    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private WalletService walletService;

    @Autowired
    private RegistrationLogService registrationLogService;

    @Autowired
    private PaymentCheckoutService paymentCheckoutService;

    @Autowired
    private UserConfigService userConfigService;

    @Async("registrationTaskExecutor")
    public void runTask(Long taskId, Long userId, boolean autoTeamCheckout) {
        long startAt = System.currentTimeMillis();
        try {
            registrationTaskService.markRunning(taskId);
            UserConfig config = userConfigService.resolveRegistrationConfig(userId);
            if (config == null) {
                registrationTaskService.markFailed(taskId, "配置为空", System.currentTimeMillis() - startAt, null);
                quotaService.refundQuota(userId);
                walletService.refundExecutionCredit(userId, taskId);
                return;
            }

            RegistrationResult result = openAiRegistrationService.registerOnce(config, userId);
            if (result != null && result.isSuccess()) {
                if (autoTeamCheckout) {
                    tryAttachTeamCheckout(userId, result);
                }
                Long recordId = userAccountService.saveAccount(userId, result);
                result.setRecordId(recordId);
                registrationTaskService.markSuccess(taskId, result, System.currentTimeMillis() - startAt);
            } else {
                if (shouldPersistPendingAccount(result)) {
                    Long recordId = userAccountService.savePendingAccount(userId, result, "PENDING_TOKEN");
                    result.setRecordId(recordId);
                }
                String error = result != null ? result.getError() : "注册失败";
                registrationTaskService.markFailed(taskId, error, System.currentTimeMillis() - startAt, result);
                quotaService.refundQuota(userId);
                walletService.refundExecutionCredit(userId, taskId);
            }
        } catch (Exception e) {
            long duration = System.currentTimeMillis() - startAt;
            Long logId = null;
            try {
                logId = registrationLogService.start(userId);
                String detail = StringUtils.hasText(e.getMessage()) ? e.getMessage() : e.getClass().getSimpleName();
                registrationLogService.markFailed(logId, "TASK_EXCEPTION", "任务异常: " + detail, duration, null);
            } catch (Exception ignored) {
            }
            RegistrationResult fallback = new RegistrationResult();
            fallback.setRegistrationLogId(logId);
            fallback.setStage("TASK_EXCEPTION");
            registrationTaskService.markFailed(taskId, "任务异常: " + e.getMessage(), duration, fallback);
            quotaService.refundQuota(userId);
            walletService.refundExecutionCredit(userId, taskId);
        }
    }

    private boolean shouldPersistPendingAccount(RegistrationResult result) {
        if (result == null || result.isSuccess()) {
            return false;
        }
        if (!StringUtils.hasText(result.getEmail()) || !StringUtils.hasText(result.getPassword())) {
            return false;
        }
        String stage = result.getStage();
        if (!StringUtils.hasText(stage)) {
            return false;
        }
        return "WORKSPACE".equalsIgnoreCase(stage) || "TOKEN_EXCHANGE".equalsIgnoreCase(stage);
    }

    private void tryAttachTeamCheckout(Long userId, RegistrationResult result) {
        if (result == null || !StringUtils.hasText(result.getTokenJson())) {
            result.setTeamCheckoutError("token.json 缺失，无法立即生成 Team 链接");
            return;
        }
        String accessToken = userAccountService.parseAccessToken(result.getTokenJson());
        if (!StringUtils.hasText(accessToken)) {
            result.setTeamCheckoutError("access_token 缺失，无法立即生成 Team 链接");
            return;
        }
        try {
            PaymentCheckoutResponse response = paymentCheckoutService.createTeamCheckoutWithAccessToken(userId, accessToken);
            result.setTeamCheckoutUrl(response.getUrl());
        } catch (Exception e) {
            String message = StringUtils.hasText(e.getMessage()) ? e.getMessage() : "生成 Team 链接失败";
            result.setTeamCheckoutError(message);
        }
    }
}
