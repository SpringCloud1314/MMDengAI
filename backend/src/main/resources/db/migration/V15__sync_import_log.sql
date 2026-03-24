-- 同步导入日志表
CREATE TABLE IF NOT EXISTS sync_import_log (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT NOT NULL COMMENT '关联 sys_user.id',
    imported_count  INT NOT NULL DEFAULT 0 COMMENT '成功导入数量',
    skipped_count   INT NOT NULL DEFAULT 0 COMMENT '跳过数量',
    conflict_count  INT NOT NULL DEFAULT 0 COMMENT '冲突数量',
    requested_emails TEXT DEFAULT NULL COMMENT '请求导入的邮箱(逗号分隔)',
    import_all      TINYINT NOT NULL DEFAULT 0 COMMENT '是否全量导入',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_user_created (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='同步导入日志';
