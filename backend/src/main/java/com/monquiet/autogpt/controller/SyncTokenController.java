package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.dto.SyncTokenRequest;
import com.monquiet.autogpt.dto.SyncTokenResponse;
import com.monquiet.autogpt.exception.UnauthorizedException;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.SyncKeyService;
import com.monquiet.autogpt.service.SyncTokenService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sync")
public class SyncTokenController {

    @Autowired
    private SyncKeyService syncKeyService;

    @Autowired
    private SyncTokenService syncTokenService;

    @Autowired
    private CurrentUserService currentUserService;

    @PostMapping("/token")
    public Result<SyncTokenResponse> token(@RequestBody(required = false) SyncTokenRequest request,
                                           HttpServletRequest httpServletRequest) {
        Long userId = resolveUser(httpServletRequest);
        SyncTokenResponse response = syncTokenService.getAccessToken(userId, request);
        return Result.ok(response);
    }

    private Long resolveUser(HttpServletRequest request) {
        try {
            return currentUserService.getRequiredUserId();
        } catch (UnauthorizedException ex) {
            return resolveSyncUser(request);
        }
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
}
