-- 11. 注册任务表（异步注册）
CREATE TABLE IF NOT EXISTS registration_task (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id             BIGINT NOT NULL COMMENT '关联 sys_user.id',
    email               VARCHAR(256) DEFAULT NULL COMMENT '注册邮箱',
    status              VARCHAR(16) NOT NULL COMMENT 'PENDING/RUNNING/SUCCESS/FAILED',
    error_message       TEXT DEFAULT NULL COMMENT '失败原因',
    account_record_id   BIGINT DEFAULT NULL COMMENT '关联 accounts.id',
    registration_log_id BIGINT DEFAULT NULL COMMENT '关联 registration_log.id',
    duration_ms         BIGINT DEFAULT NULL COMMENT '耗时(毫秒)',
    started_at          DATETIME DEFAULT NULL COMMENT '开始时间',
    finished_at         DATETIME DEFAULT NULL COMMENT '结束时间',
    created_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_user_created (user_id, created_at),
    INDEX idx_status_created (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='注册任务表';
