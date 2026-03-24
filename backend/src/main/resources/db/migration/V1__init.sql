-- ============================================
-- MMDengGPT 数据库初始化脚本
-- ============================================

-- 1. 用户表
CREATE TABLE IF NOT EXISTS sys_user (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    linux_do_id     VARCHAR(128) UNIQUE COMMENT 'LinuxDO 用户唯一 ID',
    username        VARCHAR(64) NOT NULL COMMENT '用户名',
    avatar_url      VARCHAR(512) DEFAULT NULL COMMENT '头像地址',
    email           VARCHAR(128) DEFAULT NULL COMMENT '邮箱',
    role            VARCHAR(16) NOT NULL DEFAULT 'USER' COMMENT '角色: USER/ADMIN',
    status          TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0禁用 1正常',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- 2. 默认配置表 (脱敏存储)
CREATE TABLE IF NOT EXISTS default_config (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    config_key      VARCHAR(64) NOT NULL UNIQUE COMMENT '配置项名称',
    config_value    VARCHAR(512) NOT NULL COMMENT '脱敏后的配置值(展示用)',
    raw_value_enc   VARCHAR(1024) NOT NULL COMMENT 'AES 加密后的原始值',
    description     VARCHAR(256) DEFAULT NULL COMMENT '配置说明',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='默认配置表(脱敏存储)';

-- 3. 用户自定义配置表
CREATE TABLE IF NOT EXISTS user_config (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT NOT NULL COMMENT '关联 sys_user.id',
    mail_domain     VARCHAR(256) DEFAULT NULL COMMENT '邮箱域名',
    cf_mail_api_base VARCHAR(512) DEFAULT NULL COMMENT 'CF 邮箱 API 地址',
    admin_passwords_enc VARCHAR(512) DEFAULT NULL COMMENT 'Admin 密码(AES加密)',
    has_custom_config TINYINT NOT NULL DEFAULT 0 COMMENT '是否有自定义配置: 0否 1是',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户自定义配置表';

-- 4. 用户每日配额表
CREATE TABLE IF NOT EXISTS user_quota (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT NOT NULL COMMENT '关联 sys_user.id',
    quota_date      DATE NOT NULL COMMENT '配额日期',
    max_count       INT NOT NULL DEFAULT 1 COMMENT '当天最大可用次数',
    used_count      INT NOT NULL DEFAULT 0 COMMENT '当天已用次数',
    remaining_count INT NOT NULL DEFAULT 1 COMMENT '当天剩余次数',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_date (user_id, quota_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户每日配额表';

-- 5. 激活 Key 表
CREATE TABLE IF NOT EXISTS activation_key (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    key_value       VARCHAR(128) NOT NULL UNIQUE COMMENT 'Key 值',
    created_by      BIGINT DEFAULT NULL COMMENT '创建此 Key 的管理员 ID',
    assigned_to     VARCHAR(128) DEFAULT NULL COMMENT '分配给(备注)',
    used_by         BIGINT DEFAULT NULL COMMENT '使用此 Key 的用户 ID',
    status          TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0已使用 1可用 2已废弃',
    used_at         DATETIME DEFAULT NULL COMMENT '使用时间',
    expires_at      DATETIME DEFAULT NULL COMMENT '过期时间',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_key_value (key_value),
    INDEX idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='激活 Key 表';

-- 6. 注册日志表
CREATE TABLE IF NOT EXISTS registration_log (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT NOT NULL COMMENT '关联 sys_user.id',
    key_id          BIGINT DEFAULT NULL COMMENT '关联 activation_key.id',
    email_used      VARCHAR(256) DEFAULT NULL COMMENT '注册使用的邮箱',
    status          VARCHAR(16) NOT NULL COMMENT '状态: SUCCESS/FAILED/RUNNING',
    failure_reason  TEXT DEFAULT NULL COMMENT '失败原因',
    console_log     LONGTEXT DEFAULT NULL COMMENT '完整控制台输出',
    token_file      VARCHAR(256) DEFAULT NULL COMMENT 'Token 文件路径',
    started_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at     DATETIME DEFAULT NULL,
    INDEX idx_user_id (user_id),
    INDEX idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='注册日志表';

-- 7. Key 错误记录表
CREATE TABLE IF NOT EXISTS key_error_log (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT NOT NULL,
    error_count     INT NOT NULL DEFAULT 0 COMMENT '连续错误次数',
    locked_until    DATETIME DEFAULT NULL COMMENT '锁定截至时间',
    last_attempt_at DATETIME DEFAULT NULL COMMENT '最后一次尝试时间',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Key 错误记录表';

-- ============================================
-- 初始数据: 插入默认管理员用户
-- ============================================
INSERT INTO sys_user (username, role, status) VALUES ('admin', 'ADMIN', 1);
