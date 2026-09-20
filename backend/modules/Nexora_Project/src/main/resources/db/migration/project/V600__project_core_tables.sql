-- Nexora_Project 项目主表 + 项目成员表
-- 依据：实施文档 §16（M06 业务范围）、§36（数据库总体分区）、§56（数据隔离）
-- 设计：docs/modules/Nexora_Project/03-database-design.md §3
--
-- ============================ schema 归属（重要） ============================
-- 本脚本落在 **project** schema，依据决策 D42（`V1__init_schemas.sql` 已预留并注释
-- 「项目、需求、任务、缺陷、测试用例（M06-M09）」，`core` 的注释止于 M05，
-- 实施文档 §36 的示例也是 `project.project`）。
--
-- **按 D42 建议，待 O-14 确认**（`docs/OPEN-DECISIONS.md` O-14 为阻塞 M06 编码的待裁决项）。
-- 若评审最终改回 `core`，改动**仅限 schema 前缀**：表名、列、索引、约束全部不变，
-- 因此这一处的返工代价被刻意压到最小。
-- ===========================================================================
--
-- 双层隔离：tenant_id（租户）+ organization_id（归属企业）。
-- organization_id 是「企业级数据范围」的过滤依据（01-module-design.md §4.1.3）；
-- 「部门级数据范围」不用本表，改用 project_member 的部门快照列。
--
-- 跨模块关联（organization_id / lead_employee_id / employee_id / user_id / department_id）
-- **一律不建外键**（§6.1）：企业停用、员工离职、部门删除都不该让项目数据消失。

CREATE TABLE project.project (
    id                bigserial    PRIMARY KEY,
    tenant_id         bigint       NOT NULL,
    organization_id   bigint       NOT NULL,
    code              varchar(16)  NOT NULL,
    name              varchar(128) NOT NULL,
    description       varchar(2000),
    status            varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    lead_employee_id  bigint,
    start_date        date,
    target_date       date,
    archived_at       timestamptz,
    archived_by       varchar(64),
    version           bigint       NOT NULL DEFAULT 0,
    created_at        timestamptz  NOT NULL DEFAULT now(),
    created_by        varchar(64),
    updated_at        timestamptz  NOT NULL DEFAULT now(),
    updated_by        varchar(64),

    CONSTRAINT uk_project_code UNIQUE (tenant_id, code),

    CONSTRAINT ck_project_code_format
        CHECK (code ~ '^[A-Z][A-Z0-9]{1,9}$'),

    CONSTRAINT ck_project_status
        CHECK (status IN ('ACTIVE', 'ARCHIVED')),

    -- 不支持平台级项目（organization_id = 0）：平台方没有研发项目
    CONSTRAINT ck_project_organization_positive
        CHECK (organization_id > 0),

    -- 与 M05 的 tenant_id DEFAULT 0 刻意不同：项目必然有租户，漏带租户应直接插入失败
    CONSTRAINT ck_project_tenant_positive
        CHECK (tenant_id > 0),

    -- 显式写出「两者都有值才校验」：将来把 date 改成 NOT NULL 时会立刻看到需要同步调整，
    -- 而简化版（start_date <= target_date）会在那时静默改变语义
    CONSTRAINT ck_project_date_order
        CHECK (start_date IS NULL OR target_date IS NULL OR start_date <= target_date),

    -- status 与 archived_at 必须同时成立或同时不成立（领域不变式 4）
    CONSTRAINT ck_project_archived_consistency
        CHECK ((status = 'ARCHIVED') = (archived_at IS NOT NULL)),

    CONSTRAINT ck_project_name_not_blank
        CHECK (length(btrim(name)) > 0),

    CONSTRAINT ck_project_version_non_negative
        CHECK (version >= 0)
);

-- 企业级数据范围的项目列表（最热路径之一）
CREATE INDEX idx_project_tenant_org
    ON project.project (tenant_id, organization_id, status, updated_at DESC);

-- 租户级（ALL 范围）的项目列表
CREATE INDEX idx_project_tenant_status
    ON project.project (tenant_id, status, updated_at DESC);

-- 「我负责的项目」
CREATE INDEX idx_project_lead
    ON project.project (tenant_id, lead_employee_id);

COMMENT ON TABLE project.project IS
    '项目主表（实施文档 §16）。双层隔离：tenant_id + organization_id。'
    '**不提供物理删除**（01-module-design.md D3）：只归档，因为项目下的 M07/M08/M09 '
    '数据没有清理路径，而「谁在这个项目里做过什么」正是审计要回答的';

COMMENT ON COLUMN project.project.code IS
    '项目编码，格式 ^[A-Z][A-Z0-9]{1,9}$，租户内唯一。'
    '**不可变更**：编码会被拼进分支名、CI 变量、工单号，改名会断链';

COMMENT ON COLUMN project.project.version IS
    '乐观锁版本（本模块首次引入）。两人同时改项目设置时后者收到 '
    'PROJECT_CONCURRENT_MODIFICATION（409），而不是静默覆盖';

