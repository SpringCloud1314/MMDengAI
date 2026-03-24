package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("accounts")
public class UserAccount {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("user_id")
    private Long userId;

    private String email;

    @TableField("password_enc")
    private String passwordEnc;

    @TableField("token_json_enc")
    private String tokenJsonEnc;

    @TableField("account_id")
    private String accountId;

    @TableField("token_type")
    private String tokenType;

    private String status;

    private String source;

    @TableField("pool_state")
    private String poolState;

    @TableField("pool_entered_at")
    private LocalDateTime poolEnteredAt;

    @TableField("pool_source")
    private String poolSource;

    @TableField("profile_key")
    private String profileKey;

    @TableField("profile_status")
    private String profileStatus;

    @TableField("last_profile_used_at")
    private LocalDateTime lastProfileUsedAt;

    @TableField("profile_path")
    private String profilePath;

    @TableField("registration_log_id")
    private Long registrationLogId;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
