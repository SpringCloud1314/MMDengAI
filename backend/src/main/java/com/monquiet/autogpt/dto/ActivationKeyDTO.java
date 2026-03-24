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
public class ActivationKeyDTO {

    private Long id;
    private String keyValue;
    private String assignedTo;
    private Integer status;
    private String statusText;
    private Long usedBy;
    private LocalDateTime usedAt;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
}
