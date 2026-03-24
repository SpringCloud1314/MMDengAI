package com.monquiet.autogpt.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.proxy.ratio")
public class ProxyRatioConfigProperties {
    /**
     * Cache TTL for ratio configs.
     */
    private long cacheTtlMs = 30_000L;
}
