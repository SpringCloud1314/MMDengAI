package com.monquiet.autogpt.dto;

import lombok.Data;

@Data
public class TokenRecoveryRequest {
    private Long accountId;
    private String email;
}
