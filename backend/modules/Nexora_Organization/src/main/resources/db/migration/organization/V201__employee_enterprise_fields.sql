-- M02 Nexora_Organization: 员工雇佣类型、工作地与直属上级字段
ALTER TABLE core.employee
    ADD COLUMN IF NOT EXISTS employment_type varchar(32),
    ADD COLUMN IF NOT EXISTS work_location varchar(128),
    ADD COLUMN IF NOT EXISTS manager_employee_id bigint;

ALTER TABLE core.employee
    DROP CONSTRAINT IF EXISTS ck_employee_employment_type;
ALTER TABLE core.employee
    ADD CONSTRAINT ck_employee_employment_type
        CHECK (employment_type IS NULL OR employment_type IN (
            'FULL_TIME', 'PART_TIME', 'INTERN', 'CONTRACTOR', 'OUTSOURCED'
        ));

CREATE INDEX IF NOT EXISTS idx_employee_manager
    ON core.employee (tenant_id, organization_id, manager_employee_id)
    WHERE manager_employee_id IS NOT NULL;
