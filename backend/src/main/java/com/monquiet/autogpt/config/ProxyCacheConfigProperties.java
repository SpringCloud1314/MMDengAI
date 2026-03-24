package com.monquiet.autogpt.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.proxy.cache")
public class ProxyCacheConfigProperties {
    /**
     * Cache ttl for proxy api keys in milliseconds.
     */
    private long keyTtlMs = 30000;

    /**
     * Cache ttl for proxy pool bindings in milliseconds.
     */
    private long bindingTtlMs = 30000;
}
