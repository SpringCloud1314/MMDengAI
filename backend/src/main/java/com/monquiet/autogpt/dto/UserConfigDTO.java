package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class UserConfigDTO {
    
    private Integer hasCustomConfig;
    
    @NotBlank(message = "域名邮箱结构不能留空")
    private String mailDomain;
    
    @NotBlank(message = "Cloudflare 代理接口不能留空")
    private String cfMailApiBase;
    
    @NotBlank(message = "安全密码不能留空")
    private String adminPasswords;

    @NotBlank(message = "JWT_TOKEN 不能为空")
    // JWT token（必填）
    private String jwtToken;

    // 代理地址(可选)
    private String proxyUrl;
    
    // 是否是被脱敏的数据标识，如果该值为 true，前端不能直接用来明文显示
    private Boolean isMasked;
}
