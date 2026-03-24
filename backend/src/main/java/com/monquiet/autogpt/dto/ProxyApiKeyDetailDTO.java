package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProxyApiKeyDetailDTO {
    private Long id;
    private String name;
    private String keyPrefix;
    private String status;
    private String poolStatus;
    private Long quotaTotal;
    private Long quotaUsed;
    private Long quotaRemaining;
    private String quotaCurrency;
    private String stickyStrategy;
    private String providerScope;
    private String modelLimitsJson;
    private Integer rateLimitPerMinute;
    private Integer maxConcurrency;
    private String expiresAt;
    private String lastUsedAt;
    private String lastUsedIp;
    private String createdAt;
    private String updatedAt;
}
