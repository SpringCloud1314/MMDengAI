package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountHistoryDTO {
    private Long id;
    private String email;
    private String password;
    private String accountId;
    private String expiresAt;
    private LocalDateTime createdAt;
    private String poolState;
    private LocalDateTime poolEnteredAt;
    private String poolSource;
    private String profileKey;
    private String profileStatus;
    private LocalDateTime lastProfileUsedAt;
    private String profilePath;
    private String status;
    private String errorMessage;
    private LocalDateTime finishedAt;
    private String primaryPlanType;
    private String primaryTokenFamily;
    private Integer tokenCount;
    private List<String> tokenPlanTypes;
}
