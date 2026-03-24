package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AuthLinuxDoRequest {
    @NotBlank(message = "LinuxDO 用户 ID 不能为空")
    private String linuxDoId;

    @NotBlank(message = "用户名不能为空")
    private String username;

    private String avatarUrl;

    @NotBlank(message = "请完成验证")
    private String turnstileToken;
}
