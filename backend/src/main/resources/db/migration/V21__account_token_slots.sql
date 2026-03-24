CREATE TABLE IF NOT EXISTS account_token (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id             BIGINT NOT NULL COMMENT '关联 sys_user.id',
    user_account_id     BIGINT NOT NULL COMMENT '关联 accounts.id',
    token_family        VARCHAR(32) NOT NULL DEFAULT 'codex' COMMENT 'token 来源/族，如 codex/web-login',
    plan_type           VARCHAR(32) NOT NULL DEFAULT 'unknown' COMMENT 'token 计划类型，如 free/team/plus/pro',
    token_json_enc      LONGTEXT NOT NULL COMMENT 'token.json(AES加密)',
    account_id          VARCHAR(128) DEFAULT NULL COMMENT 'OpenAI 账号 ID',
    email               VARCHAR(256) DEFAULT NULL COMMENT 'token 对应邮箱',
    expires_at          DATETIME DEFAULT NULL COMMENT 'token 过期时间（北京时间）',
    refresh_token_exists TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否存在 refresh_token',
    source              VARCHAR(32) DEFAULT 'legacy' COMMENT 'token 来源标记',
    created_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_account_token_slot (user_account_id, token_family, plan_type),
    INDEX idx_account_token_user (user_id, user_account_id),
    INDEX idx_account_token_expires (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='账号 token 槽位表';

INSERT INTO account_token (
    user_id,
    user_account_id,
    token_family,
    plan_type,
    token_json_enc,
    account_id,
    email,
    expires_at,
    refresh_token_exists,
    source,
    created_at,
    updated_at
)
SELECT
    a.user_id,
    a.id,
    COALESCE(NULLIF(a.token_type, ''), 'codex') AS token_family,
    'unknown' AS plan_type,
    a.token_json_enc,
    a.account_id,
    a.email,
    NULL AS expires_at,
    CASE
        WHEN a.token_json_enc IS NOT NULL AND a.token_json_enc <> '' THEN 1
        ELSE 0
    END AS refresh_token_exists,
    'legacy-backfill' AS source,
    a.created_at,
    a.updated_at
FROM accounts a
WHERE a.token_json_enc IS NOT NULL
  AND a.token_json_enc <> ''
  AND NOT EXISTS (
      SELECT 1
      FROM account_token t
      WHERE t.user_account_id = a.id
        AND t.token_family = COALESCE(NULLIF(a.token_type, ''), 'codex')
        AND t.plan_type = 'unknown'
  );
