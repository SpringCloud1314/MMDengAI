ALTER TABLE proxy_billing_session
    ADD COLUMN ratio_snapshot TEXT DEFAULT NULL COMMENT '倍率快照' AFTER refund_amount;
