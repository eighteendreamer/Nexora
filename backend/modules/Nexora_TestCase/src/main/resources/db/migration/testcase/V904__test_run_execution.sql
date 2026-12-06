-- Nexora_TestCase: 测试执行轮次与执行明细（支持记录 Pass/Fail/Block/Skip 并关联缺陷）
-- 归属 project schema（与 V900-V903 同源），跨模块缺陷关联 defect_task_id 不建外键。

CREATE TABLE project.test_run (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    project_id      bigint       NOT NULL,
    test_project_id bigint       NOT NULL,
    name            varchar(128) NOT NULL,
    status          varchar(16)  NOT NULL DEFAULT 'IN_PROGRESS',
    environment     varchar(64),
    created_by      varchar(64),
    created_at      timestamptz  NOT NULL DEFAULT now(),
    completed_at    timestamptz,
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    version         bigint       NOT NULL DEFAULT 0,

    CONSTRAINT fk_test_run_test_project
        FOREIGN KEY (test_project_id) REFERENCES project.test_project (id),

    CONSTRAINT ck_test_run_status
        CHECK (status IN ('IN_PROGRESS', 'COMPLETED')),

    CONSTRAINT ck_test_run_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_test_run_project_positive
        CHECK (project_id > 0 AND test_project_id > 0),

    CONSTRAINT ck_test_run_name_not_blank
        CHECK (btrim(name) <> ''),

    CONSTRAINT ck_test_run_version_non_negative
        CHECK (version >= 0)
);

CREATE INDEX idx_test_run_by_test_project
    ON project.test_run (tenant_id, test_project_id, created_at DESC, id DESC);

CREATE TABLE project.test_run_item (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    test_run_id     bigint       NOT NULL,
    test_case_id    bigint       NOT NULL,
    case_code       varchar(64)  NOT NULL,
    case_title      varchar(256) NOT NULL,
    result          varchar(16)  NOT NULL DEFAULT 'PENDING',
    actual_result   varchar(2000),
    defect_task_id  bigint,
    executed_by     varchar(64),
    executed_at     timestamptz,
    updated_at      timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT fk_test_run_item_run
        FOREIGN KEY (test_run_id) REFERENCES project.test_run (id) ON DELETE CASCADE,

    CONSTRAINT fk_test_run_item_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id),

    CONSTRAINT uk_test_run_item_case
        UNIQUE (test_run_id, test_case_id),

    CONSTRAINT ck_test_run_item_result
        CHECK (result IN ('PENDING', 'PASSED', 'FAILED', 'BLOCKED', 'SKIPPED')),

    CONSTRAINT ck_test_run_item_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_test_run_item_defect_positive
        CHECK (defect_task_id IS NULL OR defect_task_id > 0)
);

CREATE INDEX idx_test_run_item_by_run
    ON project.test_run_item (tenant_id, test_run_id, id ASC);
