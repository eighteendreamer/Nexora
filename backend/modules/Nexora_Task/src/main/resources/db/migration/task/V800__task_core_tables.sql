-- Nexora_Task 核心表（任务主表 + 编码序列表）
-- 依据：docs/modules/Nexora_Task/03-database-design.md §3（V800）
--
-- ⚠️ Schema 归属：按 01-module-design.md §0 使用 project schema。
--    依据：V1__init_schemas.sql 的注释逐字覆盖「项目、需求、任务、缺陷、测试用例
--    （M06-M09）」，且该文件**没有 task schema**（docs/CHECKLIST.md D-1 已核实）。
--    **待 O-14 确认**：若评审裁决改用独立 schema，改动仅限本文件与 V801/V802 的
--    schema 前缀，表名、列、索引、约束全部不变。
--
-- ⚠️ 同 schema 不构成跨模块读表的许可：M08 的 SQL 不得 JOIN
--    project.project / project.requirement / project.project_label / project.project_cycle。
--
-- 隔离层次：
--   tenant_id   租户隔离（强制，**无 DEFAULT 0**，§2.1）
--   project_id  **NOT NULL**：任务必然属于一个项目（01-module-design.md §4.3）
--   企业维度    由「项目可见性」传递，本表**刻意不建 organization_id**（§2.2）
--
-- 树结构：parent_id + path（物化路径，形如 '/12/45/'）+ depth。
--   path 格式与 M02 的 department.path、M07 的 requirement.path 一致
--   （^/(\d+/)+$，**首尾都有斜杠**），复用三条经验：
--     ① 尾斜杠防误匹配（'/1/5%' 会命中 '/1/50/'）
--     ② varchar_pattern_ops 让 LIKE 'prefix%' 走得上 btree 索引
--     ③ path 的末段必须等于自身 id，而 id 由序列在 INSERT 时生成 → **两步插入**
--        （先插入 path='/0/' 占位，再在同一事务内回填，§3.5）
--        '/0/' 是**合法的中间态**，因此**不写**拒绝它的 CHECK——否则第一步就会失败。

