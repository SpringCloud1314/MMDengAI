package com.monquiet.autogpt.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.auth")
public class AuthConfigProperties {
    private Boolean requireHeader = true;
    private Boolean allowUserIdHeader = false;
    private Long mockUserId;
    private Integer sessionDays = 30;
    private Boolean debugCode = false;
    private Boolean oauthUseImpersonator = false;
    private Boolean oauthUseProxy = true;
    private Boolean usePythonAlignedFlow = false;
    private Boolean useV4StrictFlow = false;
    private Boolean skipNetCheck = false;
}
