-- Nexora_Project 迭代表 + 里程碑表
-- 依据：实施文档 §16（M06 业务范围）、§36（数据库总体分区）
-- 设计：docs/modules/Nexora_Project/03-database-design.md §4
--
-- **schema 归属：project**，依据决策 D42（`V1__init_schemas.sql` 已预留 project schema）。
-- **按 D42 建议，待 O-14 确认**——若评审改回 `core`，改动仅限 schema 前缀。

CREATE TABLE project.project_cycle (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    project_id   bigint       NOT NULL,
    name         varchar(128) NOT NULL,
    goal         varchar(2000),
    status       varchar(16)  NOT NULL DEFAULT 'PLANNED',
    start_date   date         NOT NULL,
    end_date     date         NOT NULL,
    closed_at    timestamptz,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   varchar(64),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    updated_by   varchar(64),

    CONSTRAINT fk_project_cycle_project
        FOREIGN KEY (project_id) REFERENCES project.project (id) ON DELETE CASCADE,

    CONSTRAINT ck_project_cycle_status
        CHECK (status IN ('PLANNED', 'ACTIVE', 'COMPLETED')),

    CONSTRAINT ck_project_cycle_date_order
        CHECK (start_date <= end_date),

    CONSTRAINT ck_project_cycle_closed_consistency
        CHECK ((status = 'COMPLETED') = (closed_at IS NOT NULL)),

    CONSTRAINT ck_project_cycle_name_not_blank
        CHECK (length(btrim(name)) > 0)
);

CREATE INDEX idx_project_cycle_project
    ON project.project_cycle (tenant_id, project_id, start_date DESC);

-- **同一项目同时只能有一个 ACTIVE 迭代**（领域不变式 2）
-- 用部分唯一索引而不是应用层「先查后写」：后者在并发下会漏
-- （两个请求都查到 0 个 ACTIVE → 都激活 → 两个 ACTIVE，且不报错）
CREATE UNIQUE INDEX uk_project_cycle_active
    ON project.project_cycle (tenant_id, project_id)
    WHERE status = 'ACTIVE';

COMMENT ON TABLE project.project_cycle IS
    '项目迭代 / Sprint（实施文档 §16）。**迭代时间不要求不重叠**（D43）：'
    '真实团队会并行多个时间盒（如冲刺与维护窗口），禁止重叠是产品偏好而非领域规则';

COMMENT ON COLUMN project.project_cycle.status IS
    'PLANNED / ACTIVE / COMPLETED。COMPLETED 是终态不可回退；'
    'ACTIVE → PLANNED 允许（回退），由应用层状态机保证';

COMMENT ON COLUMN project.project_cycle.closed_at IS
    '关闭时间。status = COMPLETED 时必有（库层 CHECK 兜底）。'
    '**关闭迭代不搬运未完成任务**（D27）：那属 M08，且是不可见的批量数据变更';

CREATE TABLE project.project_milestone (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    project_id   bigint       NOT NULL,
    name         varchar(128) NOT NULL,
    description  varchar(2000),
    status       varchar(16)  NOT NULL DEFAULT 'OPEN',
    target_date  date,
    completed_at timestamptz,
    sort_order   int          NOT NULL DEFAULT 0,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   varchar(64),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    updated_by   varchar(64),

    CONSTRAINT fk_project_milestone_project
        FOREIGN KEY (project_id) REFERENCES project.project (id) ON DELETE CASCADE,

    CONSTRAINT ck_project_milestone_status
        CHECK (status IN ('OPEN', 'COMPLETED')),

    CONSTRAINT ck_project_milestone_completed_consistency
        CHECK ((status = 'COMPLETED') = (completed_at IS NOT NULL)),

    CONSTRAINT ck_project_milestone_name_not_blank
        CHECK (length(btrim(name)) > 0),

    CONSTRAINT ck_project_milestone_sort_order
        CHECK (sort_order >= 0)
);

CREATE INDEX idx_project_milestone_project
    ON project.project_milestone (tenant_id, project_id, status, sort_order);

-- 部分索引：只有 OPEN 的里程碑需要按目标日期排序（「哪些里程碑快到期了」）。
-- COMPLETED 的行不进这个索引，索引更小、写更少
CREATE INDEX idx_project_milestone_target
    ON project.project_milestone (tenant_id, project_id, target_date)
    WHERE status = 'OPEN';

COMMENT ON TABLE project.project_milestone IS
    '项目里程碑（实施文档 §16）。**没有 progress 列**（D28）：'
    '自动进度需要依赖 M08（依赖方向禁止），手动进度会与真实情况脱节';

COMMENT ON COLUMN project.project_milestone.status IS
    'OPEN / COMPLETED。**COMPLETED 允许回退为 OPEN**：'
    '里程碑常被「提前庆祝」后又发现没做完，禁止回退会让人不敢点完成';
