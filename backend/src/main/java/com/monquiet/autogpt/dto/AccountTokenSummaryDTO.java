package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountTokenSummaryDTO {
    private String primaryPlanType;
    private String primaryTokenFamily;
    private String expiresAt;
    private Integer tokenCount;
    private List<String> tokenPlanTypes;
}
