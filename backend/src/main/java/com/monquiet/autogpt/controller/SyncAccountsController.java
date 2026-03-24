package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.dto.SyncAccountDTO;
import com.monquiet.autogpt.dto.SyncAccountsRequest;
import com.monquiet.autogpt.dto.SyncImportLogDTO;
import com.monquiet.autogpt.dto.SyncImportRequest;
import com.monquiet.autogpt.dto.SyncImportResult;
import com.monquiet.autogpt.exception.UnauthorizedException;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.SyncAccountService;
import com.monquiet.autogpt.service.SyncImportService;
import com.monquiet.autogpt.service.SyncKeyService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/sync")
public class SyncAccountsController {

    @Autowired
    private SyncKeyService syncKeyService;

    @Autowired
    private SyncAccountService syncAccountService;

    @Autowired
    private SyncImportService syncImportService;

    @Autowired
    private CurrentUserService currentUserService;

    @GetMapping("/accounts")
    public Result<List<SyncAccountDTO>> list(HttpServletRequest request) {
        Long userId = resolveUser(request);
        return Result.ok(syncAccountService.listAccounts(userId));
    }

    @PostMapping("/accounts")
    public Result<Map<String, Object>> upsert(@RequestBody(required = false) SyncAccountsRequest request,
                                              HttpServletRequest httpServletRequest) {
        Long userId = resolveUser(httpServletRequest);
        List<SyncAccountDTO> items = new ArrayList<>();
        if (request != null) {
            if (request.getAccount() != null) {
                items.add(request.getAccount());
            }
            if (request.getAccounts() != null && !request.getAccounts().isEmpty()) {
                items.addAll(request.getAccounts());
            }
        }
        int count = syncAccountService.upsertAccounts(userId, items);
        Map<String, Object> data = new HashMap<>();
        data.put("count", count);
        return Result.ok("同步成功", data);
    }

    @PostMapping("/import")
    public Result<SyncImportResult> importToAccounts(@RequestBody(required = false) SyncImportRequest request,
                                                     HttpServletRequest httpServletRequest) {
        Long userId = resolveUser(httpServletRequest);
        SyncImportResult result = syncImportService.importToAccounts(userId, request);
        return Result.ok("导入完成", result);
    }

    @GetMapping("/import/logs")
    public Result<List<SyncImportLogDTO>> listImportLogs(@RequestParam(defaultValue = "20") int limit,
                                                         HttpServletRequest httpServletRequest) {
        Long userId = resolveUser(httpServletRequest);
        return Result.ok(syncImportService.listLogs(userId, limit));
    }

    private Long resolveSyncUser(HttpServletRequest request) {
        String key = request.getHeader("X-Sync-Key");
        String ip = extractClientIp(request);
        String ua = request.getHeader("User-Agent");
        Long userId = syncKeyService.resolveUserId(key, ip, ua);
        if (userId == null) {
            throw new UnauthorizedException("同步密钥无效或已失效");
        }
        return userId;
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isEmpty()) {
            int idx = forwarded.indexOf(',');
            return idx > 0 ? forwarded.substring(0, idx).trim() : forwarded.trim();
        }
        return request.getRemoteAddr();
    }

    private Long resolveUser(HttpServletRequest request) {
        try {
            return currentUserService.getRequiredUserId();
        } catch (UnauthorizedException ex) {
            return resolveSyncUser(request);
        }
    }
}
