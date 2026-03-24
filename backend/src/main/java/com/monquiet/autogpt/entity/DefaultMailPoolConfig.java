package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("default_mail_pool_config")
public class DefaultMailPoolConfig {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("name")
    private String name;

    @TableField("mail_domain")
    private String mailDomain;

    @TableField("cf_mail_api_base")
    private String cfMailApiBase;

    @TableField("admin_password_enc")
    private String adminPasswordEnc;

    @TableField("jwt_token_enc")
    private String jwtTokenEnc;

    @TableField("status")
    private Integer status;

    @TableField("weight")
    private Integer weight;

    @TableField("sort_order")
    private Integer sortOrder;

    @TableField("remark")
    private String remark;

    @TableField("created_by")
    private Long createdBy;

    @TableField("updated_by")
    private Long updatedBy;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
