package com.monquiet.autogpt.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.proxy.billing")
public class ProxyBillingConfigProperties {
    /**
     * Quota cost per token. Default 1 means 1 token = 1 quota.
     */
    private long quotaPerToken = 1;

    /**
     * Minimum quota to charge for a successful request when usage is missing.
     */
    private long minSuccessQuota = 1;
}
