package com.monquiet.autogpt.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.auth.mail")
public class AuthMailProperties {
    private String from;
    private String subjectPrefix = "[MMDengGPT]";
}
