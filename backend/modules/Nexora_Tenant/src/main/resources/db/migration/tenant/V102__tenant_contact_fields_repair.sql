-- M01 Nexora_Tenant：修复已存在数据库缺少企业联系人字段的问题
-- 不修改已应用的 V101；使用幂等补偿迁移兼容已跳过 V101 的环境。
ALTER TABLE core.tenant
    ADD COLUMN IF NOT EXISTS contact_name varchar(64),
    ADD COLUMN IF NOT EXISTS contact_email varchar(128),
    ADD COLUMN IF NOT EXISTS contact_phone varchar(32),
    ADD COLUMN IF NOT EXISTS industry varchar(64),
    ADD COLUMN IF NOT EXISTS remark varchar(500);
