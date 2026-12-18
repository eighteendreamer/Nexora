CREATE TABLE project.test_run_execution (
    id bigserial PRIMARY KEY,
    tenant_id bigint NOT NULL,
    test_run_id bigint NOT NULL,
    provider_code varchar(64) NOT NULL,
    external_run_id varchar(256) NOT NULL,
    external_status varchar(32) NOT NULL,
    started_at timestamptz,
    finished_at timestamptz,
    last_synced_at timestamptz,
    failure_reason varchar(2000),
    CONSTRAINT fk_test_run_execution_run FOREIGN KEY (test_run_id) REFERENCES project.test_run(id) ON DELETE CASCADE,
    CONSTRAINT uk_test_run_execution_run UNIQUE (tenant_id, test_run_id),
    CONSTRAINT uk_test_run_execution_external UNIQUE (tenant_id, provider_code, external_run_id)
);
CREATE INDEX idx_test_run_execution_external ON project.test_run_execution (tenant_id, provider_code, external_run_id);
ALTER TABLE project.test_run DROP CONSTRAINT IF EXISTS ck_test_run_status;
ALTER TABLE project.test_run ADD CONSTRAINT ck_test_run_status_v906
    CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'QUEUED', 'RUNNING', 'FAILED', 'CANCELLED', 'TIMED_OUT'));
ALTER TABLE project.test_run_item ADD COLUMN external_item_id varchar(256);
CREATE UNIQUE INDEX uk_test_run_item_external ON project.test_run_item (tenant_id, test_run_id, external_item_id)
    WHERE external_item_id IS NOT NULL;
CREATE TABLE project.test_run_webhook_event (
    tenant_id bigint NOT NULL,
    event_id varchar(128) NOT NULL,
    received_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, event_id)
);
