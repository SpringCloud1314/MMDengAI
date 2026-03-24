package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("registration_task")
public class RegistrationTask {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("user_id")
    private Long userId;

    @TableField("batch_id")
    private Long batchId;

    private String email;

    private String status;

    @TableField("error_message")
    private String errorMessage;

    @TableField("account_record_id")
    private Long accountRecordId;

    @TableField("registration_log_id")
    private Long registrationLogId;

    @TableField("duration_ms")
    private Long durationMs;

    @TableField("team_checkout_url")
    private String teamCheckoutUrl;

    @TableField("team_checkout_error")
    private String teamCheckoutError;

    @TableField("started_at")
    private LocalDateTime startedAt;

    @TableField("finished_at")
    private LocalDateTime finishedAt;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
