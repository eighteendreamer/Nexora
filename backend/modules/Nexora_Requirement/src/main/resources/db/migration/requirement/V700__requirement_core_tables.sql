-- Nexora_Requirement 核心表（需求主表 + 编码序列表）
-- 依据：docs/modules/Nexora_Requirement/03-database-design.md §3（V700）
--
-- ⚠️ Schema 归属：本脚本按决策 D43 使用 project schema。
--    依据：V1__init_schemas.sql:11-12 的注释逐字覆盖「项目、需求、任务、缺陷、测试用例
--    （M06-M09）」，且该文件**没有 requirement schema**（10-open-questions.md §5 已查证）。
--    **按 D43，待 O-14 确认**：若评审裁决改用独立的 requirement schema，改动仅限本文件与
--    V701/V702 的 schema 前缀，表名、列、索引、约束全部不变（03-database-design.md §0）。
--
-- ⚠️ 同 schema 不构成跨模块读表的许可：project schema 被 M06–M09 共用，
--    但表的所有权仍在模块。M07 的 SQL 不得 JOIN project.project
--    （01-module-design.md §4.5.3、10-open-questions.md §8 A12）。
--
-- 隔离层次：
--   tenant_id   租户隔离（强制，**无 DEFAULT 0**：需求必然属于某个租户，
--               给默认值会让「忘了带租户」静默落成平台级数据，03-database-design.md §2.1）
--   project_id  项目归属（可空：DRAFT 时可无项目，01-module-design.md §5.2）
--   企业维度    由「项目可见性」传递，本表**刻意不建 organization_id**（决策 D44）
--
-- 树结构：parent_id + path（物化路径，形如 '/12/45/'）+ depth。
--   path 格式与 M02 的 department.path 一致（^/(\d+/)+$，**首尾都有斜杠**），复用两条经验：
--     ① 尾斜杠防误匹配（'/1/5%' 会命中 '/1/50/'）
--     ② varchar_pattern_ops 让 LIKE 'prefix%' 走得上 btree 索引
--   path 的末段必须等于自身 id，而 id 由序列在 INSERT 时生成 → **两步插入**
--   （先插入 path='/0/' 占位，再在同一事务内回填，03-database-design.md §3.5，决策 D53）。
--   '/0/' 是**合法的中间态**，因此**不写**拒绝它的 CHECK——否则第一步就会失败。

CREATE TABLE project.requirement (
    id                     bigserial    PRIMARY KEY,
    tenant_id              bigint       NOT NULL,
    project_id             bigint,
    code                   varchar(16)  NOT NULL,
    title                  varchar(256) NOT NULL,
    description            varchar(20000),
    requirement_type       varchar(16)  NOT NULL DEFAULT 'STORY',
    status                 varchar(16)  NOT NULL DEFAULT 'DRAFT',
    priority               varchar(32),
    parent_id              bigint,
    path                   varchar(512) NOT NULL,
    depth                  smallint     NOT NULL DEFAULT 0,
    owner_employee_id      bigint,
    due_date               date,
    created_by_employee_id bigint,
    submitted_at           timestamptz,
    approved_at            timestamptz,
    reject_reason          varchar(1000),
    completed_at           timestamptz,
    cancelled_at           timestamptz,
    cancelled_reason       varchar(1000),
    version                bigint       NOT NULL DEFAULT 0,
    created_at             timestamptz  NOT NULL DEFAULT now(),
    created_by             varchar(64),
    updated_at             timestamptz  NOT NULL DEFAULT now(),
    updated_by             varchar(64),

    -- 模块内外键：父需求被删除时整棵子树一并删除（正常路径不触发——本模块不提供物理删除）
    CONSTRAINT fk_requirement_parent
        FOREIGN KEY (parent_id) REFERENCES project.requirement (id) ON DELETE CASCADE,

    CONSTRAINT uk_requirement_code UNIQUE (tenant_id, code),

    CONSTRAINT ck_requirement_code_format
        CHECK (code ~ '^[A-Z][A-Z0-9]{1,9}$'),

    CONSTRAINT ck_requirement_type
        CHECK (requirement_type IN ('EPIC', 'STORY', 'SUBTASK')),

    CONSTRAINT ck_requirement_status
        CHECK (status IN ('DRAFT', 'SUBMITTED', 'REVIEWING', 'REJECTED',
                          'APPROVED', 'IN_PROGRESS', 'DONE', 'CANCELLED')),

    CONSTRAINT ck_requirement_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_requirement_project_positive
        CHECK (project_id IS NULL OR project_id > 0),

    -- 提交后必须有关联项目：没有项目的需求提交后除了创建者没人看得见，评审无法进行
    CONSTRAINT ck_requirement_project_required_after_draft
        CHECK (status = 'DRAFT' OR project_id IS NOT NULL),

    CONSTRAINT ck_requirement_title_not_blank
        CHECK (length(btrim(title)) > 0),

    -- 物化路径格式：/id/id/…/（首尾都有斜杠）
    CONSTRAINT ck_requirement_path_format
        CHECK (path ~ '^/(\d+/)+$'),

    CONSTRAINT ck_requirement_path_length
        CHECK (length(path) <= 512),

    -- depth 与「parent_id 是否为空」必须一致（双向蕴含）
    CONSTRAINT ck_requirement_depth_parent
        CHECK ((parent_id IS NULL) = (depth = 0)),

    -- 树深上限（与配置项 requirement.tree.max-depth 耦合：
    -- 改配置必须同时新增迁移修改本条 CHECK，03-database-design.md §9）
    CONSTRAINT ck_requirement_depth_range
        CHECK (depth BETWEEN 0 AND 2),

    CONSTRAINT ck_requirement_version_non_negative
        CHECK (version >= 0),

    -- 驳回必须有理由
    CONSTRAINT ck_requirement_reject_reason
        CHECK (status <> 'REJECTED' OR (reject_reason IS NOT NULL
                                        AND length(btrim(reject_reason)) > 0)),

    -- 取消必须有时间与理由
    CONSTRAINT ck_requirement_cancelled_consistency
        CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL)),

    CONSTRAINT ck_requirement_cancelled_reason
        CHECK (status <> 'CANCELLED' OR (cancelled_reason IS NOT NULL
                                         AND length(btrim(cancelled_reason)) > 0)),

    -- 完成时间与状态一致
    CONSTRAINT ck_requirement_completed_consistency
        CHECK ((status = 'DONE') = (completed_at IS NOT NULL)),

    -- 批准过才可能在这些状态（**单向蕴含**：批准时间记录「曾经批准过」这一历史事实，
    -- 因此 APPROVED → CANCELLED 之后 approved_at 仍然保留，不构成违反）
    CONSTRAINT ck_requirement_approved_required
        CHECK (status NOT IN ('APPROVED', 'IN_PROGRESS', 'DONE')
               OR approved_at IS NOT NULL),

    -- 终止状态的时间戳不得早于创建时间
    CONSTRAINT ck_requirement_cancelled_after_created
        CHECK (cancelled_at IS NULL OR cancelled_at >= created_at)
);

