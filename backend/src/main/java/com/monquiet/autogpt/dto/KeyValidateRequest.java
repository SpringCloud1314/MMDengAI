package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class KeyValidateRequest {
    @NotBlank(message = "⚠️ 需要提供 Key 才能继续！")
    private String keyValue;
}
