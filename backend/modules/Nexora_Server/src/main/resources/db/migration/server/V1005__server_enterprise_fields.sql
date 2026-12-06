-- Nexora_Server: 企业级资产元数据字段（内网 IP、云厂商、地域、负责人）
ALTER TABLE infra.server
    ADD COLUMN IF NOT EXISTS private_ip varchar(64),
    ADD COLUMN IF NOT EXISTS cloud_provider varchar(64),
    ADD COLUMN IF NOT EXISTS region varchar(64),
    ADD COLUMN IF NOT EXISTS owner_name varchar(64);
