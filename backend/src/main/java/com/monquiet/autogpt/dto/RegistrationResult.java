package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RegistrationResult {
    private boolean success;
    private String stage;
    private String email;
    private String password;
    private String tokenJson;
    private String error;
    private Long recordId;
    private Long registrationLogId;
    private String teamCheckoutUrl;
    private String teamCheckoutError;
}