-- ── 索引 ──────────────────────────────────────────────────────────

-- 项目内需求列表（最热路径）
CREATE INDEX idx_requirement_project
    ON project.requirement (tenant_id, project_id, status, updated_at DESC);

-- 按类型 / 层级过滤（「只看史诗」「只看顶层」）
CREATE INDEX idx_requirement_project_type
    ON project.requirement (tenant_id, project_id, requirement_type, depth);

-- 子树前缀匹配（LIKE '/12/45/%'）。
-- varchar_pattern_ops 是必须的：默认操作符类下 LIKE 'prefix%' 用不上 btree 索引
-- （不报错，只在数据量上来后表现为「树视图偶尔很慢」）
CREATE INDEX idx_requirement_path
    ON project.requirement (tenant_id, path varchar_pattern_ops);

-- 直接子需求
CREATE INDEX idx_requirement_parent
    ON project.requirement (tenant_id, parent_id)
    WHERE parent_id IS NOT NULL;

-- 「我负责的需求」
CREATE INDEX idx_requirement_owner
    ON project.requirement (tenant_id, owner_employee_id, status)
    WHERE owner_employee_id IS NOT NULL;

-- 「我提的需求」（四眼原则比对与 SELF 降级路径）
CREATE INDEX idx_requirement_creator
    ON project.requirement (tenant_id, created_by_employee_id)
    WHERE created_by_employee_id IS NOT NULL;

-- 到期需求（部分索引：只有未终态的需求需要按截止日期排序）
CREATE INDEX idx_requirement_due
    ON project.requirement (tenant_id, project_id, due_date)
    WHERE status NOT IN ('DONE', 'CANCELLED') AND due_date IS NOT NULL;

-- 需求池（跨项目，数据范围 ALL 的分支 A）。
-- 这条索引是 03-database-design.md §7.1 的**自检发现**（决策 D59）：
-- idx_requirement_project 的前导列含 project_id，而分支 A 不带 project_id 条件，
-- 因此 status 过滤与 updated_at 排序都会退化为回表后处理。
CREATE INDEX idx_requirement_tenant_status
    ON project.requirement (tenant_id, status, updated_at DESC);

-- 按编码查找：uk_requirement_code 已提供，无需重复建索引。

-- ── 需求编码序列表 ────────────────────────────────────────────────
--
-- 为什么不用 PostgreSQL 的 CREATE SEQUENCE：
--   需要为每个租户建一个序列，而租户是运行期数据（新租户随时创建）
--   → 要在「创建租户」时动态执行 DDL，无法被 Flyway 管理，且失败会留下孤儿序列。
-- 为什么不用「查最大值 + 1」：并发下会重复（两个请求同时读到 REQ000042）。
--
-- 本表用「计数行 + ON CONFLICT DO UPDATE ... RETURNING」实现原子自增（决策 D48）：
--   INSERT INTO project.requirement_seq (tenant_id, next_seq) VALUES (?, 1)
--   ON CONFLICT (tenant_id) DO UPDATE SET next_seq = project.requirement_seq.next_seq + 1
--   RETURNING next_seq;
-- 该语句在 PostgreSQL 里是原子的（行级锁 + 返回更新后的值）。
-- **不跳号**：生成编码的事务回滚时 next_seq 的更新一并回滚（SEQUENCE 做不到这一点）。
--
-- 与需求主表放在同一个脚本：两者在**同一个事务**里被写入（创建需求要先生成编码），
-- 分开会导致回滚后出现「序列表已建、主表未建」的中间态。
CREATE TABLE project.requirement_seq (
    tenant_id  bigint      PRIMARY KEY,
    next_seq   bigint      NOT NULL DEFAULT 1,
    updated_at timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT ck_requirement_seq_positive
        CHECK (next_seq > 0)
);

-- 不预置任何业务数据：需求是租户的业务数据，凭空造出来的需求比没有更糟；
-- requirement_seq 由首次创建需求时的 INSERT 分支自动建立（03-database-design.md §8）。
