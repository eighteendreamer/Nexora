-- Nexora_TestCase 用例主表 + 测试步骤 + 编码序列
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §4
--
-- ⚠️ testcase_seq 放本脚本（与 test_case 同脚本），**不放 V900**：
--    testcase_seq 的意义就是为 test_case 生成编码，两者在**同一个事务**里被写入
--    （创建用例要先生成编码）。分开会导致回滚后出现「序列表已建、主表未建」的中间态。
--    **这与 M08 把 task_seq 与 task 放同一个脚本完全同因**（M07 的 requirement_seq 同）。


-- ────────────────────────────────────────────────────────────
-- 1. 用例主表
-- ────────────────────────────────────────────────────────────
-- 隔离层次：
--   tenant_id        租户隔离（强制，无 DEFAULT 0）
--   project_id       所属 M06 项目（**决定可见性**，NOT NULL）
--   test_project_id  所属 M09 测试项目（NOT NULL，用例必然在一个测试项目里）
--   test_suite_id    所属套件（**可空** = 未分组）
--
-- ⚠️ 两个「版本」必须分清（02-domain-model.md §2.1.2）：
--   version             乐观锁，每次 UPDATE +1
--   current_version_no  业务版本号，**仅在关键变更时 +1**
--     （冗余于 MAX(test_case_version.version_no)，见 03-database-design.md §5.2.2；
--      代价是可能不一致，因此有巡检 SQL §11.2）
--
-- ⚠️ 跨模块引用（requirement_id / task_id）**不建外键**：
--    写这两个列之前，应用层**必须**调 M07/M08 的 Facade 判定可写，
--    且必须校验「目标属于同一个 M06 项目」（双向 fail-closed）。
CREATE TABLE project.test_case (
    id                 bigserial     PRIMARY KEY,
    tenant_id          bigint        NOT NULL,
    project_id         bigint        NOT NULL,
    test_project_id    bigint        NOT NULL,
    test_suite_id      bigint,
    code               varchar(16)   NOT NULL,
    title              varchar(256)  NOT NULL,
    description        varchar(20000),
    precondition       varchar(20000),
    expected_result    varchar(20000),
    status             varchar(16)   NOT NULL DEFAULT 'DRAFT',
    priority           varchar(32),
    requirement_id     bigint,
    task_id            bigint,
    version            bigint        NOT NULL DEFAULT 0,
    current_version_no integer       NOT NULL DEFAULT 0,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    created_by         varchar(64),
    updated_at         timestamptz   NOT NULL DEFAULT now(),
    updated_by         varchar(64),

    CONSTRAINT fk_test_case_test_project
        FOREIGN KEY (test_project_id) REFERENCES project.test_project (id),

    -- ⚠️ 复合外键：套件必须属于**同一个测试项目**（02-domain-model.md §2.4.2）
    --    被引用侧是 test_suite 的 uk_test_suite_id_test_project
    --    ⚠️ **刻意不写 ON DELETE SET NULL** —— 复合外键的 SET NULL 会同时置空
    --       test_project_id（NOT NULL），语句会失败。
    --       删除套件由**应用层两步走**（先 UPDATE test_case SET test_suite_id = NULL，再 DELETE）
    CONSTRAINT fk_test_case_suite
        FOREIGN KEY (test_suite_id, test_project_id)
        REFERENCES project.test_suite (id, test_project_id),

    CONSTRAINT uk_test_case_code
        UNIQUE (tenant_id, code),

    -- 编码格式：TC + 6~12 位数字（M09 用例编码空间）
    CONSTRAINT ck_test_case_code_format
        CHECK (code ~ '^TC[0-9]{6,12}$'),

    -- 四态状态机（02-domain-model.md §3.1）：
    -- DRAFT → ACTIVE ⇄ DEPRECATED，任意 → ARCHIVED（终态）
    -- 「归档后不可流转」是领域层规则，不是列约束
    CONSTRAINT ck_test_case_status
        CHECK (status IN ('DRAFT', 'ACTIVE', 'DEPRECATED', 'ARCHIVED')),

    CONSTRAINT ck_test_case_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_test_case_positive
        CHECK (project_id > 0 AND test_project_id > 0),

    CONSTRAINT ck_test_case_version_non_negative
        CHECK (version >= 0),

    CONSTRAINT ck_test_case_current_version_non_negative
        CHECK (current_version_no >= 0),

    CONSTRAINT ck_test_case_title_not_blank
        CHECK (btrim(title) <> ''),

    -- ⚠️ 跨模块列只做「正数」防御（若提供了值，必须是正数）。
    --    刻意不做 NOT NULL / 不做「必属同项目」——前者靠应用层校验，
    --    后者需要跨模块查询，库层表达不了
    CONSTRAINT ck_test_case_requirement_positive
        CHECK (requirement_id IS NULL OR requirement_id > 0),

    CONSTRAINT ck_test_case_task_positive
        CHECK (task_id IS NULL OR task_id > 0)
);

-- ★ 最热：项目内用例列表（按状态筛）
CREATE INDEX idx_test_case_by_project
    ON project.test_case (tenant_id, project_id, status);

-- 测试项目 → 套件下的用例
CREATE INDEX idx_test_case_by_suite
    ON project.test_case (tenant_id, test_project_id, test_suite_id);

