package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class OpenAiWebLoginSubmitRequest {
    @NotBlank(message = "state 不能为空")
    private String state;

    @NotBlank(message = "回调 URL 不能为空")
    private String redirectUrl;
}
