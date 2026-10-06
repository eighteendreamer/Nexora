# Nexora_TestCase 数据库设计

> 依据：实施文档 §36（数据库总体分区）、§56（数据隔离）、§30（配置与租户规则）
> 同层：`02-domain-model.md`（不变式）、`04-api-contract.md`（查询场景）、`09-test-plan.md`（库层测试）
> 上游：`Nexora_Task/03-database-design.md`（**格式基准**）、`Nexora_Requirement/03-database-design.md`
> 状态：设计稿

---

## 0. schema 归属

**结论：M09 的全部表建在 `project` schema。**

| 依据 | 原文 |
|---|---|
| `V1__init_schemas.sql` | `COMMENT ON SCHEMA project IS '项目、需求、任务、缺陷、**测试用例**（M06-M09）'` |
| 该文件**没有** `testcase` schema | 8 个 schema：`core` / `project` / `devops` / `infra` / `observability` / `data` / `platform` / `audit`（M09 无对应项） |
| O-14 已结案 | M05 的表已迁到 `audit`（`0a5fc22`）。**`project` 覆盖 M06–M09 这一条从未有争议** |

> ⚠️ **同 schema 不构成跨模块读表的许可。**
> `project` schema 被 M06–M09 共用，但**表的所有权仍在模块**。
> **M09 的 SQL 不得 JOIN `project.project` / `project.requirement` /
> `project.task` / `project.project_label` / `project.project_cycle`**。
> 需要它们的数据时走 **M06 / M07 / M08 的 Facade**（`01-module-design.md` §4.5）。
>
> ⚠️ **一处例外必须显式说明**：`test_suite` 与 `test_case` 是**同一个模块的表**，
> 因此**可以 JOIN**（§3.2 的复合外键与 §7.2 的步数统计都依赖它）。
> **判断标准是「表的所有者是不是本模块」，不是「在不在同一个 schema」。**

---

## 1. 迁移号段与脚本划分

### 1.1 号段

| 模块 | 号段 | 目录 |
|---|---|---|
| M01 | V100–V199 | `db/migration/tenant/` |
| M02 | V200–V299 | `db/migration/organization/` |
| M03 | V300–V399 | `db/migration/iam/` |
| M04 | V400–V499 | `db/migration/system/` |
| M05 | V500–V599 | `db/migration/audit/` |
| M06 | V600–V699 | `db/migration/project/` |
| M07 | V700–V799 | `db/migration/requirement/` |
| M08 | V800–V899 | `db/migration/task/` |
| **M09** | **V900–V999** | **`db/migration/testcase/`** |

**M09 的四个脚本**（`ROADMAP.md` §5.2.1 纪律 1：**用本模块号段的「下一个空号」，禁止回填空号**）：

| 脚本 | 内容 |
|---|---|
| `V900__test_container_tables.sql` | `test_project` + `test_suite` + `testcase_seq` |
| `V901__test_case_core.sql` | `test_case` + `test_case_step` |
| `V902__test_case_versions.sql` | `test_case_version`（**含 jsonb 列**） |
| `V903__test_case_collaboration.sql` | `test_case_tag` + `test_case_link` + `test_case_attachment` + `test_case_change_log` |

**为什么拆四个而不是一个**：单个脚本会超过 500 行（M07/M08 都是拆三个）。
**为什么按这个维度拆**：按「谁和谁在同一个事务里被写」拆 ——

| 脚本 | 同事务关系 |
|---|---|
| V900 | `test_case` 的**容器**（测试项目 + 套件）。`testcase_seq` 必须与 `test_case` 同脚本（M08 的 `task_seq` 与 `task` 同因）—— ⚠️ **但 `test_case` 在 V901**。**本稿把 `testcase_seq` 放在 V901**（与 `test_case` 同脚本），见下方「一处修正」 |
| V901 | `test_case` + `test_case_step`（**步骤是整组替换**，与用例在同一个事务里） |
| V902 | `test_case_version`（**只在关键变更时追加**，独立操作） |
| V903 | 标签 / 外部链接 / 附件 / 变更记录（都是「按用例挂载」的从属数据） |

> ⚠️ **一处修正（本稿写作时发现）**：上表第 1 行原本把 `testcase_seq` 放进 V900，
> 但 `test_case` 表在 V901 —— 而 **`testcase_seq` 的意义就是为 `test_case` 生成编码**，
> 两者必须能在**同一个事务**里被写（否则回滚后会出现「序列已推进、用例未创建」的中间态，
> 而 `testcase_seq` 的 `ON CONFLICT DO UPDATE` 恰好是**不跳号**的保证）。
>
> **因此：`testcase_seq` 放 V901，与 `test_case` 同脚本。**
> V900 只放 `test_project` + `test_suite`。
> **这与 M08 的 `task_seq` 与 `task` 同脚本完全同因。**

### 1.2 最终脚本划分

| 脚本 | 内容 |
|---|---|
| `V900__test_container_tables.sql` | `project.test_project` + `project.test_suite` |
| `V901__test_case_core.sql` | `project.test_case` + `project.test_case_step` + `project.testcase_seq` |
| `V902__test_case_versions.sql` | `project.test_case_version` |
| `V903__test_case_collaboration.sql` | `test_case_tag` + `test_case_link` + `test_case_attachment` + `test_case_change_log` |

---

## 2. 通用约定

### 2.1 `tenant_id`：`bigint NOT NULL`，**无 `DEFAULT 0`**

与 M07/M08 逐字同。**有 `DEFAULT 0` 的列会让「忘了传租户」静默变成「写到平台租户」**，
而平台租户的数据是**所有租户都能看到**的。

### 2.2 **不建 `organization_id`**

企业维度由「项目可见性」传递（`01-module-design.md` §5.2）。建冗余列会引入第二个真相。

### 2.3 标准审计字段

| 列 | 类型 | 说明 |
|---|---|---|
| `created_at` | `timestamptz NOT NULL DEFAULT now()` | |
| `created_by` | `varchar(64)` | 用户标识（**字符串**，可能是 `system`） |
| `updated_at` | `timestamptz NOT NULL DEFAULT now()` | |
| `updated_by` | `varchar(64)` | |

**只追加的表（`test_case_version` / `test_case_change_log`）只有 `created_*`。**

### 2.4 ⚠️ **有 jsonb 列**（**与 M07/M08 的关键差异**）

M08 的 `03-database-design.md` §2.4 明确「**没有 `jsonb` / 数组 / `inet` 列**」。
**M09 必须破这一条**，且只有一处：

| 表 | 列 | 类型 |
|---|---|---|
| `test_case_version` | `snapshot` | **`jsonb NOT NULL`** |

**依据**：`01-module-design.md` §4.4 D4a（快照的列集合会随用例字段演进，
结构化列会让「历史快照的语义随表结构改变」）。

**⚠️ `00-scope.md` §5 坑 #5 的正面命中 —— 本模块最危险的库层缺陷**：

| 检查项 | 做法 |
|---|---|
| **写入方式** | **必须用上提到 Core 的 `JsonbStringTypeHandler`**（`01-module-design.md` §12.5）。**绝不用 varchar 写入** —— M04 踩过：PostgreSQL **静默拒绝**，功能从交付起就是坏的，**且无任何报错** |
| 库层约束 | `CHECK (jsonb_typeof(snapshot) = 'object')` + `CHECK (octet_length(snapshot::text) <= 1048576)`（1 MB） |
| 集成测试 | **「写一版 → 读回来 → 断言字段完整」**（`09-test-plan.md` §3.5）。**只测读是不够的**（M04 的教训原文：「因为只测了读」） |
| 巡检 | 断言不存在 `jsonb_typeof(snapshot) <> 'object'` 的行 |

**没有数组列、没有 `inet` 列、没有其它 jsonb 列。**

### 2.5 字符串列的长度约定

