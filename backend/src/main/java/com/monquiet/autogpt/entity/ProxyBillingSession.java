package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("proxy_billing_session")
public class ProxyBillingSession {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("trace_id")
    private String traceId;

    @TableField("merchant_user_id")
    private Long merchantUserId;

    @TableField("proxy_api_key_id")
    private Long proxyApiKeyId;

    @TableField("request_path")
    private String requestPath;

    private String model;

    @TableField("provider_code")
    private String providerCode;

    @TableField("pre_consumed")
    private Long preConsumed;

    @TableField("actual_consumed")
    private Long actualConsumed;

    @TableField("refund_amount")
    private Long refundAmount;

    @TableField("ratio_snapshot")
    private String ratioSnapshot;

    private String status;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
