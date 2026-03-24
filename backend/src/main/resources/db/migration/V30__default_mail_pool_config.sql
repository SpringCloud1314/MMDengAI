-- 默认邮箱配置池（数据库版）
CREATE TABLE IF NOT EXISTS default_mail_pool_config (
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
    name               VARCHAR(64) NOT NULL COMMENT '配置名称',
    mail_domain        VARCHAR(256) NOT NULL COMMENT '邮箱域名',
    cf_mail_api_base   VARCHAR(512) NOT NULL COMMENT 'CF Mail API 基地址',
    admin_password_enc VARCHAR(1024) NOT NULL COMMENT 'Admin 密码(加密)',
    jwt_token_enc      VARCHAR(1024) DEFAULT NULL COMMENT 'JWT Token(加密)',
    status             TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 1启用 0停用',
    weight             INT NOT NULL DEFAULT 1 COMMENT '随机权重(>=1)',
    sort_order         INT NOT NULL DEFAULT 0 COMMENT '排序值(升序)',
    remark             VARCHAR(255) DEFAULT NULL COMMENT '备注',
    created_by         BIGINT DEFAULT NULL COMMENT '创建人 user_id',
    updated_by         BIGINT DEFAULT NULL COMMENT '更新人 user_id',
    created_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_status_sort (status, sort_order, id),
    UNIQUE KEY uk_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='默认邮箱配置池';