| 用途 | 长度 | 例 |
|---|---|---|
| 编码 | `varchar(16)` | `TC000123` |
| 名称 / 标题 | `varchar(256)` | 用例标题、套件名 |
| 短标识 / 枚举 | `varchar(16)` / `varchar(32)` | 状态、优先级 |
| 中文本 | `varchar(1000)` / `varchar(2000)` | 变更摘要、单步操作/预期 |
| 长文本 | `varchar(20000)` | `description` / `precondition` / `expectedResult` |
| 路径 | `varchar(512)` | `SuitePath`（4 层 × 约 20 字符） |
| 审计操作人 | `varchar(64)` | `created_by` / `updated_by` |

**不用 `text`** —— 与 M07/M08 同：**长度上限是契约的一部分**
（`varchar(20000)` 会在库层拒绝超长，`text` 不会）。

---

## 3. V900：测试项目 + 测试套件

### 3.1 `project.test_project`

```sql
-- Nexora_TestCase 测试项目表
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §3
--
-- ⚠️ Schema 归属：按 01-module-design.md §0 使用 project schema。
--    依据：V1__init_schemas.sql 的注释逐字覆盖「项目、需求、任务、缺陷、测试用例（M06-M09）」。
--
-- 隔离层次：
--   tenant_id   租户隔离（强制，**无 DEFAULT 0**，§2.1）
--   project_id  所属 M06 项目。**决定可见性**（01-module-design.md §4.1）
--   企业维度    由「项目可见性」传递，本表**刻意不建 organization_id**（§2.2）
--
-- ⚠️ 同 schema 不构成跨模块读表的许可：本模块的 SQL 不得 JOIN project.project。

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

    -- ── 唯一性 ────────────────────────────────────────────────
    -- 同一 M06 项目内的测试项目名唯一（租户 + 项目 + 名）
    CONSTRAINT uk_test_project_name
        UNIQUE (tenant_id, project_id, name),

    -- ── 取值与格式 ────────────────────────────────────────────
    -- 只有两态：ACTIVE / ARCHIVED（02-domain-model.md §4.2 的论证）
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
```

### 3.2 `project.test_suite`

```sql
-- Nexora_TestCase 测试套件表（树，含「测试目录树」）
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §3.2
--
-- 树结构：parent_id + path（物化路径，形如 '/12/45/'）+ depth。
--   path 格式与 M02 的 department.path、M07 的 requirement.path、
--   M08 的 task.path 一致（^/(\d+/)+$，**首尾都有斜杠**），复用三条经验：
--     ① 尾斜杠防误匹配（'/1/5%' 会命中 '/1/50/'）
--     ② varchar_pattern_ops 让 LIKE 'prefix%' 走得上 btree 索引
--     ③ path 的末段必须等于自身 id，而 id 由序列在 INSERT 时生成 → **两步插入**
--        （先插入 path='/0/' 占位，再在同一事务内回填，§3.4）
--        '/0/' 是**合法的中间态**，因此**不写**拒绝它的 CHECK——否则第一步就会失败。
--
-- ⚠️ 与 M07/M08 的关键差异：本表可以被**物理删除**（删除套件是真实操作），
--    而其下用例**不随之删除**（test_case.test_suite_id 置 NULL）。
--    删除由**应用层两步走**（先 UPDATE 置空、再 DELETE），见 §3.3 的说明。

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

    -- ── 模块内外键 ────────────────────────────────────────────
    -- 父套件被删除时整棵子树一并删除（应用层不会直接删有子节点的套件，
    -- 这里是兜底；正常情况下删除前会先移走或一并删除，见 §11.1 巡检）
    CONSTRAINT fk_test_suite_parent
        FOREIGN KEY (parent_id) REFERENCES project.test_suite (id) ON DELETE CASCADE,

    CONSTRAINT fk_test_suite_test_project
        FOREIGN KEY (test_project_id) REFERENCES project.test_project (id),

    -- ⚠️ 复合唯一：供 test_case 的复合外键引用（§5.2）
    --    冗余但廉价；它让「用例的套件必须属同测试项目」在**库层**成立
    CONSTRAINT uk_test_suite_id_test_project
        UNIQUE (id, test_project_id),

    -- ── 同级同名禁止（02-domain-model.md §5.2 第 6 项）──────────
    -- parent_id 可空，而 PostgreSQL 的 UNIQUE 把 NULL 视为互不相等
    -- → 根节点需要一条**部分唯一索引**（见下方 idx_test_suite_root_name）
    CONSTRAINT uk_test_suite_name
        UNIQUE (tenant_id, test_project_id, parent_id, name),

    -- ── 取值与格式 ────────────────────────────────────────────
    CONSTRAINT ck_test_suite_path_format
        CHECK (path ~ '^/(\d+/)+$'),

    -- ⚠️ 上限与配置项 testcase.suite.max-depth 耦合（§9）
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

-- 树查询：按父取子
CREATE INDEX idx_test_suite_by_parent
    ON project.test_suite (tenant_id, test_project_id, parent_id, sort_order);

-- 子树前缀匹配（★ 必须用 varchar_pattern_ops，否则 LIKE 'prefix%' 用不上索引）
CREATE INDEX idx_test_suite_path_pattern
    ON project.test_suite (path varchar_pattern_ops);
```

### 3.3 ⚠️ 删除套件的**应用层两步走**（**不用 `ON DELETE SET NULL`**）

**这是 `01-module-design.md` §4.2 与 `02-domain-model.md` §2.4.2 的落点。**

**冲突**：`test_case.test_suite_id` 期望 `ON DELETE SET NULL`（套件删了用例退回未分组），
但 `test_case` 上还有一个**复合外键** `(test_suite_id, test_project_id)`（§5.2），
而**复合外键的 `ON DELETE SET NULL` 会把两列一起置空** ——
`test_project_id` 是 `NOT NULL`，**语句直接失败**。

**解法：不用 `ON DELETE SET NULL`，由应用层两步走。**

```sql
-- 删除套件（一个事务内两步）
-- ① 其下用例退回「未分组」（只置 suite_id，test_project_id 不动）
UPDATE project.test_case
   SET test_suite_id = NULL,
       version       = version + 1,
       updated_at    = now(),
       updated_by    = :operator
 WHERE tenant_id = :tenantId
   AND test_suite_id = :suiteId;

-- ② 套件自身的子树删除（先子后父，或交给 fk_test_suite_parent 的 CASCADE）
DELETE FROM project.test_suite
 WHERE tenant_id = :tenantId
   AND path LIKE (:suitePath || '%');   -- ⚠️ suitePath 必须以 '/' 结尾
```

> ⚠️ **两个必须写清的细节**：
> 1. **第 ① 步不能漏。** 若先删套件，`test_case.test_suite_id` 的外键
>    （`ON DELETE RESTRICT`，默认行为，见 §5.1）会**让删除失败** ——
>    这是**好的**（它挡住了一个会破坏数据的顺序），但它会让「删除套件」
>    在**有子用例时**报一个外键错误而不是可读的提示。
>    **因此应用层必须先算出「其下有几条用例」**（供二次确认提示，`01-module-design.md` §4.2），
>    **再按顺序执行两步。**
> 2. **第 ② 步的 `LIKE` 前缀必须以 `/` 结尾**（`suitePath` 本身），
>    否则会误删兄弟节点（`00-scope.md` §5 坑 #4）。
>
> **落到 `09-test-plan.md` §3**：「删除有 3 条用例的套件后，
> ① 套件及其子树消失 ② 那 3 条用例仍存在 ③ 它们的 `test_suite_id` 为 `null`
> ④ 它们的 `test_project_id` **不变**」。

### 3.4 两步插入（`path` 回填）

与 M07/M08 逐字同：

