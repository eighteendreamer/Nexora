-- 测试用例企业级扩展字段：用例类型、自动化状态

ALTER TABLE project.test_case
    ADD COLUMN IF NOT EXISTS case_type         VARCHAR(32) NOT NULL DEFAULT 'FUNCTIONAL',
    ADD COLUMN IF NOT EXISTS automation_status VARCHAR(32) NOT NULL DEFAULT 'MANUAL';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_test_case_type'
    ) THEN
        ALTER TABLE project.test_case
            ADD CONSTRAINT ck_test_case_type
                CHECK (case_type IN ('FUNCTIONAL', 'API', 'PERFORMANCE', 'SMOKE'));
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_test_case_automation_status'
    ) THEN
        ALTER TABLE project.test_case
            ADD CONSTRAINT ck_test_case_automation_status
                CHECK (automation_status IN ('MANUAL', 'AUTOMATED'));
    END IF;
END $$;

COMMENT ON COLUMN project.test_case.case_type         IS '用例类型：FUNCTIONAL / API / PERFORMANCE / SMOKE';
COMMENT ON COLUMN project.test_case.automation_status IS '自动化状态：MANUAL / AUTOMATED';
