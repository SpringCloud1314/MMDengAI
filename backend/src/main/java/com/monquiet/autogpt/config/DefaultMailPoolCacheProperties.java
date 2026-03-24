package com.monquiet.autogpt.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.default-mail.db-pool-cache")
public class DefaultMailPoolCacheProperties {
    private boolean enabled = true;
    private String redisKey = "default_mail_pool:v1";
    private long ttlSeconds = 86400;
}