CREATE TABLE project.task (
    id                      bigserial    PRIMARY KEY,
    tenant_id               bigint       NOT NULL,
    project_id              bigint       NOT NULL,
    code                    varchar(16)  NOT NULL,
    title                   varchar(256) NOT NULL,
    description             varchar(20000),
    task_type               varchar(16)  NOT NULL DEFAULT 'TASK',
    status                  varchar(16)  NOT NULL DEFAULT 'TODO',
    priority                varchar(32),
    parent_id               bigint,
    path                    varchar(512) NOT NULL,
    depth                   smallint     NOT NULL DEFAULT 0,
    assignee_employee_id    bigint,
    reporter_employee_id    bigint,
    cycle_id                bigint,
    due_date                date,
    estimated_hours         numeric(6,2),
    completed_at            timestamptz,
    cancelled_at            timestamptz,
    cancelled_reason        varchar(1000),
    reopened_at             timestamptz,
    reopen_reason           varchar(1000),
    verified_at             timestamptz,
    verified_by_employee_id bigint,
    version                 bigint       NOT NULL DEFAULT 0,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    created_by              varchar(64),
    updated_at              timestamptz  NOT NULL DEFAULT now(),
    updated_by              varchar(64),

    -- ── 模块内外键 ────────────────────────────────────────────────
    -- 父任务被删除时整棵子树一并删除（正常路径不触发——本模块不提供物理删除）
    CONSTRAINT fk_task_parent
        FOREIGN KEY (parent_id) REFERENCES project.task (id) ON DELETE CASCADE,

    CONSTRAINT uk_task_code UNIQUE (tenant_id, code),

    -- ── 取值与格式 ────────────────────────────────────────────────
    CONSTRAINT ck_task_code_format
        CHECK (code ~ '^TASK[0-9]{6,12}$'),

    CONSTRAINT ck_task_type
        CHECK (task_type IN ('TASK', 'BUG', 'INCIDENT', 'IMPROVEMENT', 'TECHNICAL_DEBT')),

    CONSTRAINT ck_task_status
        CHECK (status IN ('TODO', 'IN_PROGRESS', 'REVIEW', 'DONE',
                          'CANCELLED', 'REOPENED', 'VERIFIED')),

    CONSTRAINT ck_task_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_task_project_positive
        CHECK (project_id > 0),

    CONSTRAINT ck_task_title_not_blank
        CHECK (length(btrim(title)) > 0),

    -- 物化路径格式：/id/id/…/（首尾都有斜杠）
    CONSTRAINT ck_task_path_format
        CHECK (path ~ '^/(\d+/)+$'),

    CONSTRAINT ck_task_path_length
        CHECK (length(path) <= 512),

    -- ── 树结构 ────────────────────────────────────────────────────
    -- depth 与「parent_id 是否为空」必须一致（双向蕴含）
    CONSTRAINT ck_task_depth_parent
        CHECK ((parent_id IS NULL) = (depth = 0)),

    -- 树深上限（与配置项 nexora.task.tree.max-depth 耦合：
    -- 改配置必须同时新增迁移修改本条 CHECK，§9）
    CONSTRAINT ck_task_depth_range
        CHECK (depth BETWEEN 0 AND 2),

    CONSTRAINT ck_task_self_parent
        CHECK (parent_id IS NULL OR parent_id <> id),

    -- ── 引用标识的合法性 ──────────────────────────────────────────
    CONSTRAINT ck_task_assignee_positive
        CHECK (assignee_employee_id IS NULL OR assignee_employee_id > 0),

    CONSTRAINT ck_task_reporter_positive
        CHECK (reporter_employee_id IS NULL OR reporter_employee_id > 0),

    CONSTRAINT ck_task_cycle_positive
        CHECK (cycle_id IS NULL OR cycle_id > 0),

    CONSTRAINT ck_task_verified_by_positive
        CHECK (verified_by_employee_id IS NULL OR verified_by_employee_id > 0),

    CONSTRAINT ck_task_estimated_hours
        CHECK (estimated_hours IS NULL
               OR (estimated_hours >= 0 AND estimated_hours <= 10000)),

    -- ── 状态与时间戳的一致性 ──────────────────────────────────────
    -- 取消必须有时间与理由（CANCELLED 是终态 → 双向蕴含）
    CONSTRAINT ck_task_cancelled_consistency
        CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL)),

    CONSTRAINT ck_task_cancelled_reason
        CHECK (status <> 'CANCELLED' OR (cancelled_reason IS NOT NULL
                                         AND length(btrim(cancelled_reason)) > 0)),

    -- 完成时间与状态一致。**注意 DONE 对 Bug 不是终态**（可以 reopen / verify），
    -- 因此这里用「集合蕴含」而不是「等值」：DONE 与 VERIFIED 都必须有 completed_at。
    CONSTRAINT ck_task_completed_consistency
        CHECK ((status IN ('DONE', 'VERIFIED')) = (completed_at IS NOT NULL)),

    -- 重新打开必须有时间与理由。**单向蕴含**（不是双向）：
    -- REOPENED → IN_PROGRESS 之后 reopened_at / reopen_reason **保留**（历史事实），
    -- 此时 status 已不是 REOPENED，双向蕴含会拒绝这条合法的历史记录。
    CONSTRAINT ck_task_reopened_consistency
        CHECK (status <> 'REOPENED' OR (reopened_at IS NOT NULL
                                        AND reopen_reason IS NOT NULL
                                        AND length(btrim(reopen_reason)) > 0)),

    -- 确认修复必须有时间与人（VERIFIED 是终态 → 双向蕴含）
    CONSTRAINT ck_task_verified_consistency
        CHECK ((status = 'VERIFIED') = (verified_at IS NOT NULL
                                        AND verified_by_employee_id IS NOT NULL)),

    -- ★ 状态与类型匹配（02-domain-model.md §2.4 第 1 条）：
    --   REOPENED / VERIFIED 只属于 BUG。漏掉这条的话，一个 TASK 可以进入 VERIFIED，
    --   而「VERIFIED ⇒ 有 verifiedBy」的 CHECK 仍然成立 → **没有任何一层会报错**，
    --   于是统计口径里出现了「没有 Bug 的验证数」。
    CONSTRAINT ck_task_verified_only_for_bug
        CHECK (status NOT IN ('REOPENED', 'VERIFIED') OR task_type = 'BUG'),

    -- 终止时间戳不得早于创建时间
    CONSTRAINT ck_task_cancelled_after_created
        CHECK (cancelled_at IS NULL OR cancelled_at >= created_at),

    CONSTRAINT ck_task_version_non_negative
        CHECK (version >= 0)
);

