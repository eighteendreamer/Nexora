-- CI/CD 流水线关联项目标识（跨模块软引用 project.project.id）

ALTER TABLE devops.ci_pipeline
    ADD COLUMN IF NOT EXISTS project_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_ci_pipeline_tenant_project
    ON devops.ci_pipeline (tenant_id, project_id)
    WHERE deleted_at IS NULL AND project_id IS NOT NULL;

COMMENT ON COLUMN devops.ci_pipeline.project_id IS '关联项目 ID（软引用 project.project.id，可空）';
