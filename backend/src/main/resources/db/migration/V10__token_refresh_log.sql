-- 15. token 续期幂等日志
CREATE TABLE IF NOT EXISTS token_refresh_log (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id          BIGINT NOT NULL COMMENT '关联 sys_user.id',
    account_id       BIGINT NOT NULL COMMENT '关联 accounts.id',
    idempotent_token VARCHAR(64) NOT NULL COMMENT '幂等 Token',
    status           VARCHAR(16) NOT NULL COMMENT 'RUNNING/SUCCESS/FAILED',
    error_message    TEXT DEFAULT NULL COMMENT '失败原因',
    created_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_token (user_id, idempotent_token),
    INDEX idx_account_created (account_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='token 续期幂等日志';
