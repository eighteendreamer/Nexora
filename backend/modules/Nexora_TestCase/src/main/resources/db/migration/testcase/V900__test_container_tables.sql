-- Nexora_TestCase 测试项目 + 测试套件
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §3
--
-- Schema 归属：project。依据 V1__init_schemas.sql 的注释逐字覆盖
-- 「项目、需求、任务、缺陷、测试用例（M06-M09）」——**本模块不新建 schema**。
--
-- ⚠️ 同 schema 不构成跨模块读表的许可：
--    本模块的 SQL 不得 JOIN project.project / project.requirement / project.task。
--    跨模块数据一律走对方的 api 包（Facade）。同 schema 只是物理布局便利。
--
-- 隔离层次（test_project）：
--   tenant_id   租户隔离（强制，**无 DEFAULT 0**）
--   project_id  所属 M06 项目，**决定可见性**
--   企业维度    由「项目可见性」传递而来，本表**刻意不建 organization_id**


-- ────────────────────────────────────────────────────────────
-- 1. 测试项目：用例与套件的顶层容器
-- ────────────────────────────────────────────────────────────
CREATE TABLE project.test_project (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    project_id  bigint       NOT NULL,
    name        varchar(128) NOT NULL,
    description varchar(2000),
    status      varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    -- 同一 M06 项目内的测试项目名唯一（租户 + 项目 + 名）
    CONSTRAINT uk_test_project_name
        UNIQUE (tenant_id, project_id, name),

    -- 只有两态（02-domain-model.md §4.2）：
    -- ACTIVE 可增删改；ARCHIVED 只读。**没有「删除」**——归档即终态
    CONSTRAINT ck_test_project_status
        CHECK (status IN ('ACTIVE', 'ARCHIVED')),

    CONSTRAINT ck_test_project_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_test_project_project_positive
        CHECK (project_id > 0),

    CONSTRAINT ck_test_project_version_non_negative
        CHECK (version >= 0),

    CONSTRAINT ck_test_project_name_not_blank
        CHECK (btrim(name) <> ''),

    CONSTRAINT ck_test_project_name_length
        CHECK (char_length(name) <= 128)
);

CREATE INDEX idx_test_project_by_project
    ON project.test_project (tenant_id, project_id, status);

COMMENT ON TABLE project.test_project IS
    '测试项目——用例与套件的顶层容器（03-database-design.md §3.1）。'
    '可见性由所属 M06 项目传递，本表不建 organization_id';
COMMENT ON COLUMN project.test_project.project_id IS
    '所属 M06 项目。**决定可见性**（01-module-design.md §4.1）。跨模块**不建外键**——'
    '建了会让两个模块的迁移互相阻塞';


