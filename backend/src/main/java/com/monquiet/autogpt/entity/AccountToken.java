package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("account_token")
public class AccountToken {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("user_id")
    private Long userId;

    @TableField("user_account_id")
    private Long userAccountId;

    @TableField("token_family")
    private String tokenFamily;

    @TableField("plan_type")
    private String planType;

    @TableField("token_json_enc")
    private String tokenJsonEnc;

    @TableField("account_id")
    private String accountId;

    private String email;

    @TableField("expires_at")
    private LocalDateTime expiresAt;

    @TableField("refresh_token_exists")
    private Boolean refreshTokenExists;

    private String source;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
