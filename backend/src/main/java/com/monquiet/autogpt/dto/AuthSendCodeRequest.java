package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AuthSendCodeRequest {
    @NotBlank(message = "邮箱不能为空")
    @Email(message = "邮箱格式不正确")
    private String email;

    /**
     * REGISTER/LOGIN
     */
    @NotBlank(message = "用途不能为空")
    private String purpose;
}