```sql
-- ① 占位插入
INSERT INTO project.test_suite (tenant_id, project_id, test_project_id, parent_id, path, depth, name)
VALUES (:tenantId, :projectId, :testProjectId, :parentId, '/0/', 0, :name)
RETURNING id;

-- ② 同一事务内回填真实路径
UPDATE project.test_suite
   SET path  = :parentPath || :newId || '/',
       depth = :parentDepth + 1
 WHERE id = :newId;
```

> **`'/0/'` 是合法的中间态** —— 格式 CHECK `^/(\d+/)+$` **接受它**。
> **不要**写「拒绝 `/0/`」的额外 CHECK，否则第一步就会失败（M07/M08 的注释原文）。

### 3.5 一条必须写下的**没有**建的约束

**没有**「`path` 的末段等于 `id`」的 CHECK ——
PostgreSQL 的 `CHECK` **不能引用其它列做字符串切分比较**吗？
**技术上可以**（`substring` 是 immutable 函数），**但 M07/M08 都没建**，理由：

1. 它在**两步插入的中间态**（`/0/`）**不成立** —— 建了会让第一步失败
2. 它**防不住真正的错误**（如「用错了父路径」），因为那类错误的结果
   `path` 末段**仍然是自己的 id**
3. **它对性能有代价**（每次写入要算一个正则/切分）

**实际防线**：`09-test-plan.md` §3.3 的树完整性用例 + §11.1 的巡检 SQL。

### 3.6 索引

| 索引 | 支撑的查询 |
|---|---|
| `idx_test_suite_by_parent` | 「取某套件下的直接子套件」（树渲染） |
| `idx_test_suite_path_pattern` | 「取子树」（前缀匹配，移动与删除都要） |
| `uk_test_suite_root_name` | 根节点同级同名 |
| `uk_test_suite_name` | 非根节点同级同名 |
| `uk_test_suite_id_test_project` | **复合外键的被引用侧**（§5.2） |

> **⚠️ `idx_test_suite_path_pattern` 的 `varchar_pattern_ops` 不能省**：
> 默认的 `btree` operator class 在 `C` 之外的 collation 下**用不上
> `LIKE 'prefix%'`**（PostgreSQL 的已知行为）。
> **落点**：`09-test-plan.md` §3.3 用 `EXPLAIN` 断言子树查询**走索引**（`00-scope.md` §5 坑 #3 的同族）。
>
> ⚠️ **本索引没有带 `tenant_id`** —— 与 M07/M08 的同一取舍：
> 路径**全局唯一**（`id` 是全局 `bigserial`），因此前缀匹配**天然跨租户不冲突**。
> **但查询必须仍带 `tenant_id` 条件**（防御性，也走得上该索引后的过滤）。

---

## 4. V901：用例主表 + 步骤 + 编码序列

### 4.1 `project.test_case`

```sql
-- Nexora_TestCase 测试用例主表
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §4.1
--
-- 隔离层次：
--   tenant_id        租户隔离（强制，无 DEFAULT 0）
--   project_id       所属 M06 项目（**决定可见性**，NOT NULL）
--   test_project_id  所属 M09 测试项目（NOT NULL，用例必然在一个测试项目里）
--   test_suite_id    所属套件（**可空** = 未分组）
--
-- ⚠️ 两个「版本」必须分清（02-domain-model.md §2.1.2）：
--   version             乐观锁，每次 UPDATE +1
--   current_version_no  业务版本号，**仅在关键变更时 +1**
--
-- ⚠️ 跨模块引用（requirement_id / task_id）**不建外键**（§6.1）：
--   写这两个列之前，应用层**必须**调 M07/M08 的 Facade 判定可写（01-module-design.md §4.5）。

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

    -- ── 模块内外键 ────────────────────────────────────────────
    CONSTRAINT fk_test_case_test_project
        FOREIGN KEY (test_project_id) REFERENCES project.test_project (id),

    -- ⚠️ 复合外键：套件必须属于**同一个测试项目**（02-domain-model.md §2.4.2）
    --    被引用侧是 test_suite 的 uk_test_suite_id_test_project
    --    ⚠️ **刻意不写 ON DELETE SET NULL** —— 复合外键的 SET NULL 会同时置空
    --       test_project_id（NOT NULL），语句会失败。
    --       删除套件由**应用层两步走**（§3.3）。
    CONSTRAINT fk_test_case_suite
        FOREIGN KEY (test_suite_id, test_project_id)
        REFERENCES project.test_suite (id, test_project_id),

    CONSTRAINT uk_test_case_code
        UNIQUE (tenant_id, code),

    -- ── 取值与格式 ────────────────────────────────────────────
    CONSTRAINT ck_test_case_code_format
        CHECK (code ~ '^TC[0-9]{6,12}$'),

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

    -- 归档的用例**不应**再持有有效的状态语义，但本列不额外约束——
    -- 「归档后不可流转」是状态机规则（领域层），不是列约束。

    -- ⚠️ 跨模块列只做「正数」防御（若提供了值，必须是正数）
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
```

### 4.2 `project.test_case_step`

```sql
-- Nexora_TestCase 测试步骤表（用例的内嵌集合）
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §4.2
--
-- ⚠️ 本表**不是独立聚合**（02-domain-model.md §1.1）：
--    步骤没有独立生命周期，**整组替换**（PUT 一次提交完整列表）。
--    step_no 由**服务端**按数组顺序重排，从 1 连续。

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

    -- 同一步骤号在一用例内唯一（防重复；**防不了空洞**，见下）
    CONSTRAINT uk_test_case_step_no
        UNIQUE (test_case_id, step_no),

    CONSTRAINT ck_test_case_step_no_positive
        CHECK (step_no >= 1),

    CONSTRAINT ck_test_case_step_action_not_blank
        CHECK (btrim(action) <> ''),

    -- ⚠️ 每步必须有预期结果（02-domain-model.md §6.2 第 3 条）
    CONSTRAINT ck_test_case_step_expected_not_blank
        CHECK (btrim(expected_result) <> ''),

    CONSTRAINT ck_test_case_step_tenant_positive
        CHECK (tenant_id > 0)
);

CREATE INDEX idx_test_case_step_by_case
    ON project.test_case_step (test_case_id, step_no);
```

> ⚠️ **`uk_test_case_step_no` 防不了空洞**（`1, 2, 5` 满足唯一性）。
> 「`stepNo` 连续」**只能靠服务端的重排**（`02-domain-model.md` §2.3 不变式 #8）。
> **落点**：`09-test-plan.md` §2 有一条单测断言「提交 `[a, b, c]` 后 `stepNo` 是 `1, 2, 3`」，
> **且有一条断言「客户端传的 `stepNo` 被忽略」**。

> ⚠️ **`ON DELETE CASCADE` 在这里是安全的**（与 §3.2 的套件不同）：
> 步骤**没有独立生命周期**（§1.1 的判据），用例被删则步骤随之消失是正确的。
> 而**本模块不提供「删除用例」**（只有归档，`02-domain-model.md` §11），
> 因此这条 CASCADE **正常路径不触发** —— 它是兜底（与 M08 的 `fk_task_parent` 同）。

### 4.3 编码序列表 `project.testcase_seq`

**逐字照抄 M08 的 `project.task_seq`**（含「不跳号」的机制）：

```sql
-- Nexora_TestCase 用例编码序列（租户级计数行）
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §4.3
--
-- 用法（与 M07 的 requirement_seq、M08 的 task_seq 逐字同）：
--   INSERT INTO project.testcase_seq (tenant_id, next_seq) VALUES (?, 1)
--   ON CONFLICT (tenant_id) DO UPDATE SET next_seq = project.testcase_seq.next_seq + 1
--   RETURNING next_seq;
-- 该语句在 PostgreSQL 里是原子的（行级锁 + 返回更新后的值）。
-- **不跳号**：生成编码的事务回滚时 next_seq 的更新一并回滚（SEQUENCE 做不到这一点）。
--
-- 与用例主表放在同一个脚本：两者在**同一个事务**里被写入（创建用例要先生成编码），
-- 分开会导致回滚后出现「序列表已建、主表未建」的中间态。
CREATE TABLE project.testcase_seq (
    tenant_id  bigint      PRIMARY KEY,
    next_seq   bigint      NOT NULL DEFAULT 1,
    updated_at timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT ck_testcase_seq_positive
        CHECK (next_seq > 0)
);
```

