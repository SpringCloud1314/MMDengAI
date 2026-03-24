package com.monquiet.autogpt.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.turnstile")
public class TurnstileConfigProperties {
    private String siteKey;
    private String secret;
}
