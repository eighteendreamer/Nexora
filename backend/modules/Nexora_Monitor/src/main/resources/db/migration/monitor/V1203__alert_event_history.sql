-- V1203: 监控告警状态流转与人工处置历史轨迹（append-only）
CREATE TABLE IF NOT EXISTS observability.alert_event (
    id          BIGSERIAL    PRIMARY KEY,
    tenant_id   BIGINT       NOT NULL,
    alert_id    BIGINT       NOT NULL,
    rule_id     BIGINT       NOT NULL,
    subject_key VARCHAR(64)  NOT NULL,
    event_type  VARCHAR(32)  NOT NULL,
    from_state  VARCHAR(16),
    to_state    VARCHAR(16)  NOT NULL,
    operator    VARCHAR(64),
    detail      VARCHAR(512),
    occurred_at TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_alert_event_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_alert_event_alert_positive CHECK (alert_id > 0),
    CONSTRAINT ck_alert_event_rule_positive CHECK (rule_id > 0),
    CONSTRAINT ck_alert_event_type CHECK (
        event_type IN ('FIRED', 'RESOLVED', 'ACKNOWLEDGED', 'SILENCED')
    )
);

CREATE INDEX IF NOT EXISTS idx_alert_event_lookup
    ON observability.alert_event (tenant_id, alert_id, occurred_at DESC, id DESC);

COMMENT ON TABLE observability.alert_event IS
    '监控告警历史事件轨迹（append-only，记录 FIRED / RESOLVED / ACKNOWLEDGED / SILENCED）';
