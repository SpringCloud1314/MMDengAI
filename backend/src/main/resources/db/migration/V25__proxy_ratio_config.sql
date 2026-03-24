CREATE TABLE IF NOT EXISTS proxy_ratio_config (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    merchant_user_id BIGINT DEFAULT NULL COMMENT '关联 sys_user.id，为空表示全局',
    provider_code    VARCHAR(32) DEFAULT NULL COMMENT 'provider 标识，空表示通用',
    ratio_type       VARCHAR(32) NOT NULL COMMENT 'MODEL/COMPLETION/GROUP',
    ratio_key        VARCHAR(128) NOT NULL COMMENT '匹配 key，可用 * 作为通配',
    ratio_value      DECIMAL(10,4) NOT NULL DEFAULT 1.0000 COMMENT '倍率值',
    status           VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
    created_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_ratio_type_key (ratio_type, ratio_key),
    INDEX idx_ratio_provider (provider_code, ratio_type),
    INDEX idx_ratio_merchant (merchant_user_id, ratio_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='代理计费倍率配置';
