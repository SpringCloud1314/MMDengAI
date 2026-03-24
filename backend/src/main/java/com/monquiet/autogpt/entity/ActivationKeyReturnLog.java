package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("activation_key_return_log")
public class ActivationKeyReturnLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("key_value")
    private String keyValue;

    @TableField("used_at")
    private LocalDateTime usedAt;

    @TableField("returned_at")
    private LocalDateTime returnedAt;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
