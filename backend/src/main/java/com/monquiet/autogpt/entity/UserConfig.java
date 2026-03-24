package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("user_config")
public class UserConfig {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("user_id")
    private Long userId;

    @TableField("mail_domain")
    private String mailDomain;

    @TableField("cf_mail_api_base")
    private String cfMailApiBase;

    @TableField("admin_passwords_enc")
    private String adminPasswordsEnc;

    @TableField("proxy_url")
    private String proxyUrl;

    @TableField("has_custom_config")
    private Integer hasCustomConfig;

    @TableField(exist = false)
    private String proxySource;

    @TableField(exist = false)
    private Boolean mailOtpBypassProxy;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
