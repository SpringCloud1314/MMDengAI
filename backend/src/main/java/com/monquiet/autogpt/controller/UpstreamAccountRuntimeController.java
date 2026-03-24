package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.dto.UpstreamAccountRuntimeDTO;
import com.monquiet.autogpt.entity.UpstreamAccountRuntime;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.UpstreamAccountRuntimeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/upstream-accounts")
public class UpstreamAccountRuntimeController {

    @Autowired
    private UpstreamAccountRuntimeService upstreamAccountRuntimeService;

    @Autowired
    private CurrentUserService currentUserService;

    @GetMapping("/runtime")
    public Result<List<UpstreamAccountRuntimeDTO>> listRuntime() {
        Long merchantUserId = currentUserService.getRequiredUserId();
        List<UpstreamAccountRuntimeDTO> items = upstreamAccountRuntimeService.listByMerchantUserId(merchantUserId).stream()
                .map(this::toDTO)
                .toList();
        return Result.ok(items);
    }

    private UpstreamAccountRuntimeDTO toDTO(UpstreamAccountRuntime runtime) {
        return UpstreamAccountRuntimeDTO.builder()
                .id(runtime.getId())
                .userAccountId(runtime.getUserAccountId())
                .providerCode(runtime.getProviderCode())
                .providerAccountRef(runtime.getProviderAccountRef())
                .runtimeStatus(runtime.getRuntimeStatus())
                .healthScore(runtime.getHealthScore())
                .currentConcurrency(runtime.getCurrentConcurrency())
                .currentKeyCount(runtime.getCurrentKeyCount())
                .recentSuccessCount(runtime.getRecentSuccessCount())
                .recentSoftFailCount(runtime.getRecentSoftFailCount())
                .recentHardFailCount(runtime.getRecentHardFailCount())
                .recent429Count(runtime.getRecent429Count())
                .recentTimeoutCount(runtime.getRecentTimeoutCount())
                .coolingUntil(formatDateTime(runtime.getCoolingUntil()))
                .disabledReason(runtime.getDisabledReason())
                .egressGroupCode(runtime.getEgressGroupCode())
                .lastRefreshAt(formatDateTime(runtime.getLastRefreshAt()))
                .lastRefreshStatus(runtime.getLastRefreshStatus())
                .updatedAt(formatDateTime(runtime.getUpdatedAt()))
                .build();
    }

    private String formatDateTime(LocalDateTime value) {
        return value != null ? value.toString() : null;
    }
}
