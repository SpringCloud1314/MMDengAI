CREATE TABLE IF NOT EXISTS registration_task_batch (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id             BIGINT NOT NULL COMMENT '关联 sys_user.id',
    batch_count         INT NOT NULL COMMENT '提交任务数',
    auto_team_checkout  TINYINT NOT NULL DEFAULT 0 COMMENT '是否自动生成 Team 链接',
    total_cost          INT NOT NULL DEFAULT 0 COMMENT '总消耗余额（单位：$）',
    created_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_batch_user_created (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='注册任务批次表';

ALTER TABLE registration_task
    ADD COLUMN batch_id BIGINT DEFAULT NULL COMMENT '关联 registration_task_batch.id' AFTER user_id,
    ADD INDEX idx_batch_id (batch_id);
