CREATE TABLE IF NOT EXISTS user_wallet (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id      BIGINT NOT NULL COMMENT '关联 sys_user.id',
    balance      INT NOT NULL DEFAULT 0 COMMENT '当前余额（单位：$）',
    created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_wallet_user_id (user_id),
    INDEX idx_user_wallet_updated_at (updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户余额钱包';

INSERT INTO user_wallet (user_id, balance)
SELECT u.id, 0
FROM sys_user u
LEFT JOIN user_wallet w ON w.user_id = u.id
WHERE w.id IS NULL;

CREATE TABLE IF NOT EXISTS wallet_transaction (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id           BIGINT NOT NULL COMMENT '关联 sys_user.id',
    change_amount     INT NOT NULL COMMENT '本次变动金额，正数为增加，负数为扣减',
    balance_after     INT NOT NULL COMMENT '变动后的余额',
    transaction_type  VARCHAR(32) NOT NULL COMMENT 'KEY_REDEEM/CHECKIN_BONUS/EXECUTION_DEBIT/EXECUTION_REFUND',
    reference_type    VARCHAR(32) DEFAULT NULL COMMENT '关联对象类型',
    reference_id      BIGINT DEFAULT NULL COMMENT '关联对象 ID',
    description       VARCHAR(255) DEFAULT NULL COMMENT '变动说明',
    created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_wallet_tx_user_created (user_id, created_at),
    INDEX idx_wallet_tx_type_created (transaction_type, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户余额流水';

ALTER TABLE user_checkin
    ADD COLUMN bonus_amount INT NOT NULL DEFAULT 0 COMMENT '签到奖励余额（单位：$）';
