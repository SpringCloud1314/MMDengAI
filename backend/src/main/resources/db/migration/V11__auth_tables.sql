-- ============================================
-- 认证相关表结构扩展
-- ============================================

-- sys_user 增加邮箱登录字段
ALTER TABLE sys_user
    ADD COLUMN password_hash VARCHAR(255) DEFAULT NULL COMMENT '邮箱登录密码哈希' AFTER email,
    ADD COLUMN email_verified TINYINT NOT NULL DEFAULT 0 COMMENT '邮箱是否已验证' AFTER password_hash,
    ADD COLUMN provider VARCHAR(32) NOT NULL DEFAULT 'EMAIL' COMMENT '注册来源: EMAIL/LINUXDO' AFTER email_verified,
    ADD COLUMN last_login_at DATETIME DEFAULT NULL COMMENT '最后登录时间' AFTER provider;

-- 邮箱唯一索引（允许 NULL，重复 NULL 不冲突）
CREATE UNIQUE INDEX uk_sys_user_email ON sys_user(email);

-- 邮箱验证码表
CREATE TABLE IF NOT EXISTS email_verification_code (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    email        VARCHAR(128) NOT NULL,
    code         VARCHAR(16) NOT NULL,
    purpose      VARCHAR(16) NOT NULL COMMENT 'REGISTER/LOGIN',
    expires_at   DATETIME NOT NULL,
    used_at      DATETIME DEFAULT NULL,
    created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    request_ip   VARCHAR(64) DEFAULT NULL,
    INDEX idx_email (email),
    INDEX idx_expires (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='邮箱验证码';

-- 用户会话表
CREATE TABLE IF NOT EXISTS user_session (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id      BIGINT NOT NULL,
    token        VARCHAR(128) NOT NULL,
    expires_at   DATETIME NOT NULL,
    created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    user_agent   VARCHAR(256) DEFAULT NULL,
    request_ip   VARCHAR(64) DEFAULT NULL,
    UNIQUE KEY uk_token (token),
    INDEX idx_user_id (user_id),
    INDEX idx_expires (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户会话';
