package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("proxy_ratio_config")
public class ProxyRatioConfig {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("merchant_user_id")
    private Long merchantUserId;

    @TableField("provider_code")
    private String providerCode;

    @TableField("ratio_type")
    private String ratioType;

    @TableField("ratio_key")
    private String ratioKey;

    @TableField("ratio_value")
    private BigDecimal ratioValue;

    private String status;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