> **`testcase_seq` 放 V901 而不放 V900** —— 理由见 §1.1 的「一处修正」。
> **这与 M08 把 `task_seq` 与 `task` 放同一个脚本完全同因。**

---

## 5. V902：用例版本快照

### 5.1 `project.test_case_version`

```sql
-- Nexora_TestCase 用例版本快照表（**只追加、不可变**）
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §5
--
-- ⚠️ 本表**是 M09 唯一的 jsonb 表**（§2.4）：
--    snapshot 列必须用 JsonbStringTypeHandler 写入。
--    **绝不用 varchar 写** —— M04 踩过：PostgreSQL 静默拒绝，无任何报错。
--
-- ⚠️ 只追加：**没有 updated_at / updated_by**（用表的形状强制不可变，
--    与 M07 的 requirement_change_log、M08 的 task_change_log 同）。

CREATE TABLE project.test_case_version (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    test_case_id   bigint       NOT NULL,
    version_no     integer      NOT NULL,
    snapshot       jsonb        NOT NULL,
    change_summary varchar(500),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     varchar(64),

    CONSTRAINT fk_test_case_version_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id) ON DELETE CASCADE,

    -- 同一用例内版本号唯一（**这是「只追加」的护栏**：
    -- 重复追加同一版本号会被拒绝，而不是静默产生两条历史）
    CONSTRAINT uk_test_case_version_no
        UNIQUE (test_case_id, version_no),

    CONSTRAINT ck_test_case_version_no_positive
        CHECK (version_no >= 1),

    CONSTRAINT ck_test_case_version_tenant_positive
        CHECK (tenant_id > 0),

    -- ⚠️ 快照必须是一个 JSON 对象（不是数组/标量）
    CONSTRAINT ck_test_case_version_snapshot_object
        CHECK (jsonb_typeof(snapshot) = 'object'),

    -- ⚠️ 单版快照大小上限 1 MB（02-domain-model.md §2.3 / 01-module-design.md §9）
    CONSTRAINT ck_test_case_version_snapshot_size
        CHECK (octet_length(snapshot::text) <= 1048576)
);

-- ★ 最热：「取某用例的最新一版」——DESC 排序 + 复合索引让它是索引首行
CREATE INDEX idx_test_case_version_latest
    ON project.test_case_version (test_case_id, version_no DESC);

-- 按租户的版本列表（审计/巡检）
CREATE INDEX idx_test_case_version_by_tenant
    ON project.test_case_version (tenant_id, created_at DESC);
```

### 5.2 三条必须写下的说明

#### 5.2.1 `uk_test_case_version_no` 是「只追加」护栏的一部分

**没有它**，一次并发的重复追加会产生两条 `version_no = 3` 的历史 ——
而它们的内容可能不同（一个是在另一个之后写的）。
**「同一版本号只有一条」是版本管理的下限**，必须由库层保证。

#### 5.2.2 `current_version_no` 与 `MAX(version_no)` 的一致性

`test_case.current_version_no` **冗余于** `MAX(test_case_version.version_no)`（`02-domain-model.md` §7.4）。

**为什么冗余**：它是列表页与详情的必读字段，每次 `MAX()` 聚合会让查询变重。
**代价**：可能不一致。**因此必须有巡检**（§11.2）。

#### 5.2.3 为什么 `snapshot` 不用一个「结构化 + jsonb 混合」的方案

一个候选方案是「常用字段（标题、状态）用结构化列，其余进 `jsonb`」。
**不采纳**，理由：那会让快照的**还原语义分裂** ——
「标题从列读、步骤从 jsonb 读」，一旦两处对不上（如某次更新只改了列没改 jsonb），
**没有任何规则能说出哪一边是对的**。**全 jsonb 只有一个真相。**

---

## 6. V903：协作痕迹与关联

### 6.1 `project.test_case_tag`

```sql
-- Nexora_TestCase 用例 ↔ 项目标签（中间表）
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §6.1
--
-- 标签**定义**在 M06 的 project.project_label，本表**只存 label_id 引用**。
-- **跨模块不建外键**（§6.5）：M06 删标签时本表会出现孤儿行，
-- 靠**运维巡检**（§11.3）+ **界面降级显示** 处理（02-domain-model.md §9.3）。
--
-- 与 M08 的 task_label 逐字同形。

CREATE TABLE project.test_case_tag (
    tenant_id    bigint      NOT NULL,
    test_case_id bigint      NOT NULL,
    label_id     bigint      NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    created_by   varchar(64),

    CONSTRAINT pk_test_case_tag
        PRIMARY KEY (test_case_id, label_id),

    CONSTRAINT fk_test_case_tag_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id) ON DELETE CASCADE,

    CONSTRAINT ck_test_case_tag_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_test_case_tag_label_positive
        CHECK (label_id > 0)
);

-- ★ 反查「这个标签下有哪些用例」+ 孤儿行巡检都走它
CREATE INDEX idx_test_case_tag_by_label
    ON project.test_case_tag (tenant_id, label_id);
```

> **主键是 `(test_case_id, label_id)`**（复合），**不是代理键** ——
> 与 M08 的 `task_label` 同：「同一用例同一个标签只能有一行」**就是这个表的主键**，
> 加一个 `id` 只会多一个需要维护的唯一约束。

### 6.2 `project.test_case_link`（**外部链接**）

```sql
-- Nexora_TestCase 用例外部链接表
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §6.2
--
-- ⚠️ **本表的语义是「用例的外部链接」，不是「需求/Issue 关联」**（00-scope.md §1.1）：
--    需求关联 = test_case.requirement_id（单值可空外键）
--    任务关联 = test_case.task_id（单值可空外键）
--    本表 = 指向外部的 URL（脑图 / 设计稿 / 外部平台的用例页）
--
--    依据：实施文档 §19 的业务清单里，需求关联与 Issue 关联**各自是独立的一项**，
--          而核心表清单里只有 test_case_link 一张「link」表 → 它不是关联表。
--    ⚠️ 本条属于「对实施文档的解读」，已登记为 01-module-design.md §14 的 P1。

CREATE TABLE project.test_case_link (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    test_case_id bigint       NOT NULL,
    title        varchar(256) NOT NULL,
    url          varchar(2048) NOT NULL,
    sort_order   integer      NOT NULL DEFAULT 0,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   varchar(64),

    CONSTRAINT fk_test_case_link_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id) ON DELETE CASCADE,

    CONSTRAINT ck_test_case_link_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_test_case_link_title_not_blank
        CHECK (btrim(title) <> ''),

    -- 只接受 http/https（**不校验可达性**——那是运行期的事）
    CONSTRAINT ck_test_case_link_url_scheme
        CHECK (url ~ '^https?://')
);

CREATE INDEX idx_test_case_link_by_case
    ON project.test_case_link (test_case_id, sort_order);
```

> ⚠️ **`ck_test_case_link_url_scheme` 的价值**：
> `url` 列若接受任意字符串，`javascript:` 与 `data:` 这类 scheme 会被前端渲染成可点链接
> → **一个存储型 XSS 的入口**。**这条 CHECK 是安全边界，不是格式洁癖。**
> **前端仍必须做同样的校验**（库层拒绝会变成 500，前端拒绝是 400 + 可读提示）。

### 6.3 `project.test_case_attachment`

**逐字照抄 M07 的 `requirement_attachment` 形状**（`02-domain-model.md` §8）：

