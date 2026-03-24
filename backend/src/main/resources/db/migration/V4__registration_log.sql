-- 10. 注册流程日志
CREATE TABLE IF NOT EXISTS registration_log (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT NOT NULL COMMENT '关联 sys_user.id',
    email           VARCHAR(256) DEFAULT NULL COMMENT '注册邮箱',
    stage           VARCHAR(64) NOT NULL COMMENT '流程阶段',
    status          VARCHAR(16) NOT NULL COMMENT '状态: STARTED/SUCCESS/FAILED',
    error_message   TEXT DEFAULT NULL COMMENT '失败原因',
    duration_ms     BIGINT DEFAULT NULL COMMENT '耗时(毫秒)',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_user_created (user_id, created_at),
    INDEX idx_stage_status (stage, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='注册流程日志';
