package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("proxy_api_key")
public class ProxyApiKey {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("merchant_user_id")
    private Long merchantUserId;

    private String name;

    @TableField("key_hash")
    private String keyHash;

    @TableField("key_prefix")
    private String keyPrefix;

    private String status;

    @TableField("pool_status")
    private String poolStatus;

    @TableField("provider_scope")
    private String providerScope;

    @TableField("sticky_strategy")
    private String stickyStrategy;

    @TableField("expires_at")
    private LocalDateTime expiresAt;

    @TableField("quota_total")
    private Long quotaTotal;

    @TableField("quota_used")
    private Long quotaUsed;

    @TableField("quota_remaining")
    private Long quotaRemaining;

    @TableField("quota_currency")
    private String quotaCurrency;

    @TableField("model_limits_json")
    private String modelLimitsJson;

    @TableField("rate_limit_per_minute")
    private Integer rateLimitPerMinute;

    @TableField("max_concurrency")
    private Integer maxConcurrency;

    @TableField("last_used_at")
    private LocalDateTime lastUsedAt;

    @TableField("last_used_ip")
    private String lastUsedIp;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
