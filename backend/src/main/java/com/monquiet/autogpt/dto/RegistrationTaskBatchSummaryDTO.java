package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class RegistrationTaskBatchSummaryDTO {
    private Long batchId;
    private String status;
    private Integer batchCount;
    private Boolean autoTeamCheckout;
    private Integer totalCost;
    private Integer pendingCount;
    private Integer runningCount;
    private Integer successCount;
    private Integer failedCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
