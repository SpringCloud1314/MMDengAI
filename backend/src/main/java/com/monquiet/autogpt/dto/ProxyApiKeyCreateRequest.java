package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ProxyApiKeyCreateRequest {

    @NotBlank(message = "名称不能为空")
    private String name;

    private String expiresAt;

    @Min(value = 0, message = "额度不能小于 0")
    private Long quotaTotal;

    private String providerScope;

    private String modelLimitsJson;

    @Min(value = 1, message = "每分钟限流不能小于 1")
    private Integer rateLimitPerMinute;

    @Min(value = 1, message = "最大并发不能小于 1")
    private Integer maxConcurrency;
}
