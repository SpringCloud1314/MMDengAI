ALTER TABLE accounts
    ADD COLUMN pool_state VARCHAR(16) NOT NULL DEFAULT 'INBOX' COMMENT '号池状态' AFTER source,
    ADD COLUMN pool_entered_at DATETIME DEFAULT NULL COMMENT '进入号池时间' AFTER pool_state,
    ADD COLUMN pool_source VARCHAR(32) DEFAULT NULL COMMENT '进入号池来源' AFTER pool_entered_at;

CREATE INDEX idx_user_pool_state_updated ON accounts(user_id, pool_state, updated_at);
