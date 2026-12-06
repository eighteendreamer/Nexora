-- M08 Nexora_Task: 缺陷严重程度/解决结论/复现环境/复现步骤 与 故事点扩充字段
ALTER TABLE project.task
    ADD COLUMN IF NOT EXISTS severity varchar(16),
    ADD COLUMN IF NOT EXISTS resolution varchar(32),
    ADD COLUMN IF NOT EXISTS environment varchar(128),
    ADD COLUMN IF NOT EXISTS reproduction_steps text,
    ADD COLUMN IF NOT EXISTS story_points integer;

ALTER TABLE project.task
    DROP CONSTRAINT IF EXISTS ck_task_severity;
ALTER TABLE project.task
    ADD CONSTRAINT ck_task_severity
        CHECK (severity IS NULL OR severity IN ('BLOCKER', 'CRITICAL', 'MAJOR', 'MINOR', 'TRIVIAL'));

ALTER TABLE project.task
    DROP CONSTRAINT IF EXISTS ck_task_resolution;
ALTER TABLE project.task
    ADD CONSTRAINT ck_task_resolution
        CHECK (resolution IS NULL OR resolution IN ('FIXED', 'WONT_FIX', 'DUPLICATE', 'CANNOT_REPRODUCE', 'BY_DESIGN', 'DONE'));

ALTER TABLE project.task
    DROP CONSTRAINT IF EXISTS ck_task_story_points_range;
ALTER TABLE project.task
    ADD CONSTRAINT ck_task_story_points_range
        CHECK (story_points IS NULL OR (story_points >= 0 AND story_points <= 1000));
