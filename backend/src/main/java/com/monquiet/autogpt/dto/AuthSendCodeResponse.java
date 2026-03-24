package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AuthSendCodeResponse {
    private String debugCode;
}
