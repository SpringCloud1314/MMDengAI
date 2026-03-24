package com.monquiet.autogpt.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.*;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@TableName("sys_user")
public class SysUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * LinuxDO 用户唯一 ID
     */
    private String linuxDoId;

    /**
     * 用户名
     */
    private String username;

    /**
     * 头像地址
     */
    private String avatarUrl;

    /**
     * 邮箱
     */
    private String email;

    /**
     * 邮箱登录密码哈希
     */
    @TableField("password_hash")
    private String passwordHash;

    /**
     * 邮箱是否已验证
     */
    @TableField("email_verified")
    private Integer emailVerified;

    /**
     * 注册来源: EMAIL/LINUXDO
     */
    private String provider;

    /**
     * 角色: USER/ADMIN
     */
    private String role;

    /**
     * 状态: 0禁用 1正常
     */
    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /**
     * 最后登录时间
     */
    @TableField("last_login_at")
    private LocalDateTime lastLoginAt;
}