-- ── 索引 ──────────────────────────────────────────────────────────

-- 项目内任务列表（最热路径）
CREATE INDEX idx_task_project
    ON project.task (tenant_id, project_id, status, updated_at DESC);

-- 按类型 / 层级过滤（「只看缺陷」「只看顶层」）
CREATE INDEX idx_task_project_type
    ON project.task (tenant_id, project_id, task_type, status);

-- 子树前缀匹配（LIKE '/12/45/%'）。
-- varchar_pattern_ops 是必须的：默认操作符类下 LIKE 'prefix%' 用不上 btree 索引
-- （不报错，只在数据量上来后表现为「树视图偶尔很慢」）
CREATE INDEX idx_task_path
    ON project.task (tenant_id, path varchar_pattern_ops);

-- 直接子任务
CREATE INDEX idx_task_parent
    ON project.task (tenant_id, parent_id)
    WHERE parent_id IS NOT NULL;

-- 「我负责的任务」
CREATE INDEX idx_task_assignee
    ON project.task (tenant_id, assignee_employee_id, status)
    WHERE assignee_employee_id IS NOT NULL;

-- 「我提的 Bug」（D18 的过滤参数；也是 verify 的候选人来源）
CREATE INDEX idx_task_reporter
    ON project.task (tenant_id, reporter_employee_id)
    WHERE reporter_employee_id IS NOT NULL;

-- 迭代看板
CREATE INDEX idx_task_cycle
    ON project.task (tenant_id, project_id, cycle_id)
    WHERE cycle_id IS NOT NULL;

-- 到期任务（部分索引：只有未终态的任务需要按截止日期排序）。
-- ★ 这里的 WHERE 必须与「全局终态集合」一致（01-module-design.md §4.4.1）：
--   TERMINAL = {DONE, CANCELLED, VERIFIED}。漏掉 VERIFIED 的话，
--   已验证的 Bug 会永远留在「即将到期」列表里——**不报错**。
CREATE INDEX idx_task_due
    ON project.task (tenant_id, project_id, due_date)
    WHERE status NOT IN ('DONE', 'CANCELLED', 'VERIFIED') AND due_date IS NOT NULL;

-- 任务池（跨项目，数据范围 ALL 的分支 A）。
-- 这条索引是 M07 的自检发现（决策 D59）在 M08 的**第二次适用**：
-- idx_task_project 的前导列含 project_id，而任务池不带 project_id 条件，
-- 因此 status 过滤与 updated_at 排序都会退化为回表后处理。
CREATE INDEX idx_task_tenant_status
    ON project.task (tenant_id, status, updated_at DESC);

-- 按编码查找：uk_task_code 已提供，无需重复建索引。

-- ── 任务编码序列表 ────────────────────────────────────────────────
--
-- 为什么不用 PostgreSQL 的 CREATE SEQUENCE：
--   需要为每个租户建一个序列，而租户是运行期数据（新租户随时创建）
--   → 要在「创建租户」时动态执行 DDL，无法被 Flyway 管理，且失败会留下孤儿序列。
-- 为什么不用「查最大值 + 1」：并发下会重复（两个请求同时读到 TASK000042）。
--
-- 本表用「计数行 + ON CONFLICT DO UPDATE ... RETURNING」实现原子自增（M07 决策 D48）：
--   INSERT INTO project.task_seq (tenant_id, next_seq) VALUES (?, 1)
--   ON CONFLICT (tenant_id) DO UPDATE SET next_seq = project.task_seq.next_seq + 1
--   RETURNING next_seq;
-- 该语句在 PostgreSQL 里是原子的（行级锁 + 返回更新后的值）。
-- **不跳号**：生成编码的事务回滚时 next_seq 的更新一并回滚（SEQUENCE 做不到这一点）。
--
-- 与任务主表放在同一个脚本：两者在**同一个事务**里被写入（创建任务要先生成编码），
-- 分开会导致回滚后出现「序列表已建、主表未建」的中间态。
CREATE TABLE project.task_seq (
    tenant_id  bigint      PRIMARY KEY,
    next_seq   bigint      NOT NULL DEFAULT 1,
    updated_at timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT ck_task_seq_positive
        CHECK (next_seq > 0)
);

-- 不预置任何业务数据：任务与缺陷是租户的业务数据，凭空造出来的任务比没有更糟；
-- task_seq 由首次创建任务时的 INSERT 分支自动建立（§8）。
