package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.ProxyPoolBindingDTO;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.entity.ProxyApiKeyPoolBinding;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.ProxyPoolBindingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/proxy-pool")
public class ProxyPoolWorkspaceController {

    @Autowired
    private CurrentUserService currentUserService;

    @Autowired
    private ProxyPoolBindingService proxyPoolBindingService;

    @GetMapping("/bindings")
    public Result<List<ProxyPoolBindingDTO>> listBindings() {
        Long merchantUserId = currentUserService.getRequiredUserId();
        List<ProxyPoolBindingDTO> items = proxyPoolBindingService.listAllActiveBindings(merchantUserId).stream()
                .map(this::toBindingDTO)
                .toList();
        return Result.ok(items);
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

    private String formatDateTime(LocalDateTime value) {
        return value != null ? value.toString() : null;
    }
}