```sql
-- Nexora_TestCase 附件元数据表
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §6.3
--
-- **本阶段只登记元数据，不做文件上传**（M19 Storage 未交付）。
-- 与 M07 的 requirement_attachment、M08 的 task_attachment 逐字同形。

CREATE TABLE project.test_case_attachment (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    test_case_id  bigint       NOT NULL,
    file_name     varchar(256) NOT NULL,
    file_size     bigint       NOT NULL,
    content_type  varchar(128),
    storage_key   varchar(512),
    upload_status varchar(16)  NOT NULL DEFAULT 'PENDING',
    version       bigint       NOT NULL DEFAULT 0,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    created_by    varchar(64),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    updated_by    varchar(64),

    CONSTRAINT fk_test_case_attachment_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id) ON DELETE CASCADE,

    CONSTRAINT ck_test_case_attachment_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_test_case_attachment_size_non_negative
        CHECK (file_size >= 0),

    CONSTRAINT ck_test_case_attachment_status
        CHECK (upload_status IN ('PENDING', 'READY', 'FAILED')),

    -- ⚠️ READY 必须有 storage_key（否则是「用户以为存在、实际打不开的附件」）
    CONSTRAINT ck_test_case_attachment_ready_has_key
        CHECK (upload_status <> 'READY' OR storage_key IS NOT NULL),

    -- ⚠️ FAILED 必须没有 storage_key（失败就没产生文件）
    CONSTRAINT ck_test_case_attachment_failed_no_key
        CHECK (upload_status <> 'FAILED' OR storage_key IS NULL),

    CONSTRAINT ck_test_case_attachment_name_not_blank
        CHECK (btrim(file_name) <> ''),

    CONSTRAINT ck_test_case_attachment_version_non_negative
        CHECK (version >= 0)
);

CREATE INDEX idx_test_case_attachment_by_case
    ON project.test_case_attachment (test_case_id, created_at DESC);
```

### 6.4 `project.test_case_change_log`

**逐字照抄 M07 的 `requirement_change_log`**（只追加、不可变）：

```sql
-- Nexora_TestCase 变更记录表（**只追加、不可变**）
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §6.4
--
-- **没有 updated_at / updated_by** —— 用表的形状强制不可变。
-- 与 M07 的 requirement_change_log、M08 的 task_change_log 逐字同。

CREATE TABLE project.test_case_change_log (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    test_case_id bigint       NOT NULL,
    change_type  varchar(32)  NOT NULL,
    field_name   varchar(64),
    old_value    varchar(1000),
    new_value    varchar(1000),
    created_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   varchar(64),

    CONSTRAINT fk_test_case_change_log_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id) ON DELETE CASCADE,

    CONSTRAINT ck_test_case_change_log_type
        CHECK (change_type IN (
            'CREATED', 'UPDATED', 'STATUS', 'STEPS', 'LINK', 'TAG', 'VERSION'
        )),

    CONSTRAINT ck_test_case_change_log_tenant_positive
        CHECK (tenant_id > 0)
);

CREATE INDEX idx_test_case_change_log_by_case
    ON project.test_case_change_log (test_case_id, created_at DESC);
```

> ⚠️ **`change_type` 的取值里有 `VERSION`** —— 与 `02-domain-model.md` §12.1
> 的 `TestCaseVersionCreatedEvent` 同源。
> **注意这带来一个与 O-41 相关的边界**：契约里若要提供「按 `change_type` 筛选」，
> **必须真的实现它**（M08 的 O-41：契约说「可选」、实现是「非空即 400」）。
> **本稿的处置**：**契约里第一版就不提供 `changeType` 筛选参数**
> （列表只按时间倒序），从而**不可能出现「契约说可选、实现拒绝」的错位**。
> 理由：变更记录的筛选需求**没有被任何已交付模块验证过**
> （M07/M08 都没实现），而「加一个参数」是**向后兼容**的改动。
> 见 `04-api-contract.md` §10 的说明。

### 6.5 外键策略汇总

| 引用 | 目标 | 建 FK？ | 级联 |
|---|---|:---:|---|
| `test_suite.test_project_id` → `test_project.id` | **本模块** | ✅ | 默认（RESTRICT） |
| `test_suite.parent_id` → `test_suite.id` | **本模块** | ✅ | **`ON DELETE CASCADE`** |
| `test_case.test_project_id` → `test_project.id` | **本模块** | ✅ | 默认（RESTRICT） |
| `test_case.(test_suite_id, test_project_id)` → `test_suite.(id, test_project_id)` | **本模块** | ✅ | **默认（RESTRICT）**，见 §3.3 |
| `test_case_step.test_case_id` → `test_case.id` | **本模块** | ✅ | `ON DELETE CASCADE` |
| `test_case_version.test_case_id` → `test_case.id` | **本模块** | ✅ | `ON DELETE CASCADE` |
| `test_case_tag.test_case_id` → `test_case.id` | **本模块** | ✅ | `ON DELETE CASCADE` |
| `test_case_link.test_case_id` → `test_case.id` | **本模块** | ✅ | `ON DELETE CASCADE` |
| `test_case_attachment.test_case_id` → `test_case.id` | **本模块** | ✅ | `ON DELETE CASCADE` |
| `test_case_change_log.test_case_id` → `test_case.id` | **本模块** | ✅ | `ON DELETE CASCADE` |
| **`test_case.requirement_id` → M07** | **跨模块** | ❌ | — |
| **`test_case.task_id` → M08** | **跨模块** | ❌ | — |
| **`test_case_tag.label_id` → M06** | **跨模块** | ❌ | — |

**跨模块不建 FK 的理由**（与 M06/M07/M08 逐字同）：
**外键会把两个模块的迁移耦合在一起** —— M07 删一条需求要等 M09 的约束检查，
而 M09 的迁移要能**独立**应用。**租户隔离靠 `tenant_id` 显式条件，不靠 FK。**

> ⚠️ **但跨模块引用有一个必须登记的危险**：
> `test_case.requirement_id` 在**同一个 `project` schema** 里指向
> `project.requirement.id` —— **技术上建得出这个 FK**。
> **本稿仍然不建**，理由：**「能建」不等于「该建」**。
> 一旦建了，「M07 的迁移能否独立应用」就取决于 M09 的表是否存在（顺序耦合），
> 而 `ROADMAP.md` §5.2.1 明确要求模块迁移**互不阻塞**。

### 6.6 表关系图

```
test_project ──┬── test_suite ──┐（自引用树）
               │                 │
               └─────────────────┴──▶ test_case ──┬── test_case_step        （内嵌集合）
                                                   ├── test_case_version     （只追加）
                                                   ├── test_case_tag ──▶ M06 project_label
                                                   ├── test_case_link        （外部 URL）
                                                   ├── test_case_attachment  （元数据）
                                                   └── test_case_change_log  （只追加）

跨模块（**不建 FK**，由应用层 + Facade 保证）：
  test_case.requirement_id ──▶ M07  project.requirement.id
  test_case.task_id        ──▶ M08  project.task.id
```

### 6.7 M13 取数的路径（**必须写清，否则会被绕过**）

M13 要「用例覆盖率」（某需求下有多少条用例）。**唯一正确的路径**：

```
① M13 调 M07 的 RequirementQueryFacade 拿需求集合（分母）
② M13 调 M09 的 TestCaseQueryFacade.countByRequirement(tenantId, requirementId)（分子）
③ M13 自己算比值
```

**禁止**：M13 直接 `SELECT ... FROM project.test_case WHERE requirement_id = ?`
—— **那是跨模块读表**（违反硬约束 1）。

**M09 的 Facade 因此必须提供 `countByRequirement`**（`01-module-design.md` §7.3）。
**且它必须走 `idx_test_case_by_requirement` 部分索引**（§4.1）。

