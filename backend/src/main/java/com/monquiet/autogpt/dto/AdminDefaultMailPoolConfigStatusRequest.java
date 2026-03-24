package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class AdminDefaultMailPoolConfigStatusRequest {
    @NotNull(message = "enabled 不能为空")
    private Boolean enabled;
}
