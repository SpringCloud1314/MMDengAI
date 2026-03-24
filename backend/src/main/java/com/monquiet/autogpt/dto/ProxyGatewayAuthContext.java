package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProxyGatewayAuthContext {
    private Long proxyApiKeyId;
    private Long merchantUserId;
    private String providerScope;
    private String modelLimitsJson;
    private String stickyStrategy;
    private Long quotaRemaining;
    private Integer rateLimitPerMinute;
    private Integer maxConcurrency;
}