-- ★ 反查「这个需求有哪些用例」（M13 覆盖率报表的取数路径）
--   部分索引：绝大多数行的 requirement_id 为 NULL，全表索引浪费
CREATE INDEX idx_test_case_by_requirement
    ON project.test_case (tenant_id, requirement_id)
    WHERE requirement_id IS NOT NULL;

-- 反查「这个缺陷有哪些用例」
CREATE INDEX idx_test_case_by_task
    ON project.test_case (tenant_id, task_id)
    WHERE task_id IS NOT NULL;

COMMENT ON TABLE project.test_case IS
    '测试用例主表（03-database-design.md §4.1）。没有「删除」操作，只有归档';
COMMENT ON COLUMN project.test_case.version IS
    '乐观锁版本，每次 UPDATE +1。与 current_version_no 是**两个不同的概念**';
COMMENT ON COLUMN project.test_case.current_version_no IS
    '业务版本号，**仅在关键变更时 +1**。冗余于 MAX(test_case_version.version_no)，有巡检 SQL';
COMMENT ON COLUMN project.test_case.test_suite_id IS
    '所属套件，**可空**（NULL = 未分组）。删除套件时由应用层置为 NULL，用例不会被删除';
COMMENT ON COLUMN project.test_case.requirement_id IS
    '关联的 M07 需求。**跨模块不建外键**——外键会把两个模块的迁移耦合在一起';


-- ────────────────────────────────────────────────────────────
-- 2. 测试步骤：用例的内嵌集合（**不是独立聚合**）
-- ────────────────────────────────────────────────────────────
-- 步骤没有独立生命周期，**整组替换**（PUT 一次提交完整列表）。
-- step_no 由**服务端**按数组顺序重排，从 1 连续（客户端传的 stepNo 被忽略）。
--
-- ⚠️ uk_test_case_step_no 防不了空洞（1, 2, 5 满足唯一性）。
--    「stepNo 连续」只能靠服务端的重排（02-domain-model.md §2.3 不变式 #8）
--
-- ⚠️ ON DELETE CASCADE 在这里是安全的（与 test_suite 不同）：
--    步骤没有独立生命周期，用例被删则步骤随之消失是正确的。
--    而**本模块不提供「删除用例」**（只有归档），因此这条 CASCADE
--    **正常路径不触发**——它是兜底（与 M08 的 fk_task_parent 同）
CREATE TABLE project.test_case_step (
    id              bigserial     PRIMARY KEY,
    tenant_id       bigint        NOT NULL,
    test_case_id    bigint        NOT NULL,
    step_no         integer       NOT NULL,
    action          varchar(2000) NOT NULL,
    test_data       varchar(2000),
    expected_result varchar(2000) NOT NULL,
    created_at      timestamptz   NOT NULL DEFAULT now(),

    CONSTRAINT fk_test_case_step_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id) ON DELETE CASCADE,

    -- 同一步骤号在一用例内唯一（防重复；**防不了空洞**，见上方说明）
    CONSTRAINT uk_test_case_step_no
        UNIQUE (test_case_id, step_no),

    CONSTRAINT ck_test_case_step_no_positive
        CHECK (step_no >= 1),

    CONSTRAINT ck_test_case_step_action_not_blank
        CHECK (btrim(action) <> ''),

    -- ⚠️ 每步必须有预期结果（02-domain-model.md §6.2 第 3 条）。
    --    这条约束正是「步骤用独立表而非 jsonb」的理由之一：
    --    jsonb 数组里「每步都有 expectedResult」在 SQL 里表达不了
    CONSTRAINT ck_test_case_step_expected_not_blank
        CHECK (btrim(expected_result) <> ''),

    CONSTRAINT ck_test_case_step_tenant_positive
        CHECK (tenant_id > 0)
);

CREATE INDEX idx_test_case_step_by_case
    ON project.test_case_step (test_case_id, step_no);

COMMENT ON TABLE project.test_case_step IS
    '测试步骤（用例的内嵌集合，非独立聚合）。整组替换，step_no 由服务端重排';


-- ────────────────────────────────────────────────────────────
-- 3. 编码序列表（租户级计数行）
-- ────────────────────────────────────────────────────────────
-- 用法（与 M07 requirement_seq、M08 task_seq 逐字同）：
--   INSERT INTO project.testcase_seq (tenant_id, next_seq) VALUES (?, 1)
--   ON CONFLICT (tenant_id) DO UPDATE SET next_seq = project.testcase_seq.next_seq + 1
--   RETURNING next_seq;
-- 该语句在 PostgreSQL 里是原子的（行级锁 + 返回更新后的值）。
-- **不跳号**：生成编码的事务回滚时 next_seq 的更新一并回滚
-- （SEQUENCE 做不到这一点——这是刻意不用 bigserial 生成编码的原因）。
--
-- 不需初始化：首次创建用例时的 INSERT ... ON CONFLICT 分支会自动建立计数行
CREATE TABLE project.testcase_seq (
    tenant_id  bigint      PRIMARY KEY,
    next_seq   bigint      NOT NULL DEFAULT 1,
    updated_at timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT ck_testcase_seq_positive
        CHECK (next_seq > 0)
);

COMMENT ON TABLE project.testcase_seq IS
    '用例编码序列（租户级计数行）。用行锁 + ON CONFLICT 保证不跳号、并发不重复';
