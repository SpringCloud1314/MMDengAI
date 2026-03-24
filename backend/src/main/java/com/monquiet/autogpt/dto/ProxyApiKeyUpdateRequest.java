package com.monquiet.autogpt.dto;

import lombok.Data;

@Data
public class ProxyApiKeyUpdateRequest {
    private String name;
    private String expiresAt;
    private Long quotaTotal;
    private String providerScope;
    private String modelLimitsJson;
    private Integer rateLimitPerMinute;
    private Integer maxConcurrency;
}
