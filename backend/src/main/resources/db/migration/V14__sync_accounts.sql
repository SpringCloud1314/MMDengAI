-- 同步账号表（脚本/同步服务用）
CREATE TABLE IF NOT EXISTS sync_accounts (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT NOT NULL COMMENT '关联 sys_user.id',
    email           VARCHAR(256) NOT NULL COMMENT '账号邮箱',
    password_enc    VARCHAR(512) DEFAULT NULL COMMENT '账号密码(AES加密)',
    status          VARCHAR(32) DEFAULT NULL COMMENT '状态',
    source          VARCHAR(32) DEFAULT 'sync' COMMENT '来源',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_email (user_id, email),
    INDEX idx_user_created (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='同步账号表';
