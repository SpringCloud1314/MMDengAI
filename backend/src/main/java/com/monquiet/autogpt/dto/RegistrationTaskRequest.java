package com.monquiet.autogpt.dto;

import lombok.Data;

@Data
public class RegistrationTaskRequest {
    private Boolean autoTeamCheckout;
    private Integer batchCount;
}