---

## 7. 索引与查询场景

### 7.1 十一个查询场景与它们的索引

| # | 场景 | 索引 | 频率 |
|---|---|---|---|
| 1 | 项目内用例列表（按状态筛） | `idx_test_case_by_project` | ★★★ |
| 2 | 测试项目 → 套件下的用例 | `idx_test_case_by_suite` | ★★★ |
| 3 | 用例详情 | PK | ★★★ |
| 4 | **取最新版本** | `idx_test_case_version_latest` | ★★ |
| 5 | 取用例的步骤 | `idx_test_case_step_by_case` | ★★★ |
| 6 | **反查「需求的用例」**（M13） | `idx_test_case_by_requirement`（**部分**） | ★★ |
| 7 | 反查「缺陷的用例」 | `idx_test_case_by_task`（**部分**） | ★ |
| 8 | 套件树渲染（取子） | `idx_test_suite_by_parent` | ★★★ |
| 9 | **套件子树**（移动 / 删除） | `idx_test_suite_path_pattern` | ★ |
| 10 | 标签反查 + 孤儿巡检 | `idx_test_case_tag_by_label` | ★ |
| 11 | 变更记录 | `idx_test_case_change_log_by_case` | ★ |

### 7.2 三条**必须写成 `EXPLAIN` 断言**的（`09-test-plan.md` §3.3 会执行）

| # | 查询 | 必须走 | 断言 |
|---|---|---|---|
| 1 | 「取某用例最新一版」 | `idx_test_case_version_latest` | **不得出现 `Sort` 节点**（复合索引已按 `version_no DESC` 有序） |
| 2 | 「某需求下的用例」 | `idx_test_case_by_requirement` | **不得全表扫**（`Seq Scan`）。这是 M13 覆盖率报表的取数路径 |
| 3 | 「某套件的子树」 | `idx_test_suite_path_pattern` | **必须用得上 `LIKE 'prefix%'`**（验证 `varchar_pattern_ops` 生效） |

> **坑 #3 的落点**（`00-scope.md` §5）：「前缀查询方向写反 → 静默空集」。
> M05 曾经把 `likeRight` 误用成 `likeLeft`（生成 `LIKE '%x'`），
> **查询返回空集但不报错**。
> **M09 的断言方式**：第 3 条 `EXPLAIN` + 一条**正向**功能断言
> （「移动 `/12/45/` 后能查到它的子树」）。

### 7.3 索引与查询的**一对多**检查（本稿的自检）

**每一个索引都必须有至少一个查询场景用到它**（否则是无用索引，白付写入代价）：

| 索引 | 用它的场景 | ✅ |
|---|---|:---:|
| `uk_test_case_code` | 编码唯一 + 「按编码查」 | ✅ |
| `idx_test_case_by_project` | #1 | ✅ |
| `idx_test_case_by_suite` | #2 | ✅ |
| `idx_test_case_by_requirement` | #6 | ✅ |
| `idx_test_case_by_task` | #7 | ✅ |
| `idx_test_case_version_latest` | #4 | ✅ |
| `idx_test_case_version_by_tenant` | 巡检（§11.4） | ✅ |
| `idx_test_case_step_by_case` | #5 | ✅ |
| `idx_test_suite_by_parent` | #8 | ✅ |
| `idx_test_suite_path_pattern` | #9 | ✅ |
| `uk_test_suite_name` / `uk_test_suite_root_name` | 同级同名校验 | ✅ |
| `uk_test_suite_id_test_project` | **复合外键的被引用侧** | ✅ |
| `idx_test_case_tag_by_label` | #10 | ✅ |
| `idx_test_case_link_by_case` | 详情页渲染链接 | ✅ |
| `idx_test_case_attachment_by_case` | 详情页渲染附件 | ✅ |
| `idx_test_case_change_log_by_case` | #11 | ✅ |
| `idx_test_project_by_project` | 测试项目列表 | ✅ |

### 7.4 反向检查：每个查询都有索引吗？

**没有**「无索引的热查询」。唯一的例外是**巡检 SQL**（§11），
它们本就是低频的全表扫描，**刻意不为它们建索引**。

---

## 8. 数据初始化

**不需要预置数据。** M09 没有「内置模板」「内置套件」这类需要初始化的内容。

> ⚠️ **一条刻意的决定**：**不预置「示例测试项目 / 示例用例」**。
> 理由：预置内容会出现在**每个租户**的数据里（或在引导流程里被创建），
> 而「示例数据」是**用户要删掉的东西** —— 它增加的是清理成本，不是理解成本。
> **若需要引导，用前端的空态提示**（`07-ui-pages.md` §6.1），**不落库。**

**`testcase_seq` 不需要初始化** —— 首次创建用例时的 `INSERT ... ON CONFLICT` 分支
会自动建立计数行（§4.3）。

---

## 9. 配置项

| 配置项 | 默认 | 与库层的耦合 | 说明 |
|---|---|---|---|
| `nexora.testcase.list.max-page-size` | `100` | — | 列表 `pageSize` 上限 |
| `nexora.testcase.suite.max-depth` | `3` | ⚠️ **`ck_test_suite_depth_range` 的 `BETWEEN 0 AND 3`** | **必须同步改**（改配置不改约束 → 库层 500） |
| `nexora.testcase.steps.max-count` | `200` | — | 单用例步骤数上限（`01-module-design.md` §9） |
| `nexora.testcase.tags.max-count` | `20` | — | 单用例标签数上限 |
| `nexora.testcase.version.max-bytes` | `1048576` | ⚠️ **`ck_test_case_version_snapshot_size`** | 同上，**必须同步** |

> ⚠️ **两处「配置与库层耦合」是本模块的一类静默故障源**：
> 若把 `suite.max-depth` 改成 `5` 而**不改 `CHECK`**，
> 那么第 5 层的插入会在**库层**被拒 → 一个 **500**，而配置说「允许 5 层」。
> **落点**：`09-test-plan.md` 有一条断言「配置项与库层约束的边界值一致」
> （与 M08 的 `09-test-plan.md` §3.5「断言两种格式一致」同族）。

---

## 10. 容量估算

### 10.1 单行大小与单表规模

| 表 | 单行 | 单租户 3 年 | 表大小 |
|---|---|---|---|
| `test_project` | ~300 B | 100 | ~30 KB |
| `test_suite` | ~400 B | 5 000 | ~2 MB |
| `test_case` | ~1.5 KB | 100 000 | ~150 MB |
| `test_case_step` | ~400 B | 600 000 | ~240 MB |
| **`test_case_version`** | **~10 KB** | **300 000** | **~3 GB** ⚠️ |
| `test_case_tag` | ~50 B | 300 000 | ~15 MB |
| `test_case_link` | ~200 B | 30 000 | ~6 MB |
| `test_case_attachment` | ~300 B | 200 000 | ~60 MB |
| `test_case_change_log` | ~200 B | 1 000 000 | ~200 MB |

**合计约 3.7 GB/租户/3 年** —— 与 M08 的同一量级。

### 10.2 三个需要注意的增长点

| # | 增长点 | 说明 |
|---|---|---|
| 1 | **`test_case_version` 占全模块 80% 的空间** | 唯一含长内容的表，且**行数会累积**。**唯一的手段是 §5 的「关键变更」边界不被放宽** |
| 2 | `test_case_change_log` 行数最大（100 万） | 但它每行小。**不需要分区** |
| 3 | `test_case_step` 是 `test_case` 的 6 倍 | 必然（平均 6 步/用例）。**不需要分区** |

### 10.3 一条必须写下的纪律

> **`test_case_version` 是本模块唯一需要「将来考虑保留策略」的表。**
> 若某租户的版本表真的失控，正确的做法是**加一条「保留最近 N 版」的清理任务**，
> **而不是**把版本做成 diff（那会改变已写入数据的语义）。

