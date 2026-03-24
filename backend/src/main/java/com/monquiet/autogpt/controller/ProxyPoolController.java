package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.ProxyPoolAssignRequest;
import com.monquiet.autogpt.dto.ProxyPoolBindingDTO;
import com.monquiet.autogpt.dto.ProxyPoolBindingCreateRequest;
import com.monquiet.autogpt.dto.ProxyPoolBindingUpdateRequest;
import com.monquiet.autogpt.dto.ProxyPoolRebuildRequest;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.dto.UpstreamAccountRuntimeDTO;
import com.monquiet.autogpt.entity.ProxyApiKeyPoolBinding;
import com.monquiet.autogpt.entity.UpstreamAccountRuntime;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.ProxyPoolBindingService;
import com.monquiet.autogpt.service.ProxyPoolRebuildService;
import com.monquiet.autogpt.service.UpstreamAccountRuntimeService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/proxy-keys/{id}/pool")
public class ProxyPoolController {

    @Autowired
    private ProxyPoolBindingService proxyPoolBindingService;

    @Autowired
    private UpstreamAccountRuntimeService upstreamAccountRuntimeService;

    @Autowired
    private CurrentUserService currentUserService;

    @Autowired
    private ProxyPoolRebuildService proxyPoolRebuildService;

    @GetMapping
    public Result<Map<String, Object>> detail(@PathVariable("id") Long proxyApiKeyId) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        return Result.ok(buildPoolDetail(merchantUserId, proxyApiKeyId));
    }

    @PostMapping("/assign")
    public Result<Map<String, Object>> assign(@PathVariable("id") Long proxyApiKeyId,
                                              @Valid @RequestBody ProxyPoolAssignRequest request) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        proxyPoolBindingService.assignInitialPool(
                merchantUserId,
                proxyApiKeyId,
                request.getUserAccountIds(),
                request.getProviderCode()
        );
        return Result.ok("子池分配成功", buildPoolDetail(merchantUserId, proxyApiKeyId));
    }

    @PostMapping("/rebuild")
    public Result<Map<String, Object>> rebuild(@PathVariable("id") Long proxyApiKeyId,
                                               @Valid @RequestBody ProxyPoolRebuildRequest request) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        proxyPoolRebuildService.rebuildPool(
                merchantUserId,
                proxyApiKeyId,
                request.getUserAccountIds(),
                request.getProviderCode(),
                request.getReason(),
                "MERCHANT",
                merchantUserId
        );
        return Result.ok("子池重建成功", buildPoolDetail(merchantUserId, proxyApiKeyId));
    }

    @PostMapping("/bind")
    public Result<Map<String, Object>> bind(@PathVariable("id") Long proxyApiKeyId,
                                            @Valid @RequestBody ProxyPoolBindingCreateRequest request) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        proxyPoolBindingService.bindAccounts(
                merchantUserId,
                proxyApiKeyId,
                request.getUserAccountIds(),
                request.getProviderCode()
        );
        return Result.ok("子池绑定已追加", buildPoolDetail(merchantUserId, proxyApiKeyId));
    }

    @PutMapping("/bindings/{bindingId}")
    public Result<Map<String, Object>> updateBinding(@PathVariable("id") Long proxyApiKeyId,
                                                     @PathVariable Long bindingId,
                                                     @RequestBody ProxyPoolBindingUpdateRequest request) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        proxyPoolBindingService.updateBinding(
                merchantUserId,
                proxyApiKeyId,
                bindingId,
                request.getProviderCode(),
                request.getBindingRole(),
                request.getPriority(),
                request.getStickyWeight(),
                request.getStatus()
        );
        return Result.ok("子池绑定已更新", buildPoolDetail(merchantUserId, proxyApiKeyId));
    }

    @DeleteMapping("/bindings/{bindingId}")
    public Result<Map<String, Object>> removeBinding(@PathVariable("id") Long proxyApiKeyId,
                                                     @PathVariable Long bindingId) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        proxyPoolBindingService.removeBinding(merchantUserId, proxyApiKeyId, bindingId);
        return Result.ok("子池绑定已移除", buildPoolDetail(merchantUserId, proxyApiKeyId));
    }

    private ProxyPoolBindingDTO toBindingDTO(ProxyApiKeyPoolBinding binding) {
        return ProxyPoolBindingDTO.builder()
                .id(binding.getId())
                .proxyApiKeyId(binding.getProxyApiKeyId())
                .userAccountId(binding.getUserAccountId())
                .accountTokenId(binding.getAccountTokenId())
                .providerCode(binding.getProviderCode())
                .bindingRole(binding.getBindingRole())
                .priority(binding.getPriority())
                .status(binding.getStatus())
                .stickyWeight(binding.getStickyWeight())
                .failureCountWindow(binding.getFailureCountWindow())
                .assignedAt(formatDateTime(binding.getAssignedAt()))
                .unassignedAt(formatDateTime(binding.getUnassignedAt()))
                .lastFailureAt(formatDateTime(binding.getLastFailureAt()))
                .lastSuccessAt(formatDateTime(binding.getLastSuccessAt()))
                .build();
    }

    private UpstreamAccountRuntimeDTO toRuntimeDTO(UpstreamAccountRuntime runtime) {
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

    private Map<String, Object> buildPoolDetail(Long merchantUserId, Long proxyApiKeyId) {
        List<ProxyApiKeyPoolBinding> bindings = proxyPoolBindingService.listActiveBindings(merchantUserId, proxyApiKeyId);
        List<Long> accountIds = bindings.stream()
                .map(ProxyApiKeyPoolBinding::getUserAccountId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        List<UpstreamAccountRuntime> runtimes = upstreamAccountRuntimeService.listByMerchantUserIdAndAccountIds(merchantUserId, accountIds);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("bindings", bindings.stream().map(this::toBindingDTO).toList());
        data.put("runtimes", runtimes.stream().map(this::toRuntimeDTO).toList());
        return data;
    }
}
