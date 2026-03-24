package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("proxy_pool_rebuild_log")
public class ProxyPoolRebuildLog {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("merchant_user_id")
    private Long merchantUserId;

    @TableField("proxy_api_key_id")
    private Long proxyApiKeyId;

    @TableField("action_type")
    private String actionType;

    @TableField("old_account_ids_json")
    private String oldAccountIdsJson;

    @TableField("new_account_ids_json")
    private String newAccountIdsJson;

    @TableField("trigger_reason")
    private String triggerReason;

    @TableField("operator_type")
    private String operatorType;

    @TableField("operator_id")
    private Long operatorId;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
