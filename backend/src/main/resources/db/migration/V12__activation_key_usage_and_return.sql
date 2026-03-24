-- 12. Key 使用与退回记录表
CREATE TABLE IF NOT EXISTS activation_key_usage_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    key_id      BIGINT NOT NULL COMMENT '关联 activation_key.id',
    key_value   VARCHAR(128) NOT NULL COMMENT 'Key 值',
    used_by     BIGINT DEFAULT NULL COMMENT '使用用户 ID',
    used_at     DATETIME NOT NULL COMMENT '使用时间',
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_key_id (key_id),
    INDEX idx_used_by (used_by),
    INDEX idx_used_at (used_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Key 使用记录';

CREATE TABLE IF NOT EXISTS activation_key_return_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    key_value   VARCHAR(128) NOT NULL COMMENT 'Key 值',
    used_at     DATETIME DEFAULT NULL COMMENT '使用时间',
    returned_at DATETIME DEFAULT NULL COMMENT '退回时间',
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_key_value (key_value),
    INDEX idx_returned_at (returned_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Key 退回记录';