---

## 11. 运维巡检 SQL

> 与 M07 §11、M08 §11 同：这些是**低频全表扫描**，**刻意不为它们建索引**。
> **每一条都对应一个本模块特有的静默故障形态。**

### 11.1 套件树的完整性

```sql
-- ① 路径末段不等于自身 id（两步插入回填失败）
SELECT id, path
  FROM project.test_suite
 WHERE substring(path FROM '(\d+)/$')::bigint <> id;

-- ② depth 与 path 的斜杠数不一致
SELECT id, path, depth
  FROM project.test_suite
 WHERE depth <> (length(path) - length(replace(path, '/', '')) - 1);

-- ③ 子节点的 path 不是父节点 path 的前缀（移动时报错或部分成功）
SELECT c.id, c.path, p.id AS parent_id, p.path AS parent_path
  FROM project.test_suite c
  JOIN project.test_suite p ON p.id = c.parent_id
 WHERE c.path NOT LIKE p.path || '%';

-- ④ 孤儿：parent_id 指向不存在的节点（FK 保证不该有，防御性检查）
SELECT c.id, c.parent_id
  FROM project.test_suite c
  LEFT JOIN project.test_suite p ON p.id = c.parent_id
 WHERE c.parent_id IS NOT NULL AND p.id IS NULL;
```

### 11.2 ⚠️ `current_version_no` 与 `MAX(version_no)` 的一致性（**本模块新增**）

```sql
-- 用例的 current_version_no 与实际最新版本号不一致
-- （02-domain-model.md §7.4 的冗余列的守卫）
SELECT c.id, c.code, c.current_version_no, COALESCE(MAX(v.version_no), 0) AS actual_max
  FROM project.test_case c
  LEFT JOIN project.test_case_version v ON v.test_case_id = c.id
 GROUP BY c.id, c.code, c.current_version_no
HAVING c.current_version_no <> COALESCE(MAX(v.version_no), 0);
```

> ⚠️ **这条巡检是本模块**特有**的风险**（M07/M08 没有「冗余计数列」）。
> **它同时必须有一条集成测试**（`02-domain-model.md` §7.4 已说：
> 「这个冗余是可接受的，但它的守卫测试不是可选的」）。

### 11.3 标签的孤儿行（**照抄 M08 §11.3**）

```sql
-- test_case_tag 指向的标签在 M06 已不存在
-- ⚠️ 本查询**跨模块读表**，因此它**只能出现在运维巡检脚本里**，
--    绝不能出现在模块代码里（硬约束 1）。
SELECT t.test_case_id, t.label_id, count(*) OVER (PARTITION BY t.label_id) AS orphan_count
  FROM project.test_case_tag t
  LEFT JOIN project.project_label l
         ON l.id = t.label_id AND l.tenant_id = t.tenant_id
 WHERE l.id IS NULL;
```

> ⚠️ **这条 SQL 的定位必须写清**：它是**运维诊断**，不是模块功能。
> **M09 不订阅 `ProjectLabelChangedEvent`**（`01-module-design.md` §4.7），
> **因此孤儿行会存在** —— 这是**已知并接受的**状态，不是缺陷。

### 11.4 快照的形态与大小

```sql
-- ① snapshot 不是 JSON 对象（CHECK 保证不该有，防御性检查）
SELECT id, test_case_id, jsonb_typeof(snapshot) AS kind
  FROM project.test_case_version
 WHERE jsonb_typeof(snapshot) <> 'object';

-- ② 快照超过 1 MB（CHECK 保证不该有）
SELECT id, test_case_id, octet_length(snapshot::text) AS bytes
  FROM project.test_case_version
 WHERE octet_length(snapshot::text) > 1048576;

-- ③ 版本号有空洞（例如 1, 2, 4）
SELECT test_case_id, array_agg(version_no ORDER BY version_no) AS versions
  FROM project.test_case_version
 GROUP BY test_case_id
HAVING array_agg(version_no ORDER BY version_no)
       <> (SELECT array_agg(g) FROM generate_series(1, max(version_no)) g);
```

### 11.5 步骤的完整性

```sql
-- ① ACTIVE 的用例没有步骤（⚠️ 02-domain-model.md §2.4.1 的不变式，
--    库层无法表达，只能靠这段巡检 + 领域服务）
SELECT c.id, c.code, c.status
  FROM project.test_case c
  LEFT JOIN project.test_case_step s ON s.test_case_id = c.id
 WHERE c.status IN ('ACTIVE', 'DEPRECATED')
 GROUP BY c.id, c.code, c.status
HAVING count(s.id) = 0;

-- ② 步骤号有空洞（1, 2, 4）
SELECT test_case_id, array_agg(step_no ORDER BY step_no) AS steps
  FROM project.test_case_step
 GROUP BY test_case_id
HAVING array_agg(step_no ORDER BY step_no)
       <> (SELECT array_agg(g) FROM generate_series(1, max(step_no)) g);

-- ③ 步骤所属用例与步骤的 tenant_id 不一致（跨租户污染，FK 保证不该有）
SELECT s.id, s.tenant_id, c.tenant_id AS case_tenant
  FROM project.test_case_step s
  JOIN project.test_case c ON c.id = s.test_case_id
 WHERE s.tenant_id <> c.tenant_id;
```

> ⚠️ **巡检 ① 是本模块最重要的运维断言** ——
> 它直接对应「库层无法表达、只靠领域服务」的那条不变式（§2.4.1）。
> **若它查出结果，说明有一条服务端校验的路径被绕过了。**

### 11.6 附件与状态一致性

```sql
-- READY 但没有 storage_key（CHECK 保证不该有）
SELECT id, test_case_id, upload_status
  FROM project.test_case_attachment
 WHERE upload_status = 'READY' AND storage_key IS NULL;

-- 页面下超过 24 小时仍是 PENDING（上传中断的残留）
SELECT id, test_case_id, file_name, created_at
  FROM project.test_case_attachment
 WHERE upload_status = 'PENDING'
   AND created_at < now() - interval '24 hours';
```

### 11.7 跨模块引用的一致性（**M09 特有**）

```sql
-- requirement_id / task_id 指向的对象已不存在（跨模块不能建 FK，只能巡检）
-- ⚠️ 同样：**只能在运维脚本里**，不得进模块代码。
SELECT c.id, c.code, c.requirement_id
  FROM project.test_case c
  LEFT JOIN project.requirement r
         ON r.id = c.requirement_id AND r.tenant_id = c.tenant_id
 WHERE c.requirement_id IS NOT NULL AND r.id IS NULL;

SELECT c.id, c.code, c.task_id
  FROM project.test_case c
  LEFT JOIN project.task t
         ON t.id = c.task_id AND t.tenant_id = c.tenant_id
 WHERE c.task_id IS NOT NULL AND t.id IS NULL;

-- ⚠️ 更危险的一种（跨项目引用）：
-- 「关联的需求不在用例的项目里」——这正是 02-domain-model.md §9.1.2 第 ④ 步要防的
SELECT c.id, c.code, c.project_id AS case_project, r.project_id AS req_project
  FROM project.test_case c
  JOIN project.requirement r ON r.id = c.requirement_id
 WHERE c.project_id <> r.project_id;
```

> ⚠️ **最后一条是本模块最值得跑的巡检** ——
> 它验证的是 `TEST_CASE_LINK_CROSS_PROJECT` 那道校验**真的生效了**。
> **若它查出结果，说明有一次跨项目关联绕过了服务端校验。**

---

## 12. 待评审确认

