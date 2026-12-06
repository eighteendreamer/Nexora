-- M07 Nexora_Requirement: 验收标准与故事点扩充字段
ALTER TABLE project.requirement
    ADD COLUMN IF NOT EXISTS acceptance_criteria text,
    ADD COLUMN IF NOT EXISTS story_points integer;

ALTER TABLE project.requirement
    DROP CONSTRAINT IF EXISTS ck_requirement_story_points_range;
ALTER TABLE project.requirement
    ADD CONSTRAINT ck_requirement_story_points_range
        CHECK (story_points IS NULL OR (story_points >= 0 AND story_points <= 1000));
