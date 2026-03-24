package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("proxy_api_key_pool_binding")
public class ProxyApiKeyPoolBinding {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("proxy_api_key_id")
    private Long proxyApiKeyId;

    @TableField("merchant_user_id")
    private Long merchantUserId;

    @TableField("user_account_id")
    private Long userAccountId;

    @TableField("account_token_id")
    private Long accountTokenId;

    @TableField("provider_code")
    private String providerCode;

    @TableField("binding_role")
    private String bindingRole;

    private Integer priority;

    private String status;

    @TableField("sticky_weight")
    private Integer stickyWeight;

    @TableField("failure_count_window")
    private Integer failureCountWindow;

    @TableField("assigned_at")
    private LocalDateTime assignedAt;

    @TableField("unassigned_at")
    private LocalDateTime unassignedAt;

    @TableField("last_failure_at")
    private LocalDateTime lastFailureAt;

    @TableField("last_success_at")
    private LocalDateTime lastSuccessAt;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
