package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class RegistrationTaskStatusDTO {
    private Long id;
    private String status;
    private String email;
    private String errorMessage;
    private Long accountRecordId;
    private Long registrationLogId;
    private Long durationMs;
    private String teamCheckoutUrl;
    private String teamCheckoutError;
    private LocalDateTime createdAt;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}
