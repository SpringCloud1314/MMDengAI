package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class OpenAiWebLoginStatusResponse {
    private String state;
    private String status;
    private String email;
    private String accountId;
    private Long recordId;
    private Boolean persisted;
    private Boolean enteredPool;
    private String poolState;
    private String errorMessage;
    private String createdAt;
    private String updatedAt;
    private String expiresAt;
}
