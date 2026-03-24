package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpstreamAccountRuntimeDTO {
    private Long id;
    private Long userAccountId;
    private String providerCode;
    private String providerAccountRef;
    private String runtimeStatus;
    private Integer healthScore;
    private Integer currentConcurrency;
    private Integer currentKeyCount;
    private Integer recentSuccessCount;
    private Integer recentSoftFailCount;
    private Integer recentHardFailCount;
    private Integer recent429Count;
    private Integer recentTimeoutCount;
    private String coolingUntil;
    private String disabledReason;
    private String egressGroupCode;
    private String lastRefreshAt;
    private String lastRefreshStatus;
    private String updatedAt;
}
