-- Nexora_Organization: 企业级工商与联系信息（法定名称、统一社会信用代码、官网、地址、联系人）
ALTER TABLE core.organization
    ADD COLUMN IF NOT EXISTS legal_name varchar(128),
    ADD COLUMN IF NOT EXISTS credit_code varchar(64),
    ADD COLUMN IF NOT EXISTS website varchar(256),
    ADD COLUMN IF NOT EXISTS address varchar(256),
    ADD COLUMN IF NOT EXISTS contact_name varchar(64);
