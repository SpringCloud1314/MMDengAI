package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("activation_key_usage_log")
public class ActivationKeyUsageLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("key_id")
    private Long keyId;

    @TableField("key_value")
    private String keyValue;

    @TableField("used_by")
    private Long usedBy;

    @TableField("used_at")
    private LocalDateTime usedAt;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
