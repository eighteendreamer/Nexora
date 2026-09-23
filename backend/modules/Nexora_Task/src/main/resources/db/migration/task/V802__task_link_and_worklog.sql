-- Nexora_Task 关联表与工时表
-- 依据：docs/modules/Nexora_Task/03-database-design.md §5（V802）
--
-- ⚠️ Schema 归属：project schema（同 V800，§0）。
-- ⚠️ 同 schema 不构成跨模块读表的许可（同 V800）。

-- ── 任务 ↔ 需求（多对多） ─────────────────────────────────────────
--
-- **不建到 project.requirement 的外键**：跨模块不建外键（M07 的规则）。
-- 后果：需求被删除时本表的行不会自动清理 —— 但 M07 **不提供物理删除**
-- （它的需求用 CANCELLED 表达），因此这个缺口在正常路径上不会出现。
-- **运维直连库物理删除需求会留下孤儿行** → 巡检 SQL 见 §11.2。
--
-- **为什么存 created_at / created_by 而不是 updated_***：关联是「挂上/摘掉」，
-- 没有「修改」这个动作（整体替换 = 删旧 + 插新）。保留首次挂上的时间与人是历史事实。
CREATE TABLE project.task_requirement_link (
    id             bigserial   PRIMARY KEY,
    tenant_id      bigint      NOT NULL,
    task_id        bigint      NOT NULL,
    requirement_id bigint      NOT NULL,
    created_at     timestamptz NOT NULL DEFAULT now(),
    created_by     varchar(64),

    CONSTRAINT fk_task_requirement_link_task
        FOREIGN KEY (task_id) REFERENCES project.task (id) ON DELETE CASCADE,

    CONSTRAINT uk_task_requirement_link
        UNIQUE (task_id, requirement_id),

    CONSTRAINT ck_task_requirement_link_ids_positive
        CHECK (task_id > 0 AND requirement_id > 0)
);

-- 正向：某任务关联了哪些需求（任务详情页）
CREATE INDEX idx_task_requirement_link_task
    ON project.task_requirement_link (tenant_id, task_id);

-- 反向：某需求被哪些任务关联（★ 必需）。
-- M09（用例覆盖）、M13（报表）会从**需求侧**问「这条需求有哪些任务」，
-- 而 uk_task_requirement_link 的前导列是 task_id → 用不上。
CREATE INDEX idx_task_requirement_link_req
    ON project.task_requirement_link (tenant_id, requirement_id);

-- ── 任务 ↔ 项目标签（多对多） ─────────────────────────────────────
--
-- 标签的**定义**在 M06（project.project_label，项目内私有，决策 D29）；
-- M08 **只存 label_id**（02-domain-model.md §9.3 的取舍说明）。
--
-- **不建到 project.project_label 的外键**（跨模块）。
-- 后果：标签被 M06 删除后本表会留下孤儿行 → 读时容错（显示「标签已删除」），
-- 巡检 SQL 见 §11.3。
CREATE TABLE project.task_label (
    id         bigserial   PRIMARY KEY,
    tenant_id  bigint      NOT NULL,
    task_id    bigint      NOT NULL,
    label_id   bigint      NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by varchar(64),

    CONSTRAINT fk_task_label_task
        FOREIGN KEY (task_id) REFERENCES project.task (id) ON DELETE CASCADE,

    CONSTRAINT uk_task_label
        UNIQUE (task_id, label_id),

    CONSTRAINT ck_task_label_ids_positive
        CHECK (task_id > 0 AND label_id > 0)
);

CREATE INDEX idx_task_label_task
    ON project.task_label (tenant_id, task_id);

-- 反向：某标签下有哪些任务（按标签筛选是看板的常见操作）
CREATE INDEX idx_task_label_label
    ON project.task_label (tenant_id, label_id);

-- ── 工时明细 ──────────────────────────────────────────────────────
--
-- 00-scope D4 建议 A（工时明细）：谁、哪天、几小时、备注 —— 可汇总出任何报表。
-- **本表是 M13 Report 的唯一工时数据源**（M13 不得读本表，走 TaskQueryFacade，§6.3）。
--
-- 为什么单条上限 24 小时：一天只有 24 小时（02-domain-model.md §6.2）。
--
-- ★ **work_date 不晚于今天的校验在应用层，不在库层**：
--   CHECK 里用 CURRENT_DATE 是**非 IMMUTABLE 表达式**。PostgreSQL 允许写，
--   但 pg_dump / 恢复时会因「约束不可重现」而失败或产生不一致数据。
--   这类约束的正确位置是应用层（02-domain-model.md §2.4 第 3 条）。
--
-- **允许同一人同一天同一任务多条**（决策 D24）：便于区分不同活动；
-- 报表按 SUM(hours) 汇总，不受影响。**刻意不加 UNIQUE (task_id, employee_id, work_date)**。
CREATE TABLE project.task_work_log (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    task_id     bigint       NOT NULL,
    employee_id bigint       NOT NULL,
    work_date   date         NOT NULL,
    hours       numeric(5,2) NOT NULL,
    note        varchar(500),
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT fk_task_work_log_task
        FOREIGN KEY (task_id) REFERENCES project.task (id) ON DELETE CASCADE,

    -- 一天只有 24 小时（02-domain-model.md §6.2）
    CONSTRAINT ck_task_work_log_hours
        CHECK (hours > 0 AND hours <= 24),

    CONSTRAINT ck_task_work_log_employee_positive
        CHECK (employee_id > 0),

    CONSTRAINT ck_task_work_log_version_non_negative
        CHECK (version >= 0),

    -- 精度是 numeric(5,2)，最多 3 位整数 + 2 位小数；hours <= 24 已保证整数部分够用
    CONSTRAINT ck_task_work_log_note_length
        CHECK (note IS NULL OR length(note) <= 500)
);

-- 任务详情的工时列表
CREATE INDEX idx_task_work_log_task
    ON project.task_work_log (tenant_id, task_id, work_date DESC);

-- 「我的工时」（M13 的输入）
CREATE INDEX idx_task_work_log_employee
    ON project.task_work_log (tenant_id, employee_id, work_date DESC);
