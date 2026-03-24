package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.dto.SyncKeyStatusDTO;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.SyncKeyService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/sync")
public class SyncKeyController {

    @Autowired
    private SyncKeyService syncKeyService;

    @Autowired
    private CurrentUserService currentUserService;

    @PostMapping("/key")
    public Result<Map<String, String>> rotateKey() {
        Long userId = currentUserService.getRequiredUserId();
        String key = syncKeyService.rotateKey(userId);
        Map<String, String> data = new HashMap<>();
        data.put("syncKey", key);
        return Result.ok("同步密钥已生成", data);
    }

    @PostMapping("/key/disable")
    public Result<Void> disableKey() {
        Long userId = currentUserService.getRequiredUserId();
        syncKeyService.disable(userId);
        return Result.ok("同步密钥已禁用", null);
    }

    @GetMapping("/key/status")
    public Result<SyncKeyStatusDTO> getStatus() {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(syncKeyService.getStatus(userId));
    }
}
