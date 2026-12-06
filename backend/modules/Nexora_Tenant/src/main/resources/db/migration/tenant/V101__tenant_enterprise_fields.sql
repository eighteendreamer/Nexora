-- M01 Nexora_Tenant: 联系人、行业与备注企业级字段
ALTER TABLE core.tenant
    ADD COLUMN IF NOT EXISTS contact_name varchar(64),
    ADD COLUMN IF NOT EXISTS contact_email varchar(128),
    ADD COLUMN IF NOT EXISTS contact_phone varchar(32),
    ADD COLUMN IF NOT EXISTS industry varchar(64),
    ADD COLUMN IF NOT EXISTS remark varchar(500);
