package com.monquiet.autogpt.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.proxy.pool")
public class ProxyPoolTokenImportConfigProperties {
    private String tokenImportDir;
}
