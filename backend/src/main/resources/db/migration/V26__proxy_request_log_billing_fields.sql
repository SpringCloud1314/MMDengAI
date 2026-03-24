ALTER TABLE proxy_request_log
    ADD COLUMN billing_session_id BIGINT DEFAULT NULL COMMENT '计费会话 ID' AFTER billing_amount,
    ADD COLUMN settle_amount BIGINT DEFAULT NULL COMMENT '结算额度' AFTER billing_session_id,
    ADD COLUMN ratio_snapshot TEXT DEFAULT NULL COMMENT '倍率快照' AFTER settle_amount;

CREATE INDEX idx_proxy_request_billing_session ON proxy_request_log (billing_session_id);
