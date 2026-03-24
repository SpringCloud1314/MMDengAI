CREATE TABLE IF NOT EXISTS proxy_billing_session (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    trace_id         VARCHAR(64) NOT NULL COMMENT '请求追踪 ID',
    merchant_user_id BIGINT NOT NULL COMMENT '关联 sys_user.id，商家用户',
    proxy_api_key_id BIGINT NOT NULL COMMENT '关联 proxy_api_key.id',
    request_path     VARCHAR(128) DEFAULT NULL COMMENT '请求路径',
    model            VARCHAR(128) DEFAULT NULL COMMENT '下游模型名',
    provider_code    VARCHAR(32) DEFAULT NULL COMMENT '命中的 provider',
    pre_consumed     BIGINT NOT NULL COMMENT '预扣额度',
    actual_consumed  BIGINT DEFAULT NULL COMMENT '实际消耗额度',
    refund_amount    BIGINT DEFAULT NULL COMMENT '退款额度',
    status           VARCHAR(32) NOT NULL DEFAULT 'PRE_CONSUMED' COMMENT 'PRE_CONSUMED/SETTLED/REFUNDED',
    created_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_proxy_billing_trace (trace_id),
    INDEX idx_proxy_billing_key_time (proxy_api_key_id, created_at),
    INDEX idx_proxy_billing_merchant_time (merchant_user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='代理计费幂等会话';
