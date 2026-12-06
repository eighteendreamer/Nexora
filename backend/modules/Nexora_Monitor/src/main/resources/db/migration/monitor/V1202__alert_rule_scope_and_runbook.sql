-- Nexora_Monitor: 告警规则按服务器生效范围 + Runbook 应急处置手册链接
ALTER TABLE observability.alert_rule
    ADD COLUMN IF NOT EXISTS server_id bigint,
    ADD COLUMN IF NOT EXISTS runbook_url varchar(512);

ALTER TABLE observability.alert_rule
    DROP CONSTRAINT IF EXISTS ck_alert_rule_server_id;

ALTER TABLE observability.alert_rule
    ADD CONSTRAINT ck_alert_rule_server_id CHECK (server_id IS NULL OR server_id > 0);
