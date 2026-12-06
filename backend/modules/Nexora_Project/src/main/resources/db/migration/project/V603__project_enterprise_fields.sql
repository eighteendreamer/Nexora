-- 项目企业级扩展字段：项目管理模式、健康度状态、代码仓库地址

ALTER TABLE project.project
    ADD COLUMN IF NOT EXISTS project_type  VARCHAR(32)  NOT NULL DEFAULT 'SCRUM',
    ADD COLUMN IF NOT EXISTS health_status VARCHAR(32)  NOT NULL DEFAULT 'ON_TRACK',
    ADD COLUMN IF NOT EXISTS repo_url      VARCHAR(512);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_project_type'
    ) THEN
        ALTER TABLE project.project
            ADD CONSTRAINT ck_project_type
                CHECK (project_type IN ('SCRUM', 'KANBAN', 'WATERFALL'));
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_project_health_status'
    ) THEN
        ALTER TABLE project.project
            ADD CONSTRAINT ck_project_health_status
                CHECK (health_status IN ('ON_TRACK', 'AT_RISK', 'OFF_TRACK'));
    END IF;
END $$;

COMMENT ON COLUMN project.project.project_type  IS '项目研发模式：SCRUM / KANBAN / WATERFALL';
COMMENT ON COLUMN project.project.health_status IS '项目健康度：ON_TRACK / AT_RISK / OFF_TRACK';
COMMENT ON COLUMN project.project.repo_url      IS '关联代码仓库地址（Git HTTPS/SSH）';
