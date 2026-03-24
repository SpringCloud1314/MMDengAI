-- 9. token 下载审计日志
CREATE TABLE IF NOT EXISTS token_download_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT NOT NULL COMMENT '关联 sys_user.id',
    account_id  BIGINT NOT NULL COMMENT '关联 accounts.id',
    email       VARCHAR(256) DEFAULT NULL COMMENT '邮箱',
    ip          VARCHAR(64) DEFAULT NULL COMMENT '客户端 IP',
    user_agent  VARCHAR(512) DEFAULT NULL COMMENT 'User-Agent',
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_user_account (user_id, account_id),
    INDEX idx_created_at (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='token 下载审计日志';
