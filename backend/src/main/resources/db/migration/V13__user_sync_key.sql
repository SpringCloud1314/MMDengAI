-- 用户同步密钥表
CREATE TABLE IF NOT EXISTS user_sync_key (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT NOT NULL COMMENT '关联 sys_user.id',
    key_hash        VARCHAR(128) NOT NULL COMMENT '同步密钥哈希(SHA-256)',
    key_enc         VARCHAR(512) DEFAULT NULL COMMENT '同步密钥(AES加密)',
    status          VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态: ACTIVE/DISABLED',
    last_used_at    DATETIME DEFAULT NULL COMMENT '最后使用时间',
    last_used_ip    VARCHAR(64) DEFAULT NULL COMMENT '最后使用IP',
    last_used_ua    VARCHAR(256) DEFAULT NULL COMMENT '最后使用UA',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_id (user_id),
    UNIQUE KEY uk_key_hash (key_hash)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户同步密钥表';
