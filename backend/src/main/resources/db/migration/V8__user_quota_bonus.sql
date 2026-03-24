-- 13. 用户配额签到奖励次数
ALTER TABLE user_quota
    ADD COLUMN bonus_count INT NOT NULL DEFAULT 0 COMMENT '签到奖励次数';
