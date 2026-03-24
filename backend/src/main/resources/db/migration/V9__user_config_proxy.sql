-- 14. 用户配置代理地址
ALTER TABLE user_config
    ADD COLUMN proxy_url VARCHAR(512) DEFAULT NULL COMMENT '代理地址';
