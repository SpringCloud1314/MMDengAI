package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AdminDefaultMailPoolConfigSaveRequest {

    @NotBlank(message = "名称不能为空")
    private String name;

    @NotBlank(message = "MAIL_DOMAIN 不能为空")
    private String mailDomain;

    @NotBlank(message = "CF_MAIL_API_BASE 不能为空")
    private String cfMailApiBase;

    @NotBlank(message = "ADMIN_PASSWORD 不能为空")
    private String adminPassword;

    @NotBlank(message = "JWT_TOKEN 不能为空")
    private String jwtToken;

    @Min(value = 1, message = "weight 不能小于 1")
    private Integer weight = 1;

    private Integer sortOrder = 0;

    private Boolean enabled = Boolean.TRUE;

    private String remark;
}
