package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class TokenRecoveryResponse {
    private boolean success;
    private String stage;
    private String message;
    private Long accountRecordId;
    private String email;
}
