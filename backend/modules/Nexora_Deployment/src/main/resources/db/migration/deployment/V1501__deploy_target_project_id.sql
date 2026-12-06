-- 部署目标关联项目标识（跨模块软引用 project.project.id）

ALTER TABLE devops.deployment_target
    ADD COLUMN IF NOT EXISTS project_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_deploy_target_tenant_project
    ON devops.deployment_target (tenant_id, project_id)
    WHERE deleted_at IS NULL AND project_id IS NOT NULL;

COMMENT ON COLUMN devops.deployment_target.project_id IS '关联项目 ID（软引用 project.project.id，可空）';
