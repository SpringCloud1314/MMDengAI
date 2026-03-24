package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.dto.RegistrationResult;
import com.monquiet.autogpt.entity.UserConfig;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.OpenAiRegistrationService;
import com.monquiet.autogpt.service.QuotaService;
import com.monquiet.autogpt.service.UserAccountService;
import com.monquiet.autogpt.service.UserConfigService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/test-register")
public class TestRegistrationController {

    @Autowired
    private OpenAiRegistrationService openAiRegistrationService;

    @Autowired
    private UserConfigService userConfigService;

    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private CurrentUserService currentUserService;

    @Autowired
    private QuotaService quotaService;

    @GetMapping("/email")
    public Result<Map<String, Object>> testTempEmail() {
        // 尝试从数据库获取配置
        Long userId = currentUserService.getRequiredUserId();
        UserConfig config = userConfigService.requireEffectiveConfig(userId);

        String[] emailInfo = openAiRegistrationService.generateTempEmail(config);
        
        if (emailInfo != null && emailInfo.length > 0) {
            Map<String, Object> data = new HashMap<>();
            data.put("email", emailInfo[0]);
            return Result.ok("邮箱生成成功 🎉", data);
        } else {
            return Result.fail(500, "邮箱生成失败，请检查配置或网络");
        }
    }

    @PostMapping("/full")
    public Result<RegistrationResult> testFullRegistration() {
        Long userId = currentUserService.getRequiredUserId();
        UserConfig config = userConfigService.requireEffectiveConfig(userId);

        quotaService.deductQuota(userId);
        RegistrationResult result = openAiRegistrationService.registerOnce(config, userId);
        if (result != null && result.isSuccess()) {
            Long recordId = userAccountService.saveAccount(userId, result);
            result.setRecordId(recordId);
            result.setTokenJson(null);
            return Result.ok("注册成功 🎉", result);
        }
        quotaService.refundQuota(userId);
        String error = result != null ? result.getError() : "注册失败";
        return Result.fail(500, error);
    }
}