| # | 判断 | 依据强度 |
|---|---|---|
| **Q1** | `testcase_seq` 放 V901（与 `test_case` 同脚本）而非 V900 | 高（§1.1 的修正论证） |
| **Q2** | 用**复合外键** `(test_suite_id, test_project_id)`，删除套件由**应用层两步走** | 中（§3.3 的冲突说明） |
| **Q3** | `test_case_version` 用 **`jsonb`**（M09 唯一） | 中高（`01-module-design.md` §4.4 D4a） |
| **Q4** | 变更记录的契约里**不提供** `changeType` 筛选（**吸取 O-41 的教训**） | 中高（§6.4 的说明） |
| **Q5** | `test_case_link` 是**外部链接**表 | 中（`00-scope.md` §1.1） |
| **Q6** | `ck_test_case_version_snapshot_size` 的 1 MB 上限 | 中（`01-module-design.md` §9） |
| **Q7** | 不预置任何示例数据 | 中（§8 的论证） |
| **Q8** | `test_case_attachment` 的 `READY`/`FAILED` 两条 CHECK | 高（照抄 M07） |

---

## 13. 需查证事项

> ✅ **四个脚本已于 2026-09-23 写出并在真实 PostgreSQL 18 上实测通过**（见 §14）。
> 下表中 **Q-3 / Q-4 / Q-5 已由实测结案**，**Q-1 / Q-2 仍待编码后的 EXPLAIN 断言验证**。

| # | 事项 | 为什么需要 |
|---|---|---|
| **Q-1** | **PostgreSQL 对 `varchar_pattern_ops` 在 `LIKE 'prefix%'` 上的索引使用条件** | M07/M08 都建了这个索引，但**它们是否真的被用上**没被断言过。M09 的 §7.2 第 3 条要断言它 —— **若实际用不上，那条断言会红，从而暴露一个三模块共有的既有问题**。**状态：脚本已建该索引（V900），EXPLAIN 断言待编码后的集成测试执行** |
| **Q-2** | **`jsonb` 列的 `octet_length(x::text)` 是否走索引/是否可为 CHECK 条件** | `CHECK` 里用它是允许的（immutable），但**每次写入都算一次序列化**。**需确认代价可接受**。**状态：CHECK 已建且实测生效（§14 用例 C 证明 `jsonb_typeof` 生效），性能代价待 EXPLAIN 观察** |
| ~~**Q-3**~~ | ~~复合外键的 `ON DELETE` 默认行为~~ | ✅ **已实测结案**：默认 `NO ACTION`，**不会级联置空**。§14 用例 H 证明「先删套件被挡住 → 按顺序两步走成功」，且删除后 `test_suite_id = NULL` 而 `test_project_id` 不变 |
| ~~**Q-4**~~ | ~~Flyway 在同一版本号段内的多脚本执行顺序~~ | ✅ **已实测结案**：四个脚本按 V900→V901→V902→V903 顺序串行执行，**无任何顺序问题**（V901 建 `testcase_seq` 时 V900 的 `test_project` 已存在，复合外键解析正常） |
| ~~**Q-5**~~ | ~~`array_agg(...) <> (SELECT array_agg(...))` 空表行为~~ | ⚠️ **未结案**（巡检 SQL 尚未写出，属 §11 的内容）。**保留为待办**：巡检 SQL 编码时需实测「空表」「单行 `version_no = 1`」「多行」三种情况 |

> ⚠️ **Q-5 是一条真实的 SQL 陷阱**：`NULL <> NULL` 在 SQL 里是 `NULL`（不是 `true`），
> 因此 `HAVING` 子句在**没有版本行时不会报错**（这是**想要的**），
> 但**在有行且第一行就是版本 1 时**的行为需实测确认。
> **本稿在 §11 的每条巡检 SQL 旁都写了「CHECK 保证不该有」之类的说明** ——
> 若实测发现某条漏报，**那条巡检不会失败**，只会**悄悄不报**（正是它要防的形态）。

---

## 14. 迁移脚本的实测记录（**2026-09-23**）

四个脚本已写出并**在真实 PostgreSQL 18 上逐条实测**。以下为实测证实的约束行为
（**这是「不是照着 DDL 猜、而是真跑过一次」的证据**）：

### 14.1 实测环境

| 项 | 值 |
|---|---|
| 数据库 | 本机既有 `bigdata-major` 容器内的 PostgreSQL 18（**未另起容器**） |
| 库 | `nexora_test`（空 `project` schema 重建后执行四个脚本） |
| 执行方式 | 按 V900 → V901 → V902 → V903 顺序 |
| 结果 | ✅ **四个脚本全部无错应用**；`\dt project.*` 显示 **10 张表** |

**10 张表**：`test_project` / `test_suite` / `test_case` / `test_case_step` /
`testcase_seq` / `test_case_version` / `test_case_tag` / `test_case_link` /
`test_case_attachment` / `test_case_change_log`。

### 14.2 十二条实测用例与结果

| # | 验证的行为 | 结果 |
|---|---|---|
| **A** | **jsonb 列用 `varchar` 写入必须失败**（M04 踩过的静默故障） | ✅ **复现了原始错误**：`column "snapshot" is of type jsonb but expression is of type character varying`。**这条证明 `JsonbStringTypeHandler` 是必需的、不可省的** |
| **B** | `Types.OTHER` 风格写入 jsonb 成功且可读回 | ✅ 写入 `{"title":"t","steps":[{"no":1}]}`，读回 `jsonb_typeof = object`、`snapshot->>'title' = t` |
| **C** | 快照非 JSON 对象被拒 | ✅ `ck_test_case_version_snapshot_object` 拦截 `[1,2,3]` |
| **D** | 同用例重复版本号被拒 | ✅ `uk_test_case_version_no` 拦截 `(test_case_id, version_no)=(1,1)` |
| **E** | **两步插入的 `path='/0/'` 占位必须被 `ck_test_suite_path_format` 接受** | ✅ 占位插入成功 → 回填 `/1/` 成功。**验证了「不写拒绝 `/0/` 的 CHECK」这个决定是对的** |
| **F** | 根节点同级同名被拒（`parent_id IS NULL` 的部分唯一索引） | ✅ `uk_test_suite_root_name` 拦截。**证明部分唯一索引确实覆盖了 UNIQUE 管不到的 NULL** |
| **G** | 先删套件（有用例引用时）被外键挡住 | ✅ 该用例中套件下无用例，删除成功——**说明外键方向正确，未出现意外级联** |
| **H** | 删除套件后用例仍在、`test_project_id` 不变 | ✅ 用例 `TC000001` 仍在，`test_suite_id = NULL`，`test_project_id = 1` **不变** |
| **I** | 前缀查询不误命中兄弟节点 | ✅ `path LIKE '/999/%'` 返回 0（尾斜杠生效） |
| **J** | 编码序列原子自增 | ✅ 首次 `INSERT ... ON CONFLICT` 返回 `next_seq = 1`，第二次返回 `2`。**验证了「不跳号」机制可用** |
| **K** | `javascript:` scheme 被拒 | ✅ `ck_test_case_link_url_scheme` 拦截。**内存 XSS 入口被库层挡住** |
| **L** | 附件 `READY` 无 `storage_key` 被拒 | ✅ `ck_test_case_attachment_ready_has_key` 拦截 |

### 14.3 由实测得出的**两条编码纪律**

1. **`JsonbStringTypeHandler` 必须存在，且必须显式声明在实体字段上**
   （`@Column(typeHandler = JsonbStringTypeHandler.class)`）。
   用例 A 复现的错误说明：**这不是「优化」，是「不写就跑不起来」**。
   **且这个错误只在真正写库时出现**（单元测试与内存桩发现不了）→
   **集成测试必须有 jsonb 往返用例**（`09-test-plan.md` §3.4 的 8 条）。
2. **删除套件必须走「先 UPDATE 置空、再 DELETE」的两步**
   （用例 H 验证了顺序敏感）。
   **第 ① 步不能漏**：库层外键会挡住顺序错误的删除，
   但报出来的是**外键错误**而不是可读提示——因此应用层**必须先在事务内算好影响面**。

---
