-- 8. 注册账号表
CREATE TABLE IF NOT EXISTS accounts (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT NOT NULL COMMENT '关联 sys_user.id',
    email           VARCHAR(256) NOT NULL COMMENT '注册邮箱',
    password_enc    VARCHAR(512) NOT NULL COMMENT '账号密码(AES加密)',
    token_json_enc  LONGTEXT DEFAULT NULL COMMENT 'token.json(AES加密)',
    account_id      VARCHAR(128) DEFAULT NULL COMMENT 'OpenAI 账号 ID',
    token_type      VARCHAR(32) DEFAULT 'codex' COMMENT 'token 类型',
    status          VARCHAR(16) DEFAULT 'SUCCESS' COMMENT '状态',
    source          VARCHAR(32) DEFAULT 'auto' COMMENT '来源',
    registration_log_id BIGINT DEFAULT NULL COMMENT '关联 registration_log.id',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_user_created (user_id, created_at),
    UNIQUE KEY uk_user_email (user_id, email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='注册账号表';
