-- V1801: 报表数据集增加可选所属项目关联（软引用 Nexora_Project，不建跨模块外键）
ALTER TABLE data.dataset
    ADD COLUMN IF NOT EXISTS project_id BIGINT;

ALTER TABLE data.dataset
    ADD CONSTRAINT ck_report_dataset_project_positive
    CHECK (project_id IS NULL OR project_id > 0);

CREATE INDEX IF NOT EXISTS idx_report_dataset_project
    ON data.dataset (tenant_id, project_id)
    WHERE deleted_at IS NULL AND project_id IS NOT NULL;

COMMENT ON COLUMN data.dataset.project_id IS '可选所属项目 ID（软引用 Nexora_Project）';
