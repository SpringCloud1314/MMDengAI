ALTER TABLE accounts
    ADD COLUMN profile_key VARCHAR(128) DEFAULT NULL COMMENT '账号独立 profile 标识' AFTER source,
    ADD COLUMN profile_status VARCHAR(32) NOT NULL DEFAULT 'READY' COMMENT 'profile 状态' AFTER profile_key,
    ADD COLUMN last_profile_used_at DATETIME DEFAULT NULL COMMENT '最近一次使用 profile 的时间' AFTER profile_status,
    ADD COLUMN profile_path VARCHAR(512) DEFAULT NULL COMMENT 'profile 目录路径' AFTER last_profile_used_at;

UPDATE accounts
SET profile_key = CONCAT('account-', id)
WHERE profile_key IS NULL OR profile_key = '';

UPDATE accounts
SET profile_path = CONCAT('/opt/mmdeng-gpt/profiles/account-', id)
WHERE profile_path IS NULL OR profile_path = '';

UPDATE accounts
SET profile_status = 'READY'
WHERE profile_status IS NULL OR profile_status = '';
