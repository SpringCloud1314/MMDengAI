package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProxyApiKeyCreateResult {
    private Long id;
    private String rawKey;
    private String keyPrefix;
    private String status;
    private String poolStatus;
    private Long quotaTotal;
    private Long quotaRemaining;
    private LocalDateTime expiresAt;
}
