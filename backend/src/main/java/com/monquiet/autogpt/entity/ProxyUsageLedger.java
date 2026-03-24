package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("proxy_usage_ledger")
public class ProxyUsageLedger {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("merchant_user_id")
    private Long merchantUserId;

    @TableField("proxy_api_key_id")
    private Long proxyApiKeyId;

    @TableField("provider_code")
    private String providerCode;

    @TableField("change_amount")
    private Long changeAmount;

    @TableField("balance_after")
    private Long balanceAfter;

    @TableField("usage_type")
    private String usageType;

    @TableField("reference_type")
    private String referenceType;

    @TableField("reference_id")
    private Long referenceId;

    @TableField("description")
    private String description;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
