-- 历史数据在服务器 UTC 环境下以 LocalDateTime 写入，页面按北京时间查看时会整体慢 8 小时。
-- 这里统一将当前项目中“我的账号”直接涉及的时间字段向前修正 +8 小时。

UPDATE accounts
SET created_at = DATE_ADD(created_at, INTERVAL 8 HOUR),
    updated_at = DATE_ADD(updated_at, INTERVAL 8 HOUR)
WHERE created_at IS NOT NULL
  AND created_at < '2026-03-18 00:00:00';

UPDATE registration_task
SET created_at = DATE_ADD(created_at, INTERVAL 8 HOUR),
    updated_at = DATE_ADD(updated_at, INTERVAL 8 HOUR),
    started_at = IF(started_at IS NULL, NULL, DATE_ADD(started_at, INTERVAL 8 HOUR)),
    finished_at = IF(finished_at IS NULL, NULL, DATE_ADD(finished_at, INTERVAL 8 HOUR))
WHERE created_at IS NOT NULL
  AND created_at < '2026-03-18 00:00:00';

UPDATE sync_accounts
SET created_at = DATE_ADD(created_at, INTERVAL 8 HOUR),
    updated_at = DATE_ADD(updated_at, INTERVAL 8 HOUR)
WHERE created_at IS NOT NULL
  AND created_at < '2026-03-18 00:00:00';

UPDATE sync_import_log
SET created_at = DATE_ADD(created_at, INTERVAL 8 HOUR)
WHERE created_at IS NOT NULL
  AND created_at < '2026-03-18 00:00:00';
