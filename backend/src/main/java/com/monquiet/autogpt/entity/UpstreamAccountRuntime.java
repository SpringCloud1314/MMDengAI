package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("upstream_account_runtime")
public class UpstreamAccountRuntime {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("merchant_user_id")
    private Long merchantUserId;

    @TableField("user_account_id")
    private Long userAccountId;

    @TableField("provider_code")
    private String providerCode;

    @TableField("provider_account_ref")
    private String providerAccountRef;

    @TableField("runtime_status")
    private String runtimeStatus;

    @TableField("health_score")
    private Integer healthScore;

    @TableField("current_concurrency")
    private Integer currentConcurrency;

    @TableField("current_key_count")
    private Integer currentKeyCount;

    @TableField("recent_success_count")
    private Integer recentSuccessCount;

    @TableField("recent_soft_fail_count")
    private Integer recentSoftFailCount;

    @TableField("recent_hard_fail_count")
    private Integer recentHardFailCount;

    @TableField("recent_429_count")
    private Integer recent429Count;

    @TableField("recent_timeout_count")
    private Integer recentTimeoutCount;

    @TableField("last_soft_fail_at")
    private LocalDateTime lastSoftFailAt;

    @TableField("last_hard_fail_at")
    private LocalDateTime lastHardFailAt;

    @TableField("last_429_at")
    private LocalDateTime last429At;

    @TableField("last_timeout_at")
    private LocalDateTime lastTimeoutAt;

    @TableField("cooling_until")
    private LocalDateTime coolingUntil;

    @TableField("disabled_reason")
    private String disabledReason;

    @TableField("egress_group_code")
    private String egressGroupCode;

    @TableField("last_refresh_at")
    private LocalDateTime lastRefreshAt;

    @TableField("last_refresh_status")
    private String lastRefreshStatus;

    @TableField("capability_json")
    private String capabilityJson;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
