package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.KeyValidateRequest;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.entity.ActivationKey;
import com.monquiet.autogpt.entity.KeyErrorLog;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.KeyValidationService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/key")
public class UserKeyController {

    @Autowired
    private KeyValidationService keyValidationService;

    @Autowired
    private CurrentUserService currentUserService;

    @GetMapping("/error-status")
    public Result<Map<String, Object>> getErrorStatus() {
        Long userId = currentUserService.getRequiredUserId();
        KeyErrorLog log = keyValidationService.getErrorStatus(userId);
        Map<String, Object> data = new HashMap<>();
        data.put("errorCount", log.getErrorCount());
        data.put("lockedUntil", log.getLockedUntil());
        return Result.ok(data);
    }

    @PostMapping("/validate")
    public Result<Map<String, Object>> validateKey(@Valid @RequestBody KeyValidateRequest request) {
        try {
            Long userId = currentUserService.getRequiredUserId();
            ActivationKey key = keyValidationService.validateAndLock(userId, request.getKeyValue());
            Map<String, Object> data = new HashMap<>();
            data.put("valid", true);
            data.put("keyId", key.getId());
            return Result.ok("Key 验证通过 🎉", data);
        } catch (RuntimeException ex) {
            // 返回特殊状态码 423 Locked，让前端可以通过拦截特定状态码展现"强制封固"样式
            int code = ex.getMessage().contains("锁定") ? 423 : 400;
            return Result.fail(code, ex.getMessage());
        }
    }
}
