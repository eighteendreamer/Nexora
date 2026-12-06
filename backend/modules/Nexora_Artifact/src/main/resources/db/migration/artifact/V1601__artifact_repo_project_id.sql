-- 制品仓库关联项目标识（跨模块软引用 project.project.id）

ALTER TABLE devops.artifact_repository
    ADD COLUMN IF NOT EXISTS project_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_artifact_repo_tenant_project
    ON devops.artifact_repository (tenant_id, project_id)
    WHERE project_id IS NOT NULL;

COMMENT ON COLUMN devops.artifact_repository.project_id IS '关联项目 ID（软引用 project.project.id，可空）';