-- ────────────────────────────────────────────────────────────
-- 2. 测试套件：树（物化路径），套件是「分类」不是「容器」
-- ────────────────────────────────────────────────────────────
-- 树结构：parent_id + path（物化路径，形如 '/12/45/'）+ depth
--   path 格式与 M02 department.path、M07 requirement.path、M08 task.path 一致
--   （^/(\d+/)+$，**首尾都有斜杠**），复用三条经验：
--     ① 尾斜杠防误匹配（'/1/5%' 会命中 '/1/50/'）
--     ② varchar_pattern_ops 让 LIKE 'prefix%' 走得上 btree 索引
--     ③ path 的末段必须等于自身 id，而 id 由序列在 INSERT 时生成 → **两步插入**
--        （先插入 path='/0/' 占位，再在同一事务内回填）
--        '/0/' 是**合法的中间态**，因此**不写**拒绝它的 CHECK——否则第一步就会失败
--
-- ⚠️ 与 M07/M08 的关键差异：本表可以被**物理删除**（删除套件是真实操作），
--    而其下用例**不随之删除**（test_case.test_suite_id 置 NULL）。
--    删除由**应用层两步走**（先 UPDATE 置空、再 DELETE），见脚本末尾的说明。
CREATE TABLE project.test_suite (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    project_id      bigint       NOT NULL,
    test_project_id bigint       NOT NULL,
    parent_id       bigint,
    path            varchar(512) NOT NULL,
    depth           smallint     NOT NULL DEFAULT 0,
    name            varchar(128) NOT NULL,
    sort_order      integer      NOT NULL DEFAULT 0,
    version         bigint       NOT NULL DEFAULT 0,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    created_by      varchar(64),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    updated_by      varchar(64),

    -- 父套件被删除时整棵子树一并删除（应用层不会直接删有子节点的套件，
    -- 这里是兜底：删除前会先把其下用例退回「未分组」并算好影响面）
    CONSTRAINT fk_test_suite_parent
        FOREIGN KEY (parent_id) REFERENCES project.test_suite (id) ON DELETE CASCADE,

    CONSTRAINT fk_test_suite_test_project
        FOREIGN KEY (test_project_id) REFERENCES project.test_project (id),

    -- 复合唯一：供 test_case 的复合外键引用。
    -- 冗余但廉价；它让「用例的套件必须属同测试项目」在**库层**成立
    CONSTRAINT uk_test_suite_id_test_project
        UNIQUE (id, test_project_id),

    -- 同级同名禁止（02-domain-model.md §5.2 第 6 项）。
    -- ⚠️ parent_id 可空，而 PostgreSQL 的 UNIQUE 把 NULL 视为互不相等
    --    → 根节点需要一条**部分唯一索引**（见下方 uk_test_suite_root_name）
    CONSTRAINT uk_test_suite_name
        UNIQUE (tenant_id, test_project_id, parent_id, name),

    -- path 格式：首尾都有斜杠。'/0/' 满足本 CHECK（两步插入的合法中间态）
    CONSTRAINT ck_test_suite_path_format
        CHECK (path ~ '^/(\d+/)+$'),

    -- ⚠️ 上限与配置项 testcase.suite.max-depth 耦合（03-database-design.md §9）
    CONSTRAINT ck_test_suite_depth_range
        CHECK (depth BETWEEN 0 AND 3),

    CONSTRAINT ck_test_suite_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_test_suite_positive
        CHECK (project_id > 0 AND test_project_id > 0),

    CONSTRAINT ck_test_suite_version_non_negative
        CHECK (version >= 0),

    CONSTRAINT ck_test_suite_name_not_blank
        CHECK (btrim(name) <> '')
);

-- 根节点的同级同名（parent_id IS NULL）——UNIQUE 约束管不到 NULL
CREATE UNIQUE INDEX uk_test_suite_root_name
    ON project.test_suite (tenant_id, test_project_id, name)
    WHERE parent_id IS NULL;

-- 树查询：按父取子（树渲染）
CREATE INDEX idx_test_suite_by_parent
    ON project.test_suite (tenant_id, test_project_id, parent_id, sort_order);

-- 子树前缀匹配（★ 必须用 varchar_pattern_ops，否则 LIKE 'prefix%' 用不上索引；
--   默认 btree operator class 在非 C collation 下不支撑 LIKE 前缀匹配）
CREATE INDEX idx_test_suite_path_pattern
    ON project.test_suite (path varchar_pattern_ops);

COMMENT ON TABLE project.test_suite IS
    '测试套件树（物化路径）。套件是**分类**不是**容器**：删除套件不删其下用例，'
    '用例退回「未分组」（test_suite_id = NULL）。见 03-database-design.md §3.3';
COMMENT ON COLUMN project.test_suite.path IS
    '物化路径，形如 /12/45/，首尾都有斜杠。'
    '两步插入期间出现合法中间态 /0/（ck_test_suite_path_format 接受它）';
COMMENT ON COLUMN project.test_suite.depth IS
    '深度，根为 0。上限 3 与 testcase.suite.max-depth 配置耦合';
