package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class RegistrationTaskBatchStatusDTO {
    private Long batchId;
    private String status;
    private Integer totalCount;
    private Boolean autoTeamCheckout;
    private Integer totalCost;
    private Integer pendingCount;
    private Integer runningCount;
    private Integer successCount;
    private Integer failedCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private List<Long> taskIds;
    private List<RegistrationTaskStatusDTO> tasks;
}
