-- 放宽系统参数配置键的字符集：允许连字符
--
-- 背景：V401 的 CHECK 只允许小写字母、数字与点，但 kebab-case（如
-- storage.upload.max-size）是配置键的常见写法（Spring Boot 的规范键名同样使用连字符）。
-- 值对象 ConfigKey 的正则已同步放宽，两者必须一致——否则会出现
-- 「值对象放行、数据库拒绝」的不一致报错。
--
-- 用前向迁移而不是改 V401：已应用的迁移不能修改，否则 Flyway 的 checksum 校验会失败，
-- 所有已迁移过的环境都会起不来。

ALTER TABLE core.sys_config
    DROP CONSTRAINT ck_sys_config_key_format;

ALTER TABLE core.sys_config
    ADD CONSTRAINT ck_sys_config_key_format CHECK (config_key ~ '^[a-z][a-z0-9.-]{2,127}$');