-- 项目成员。承载三层信息：
--   ① 谁在这个项目里、什么项目角色（业务语义）
--   ② 部门归属快照（部门级数据范围的过滤依据，01-module-design.md §4.1.4）
--   ③ 账号关联（SELF 数据范围与「我的项目」）
--
-- **成员锚定员工（employee_id）而不是账号（user_id）**：M02 的离职事件按
-- employeeId 发布（EmployeeResignedEvent），锚定账号会在员工离职后找不到成员行。
--
-- **部门快照的语义是「当前归属」而不是「加入时归属」**（D49）：数据范围问的是
-- 「现在本部门有哪些项目」，加入时归属会让调离后原部门仍可见（越权）。
-- 这与 M05 的「审计记录冻结部门归属」**方向相反**，是同一个概念在两个场景下的正确语义不同。
CREATE TABLE project.project_member (
    id               bigserial    PRIMARY KEY,
    tenant_id        bigint       NOT NULL,
    project_id       bigint       NOT NULL,
    employee_id      bigint       NOT NULL,
    user_id          varchar(64),
    member_role      varchar(16)  NOT NULL,
    member_status    varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    department_id    bigint,
    department_path  varchar(512),
    joined_at        timestamptz  NOT NULL DEFAULT now(),
    left_at          timestamptz,
    left_reason      varchar(32),
    created_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       varchar(64),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    updated_by       varchar(64),

    CONSTRAINT fk_project_member_project
        FOREIGN KEY (project_id) REFERENCES project.project (id) ON DELETE CASCADE,

    -- INACTIVE 成员也占位：同一员工在同一项目只有一条记录，重新加入时复用
    CONSTRAINT uk_project_member UNIQUE (tenant_id, project_id, employee_id),

    CONSTRAINT ck_project_member_role
        CHECK (member_role IN ('OWNER', 'MEMBER', 'VIEWER')),

    CONSTRAINT ck_project_member_status
        CHECK (member_status IN ('ACTIVE', 'INACTIVE')),

    CONSTRAINT ck_project_member_left_consistency
        CHECK ((member_status = 'INACTIVE') = (left_at IS NOT NULL)),

    CONSTRAINT ck_project_member_left_reason
        CHECK (member_status = 'ACTIVE'
               OR left_reason IN ('RESIGNED', 'REMOVED', 'DISABLED')),

    -- 部门快照要么都有、要么都没有（不允许只有 id 没有 path）
    CONSTRAINT ck_project_member_department_pair
        CHECK ((department_id IS NULL) = (department_path IS NULL)),

    CONSTRAINT ck_project_member_employee_positive
        CHECK (employee_id > 0)
);

-- 「我参与的项目」（SELF 数据范围）
CREATE INDEX idx_project_member_user
    ON project.project_member (tenant_id, user_id, member_status);

-- 「我负责的项目」/「某员工在哪些项目」（按员工）
CREATE INDEX idx_project_member_employee
    ON project.project_member (tenant_id, employee_id, member_status);

-- 部门级数据范围（精确部门）
CREATE INDEX idx_project_member_department
    ON project.project_member (tenant_id, department_id, project_id);

-- 部门级数据范围（**子树前缀匹配**）
-- varchar_pattern_ops 是必须的：LIKE '/5/%' 只有在 pattern_ops 操作符类下
-- 才能用 btree 做前缀扫描；默认操作符类会退化成顺序扫描（不报错，只是慢）
--
-- 注意：本索引目前**尚无写入方**——`department_path` 的填充依赖 M02 提供部门物化路径
-- （见本文件末尾的「已知阻塞」说明）。索引先建，是为了让「补上 path 之后」不需要再改迁移。
CREATE INDEX idx_project_member_dept_path
    ON project.project_member (tenant_id, department_path varchar_pattern_ops, project_id);

-- 成员列表（按项目）
CREATE INDEX idx_project_member_project
    ON project.project_member (tenant_id, project_id, member_status, member_role);

COMMENT ON TABLE project.project_member IS
    '项目成员（实施文档 §16）。成员锚定 employee_id 而非 user_id：'
    'M02 的离职事件按 employeeId 发布，锚定账号会在员工离职后找不到成员行';

COMMENT ON COLUMN project.project_member.member_status IS
    'ACTIVE / INACTIVE。**INACTIVE 不删行**：保留「曾经是谁」的历史，'
    '重新加入时复用同一行（历史 joined_at 会更新为新加入时间）';

COMMENT ON COLUMN project.project_member.department_path IS
    '部门物化路径快照，形如 /1/5/（首尾都有斜杠，来自 M02 的 DepartmentSnapshot.path）。'
    '**前缀匹配必须带尾斜杠**：LIKE ''/1/5/%'' 才不会误匹配 ''/1/50/''（跨部门越权）。'
    '当前**无写入方**，见本模块「已知阻塞」：EmployeeSnapshot 只给 primaryDepartmentId、不含 path';

COMMENT ON COLUMN project.project_member.user_id IS
    '关联账号标识（IAM 用户主键的字符串形式），可为空（员工尚未建账号）。'
    'SELF 数据范围在 user_id 为空时靠 project.created_by 兜底';

-- ============================================================================
-- 已知阻塞（编码侧记录，不影响本脚本的可执行性）：
--   Q4（10-open-questions.md §2.5 / §3 E4）查证结论：M02 的 EmployeeSnapshot
--   **含 primaryDepartmentId、不含物化路径 path**。而 department_path 的填充需要 path。
--   本轮处理：**只按直接部门 id 过滤**（不做子树展开），并把「子树过滤」标为待办——
--   **待 M02 补 path 或改用其它判定方式**（例如由 M02 在事件里直接给出 path）。
--   因此 department_path 列与 idx_project_member_dept_path 索引当前是「预留 + 未启用」，
--   不是遗漏；在 path 可用之前，DEPARTMENT_AND_SUB 退化为「按直接部门 id」，
--   方向是**可见性收窄**（不会越权），代价是「我的下级部门参与的项目看不见」。
-- ============================================================================
