package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("proxy_request_log")
public class ProxyRequestLog {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("trace_id")
    private String traceId;

    @TableField("merchant_user_id")
    private Long merchantUserId;

    @TableField("proxy_api_key_id")
    private Long proxyApiKeyId;

    @TableField("user_account_id")
    private Long userAccountId;

    @TableField("account_token_id")
    private Long accountTokenId;

    @TableField("provider_code")
    private String providerCode;

    @TableField("provider_model")
    private String providerModel;

    @TableField("egress_group_code")
    private String egressGroupCode;

    @TableField("request_path")
    private String requestPath;

    private String model;

    @TableField("is_stream")
    private Boolean isStream;

    @TableField("request_status")
    private String requestStatus;

    @TableField("failure_type")
    private String failureType;

    @TableField("http_status_code")
    private Integer httpStatusCode;

    @TableField("latency_ms")
    private Integer latencyMs;

    @TableField("retry_count")
    private Integer retryCount;

    @TableField("request_ip")
    private String requestIp;

    @TableField("user_agent")
    private String userAgent;

    @TableField("usage_input_tokens")
    private Long usageInputTokens;

    @TableField("usage_output_tokens")
    private Long usageOutputTokens;

    @TableField("usage_total_tokens")
    private Long usageTotalTokens;

    @TableField("billing_amount")
    private Long billingAmount;

    @TableField("billing_session_id")
    private Long billingSessionId;

    @TableField("settle_amount")
    private Long settleAmount;

    @TableField("ratio_snapshot")
    private String ratioSnapshot;

    @TableField("started_at")
    private LocalDateTime startedAt;

    @TableField("finished_at")
    private LocalDateTime finishedAt;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
