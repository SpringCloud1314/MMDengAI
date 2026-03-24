package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.ProxyApiKeyCreateRequest;
import com.monquiet.autogpt.dto.ProxyApiKeyCreateResult;
import com.monquiet.autogpt.dto.ProxyApiKeyDTO;
import com.monquiet.autogpt.dto.ProxyApiKeyDetailDTO;
import com.monquiet.autogpt.dto.ProxyApiKeyUpdateRequest;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.entity.ProxyApiKey;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.ProxyApiKeyService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;

@RestController
@RequestMapping("/api/proxy-keys")
public class ProxyApiKeyController {

    @Autowired
    private ProxyApiKeyService proxyApiKeyService;

    @Autowired
    private CurrentUserService currentUserService;

    @PostMapping
    public Result<ProxyApiKeyCreateResult> create(@Valid @RequestBody ProxyApiKeyCreateRequest request) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        ProxyApiKeyCreateResult result = proxyApiKeyService.createKey(
                merchantUserId,
                request.getName(),
                parseDateTime(request.getExpiresAt()),
                request.getQuotaTotal(),
                request.getProviderScope(),
                request.getModelLimitsJson(),
                request.getRateLimitPerMinute(),
                request.getMaxConcurrency()
        );
        return Result.ok("代理 key 创建成功", result);
    }

    @GetMapping
    public Result<List<ProxyApiKeyDTO>> list() {
        Long merchantUserId = currentUserService.getRequiredUserId();
        List<ProxyApiKeyDTO> items = proxyApiKeyService.listByMerchantUserId(merchantUserId).stream()
                .map(this::toListDTO)
                .toList();
        return Result.ok(items);
    }

    @GetMapping("/{id}")
    public Result<ProxyApiKeyDetailDTO> detail(@PathVariable Long id) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        ProxyApiKey key = proxyApiKeyService.requireOwnedKey(merchantUserId, id);
        return Result.ok(toDetailDTO(key));
    }

    @PutMapping("/{id}")
    public Result<ProxyApiKeyDetailDTO> update(@PathVariable Long id, @RequestBody ProxyApiKeyUpdateRequest request) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        ProxyApiKey key = proxyApiKeyService.updateKey(
                merchantUserId,
                id,
                request.getName(),
                parseDateTime(request.getExpiresAt()),
                request.getQuotaTotal(),
                request.getProviderScope(),
                request.getModelLimitsJson(),
                request.getRateLimitPerMinute(),
                request.getMaxConcurrency()
        );
        return Result.ok("代理 key 更新成功", toDetailDTO(key));
    }

    @PostMapping("/{id}/disable")
    public Result<Void> disable(@PathVariable Long id) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        proxyApiKeyService.disable(merchantUserId, id);
        return Result.ok("代理 key 已禁用", null);
    }

    @PostMapping("/{id}/enable")
    public Result<Void> enable(@PathVariable Long id) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        proxyApiKeyService.enable(merchantUserId, id);
        return Result.ok("代理 key 已启用", null);
    }

    private ProxyApiKeyDTO toListDTO(ProxyApiKey key) {
        return ProxyApiKeyDTO.builder()
                .id(key.getId())
                .name(key.getName())
                .keyPrefix(key.getKeyPrefix())
                .status(key.getStatus())
                .poolStatus(key.getPoolStatus())
                .quotaTotal(key.getQuotaTotal())
                .quotaUsed(key.getQuotaUsed())
                .quotaRemaining(key.getQuotaRemaining())
                .quotaCurrency(key.getQuotaCurrency())
                .stickyStrategy(key.getStickyStrategy())
                .providerScope(key.getProviderScope())
                .expiresAt(formatDateTime(key.getExpiresAt()))
                .lastUsedAt(formatDateTime(key.getLastUsedAt()))
                .createdAt(formatDateTime(key.getCreatedAt()))
                .updatedAt(formatDateTime(key.getUpdatedAt()))
                .build();
    }

    private ProxyApiKeyDetailDTO toDetailDTO(ProxyApiKey key) {
        return ProxyApiKeyDetailDTO.builder()
                .id(key.getId())
                .name(key.getName())
                .keyPrefix(key.getKeyPrefix())
                .status(key.getStatus())
                .poolStatus(key.getPoolStatus())
                .quotaTotal(key.getQuotaTotal())
                .quotaUsed(key.getQuotaUsed())
                .quotaRemaining(key.getQuotaRemaining())
                .quotaCurrency(key.getQuotaCurrency())
                .stickyStrategy(key.getStickyStrategy())
                .providerScope(key.getProviderScope())
                .modelLimitsJson(key.getModelLimitsJson())
                .rateLimitPerMinute(key.getRateLimitPerMinute())
                .maxConcurrency(key.getMaxConcurrency())
                .expiresAt(formatDateTime(key.getExpiresAt()))
                .lastUsedAt(formatDateTime(key.getLastUsedAt()))
                .lastUsedIp(key.getLastUsedIp())
                .createdAt(formatDateTime(key.getCreatedAt()))
                .updatedAt(formatDateTime(key.getUpdatedAt()))
                .build();
    }

    private LocalDateTime parseDateTime(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("expiresAt 格式错误，请使用 ISO-8601 日期时间格式");
        }
    }

    private String formatDateTime(LocalDateTime value) {
        return value != null ? value.toString() : null;
    }
}
