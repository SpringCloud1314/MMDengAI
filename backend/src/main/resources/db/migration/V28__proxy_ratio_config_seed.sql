INSERT INTO proxy_ratio_config (merchant_user_id, provider_code, ratio_type, ratio_key, ratio_value, status)
SELECT NULL, NULL, 'MODEL', '*', 1.0000, 'ACTIVE'
WHERE NOT EXISTS (
    SELECT 1 FROM proxy_ratio_config
    WHERE merchant_user_id IS NULL
      AND provider_code IS NULL
      AND ratio_type = 'MODEL'
      AND ratio_key = '*'
);

INSERT INTO proxy_ratio_config (merchant_user_id, provider_code, ratio_type, ratio_key, ratio_value, status)
SELECT NULL, NULL, 'COMPLETION', '*', 1.0000, 'ACTIVE'
WHERE NOT EXISTS (
    SELECT 1 FROM proxy_ratio_config
    WHERE merchant_user_id IS NULL
      AND provider_code IS NULL
      AND ratio_type = 'COMPLETION'
      AND ratio_key = '*'
);

INSERT INTO proxy_ratio_config (merchant_user_id, provider_code, ratio_type, ratio_key, ratio_value, status)
SELECT NULL, NULL, 'GROUP', '*', 1.0000, 'ACTIVE'
WHERE NOT EXISTS (
    SELECT 1 FROM proxy_ratio_config
    WHERE merchant_user_id IS NULL
      AND provider_code IS NULL
      AND ratio_type = 'GROUP'
      AND ratio_key = '*'
);
