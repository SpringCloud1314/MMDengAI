package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.ProxyTestRequest;
import com.monquiet.autogpt.dto.ProxyTestResponse;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.dto.UserConfigDTO;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.UserConfigService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/config")
public class ConfigController {

    @Autowired
    private UserConfigService userConfigService;

    @Autowired
    private CurrentUserService currentUserService;

    @GetMapping("/current")
    public Result<UserConfigDTO> getCurrentConfig() {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(userConfigService.getCurrentUserConfig(userId));
    }

    @PostMapping("/save")
    public Result<Void> saveConfig(@Valid @RequestBody UserConfigDTO configDTO) {
        Long userId = currentUserService.getRequiredUserId();
        userConfigService.saveUserConfig(userId, configDTO);
        return Result.ok(null);
    }

    @PostMapping("/test-proxy")
    public Result<ProxyTestResponse> testProxy(@Valid @RequestBody ProxyTestRequest request) {
        currentUserService.getRequiredUserId();
        ProxyTestResponse response = userConfigService.testProxy(request.getProxyUrl());
        return Result.ok(response);
    }

    @DeleteMapping("/reset")
    public Result<Void> resetConfig() {
        Long userId = currentUserService.getRequiredUserId();
        userConfigService.resetToDefault(userId);
        return Result.ok(null);
    }
}
