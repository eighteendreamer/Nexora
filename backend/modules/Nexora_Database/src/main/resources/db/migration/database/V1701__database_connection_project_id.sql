-- V1701: 数据库连接增加可选所属项目关联（软引用 Nexora_Project，不建跨模块外键）
ALTER TABLE infra.database_connection
    ADD COLUMN IF NOT EXISTS project_id BIGINT;

ALTER TABLE infra.database_connection
    ADD CONSTRAINT ck_database_connection_project_positive
    CHECK (project_id IS NULL OR project_id > 0);

CREATE INDEX IF NOT EXISTS idx_database_connection_project
    ON infra.database_connection (tenant_id, project_id)
    WHERE deleted_at IS NULL AND project_id IS NOT NULL;

COMMENT ON COLUMN infra.database_connection.project_id IS '可选所属项目 ID（软引用 Nexora_Project）';
