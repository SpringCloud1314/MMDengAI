ALTER TABLE registration_task
    ADD COLUMN team_checkout_url VARCHAR(1024) DEFAULT NULL COMMENT '注册成功后即时生成的 Team 支付链接' AFTER duration_ms,
    ADD COLUMN team_checkout_error TEXT DEFAULT NULL COMMENT 'Team 支付链接生成失败原因' AFTER team_checkout_url;
