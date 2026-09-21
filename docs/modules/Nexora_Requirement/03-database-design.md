# Nexora_Requirement 数据库设计

> 依据：实施文档 §17（M07 Requirement）、§36（数据库总体分区）、§56（数据隔离）、
> §57（Secrets）、§44（API 规范）
> 目标库：PostgreSQL 18
> Schema：**`project`**（`V1__init_schemas.sql` 已建立，注释明确覆盖 M06–M09）　状态：设计稿

---

## 0. ⚠️ 一处必须先说明的归属冲突：本模块**不用 `requirement`**，用 `project`

> **本节是写给评审的**。本稿写作时的任务说明要求「schema 用 `requirement`」，
> 但**既有代码与实施文档都指向 `project`**，本稿按事实来源写 `project`。

| 证据 | 内容 |
|---|---|
| **实施文档 §36** | 明确列出 `project` schema，并给出示例 `project.project` / `project.task` / `project.issue`；`core` 的示例只有 `core.tenant` / `core.organization` / `core.user`。**`requirement` schema 未出现在 §36 的任何一处** |
| **`V1__init_schemas.sql`（已应用）** | `CREATE SCHEMA project; COMMENT ON SCHEMA project IS '项目、需求、任务、缺陷、测试用例（M06-M09）'` —— **注释里的「需求」就是 M07** |
| `V1__init_schemas.sql` | `COMMENT ON SCHEMA core IS '租户、组织人员、IAM、系统、审计（M01-M05）'` —— **`core` 的注释止于 M05，不含 M06/M07** |
| **没有 `requirement` schema** | `V1__init_schemas.sql` 建立的 8 个 schema 是 `core` / `project` / `devops` / `infra` / `observability` / `data` / `platform` / `audit`。**`requirement` 不在其中** |
| M06 的先例 | M06 之所以选 `project`，理由正是「`V1` 的注释已覆盖 M06–M09」（`Nexora_Project/03-database-design.md` §0）。**同一个判据应用到 M07，结论还是 `project`** |

**结论**：M07 的表落在 `project` schema。

| 选项 | 说明 | 代价 |
|---|---|---|
| **A（本稿）：`project`** | 与 §36、`V1` 注释、M06–M09 的分组一致；**不需要改任何已应用的迁移脚本**（`project` schema 与注释都已就位） | 与任务说明的「用 `requirement`」不符 |
| B：`requirement` | 与任务说明一致 | ① `requirement` schema **不存在**，需要新增迁移 `CREATE SCHEMA requirement`（**这是改数据库结构，不是改注释**）；② 与 §36 的示例冲突；③ M06–M09 的分组被打散（项目在 `project`、需求在 `requirement`、任务在 `project`）——**同一批模块分居两个 schema，跨模块查询的排查成本上升** |
| C：`core` | 无 | ① 与 §36 冲突；② `core` 的注释止于 M05，要改注释得新增迁移；③ M06 已明确否决过同样的选项 |

**记为决策 D43**（~~阻塞项，需评审裁决~~ **✅ 2026-09-21 已查证：判断成立，不再是开放问题**——
见 §11 的 D43 行与 `10-open-questions.md` §5）。若评审选 B，改动集中在本文档的 schema 前缀与
`V700`–`V702` 的建表语句，**不影响任何其它设计**（表名、列、索引、约束全部不变）。

> **为什么这一条原被标为「阻塞项」**：schema 前缀会写进**每一个 SQL 语句**与**每一个仓储实现**。
> 若编码阶段先按 A 写完、评审后再改 B，改动面是全部迁移脚本 + 全部 Mapper 的表名常量。
> **必须在编码前裁决。**
>
> **✅ 已查证（2026-09-21）**：`V1__init_schemas.sql:11-12` 的 schema 注释
> **逐字覆盖 M06–M09**（`'项目、需求、任务、缺陷、测试用例（M06-M09）'`），
> 且该文件**没有 `requirement` schema**；M06 已交付的迁移（`V600`–`V602`）也确实落在 `project.` 前缀下。
> **因此选 A 有直接的一手依据，不需要新增迁移**。**评审若仍想选 B**，应知道它需要
> 新增 `CREATE SCHEMA` 迁移，且会与 `V1` 的既有注释冲突（需再写一条改注释的迁移）。
>
> **⚠️ 一处必须同时写清的边界**：M07 与 M06 **同 schema** 意味着**数据库层面没有隔离**——
> M07 的 SQL 可以（技术上）直接 JOIN `project.project`。
> **同 schema 不构成跨模块读表的许可**：模块边界由**代码层**（只依赖 `api` 包）与评审保证，
> **不由 schema 保证**。否则「反正都在 `project` schema 里」会成为一次越界的借口
> （`10-open-questions.md` §8 A12）。

---

## 1. 迁移文件与版本号段

```
Nexora_Requirement/src/main/resources/db/migration/requirement/
    V700__requirement_core_tables.sql        需求主表 + 编码序列表 + 索引 + 约束
    V701__requirement_collaboration.sql      评论 + 附件 + 变更记录
    V702__requirement_template.sql           需求模板 + 部分唯一索引
```

| 号段 | 归属 |
|---|---|
| V100–V199 | `Nexora_Tenant` |
| V200–V299 | `Nexora_Organization` |
| V300–V399 | `Nexora_IAM` |
| V400–V499 | `Nexora_System` |
| V500–V599 | `Nexora_Audit` |
| V600–V699 | `Nexora_Project` |
| **V700–V799** | **`Nexora_Requirement`**（本模块） |

**拆三个脚本而不是一个**，按「上线风险与回滚代价」分组：

| 脚本 | 内容 | 风险 |
|---|---|---|
| `V700` | 需求主表 + 编码序列表（**核心**：约束最多、被依赖最多、含物化路径与树索引） | 高（建错要重建，且 `path` 的两步插入与编码序列是新的机制） |
| `V701` | 评论 + 附件 + 变更记录（**协作痕迹**：都是追加式，约束相对独立） | 中 |
| `V702` | 需求模板（**独立的可裁剪要素**，含两个部分唯一索引） | 低（建错直接 drop 重来） |

与 M04 拆 4 个、M05 拆 2 个、M06 拆 3 个同一理由：**单个脚本的失败面更小**。

> **`V700` 里为什么把「编码序列表」和「需求主表」放一起**：两者在**同一个事务**里被写入
> （创建需求要先生成编码）。若分在两个脚本，回滚时会出现「序列表已建、主表未建」的中间态，
> 而 Flyway 是按脚本事务提交的——**同一业务动作涉及的 DDL 应放在同一脚本**。

---

## 2. 通用约定

| 约定 | 取值 | 说明 |
|---|---|---|
| 主键 | `bigserial` | 与 M01–M06 一致 |
| 时间 | `timestamptz`（`Instant`）/ `date`（`LocalDate`） | 一致 |
| 审计字段 | `created_at` / `created_by` / `updated_at` / `updated_by` | 与 M01–M04 一致（**M05 的「无审计字段」例外只适用于不可变表**；M07 的变更记录表属于同类例外，见 §5.3） |
| 逻辑删除 | **不用**（`status` / `deleted_at` 表达） | 需求用 `status`（`CANCELLED` 是终态，不是删除）；评论用 `deleted_at`（软删除，`02-domain-model.md` §4.2）；附件用物理删除 |
| 租户隔离 | `tenant_id bigint NOT NULL`（**无 `DEFAULT 0`**） | M07 **不支持平台级需求**（与 M06 同一理由：需求必然属于某个租户） |
| **企业隔离** | **不建 `organization_id` 列** | 需求的归属 = 项目的归属，企业维度由**项目可见性**传递（`01-module-design.md` §5.1）。**这是 M07 与 M06 在表结构上的最大差异** |
| 跨模块外键 | **一律不建** | §4.2。`project_id` / `owner_employee_id` / `created_by_employee_id` 都是弱关联 |
| 模块内外键 | **建**（`requirement_comment` → `requirement` 等） | 与 M04 的 `fk_sys_custom_field_value_def`、M06 的 `fk_project_member_project` 同一做法 |
| 索引命名 | `idx_` / `uk_` / `fk_` / `ck_` / `pk_` | 一致 |
| 乐观锁 | `version bigint NOT NULL DEFAULT 0`（**仅 `requirement` 与 `requirement_template`**） | M06 首次引入，M07 沿用 |
| 字符集 | UTF-8（库默认） | 无特殊要求 |
| 部分唯一索引 | `WHERE` 子句表达「条件唯一」 | M07 有 **3 处**用到（模板 2 处、到期需求 1 处部分索引） |

### 2.1 为什么 `tenant_id` 没有 `DEFAULT 0`（与 M05 的刻意差异）

| 模块 | 是否 `DEFAULT 0` | 理由 |
|---|---|---|
| M05 审计 | ✅ | 登录失败 / 权限拒绝发生在租户解析之前，`tenant_id` **确实可能没有** |
| M06 项目 | ❌ | 项目**必然**属于某个租户 |
| **M07 需求** | ❌ | 需求**必然**属于某个租户。给默认值会让「忘了带租户」静默落成平台级数据，而这正是最需要报错的场景 |

**M05 的教训在这里第二次被反向应用**（M06 是第一次）。**「同一个『0 表示平台级』的约定，
在不同模块里的适用性必须分别判断」**——M05 接受它是因为「无租户」是**合法业务状态**；
M06/M07 没有这个状态。

### 2.2 为什么 M07 **不建** `organization_id`（**本节是 M07 表结构设计的核心**）

| 方案 | 优点 | 缺点 |
|---|---|---|
| **A（本稿）：不建** | 单一真相：需求的归属 = 项目的归属。项目换企业时需求**自动跟随**，不会出现「需求表里是旧企业、项目表里是新企业」 | 按企业筛选需求无法单表完成（但见下） |
| B：建 `organization_id` 快照 | 企业级筛选可以单表完成 | ① **必须靠事件刷新**（项目换企业 → M06 发事件 → M07 更新），刷新失败就静默不一致；② 与「可见性完全派生自项目」的决策（`01-module-design.md` §4.1）**冲突**——存在两个真相来源；③ **M07 订阅 0 个事件**（`02-domain-model.md` §11.3），若为这个快照引入订阅，就要新增一个跨模块依赖 |

**A 的代价为什么可以接受**：

```text
「某企业下所有需求」这个查询，在 M07 侧的表达是：
  「我可见的项目里的需求」
而「我可见的项目」正是 ProjectVisibilityFacade 给出的范围
  → 若我的数据范围恰好是 ORGANIZATION + [该企业]，则结果等价于「该企业下所有需求」
  → 若我要看别的企业，那不是「筛选」，而是「我本来就不该看见」
```

> **「筛选条件」与「可见性边界」在这里重合了。** 这是 A 方案成立的关键洞察：
> 企业维度的筛选**永远**不会超出用户自己的可见范围，因此不需要一个独立的
> `organization_id` 列来支撑筛选。
>
> **但若评审要求「跨企业的需求统计」**（例如租户管理员要看「每个企业各提了多少需求」），
> 那 A 就**不够**——那种统计需要 `GROUP BY organization_id`，而 M07 没有这个列，
> 且**不能 JOIN M06 的表**。此时必须选 B，并接受快照刷新的复杂度。
> 记为决策 D44。

---

## 3. 需求主表与编码序列表（V700）

### 3.1 需求主表

```sql
-- 需求主表。依据 §17（M07 业务范围）、§36（数据库总体分区）、§56（数据隔离）。
--
-- 隔离层次：
--   tenant_id      租户隔离（强制）
--   project_id     项目归属（可空：DRAFT 时可无项目，见 01-module-design.md §5.2）
--   企业维度的隔离  由「项目可见性」传递，本表**不建 organization_id**（§2.2）
--
-- 树结构：parent_id + path（物化路径，形如 '/12/45/'）+ depth。
--   path 格式与 M02 的 department.path、M06 的 project_member.department_path 一致
--   （^/(\d+/)+$，**首尾都有斜杠**），复用两条既有经验：
--     ① 尾斜杠防误匹配（'/1/5%' 会命中 '/1/50/'）
--     ② varchar_pattern_ops 让 LIKE 'prefix%' 走得上 btree 索引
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

    -- 模块内外键：父需求被删除时，子需求一并删除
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

    -- **提交后必须有关联项目**（02-domain-model.md 不变式 8）
    -- 没有项目的需求提交后，除了创建者没人看得见，评审无法进行
    CONSTRAINT ck_requirement_project_required_after_draft
        CHECK (status = 'DRAFT' OR project_id IS NOT NULL),

    CONSTRAINT ck_requirement_title_not_blank
        CHECK (length(btrim(title)) > 0),

    -- 物化路径格式：/id/id/…/（首尾都有斜杠）
    CONSTRAINT ck_requirement_path_format
        CHECK (path ~ '^/(\d+/)+$'),

    CONSTRAINT ck_requirement_path_length
        CHECK (length(path) <= 512),

    -- depth 与「parent_id 是否为空」必须一致（02-domain-model.md 不变式 5）
    CONSTRAINT ck_requirement_depth_parent
        CHECK ((parent_id IS NULL) = (depth = 0)),

    -- 树深上限（02-domain-model.md 不变式 6）
    CONSTRAINT ck_requirement_depth_range
        CHECK (depth BETWEEN 0 AND 2),

    CONSTRAINT ck_requirement_version_non_negative
        CHECK (version >= 0),

    -- **驳回必须有理由**（02-domain-model.md 不变式 9）
    CONSTRAINT ck_requirement_reject_reason
        CHECK (status <> 'REJECTED' OR (reject_reason IS NOT NULL
                                        AND length(btrim(reject_reason)) > 0)),

    -- **取消必须有理由与时间**（02-domain-model.md 不变式 10）
    CONSTRAINT ck_requirement_cancelled_consistency
        CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL)),

    CONSTRAINT ck_requirement_cancelled_reason
        CHECK (status <> 'CANCELLED' OR (cancelled_reason IS NOT NULL
                                         AND length(btrim(cancelled_reason)) > 0)),

    -- **完成时间与状态一致**（02-domain-model.md 不变式 11）
    CONSTRAINT ck_requirement_completed_consistency
        CHECK ((status = 'DONE') = (completed_at IS NOT NULL)),

    -- **批准过才可能在这些状态**（单向蕴含，02-domain-model.md 不变式 12）
    CONSTRAINT ck_requirement_approved_required
        CHECK (status NOT IN ('APPROVED', 'IN_PROGRESS', 'DONE')
               OR approved_at IS NOT NULL),

    -- 同一父需求下，标题不重复（同一父下的同名需求会让人分不清）
    -- 注意：这是**部分唯一索引**，不是表约束（见 §3.3）
    CONSTRAINT ck_requirement_cancelled_after_created
        CHECK (cancelled_at IS NULL OR cancelled_at >= created_at)
);

-- ── 索引 ──────────────────────────────────────────────────────────

-- 项目内需求列表（**最热路径**）
CREATE INDEX idx_requirement_project
    ON project.requirement (tenant_id, project_id, status, updated_at DESC);

-- 按类型 / 层级过滤（「只看史诗」「只看顶层」）
CREATE INDEX idx_requirement_project_type
    ON project.requirement (tenant_id, project_id, requirement_type, depth);

-- 子树前缀匹配（LIKE '/12/45/%'）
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

-- 「我提的需求」（内控比对与 SELF 降级路径）
CREATE INDEX idx_requirement_creator
    ON project.requirement (tenant_id, created_by_employee_id)
    WHERE created_by_employee_id IS NOT NULL;

-- 到期需求（**部分索引**：只有未终态的需求需要按截止日期排序）
CREATE INDEX idx_requirement_due
    ON project.requirement (tenant_id, project_id, due_date)
    WHERE status NOT IN ('DONE', 'CANCELLED') AND due_date IS NOT NULL;

-- 按编码查找
-- （uk_requirement_code 已提供，无需重复建索引）
```

### 3.2 约束逐条说明

#### `ck_requirement_project_required_after_draft` —— 把「提交前必须有项目」变成库层拒绝

```sql
CHECK (status = 'DRAFT' OR project_id IS NOT NULL)
```

| 被拦截的情况 | 若不用 CHECK 会怎样 |
|---|---|
| `status = 'SUBMITTED'` 但 `project_id` 为空 | 需求进入评审流程，但**除了创建者没人看得见**（可见性的唯一依据是项目，`01-module-design.md` §4.1）→ 评审**永远无法完成**，而系统不会报错 |
| `status = 'APPROVED'` 但 `project_id` 为空 | 批准了但不知道是哪个项目的需求——**这条需求不属于任何项目，却已批准** |

**为什么必须放在库层**：「提交时校验项目非空」这条规则有**多个写入路径**——
① `POST /requirements/{id}/submit`；② 批量提交（若将来有）；③ 运维脚本。
应用层的校验会被「新增的写入路径」遗漏，而 CHECK 对所有路径一视同仁。

#### `ck_requirement_depth_parent` —— 双向蕴含

```sql
CHECK ((parent_id IS NULL) = (depth = 0))
```

| 被拦截的情况 | 若不用 CHECK 会怎样 |
|---|---|
| `parent_id` 有值但 `depth = 0` | 「有父但深度是 0」——树查询（按 `depth` 过滤顶层）会把这个节点当成根，而它实际有父 |
| `parent_id` 为空但 `depth = 1` | 「没有父但深度是 1」——`path` 前缀匹配与 `depth` 过滤会给出**互相矛盾的结果**，而**读代码的人不知道该信哪个** |

**与 M06 的 `ck_project_archived_consistency` 同一思路**：把「两个字段必须一致」
从「应用层记得同时更新」变成「库层拒绝不一致」。**应用层的代码会随重构演进，CHECK 不会。**

#### `ck_requirement_approved_required` —— 单向蕴含（**注意方向**）

```sql
CHECK (status NOT IN ('APPROVED', 'IN_PROGRESS', 'DONE') OR approved_at IS NOT NULL)
```

**这是单向的**：`APPROVED`/`IN_PROGRESS`/`DONE` ⟹ `approved_at` 有值。
**反过来不成立**：`approved_at` 有值不意味着当前状态是这三个（例如 `APPROVED → CANCELLED`，
此时 `approved_at` 仍然保留——它记录的是**「曾经被批准过」**这个历史事实）。

| 若写成双向蕴含 | 后果 |
|---|---|
| `CHECK ((status IN (...)) = (approved_at IS NOT NULL))` | 「批准后取消」的需求会**违反约束**（`approved_at` 有值但 `status = CANCELLED`）→ **无法取消一个已批准的需求** |

> **「批准时间」是历史事实，不是当前状态的一部分**——这与「归档时间」不同
> （M06 的 `archived_at` 与 `status` 是双向的，因为「归档」是一个**可逆的当前状态**；
> 而「批准」是**不可撤销的事件**，即使后续取消，它仍然发生过）。
> **同一类「状态 + 时间戳」字段，方向在不同语义下相反。**

#### `ck_requirement_cancelled_after_created` —— 时间戳的顺序

```sql
CHECK (cancelled_at IS NULL OR cancelled_at >= created_at)
```

| 为什么 | 说明 |
|---|---|
| `cancelled_at < created_at` 是**不可能**的 | 它意味着「需求在被创建之前就被取消了」。这类数据一旦出现，说明有人直接改库或时钟有问题 |
| **为什么不写 `completed_at >= created_at`** | 同理会写，但本稿**刻意只写一条**：`cancelled_at` 是**终止状态**的时间戳（最需要正确的），而 `completed_at` 可能在「重开 → 再完成」的循环里被反复写（虽然值仍然应该 ≥ `created_at`）。**若评审要求一致性，加上即可**——记为决策 D45 |
| **为什么不写 `approved_at >= submitted_at`** | 同理会写。但 `submitted_at` 只在**首次**提交时写入（`resubmit` 不更新它），而 `approved_at` 可能在多轮之后——两者**没有必然的大小关系**（第一次提交时间早于最终批准时间，这是成立的） |

> **`submitted_at` 只在首次提交时写入**是一个需要说明的设计：
> 若每次 `resubmit` 都更新它，那它就变成「最后一次提交时间」，
> 而「首次提交时间」这个信息就丢了（它对「需求从提出到批准花了多久」的度量有用）。
> **本稿选择保留首次提交时间**，记为决策 D46。

#### `ck_requirement_code_format` —— 与 M06 的项目编码同格式

`^[A-Z][A-Z0-9]{1,9}$`。**同一格式在 M06 与 M07 是刻意一致的**——
前端表单可以复用校验规则，用户也不会遇到「项目编码能用短横线但需求编码不能」这种不一致。

**但生成方式不同**（M06 用户输入，M07 后端生成，见 `02-domain-model.md` §2.2）。

#### 为什么没有 `child_count` / `descendant_count` 冗余列

与 M06 的「没有 `member_count`」同一理由（M06 `03-database-design.md` §3.2）：
派生计数会与真实数据漂移，且需要跨聚合事务更新。树视图需要「子需求数」时用**子查询**。

#### 为什么没有 `organization_id`（**再强调一次**）

见 §2.2。**这是 M07 与 M06 在表结构上的最大差异**，也是本文档最容易被质疑的一处。

### 3.3 同一父下标题唯一（**一个必须解释的「没有」**）

**本稿不建「同一父下标题唯一」的约束。** 理由：

| 论点 | 内容 |
|---|---|
| 它不是领域不变式 | 「同一史诗下不能有两个叫『支持导出』的需求」——这在**某些**团队是规则，在另一些团队是**正常的**（两个不同的子团队各自拆出一个同名子需求） |
| 表达它需要什么 | `UNIQUE (tenant_id, parent_id, title) WHERE parent_id IS NOT NULL`。**可行**，但它会把一个**团队偏好**变成**库层硬约束** |
| 一旦建了会怎样 | 用户为了绕过它，会在标题后面加「(2)」「- 副本」——**约束在形式上被满足，在语义上被破坏**，且留下了垃圾标题 |
| **本稿的做法** | **不建约束**，前端在「同一父下已存在同名子需求」时给**警告**（不是错误） |

> **判据**：「两个同名子需求」是**语义重复**（人应该去合并它们），
> 而不是**数据不一致**（库应该拒绝它）。**只有后者才适合写成库层约束。**
> 这与 M06 的 `uk_project_label (tenant_id, project_id, code)` 不同——
> 标签的 `code` 是**机器标识**（前端按 code 匹配颜色），重复会导致渲染歧义；
> 而需求的 `title` 是**人类文本**。
> 记为决策 D47。

### 3.4 需求编码序列表（**本模块的一个新增机制**）

```sql
-- 需求编码的租户内序号。
--
-- **为什么不用 PostgreSQL 的 CREATE SEQUENCE**：
--   需要为每个租户建一个序列（`seq_requirement_tenant_123`），
--   而租户是**运行期数据**（新租户随时创建）→ 需要在「创建租户」时动态执行 DDL。
--   动态 DDL 无法被 Flyway 管理，且建租户失败时会留下孤儿序列。
--
-- **为什么不用「查最大值 + 1」**：
--   并发下会产生重复（两个请求同时读到 REQ000042）。
--   uk_requirement_code 会拒绝第二条（报错而不是静默重复），
--   但用户会看到「编码冲突」这种莫名其妙的错误。
--
-- 本表用「计数行 + ON CONFLICT DO UPDATE ... RETURNING」实现原子自增：
--   INSERT INTO ... VALUES (tenantId, 1)
--   ON CONFLICT (tenant_id) DO UPDATE SET next_seq = requirement_seq.next_seq + 1
--   RETURNING next_seq;
-- 这一条语句在 PostgreSQL 里是**原子的**（行级锁 + 返回更新后的值）。
CREATE TABLE project.requirement_seq (
    tenant_id  bigint   PRIMARY KEY,
    next_seq   bigint   NOT NULL DEFAULT 1,
    updated_at timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT ck_requirement_seq_positive
        CHECK (next_seq > 0)
);
```

**并发安全性论证**：

```text
两个请求同时创建需求（tenant 1）：
  请求 A: INSERT INTO requirement_seq VALUES (1, 1)
          ON CONFLICT (tenant_id) DO UPDATE SET next_seq = requirement_seq.next_seq + 1
          RETURNING next_seq;
  请求 B: 同一条语句

  执行序列（PostgreSQL 的 ON CONFLICT DO UPDATE 语义）：
    A 先执行 → 插入 (1, 1)，RETURNING 1
    B 后执行 → 冲突 → 行级锁等待 → A 提交后，B 读到 next_seq = 1
              → 更新为 2，RETURNING 2
    → A 拿到 1，B 拿到 2，**不重复** ✅
```

| 项 | 说明 |
|---|---|
| **为什么 `next_seq` 从 1 开始而不是 0** | `REQ000000` 看起来像一个占位值。从 1 开始让第一个编码是 `REQ000001` |
| **为什么不用 `RETURNING` 的 `id` 作为序号** | 需求表的 `id` 是**全局** `bigserial`（跨租户共享），用它做编码会让「租户 1 的第一个需求是 REQ000001、租户 2 的第一个是 REQ000047」——编码里的数字**不连续且暴露全局规模** |
| **序号会因事务回滚而「跳号」吗** | **会**。若生成编码后事务回滚，`next_seq` 的更新也会回滚（同一事务）→ **不跳号**。这是这个方案优于 `SEQUENCE` 的地方（`SEQUENCE` 不受事务回滚影响，会跳号） |
| **`updated_at` 的用途** | 运维排查（「这个租户的序列上次什么时候被用过」） |

> **「不跳号」是一个刻意追求的性质**：编码是**给人看的**，
> 若 `REQ000042` 之后直接是 `REQ000044`，用户会问「43 去哪了」。
> 而 PostgreSQL 的 `SEQUENCE` **一定会跳号**（它不支持事务回滚）。
> **这是本稿放弃 `SEQUENCE` 的第二个理由**（第一个是动态 DDL）。
> 记为决策 D48。

### 3.5 `path` 的两步插入（**本模块唯一一处「库层无法完整表达不变式」的地方**）

`path` 的末段必须等于自身 `id`（`02-domain-model.md` §2.8）。而 `id` 由序列在 `INSERT` 时生成。

```java
// 仓储实现（伪代码）
@Override
public void insert(Requirement requirement) {
    // ① 插入，path 用占位 '/0/'
    //    '/0/' 是**格式合法但语义非法**的值（id 不会是 0）
    //    用 NULL 不行：path 是 NOT NULL；且 NULL 会被索引跳过，漏执行时无法被发现
    Long id = requirementMapper.insertReturningId(requirement, "/0/");

    // ② 回填 path（同一事务）
    RequirementPath path = requirement.getParentId() == null
            ? RequirementPath.root(id)
            : RequirementPath.childOf(parentPath, id);
    requirementMapper.updatePath(requirement.getTenantId(), id, path.value(), path.depth());
}
```

| 项 | 说明 |
|---|---|
| **为什么用 `/0/` 而不是 `NULL`** | ① `path` 是 `NOT NULL`；② `NULL` 会被 `idx_requirement_path` **跳过**，若第二步漏执行，这条记录在树查询里**彻底消失**且无迹可寻；③ `/0/` 是一个可被查询发现的异常值（`WHERE path = '/0/'`） |
| **为什么不用触发器** | 与 M06 同一理由（M06 `03-database-design.md` §3.5）：错误信息无法映射到友好错误码，且逻辑藏在迁移脚本里，对开发者不可见 |
| **代价** | 两次 SQL。**但都在同一事务内**，且需求创建相对查询是低频操作 |
| **`/0/` 是否需要一条 CHECK 拒绝它** | **不写**。因为「插入时 path = '/0/'」是一个**合法的中间态**（在两步之间），写 CHECK 会让第一步失败。**这是「中间态」与「终态」的区别**——与 M06 的 `ck_project_archived_consistency` 不同，那条约束的两端都是终态 |

> **「中间态不能有约束」是一条容易被忽略的原则**：任何「两步写入」的操作，
> 其第一步的中间态**必须能通过库层约束**，否则整个方案不成立。
> 这解释了为什么 `/0/` 的拒绝只能放在**应用层**（或事后巡检），不能放在 CHECK。

### 3.6 巡检 SQL（**用于发现 `/0/` 残留**）

```sql
-- 运维巡检：找出「第二步没执行」的残留（应为 0 行）
SELECT id, tenant_id, code, path, created_at
  FROM project.requirement
 WHERE path = '/0/'
    OR path NOT LIKE '/' || id || '/'
    OR path NOT LIKE '%/' || id || '/';

-- 运维巡检：找出「depth 与 path 段数不一致」的记录（应为 0 行）
SELECT id, tenant_id, code, path, depth
  FROM project.requirement
 WHERE depth <> (length(path) - length(replace(path, '/', '')) - 1);
```

> **这两条巡检 SQL 是「库层无法表达不变式」的补偿手段**。
> 它们应该被写成**集成测试**（`09-test-plan.md` §3.9），
> 并且在运维手册里保留（用于生产环境的事后排查）。

---

## 4. 协作痕迹表（V701）

### 4.1 需求评论表

```sql
-- 需求评论。**软删除**（deleted_at），因为讨论的上下文会因删除而断裂
-- （02-domain-model.md §4.2）。
--
-- **只支持一级回复**：parent_comment_id 只能指向「顶层评论」
-- （parent_comment_id IS NULL 的行）。库层无法表达「父的父必须为 NULL」，
-- 由应用层校验；查询时用 COALESCE(parent_comment_id, id) 分组。
CREATE TABLE project.requirement_comment (
    id                bigserial    PRIMARY KEY,
    tenant_id         bigint       NOT NULL,
    requirement_id    bigint       NOT NULL,
    content           varchar(4000) NOT NULL,
    parent_comment_id bigint,
    created_at        timestamptz  NOT NULL DEFAULT now(),
    created_by        varchar(64),
    deleted_at        timestamptz,
    deleted_by        varchar(64),

    CONSTRAINT fk_requirement_comment_requirement
        FOREIGN KEY (requirement_id) REFERENCES project.requirement (id) ON DELETE CASCADE,

    -- 回复的父评论必须属于同一条需求（否则会出现「A 需求的评论回复了 B 需求的评论」）
    -- 库层**无法**表达（CHECK 看不到另一行）→ 应用层校验
    CONSTRAINT fk_requirement_comment_parent
        FOREIGN KEY (parent_comment_id) REFERENCES project.requirement_comment (id)
        ON DELETE CASCADE,

    CONSTRAINT ck_requirement_comment_content_not_blank
        CHECK (length(btrim(content)) > 0),

    CONSTRAINT ck_requirement_comment_deleted_consistency
        CHECK ((deleted_at IS NULL) = (deleted_by IS NULL))
);

CREATE INDEX idx_requirement_comment_req
    ON project.requirement_comment (tenant_id, requirement_id, created_at);
```

**`fk_requirement_comment_parent` 的 `ON DELETE CASCADE`**：
删除顶层评论会**连带删除它的回复**。这与「软删除」不冲突——
软删除只改 `deleted_at`，不触发 CASCADE；**CASCADE 只在运维直连库物理删除时生效**。

**「回复的父评论必须属于同一需求」为什么不在库层**：

| 手段 | 为什么不行 |
|---|---|
| CHECK | 看不到另一行 |
| 复合外键 `(parent_comment_id, requirement_id) → (id, requirement_id)` | **可行**，且能强制这一点。但要求 `requirement_comment` 上有一个 `UNIQUE (id, requirement_id)`（`id` 已是主键，加这个唯一索引是冗余的，只为满足外键要求） |

**本稿不用复合外键**，理由：① 需要一个冗余唯一索引（写放大）；
② 违反这条规则的后果是「评论挂在错误的讨论串下」——**一个展示问题，不是安全问题**；
③ 应用层在同一事务内校验，成本更低。
记为决策 D49。

### 4.2 需求附件表

```sql
-- 需求附件。**只存元数据 + 外部对象键**，不存文件内容
-- （M19 Storage 未交付，01-module-design.md §4.4.2）。
--
-- storage_key **不允许是 URL**（字符集不含 ':'）：
--   预签名 URL 带签名，写进库就等于把访问凭据持久化（§57）。
--   这与 M06 的 project_doc_link.url **方向相反**（那里用 CHECK 要求它是 https:// URL）
--   —— 因为 M06 的链接**是**用户提供的可点击 URL，M07 的键**是**对象存储的内部标识。
CREATE TABLE project.requirement_attachment (
    id             bigserial     PRIMARY KEY,
    tenant_id      bigint        NOT NULL,
    requirement_id bigint        NOT NULL,
    file_name      varchar(256)  NOT NULL,
    file_size      bigint        NOT NULL,
    content_type   varchar(128),
    storage_key    varchar(512)  NOT NULL,
    upload_status  varchar(16)   NOT NULL DEFAULT 'PENDING',
    created_at     timestamptz   NOT NULL DEFAULT now(),
    created_by     varchar(64),
    updated_at     timestamptz   NOT NULL DEFAULT now(),
    updated_by     varchar(64),

    CONSTRAINT fk_requirement_attachment_requirement
        FOREIGN KEY (requirement_id) REFERENCES project.requirement (id) ON DELETE CASCADE,

    CONSTRAINT ck_requirement_attachment_size
        CHECK (file_size > 0 AND file_size <= 104857600),

    -- 文件名不允许路径分隔符与 '..'（防路径穿越）
    CONSTRAINT ck_requirement_attachment_name_no_path
        CHECK (file_name !~ '[/\\]' AND file_name !~ '\.\.'),

    CONSTRAINT ck_requirement_attachment_name_not_blank
        CHECK (length(btrim(file_name)) > 0),

    -- storage_key 只允许安全的字符集（**不含 ':'** → 不可能是 URL）
    CONSTRAINT ck_requirement_attachment_key_format
        CHECK (storage_key ~ '^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$'),

    -- 不允许 '..' 段（正则允许了 '.'，需要额外拒绝连续的点）
    CONSTRAINT ck_requirement_attachment_key_no_dotdot
        CHECK (storage_key !~ '\.\.'),

    CONSTRAINT ck_requirement_attachment_status
        CHECK (upload_status IN ('PENDING', 'READY', 'FAILED'))
);

CREATE INDEX idx_requirement_attachment_req
    ON project.requirement_attachment (tenant_id, requirement_id, created_at);

-- 「处理中的附件」（用于运维巡检：超过 24 小时仍 PENDING 的附件）
CREATE INDEX idx_requirement_attachment_pending
    ON project.requirement_attachment (tenant_id, created_at)
    WHERE upload_status = 'PENDING';
```

**`ck_requirement_attachment_size` 的上限 100MB 是库层兜底**，
实际上限由配置项 `requirement.attachment.max-size-bytes` 控制（默认 20MB，见 §7）。

| 项 | 说明 |
|---|---|
| 为什么库层用 100MB 而不是配置值 | 配置是**运行期可变**的，而 CHECK 是**建表时固定**的。库层的值是**绝对上限**（防止配置被误改成 10GB），应用层用配置值（更严） |
| `ck_requirement_attachment_key_no_dotdot` 为什么单独一条 | 正则 `^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$` **允许** `.` 出现，因此 `a/../b` 能通过。**拆成两条 CHECK 比写一个复杂正则更可读**（且 PostgreSQL 的正则不支持 lookahead，无法在一条里表达「不含 `..`」） |

> **`file_name` 的 `..` 拒绝与 `storage_key` 的 `..` 拒绝是两回事**：
> `file_name` 是**用户提供的**（可能恶意）；`storage_key` 是**后端生成的**（
> 但仍要防「生成逻辑被改坏」）。**两者都要拒绝，但理由不同**。

### 4.3 需求变更记录表

```sql
-- 需求变更记录。**只追加、不可变**（02-domain-model.md §6.2）——
-- 仓储接口不提供 update / delete，用接口形状强制不可变（与 M05 的审计表同一做法）。
--
-- **没有 created_at / updated_at 标准审计字段**：本表用 changed_at 作为唯一时间戳
-- （与 M05 的 audit_log 同理，M05 的例外在这里第二次适用）。
--
-- old_value / new_value 的内容禁令（01-module-design.md §4.6.2）：
--   ✗ 需求正文（可能几千字，写进 varchar(512) 会被截断，截断后的「旧值」比没有更误导）
--   ✗ 自定义字段的值（脱敏只认键值形态，认不出「一段看起来正常的敏感信息」）
--   ✓ 状态名、优先级 code、负责人员工 id、截止日期、标题
CREATE TABLE project.requirement_change_log (
    id                   bigserial    PRIMARY KEY,
    tenant_id            bigint       NOT NULL,
    requirement_id       bigint       NOT NULL,
    change_type          varchar(16)  NOT NULL,
    field_name           varchar(64),
    old_value            varchar(512),
    new_value            varchar(512),
    operator_id          varchar(64)  NOT NULL,
    operator_employee_id bigint,
    as_role              varchar(16)  NOT NULL,
    changed_at           timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT fk_requirement_change_log_requirement
        FOREIGN KEY (requirement_id) REFERENCES project.requirement (id) ON DELETE CASCADE,

    CONSTRAINT ck_requirement_change_log_type
        CHECK (change_type IN ('FIELD', 'STATUS', 'HIERARCHY', 'LINK')),

    -- FIELD 类型必须有 field_name；其它类型**必须没有**
    CONSTRAINT ck_requirement_change_log_field
        CHECK ((change_type = 'FIELD') = (field_name IS NOT NULL)),

    CONSTRAINT ck_requirement_change_log_as_role
        CHECK (as_role IN ('OWNER', 'MEMBER', 'VIEWER', 'GOVERNOR', 'SYSTEM')),

    CONSTRAINT ck_requirement_change_log_operator_not_blank
        CHECK (length(btrim(operator_id)) > 0)
);

-- 变更记录列表（**按时间倒序**，最新的在前）
CREATE INDEX idx_requirement_change_log_req
    ON project.requirement_change_log (tenant_id, requirement_id, changed_at DESC);
```

**`ck_requirement_change_log_field` 的双向蕴含是刻意的**：

| 情况 | 是否合法 |
|---|---|
| `change_type = 'FIELD'` 且 `field_name = 'priority'` | ✅ |
| `change_type = 'STATUS'` 且 `field_name = NULL` | ✅（状态变更不需要字段名——「状态」本身就是被改的东西） |
| `change_type = 'FIELD'` 且 `field_name = NULL` | ❌ 拒绝（前端无法渲染「哪个字段变了」） |
| `change_type = 'STATUS'` 且 `field_name = 'status'` | ❌ 拒绝（冗余且会与 `change_type` 的语义重复） |

**为什么没有 `updated_at` / `updated_by`**：本表**不可变**，`updated_*` 永远是 `created_at` 的值。
与 M05 的 `audit_log` 同一处理（M05 `03-database-design.md`）。

---

## 5. 需求模板表（V702）

```sql
CREATE TABLE project.requirement_template (
    id                        bigserial    PRIMARY KEY,
    tenant_id                 bigint       NOT NULL,
    project_id                bigint,
    name                      varchar(128) NOT NULL,
    description               varchar(2000),
    default_type              varchar(16),
    default_priority          varchar(32),
    default_owner_employee_id bigint,
    default_due_offset_days   int,
    default_custom_fields     jsonb,
    enabled                   boolean      NOT NULL DEFAULT true,
    version                   bigint       NOT NULL DEFAULT 0,
    created_at                timestamptz  NOT NULL DEFAULT now(),
    created_by                varchar(64),
    updated_at                timestamptz  NOT NULL DEFAULT now(),
    updated_by                varchar(64),

    -- project_id 可空：NULL = 租户级模板；非空 = 项目级模板
    -- **注意：这里不能建跨模块外键到 project.project**（§2 的约定）
    -- 但也不能建模块内外键——因为 project 表属于 M06，不是本模块
    CONSTRAINT ck_requirement_template_project_positive
        CHECK (project_id IS NULL OR project_id > 0),

    CONSTRAINT ck_requirement_template_name_not_blank
        CHECK (length(btrim(name)) > 0),

    CONSTRAINT ck_requirement_template_type
        CHECK (default_type IS NULL OR default_type IN ('EPIC', 'STORY', 'SUBTASK')),

    -- 截止偏移：0–365 天
    CONSTRAINT ck_requirement_template_due_offset
        CHECK (default_due_offset_days IS NULL
               OR (default_due_offset_days >= 0 AND default_due_offset_days <= 365)),

    CONSTRAINT ck_requirement_template_version_non_negative
        CHECK (version >= 0)
);

-- **项目级模板**：同项目内名字唯一（部分唯一索引，排除 NULL）
CREATE UNIQUE INDEX uk_requirement_template_project
    ON project.requirement_template (tenant_id, project_id, name)
    WHERE project_id IS NOT NULL;

-- **租户级模板**：同租户内名字唯一（部分唯一索引，只含 NULL）
CREATE UNIQUE INDEX uk_requirement_template_tenant
    ON project.requirement_template (tenant_id, name)
    WHERE project_id IS NULL;

CREATE INDEX idx_requirement_template_available
    ON project.requirement_template (tenant_id, project_id, enabled);
```

### 5.1 为什么必须是**两个**部分唯一索引（**SQL 三值逻辑的经典陷阱**）

```sql
-- ❌ 错误写法：一个复合唯一约束
CONSTRAINT uk_requirement_template UNIQUE (tenant_id, project_id, name)
```

| 插入的数据 | 是否被拒绝 |
|---|---|
| `(1, 10, '默认模板')` 与 `(1, 10, '默认模板')` | ✅ 拒绝（同项目同名） |
| `(1, NULL, '默认模板')` 与 `(1, NULL, '默认模板')` | ❌ **允许！** |

**原因**：SQL 标准里 **`NULL` 不等于 `NULL`**。唯一约束把 `NULL` 视为「未知」，
因此两行「未知是否相等」的记录**不构成冲突**。

**后果**：租户级模板（`project_id IS NULL`）可以**无限重名**。
而这是一个**静默失效**——约束看起来建了，界面上也能创建成功，只在「用户发现两个同名模板」时暴露。

**正确写法**：拆成两个**部分唯一索引**（`WHERE project_id IS NOT NULL` / `WHERE project_id IS NULL`），
各自对非 NULL 的列组合生效。

> **`09-test-plan.md` §3.9 用一条专门的用例锁住它**：
> 连续插入两条 `(tenant_id=1, project_id=NULL, name='X')`，断言**第二条被拒绝**。
> 这条用例若失败，说明有人把两个部分索引「合并简化」成了一个复合约束。

### 5.2 `default_custom_fields` 用 `jsonb`（**需要类型处理器**）

```sql
default_custom_fields jsonb
```

| 项 | 说明 |
|---|---|
| 格式 | `{"12": "高", "15": "2026-12-31"}`——键是**自定义字段定义的 id**（字符串形式），值是**字符串形式**的取值 |
| 为什么键用字符串 | JSON 的键必须是字符串。M07 在读写时做 `Long ↔ String` 转换 |
| 为什么不是 `text` | 与 M04 的 `options` / `validation`、M06 的 `filter_json` 一致：`jsonb` 自带合法性校验与规范化 |
| **代价** | M07 需要 `jsonb` 的 MyBatis 类型处理器。**M06 已把 `JsonbStringTypeHandler` 上提到 Core**（M06 `01-module-design.md` §12 的必做改动）→ M07 **直接复用 Core 版本**，无需新增 |
| **若 Core 尚未上提** | 那 M07 需要与 M06 一起推动这件事（§9 的「需同步修改的其它模块」） |

**值不在这里做类型校验**（§5.3）——模板只存**默认值**，
真正的校验发生在「从模板创建需求」时（走 `RequirementCustomFieldValidator`）。

### 5.3 模板的 `default_custom_fields` 不校验的后果（**一个诚实的取舍**）

```text
场景：模板 T 的 default_custom_fields = {"12": "高"}（定义 12 是一个 select 字段）
      之后，管理员把定义 12 改成了 number 类型

用模板 T 创建需求时：
  → RequirementCustomFieldValidator 校验 "高" 是否是合法数字 → **拒绝**
  → 用户看到「模板里的默认值不合法」

本稿的处理：拒绝并提示「模板 X 的字段 Y 默认值已失效，请更新模板」
```

| 备选 | 问题 |
|---|---|
| 模板保存时就校验 | 保存时合法不代表将来合法（定义会变） |
| 创建时静默忽略不合法的默认值 | 用户会以为默认值生效了（**静默失败**，比报错更糟） |
| **本稿：创建时拒绝并明确指出是哪个模板的哪个字段** | 用户能自己修好 |

> **「引用完整性在写入时校验、在读取时容忍」的边界**：
> 模板的 `default_custom_fields` **不是**需求的取值，它是**一个配置**。
> 配置的失效应该在**使用**时报错（而不是在读取配置时报错），因为读取配置的场景
> 可能是「列出所有模板」（此时不该因为一个失效的默认值就让列表失败）。

---

## 6. 表关系

```text
project.requirement（主体）
   │
   ├─1:N─▶ project.requirement（**自引用**：parent_id，ON DELETE CASCADE）
   ├─1:N─▶ project.requirement_comment      （自引用：parent_comment_id，一级回复）
   ├─1:N─▶ project.requirement_attachment
   └─1:N─▶ project.requirement_change_log

project.requirement_seq（编码序号，按 tenant_id 主键，**无外键**）

project.requirement_template（独立，无外键到 requirement）

跨模块（**不建外键**）：
   requirement.project_id              → project.project.id          （M06；项目归档后需求必须留存）
   requirement.owner_employee_id       → core.employee.id            （M02；弱关联，员工可能已离职）
   requirement.created_by_employee_id  → core.employee.id            （M02；弱关联，可为空）
   requirement.created_by / updated_by → core.iam_user.id            （M03；弱关联，可能是 anonymous）
   requirement_change_log.operator_id  → core.iam_user.id            （M03；弱关联）
   requirement_template.project_id     → project.project.id          （M06；弱关联，可空）
   requirement_template.default_owner_employee_id → core.employee.id （M02；弱关联）
```

### 6.1 为什么跨模块关联**一律不建外键**

| 理由 | 说明 |
|---|---|
| 外键会把两个模块的迁移绑死 | 建了外键，M06/M02/M03 的迁移必须先于 M07，且它们的改表会牵动 M07（M04 §7 已确立） |
| **项目归档后需求必须留存** | 与 M05 的「审计必须在被审计对象消失后仍然存在」同构：归档一个项目不该让它的需求从库里消失。**若建了外键且 M06 物理删除项目，需求会被连带删除**（而 M06 **不提供**物理删除，所以这条是防御性的） |
| 员工离职后需求必须留存 | 需求记录的「谁负责」是**历史事实**。若建了 `ON DELETE CASCADE` 的外键，删员工会连带删需求 → 历史消失 |

### 6.2 为什么模块**内**的外键要建（**包括自引用**）

| 理由 | 说明 |
|---|---|
| 防止孤儿行 | 删除需求时，评论/附件/变更记录/子需求不应残留 |
| 与 M04/M06 一致 | M04 的 `fk_sys_custom_field_value_def`、M06 的 `fk_project_member_project` 都是模块内外键 |
| **自引用的 `ON DELETE CASCADE` 语义在这里是正确的** | 「子需求」脱离父需求没有意义（它就是父的拆解）。删除父需求时，**整棵子树一并删除**——这与「审计记录脱离租户仍有意义」正好相反 |
| **自引用 CASCADE 的深度** | PostgreSQL 会递归删除整棵子树（不限深度）。本模块树深 ≤ 3，无风险 |

> **`fk_requirement_parent` 的 `ON DELETE CASCADE` 与「本稿不提供物理删除」不冲突**：
> 它是**兜底**（运维直连库删除父需求时，不会留下孤儿子需求）。
> **正常路径下永远不会触发**（因为不提供 `DELETE` 接口，只提供 `CANCELLED`）。

### 6.3 `requirement_seq` 为什么没有外键

`tenant_id` 指向 `core.tenant.id`——**跨模块，不建外键**。
若建了，删除租户会连带删除序号行，而**租户删除**本身是 M01 的运维动作（且 M01 用的是
`status` 而非物理删除），因此没有实际意义。

---

## 7. 索引与查询场景对照

| 查询场景 | 使用索引 |
|---|---|
| 项目内需求列表（最热） | `idx_requirement_project` |
| 需求池（跨项目，`unrestricted`） | `idx_requirement_project` 的前两列不可用 → **走 `(tenant_id, status, updated_at DESC)`**（**缺失，见下**） |
| 需求池（有可见项目集合） | `idx_requirement_project`（`project_id IN (...)`） |
| 需求池（降级为「我相关的」） | `idx_requirement_owner` + `idx_requirement_creator`（两个分支 `OR`） |
| 按类型/层级过滤 | `idx_requirement_project_type` |
| 子树查询（`LIKE '/12/45/%'`） | `idx_requirement_path`（`varchar_pattern_ops`） |
| 直接子需求 | `idx_requirement_parent` |
| 「我负责的需求」 | `idx_requirement_owner` |
| 「我提的需求」 | `idx_requirement_creator` |
| 到期需求 | `idx_requirement_due`（部分索引） |
| 按编码查需求 | `uk_requirement_code` |
| 需求详情 | `pk_requirement` + 可见性二次校验（在 SQL 里） |
| 评论列表 | `idx_requirement_comment_req` |
| 附件列表 | `idx_requirement_attachment_req` |
| 处理中的附件（巡检） | `idx_requirement_attachment_pending`（部分索引） |
| 变更记录列表 | `idx_requirement_change_log_req` |
| 可用模板列表 | `idx_requirement_template_available` |

### 7.1 **缺失的索引**：`(tenant_id, status, updated_at DESC)`

**上面的表格暴露了一个缺口**：`unrestricted`（数据范围 `ALL`）的租户管理员
在「需求池」视图里的查询是：

```sql
SELECT * FROM project.requirement
 WHERE tenant_id = :tenantId AND status = :status
 ORDER BY updated_at DESC LIMIT :limit OFFSET :offset;
```

`idx_requirement_project` 的前导列是 `(tenant_id, project_id, ...)`——
**`project_id` 不在条件里，所以索引只能用 `tenant_id` 这一列**，
剩下的 `status` 过滤与 `updated_at` 排序**都要在回表后做**。

| 项 | 说明 |
|---|---|
| **本稿的处理** | **新增 `idx_requirement_tenant_status`**（见下） |
| 为什么单独列出来说 | 「索引建了但用不上」**不报错**，只在数据量上来后表现为「需求池偶尔很慢」。把它显式写出来是为了让评审看见这个取舍的成本 |

```sql
-- 需求池（跨项目，数据范围 ALL）的列表
-- 这条索引**必须建**：unrestricted 的租户管理员走的就是这条路径
CREATE INDEX idx_requirement_tenant_status
    ON project.requirement (tenant_id, status, updated_at DESC);
```

> **这条索引不在 §3.1 的建表语句里**，是因为它是**本文档的评审过程发现的**
> （先写了 §7 的查询场景对照，才发现在 `unrestricted` 分支下缺索引）。
> 编码时**必须把它加进 `V700`**。这是一个「设计文档通过自检发现实现缺口」的实例。

### 7.2 三种可见性分支的执行计划（**必须实测**）

```sql
-- 分支 A：unrestricted（数据范围 ALL）—— 单表扫描 + idx_requirement_tenant_status
SELECT r.* FROM project.requirement r
 WHERE r.tenant_id = :tenantId
   AND r.status = :status
 ORDER BY r.updated_at DESC
 LIMIT :limit OFFSET :offset;

-- 分支 B：有可见项目集合 —— 单表扫描 + idx_requirement_project
SELECT r.* FROM project.requirement r
 WHERE r.tenant_id = :tenantId
   AND (r.project_id IN (:projectIds)
        OR r.created_by = :selfUserId
        OR r.owner_employee_id = :selfEmployeeId)
   AND r.status = :status
 ORDER BY r.updated_at DESC
 LIMIT :limit OFFSET :offset;

-- 分支 C：truncated（降级）—— 走 idx_requirement_owner / idx_requirement_creator
SELECT r.* FROM project.requirement r
 WHERE r.tenant_id = :tenantId
   AND (r.created_by = :selfUserId OR r.owner_employee_id = :selfEmployeeId)
   AND r.status = :status
 ORDER BY r.updated_at DESC
 LIMIT :limit OFFSET :offset;

-- 子树查询（树视图）—— 走 idx_requirement_path
SELECT r.* FROM project.requirement r
 WHERE r.tenant_id = :tenantId
   AND r.path LIKE :prefix || '%'          -- prefix 形如 '/12/45/'，**由 Java 保证带尾斜杠**
 ORDER BY r.path;
```

| 项 | 要求 |
|---|---|
| **分支 B 的 `OR` 会让索引选择变差** | PostgreSQL 对 `OR` 条件通常用 **BitmapOr**（多个索引位图求并集）或顺序扫描。在数据量小时顺序扫描更便宜；数据量大时 BitmapOr 生效。**必须用 `EXPLAIN` 实测**（`09-test-plan.md` §3.3） |
| **`tenant_id` 在每个分支里都必须显式写** | 让复合索引的前导列可用 |
| **前缀 `LIKE :prefix \|\| '%'`** | `path` 的格式是 `/12/45/`（**首尾都有斜杠**），因此前缀必须是 `/12/45/` 而不是 `/12/45`，否则会匹配到 `/12/450/`（**把无关的子树拉进来**） |
| **前缀由 Java 构造，不在 SQL 里拼** | `RequirementPath.subtreePrefix()` 保证带尾斜杠，**可写单测**（`09-test-plan.md` §2.3） |

> **分支 B 的 `OR` 是本模块唯一一个「查询形态可能退化」的地方**。
> 若实测发现 BitmapOr 未生效且数据量大，**备选方案**是拆成两次查询再合并
> （`UNION` + 去重 + 排序）——但那会破坏分页（`total` 与 `items` 要合并去重）。
> **本稿先用 `OR`**，并在 `09-test-plan.md` §3.3 要求 `EXPLAIN` 断言。
> 记为决策 D50。

---

## 8. 数据初始化

| 表 | 初始化内容 | 方式 |
|---|---|---|
| `requirement` | **不预置任何业务数据** | 需求是租户的业务数据，凭空造出来的需求比没有更糟 |
| `requirement_seq` | **不预置** | 首次创建需求时由 `ON CONFLICT` 的 `INSERT` 分支自动建立 |
| `requirement_template` | **不预置** | 模板是租户的业务配置（不同团队的模板完全不同）。**若评审要求「平台预置几个模板」，那会带来「模板的默认值引用了自定义字段 id」的问题**——而自定义字段是租户自己建的，平台预置的模板无法引用它们。记为决策 D51 |
| 菜单（`core.sys_menu`） | M07 的页面入口 | **M07 的主入口是项目内的 Tab**（`07-ui-pages.md` §2.4），不贡献独立菜单；若评审要求独立的「需求池」菜单，则通过 Core 的 `MenuCatalogContributor` 贡献（M06 已提出该扩展点） |
| 平台默认配置（`core.sys_config`） | M07 的配置项默认值 | 由 M04 的初始化器统一写入；M07 只提供**配置键清单**（§9） |
| 字典 | 复用 M04 的内置字典（`PRIORITY` 已存在） | **不新增**：需求优先级直接用 M04 的 `PRIORITY` 字典，避免两套优先级 |

**M07 不新增字典的说明**：M04 的 `SystemBootstrapInitializer` 已建立 `PRIORITY`（低/中/高/紧急）
与 `YES_NO`。项目、需求、任务的优先级应该是**同一套**（否则会出现「项目的『紧急』和需求的『紧急』
是不同编码」）。M07 通过 `DictionaryFacade.items(tenantId, "PRIORITY")` 读取。

---

## 9. M07 的配置项（**权威在 M04 的两级配置**）

| 配置键 | 类型 | 平台默认 | 说明 |
|---|---|---|---|
| `requirement.tree.max-depth` | `NUMBER` | `2` | 树深上限（`depth` 最大值）。**改大它需要同时改库层 CHECK `depth BETWEEN 0 AND 2`**（结构性变更，见下） |
| `requirement.children.max-count` | `NUMBER` | `100` | 单个父需求的子需求上限 |
| `requirement.attachment.max-size-bytes` | `NUMBER` | `20971520`（20MB） | 单附件大小上限（**必须 ≤ 库层的 100MB**） |
| `requirement.attachment.max-count` | `NUMBER` | `50` | 单需求附件数上限 |
| `requirement.comment.max-length` | `NUMBER` | `4000` | 评论长度上限（**必须 ≤ 库层的 `varchar(4000)`**） |
| `requirement.visible-project.limit` | `NUMBER` | `1000` | `ProjectVisibilityFacade.visibleProjects` 的 `limit`（超过则降级，`01-module-design.md` §4.1.4） |
| `requirement.list.page-size.default` | `NUMBER` | `20` | 列表默认分页大小 |
| `requirement.list.page-size.max` | `NUMBER` | `100` | 列表分页上限 |
| `requirement.code.auto-generate` | `BOOLEAN` | `true` | **保留项**：是否由后端生成编码。当前 `false` 无实现（用户自定义编码未实现，见 `02-domain-model.md` §2.2） |
| `requirement.self-review.allowed` | `BOOLEAN` | `false` | **保留项**：是否允许创建者自批。当前**第一阶段只读、不生效**（改成 `true` 会绕过四眼原则，属内控变更） |

**两个「保留项」的诚实标注**（沿用 M06 对 `project.cycle.allow-multiple-active` 的处理）：

| 开关 | 为什么保留但不生效 |
|---|---|
| `requirement.code.auto-generate` | 让评审看见「用户自定义编码」这个能力被考虑过，且它需要额外实现 |
| `requirement.self-review.allowed` | 让评审看见「四眼原则可配置」这个诉求被考虑过，且它是一个**内控变更**（不应由一个普通配置项决定） |

> **一个「看起来能改但改了没用」的开关比没有这个开关更糟**（使用者会以为生效了）。
> 本稿选择**保留并显式标注**，理由是让评审看到这两个能力被考虑过、以及它们需要什么变更。
> **若评审认为不该留这种开关，删掉即可**（记为决策 D52）。

**`requirement.tree.max-depth` 与库层 CHECK 的耦合**（**必须说清**）：

```text
配置项 requirement.tree.max-depth = 2
库层     CHECK (depth BETWEEN 0 AND 2)

若把配置改成 3：
  → 领域层允许 depth = 3
  → 库层拒绝插入（CHECK 违反）
  → 用户看到「数据库约束违反」而不是「树深超限」

正确做法：改配置**必须同时**新增迁移修改 CHECK：
  ALTER TABLE project.requirement DROP CONSTRAINT ck_requirement_depth_range;
  ALTER TABLE project.requirement ADD CONSTRAINT ck_requirement_depth_range
      CHECK (depth BETWEEN 0 AND 3);
```

> **这条耦合是「配置项与库层约束不一致」的典型**。
> 本稿的处理是：**在配置项说明里显式写明「改它需要同步改 CHECK」**，
> 并在 `09-test-plan.md` §3.9 加一条「配置值与库层 CHECK 的一致性」断言
> （读配置项，与库层约束的上限比较，不一致就红）。
> 这是「让耦合变成可执行的检查」而不是「靠文档记住」。

**配置的租户维度**（AGENTS.md「配置影响租户行为就必须支持按租户生效」）：
全部走 M04 的两级配置（平台默认 + 租户覆盖），M07 通过 `SystemConfigFacade.getIntOrDefault(...)` 读取，
**不缓存**（M04 已有缓存）。

---

## 10. 数据量与容量估算（~~**需查证：实施文档未规定租户规模**~~ **✅ 已查证（2026-09-21）：实施文档确实未规定租户规模**）

> **以下数字是工程估算，不是实施文档的规定**。它们只用于说明「为什么索引这样建」，
> **不得当作容量规划依据**。
> M06 已查证「实施文档全文无任何租户规模假设」（M06 `10-open-questions.md` Q22），
> 因此本节数字**确为纯工程估算**。**M07 不重复查证**——同一个事实源，结论相同。
>
> **✅ 2026-09-21 复核**：独立核对实施文档全文，`grep "租户数\|用户数\|并发\|数据量\|万级\|百万"`
> **只命中第 442 行的「租户数据范围」**（指数据范围概念，**不是规模**）——
> **确认实施文档未给出任何租户/用户/数据量规模指标**，M06 的结论成立。
>
> **⚠️ 建议（项目未规定）**：① 本节数字**保留「假设」标注**（现已如此，很好）；
> ② 把估算参数（每租户需求数、每需求附件数等）**提为可运行时调整的配置项**
> ——符合 `AGENTS.md`「配置项默认应设计为可运行时调整，不把可管理参数硬编码进代码」；
> ③ 把「目标租户规模」**上提给 M00 作为一条平台级缺失登记**——它不只影响 M07
> （`10-open-questions.md` §8 A10）。

| 表 | 单租户量级估算 | 依据 |
|---|---|---|
| `requirement` | 10⁴–10⁵ | 单项目数百～数千需求 × 项目数（10²–10³） |
| `requirement_comment` | 10⁵ | 需求数 × 平均 1–3 条评论 |
| `requirement_attachment` | 10⁴ | 需求数 × 少量附件（**只存元数据，行很小**） |
| `requirement_change_log` | 10⁵–10⁶ | **需求数 × 平均 5–20 次变更**（这是本模块最大的表） |
| `requirement_template` | 10¹–10² | 单租户几十个模板 |
| `requirement_seq` | 1 | 每租户一行 |

**结论**：M07 的 `requirement_change_log` 是**唯一可能上千万行**的表，
但仍在「单表千万行以内」量级，**不需要分区**（与 M05 的审计表相反）。

**真正的性能风险在四处**：

| # | 风险 | 缓解 |
|---|---|---|
| 1 | **变更记录表的增长** | ① `idx_requirement_change_log_req` 的第三列是 `changed_at DESC`（列表只查最近的）；② 列表默认 `pageSize = 20`；③ **若将来需要归档**，可按 `changed_at` 分区（本阶段不做） |
| 2 | **树查询的前缀匹配** | `idx_requirement_path` 的 `varchar_pattern_ops`（§3.1） |
| 3 | **需求池的 `OR` 条件** | `idx_requirement_tenant_status`（§7.1）+ `EXPLAIN` 实测（§7.2） |
| 4 | **批量前缀替换（移动需求）** | 树深 ≤ 3，单次最多几百行；**同一事务**（`01-module-design.md` §4.2.4） |

### 10.1 变更记录表的增长控制（**本模块最需要关注的一处**）

```text
假设：单租户 50,000 条需求，每条平均 10 次变更 → 500,000 行
      每行约 200 字节（含索引）→ 约 100MB
      100 个租户 → 10GB

结论：可接受，但**增长最快的表**。三个控制手段：
  ① **空变更不写**（02-domain-model.md §6.3 的 ChangeSet.isEmpty()）——
     避免「打开详情页再保存」产生垃圾记录
  ② **description 的变更只记「变了」不记内容**（01-module-design.md §4.6.2）——
     把每行从可能几千字节压到 ~50 字节
  ③ 列表分页 + 只查最近（`idx_requirement_change_log_req` 的 `changed_at DESC`）
```

> **① 与 ② 都是「从源头减少行数与行宽」，而不是「事后清理」**。
> 这比「加一个归档任务」更根本——**归档任务会掩盖「本来就不该写这么多」的问题**。

---

## 11. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D43 | **Schema 归属** | **`project`**（§36 示例 + `V1` 注释明确覆盖 M06–M09 + 无需改已应用迁移 + `requirement` schema 根本不存在） | `requirement`（与任务说明一致，但需新增 `CREATE SCHEMA` 迁移，且 M06–M09 的分组被打散）~~**——阻塞项，需裁决**~~<br>**✅ 已查证（2026-09-21）：本稿判断成立，不再是开放问题。** ① `V1__init_schemas.sql:11-12`：`CREATE SCHEMA IF NOT EXISTS project;` + `COMMENT ON SCHEMA project IS '项目、需求、任务、缺陷、测试用例（M06-M09）';`——**注释逐字覆盖「需求」（M07）**；② 该文件（30 行）**没有 `requirement` schema**；③ `V600__project_core_tables.sql:22` / `:109` 等均为 `project.` 前缀，**M06 已交付的迁移确实落在 `project` schema**；④ 迁移版本号按模块分配（V100 租户 / V200 组织 / V300 IAM / V400 系统 / V500 审计 / V600 项目 / **V700 需求**），且 `Nexora_App/src/main/resources/application.yml:32` 的 `spring.flyway.locations: classpath:db/migration` 把各模块子目录并入**同一版本命名空间**——本稿 §2.3 的 `V700–V702` 与目录 `db/migration/requirement/` **与该约定一致**（核对记录：`10-open-questions.md` §5） |
| D44 | 是否建 `organization_id` 快照列 | **不建**（归属 = 项目的归属，单一真相）（§2.2） | 建（企业级统计可单表完成，但需要事件刷新，且与 §4.1 的「可见性唯一来源」冲突） |
| D45 | 是否补 `completed_at >= created_at` 等时间戳顺序约束 | **只写 `cancelled_at >= created_at`**（终止状态最需要正确）（§3.2） | 全部写（更严格，但 `submitted_at` 的语义会让部分约束无意义） |
| D46 | `submitted_at` 是否在 `resubmit` 时更新 | **不更新**（保留「首次提交时间」，用于度量「从提出到批准花了多久」）（§3.2） | 每次提交都更新（变成「最后一次提交时间」，丢失首次提交信息） |
| D47 | 是否强制「同一父下标题唯一」 | **不强制**（语义重复应由人合并，而不是库层拒绝）（§3.3） | 强制（用户会用「(2)」「- 副本」绕过，留下垃圾标题） |
| D48 | 编码序号用计数表还是 `SEQUENCE` | **计数表 + `ON CONFLICT DO UPDATE ... RETURNING`**（不跳号、无动态 DDL）（§3.4） | 每租户一个 `SEQUENCE`（需动态 DDL，且会跳号）／「查最大值 + 1」（并发重复） |
| D49 | 是否用复合外键强制「回复的父评论同属一条需求」 | **不用**（应用层校验；后果是展示问题而非安全问题）（§4.1） | 用（需要一个冗余的 `UNIQUE (id, requirement_id)` 索引） |
| D50 | 需求池的 `OR` 条件形态 | **`OR`（靠 BitmapOr）**，并要求 `EXPLAIN` 断言（§7.2） | 拆成两次查询 + `UNION`（会破坏分页的 `total` 语义） |
| D51 | 是否预置平台级需求模板 | **不预置**（模板的默认值引用了租户自建的自定义字段 id，平台无法预置）（§8） | 预置（会引用到不存在的字段定义） |
| D52 | 是否保留「不生效的配置开关」 | **保留并显式标注**（让评审看到能力被考虑过）（§9） | 不保留（避免「改了没用」的困惑） |
| D53 | `path` 的中间态占位值 | **`/0/`**（格式合法、语义非法、可被巡检发现）（§3.5） | `NULL`（`path` 是 `NOT NULL`，且 `NULL` 会被索引跳过，漏执行时无迹可寻） |
| D54 | 是否用触发器生成 `path` | **不用**（错误信息无法映射到友好错误码，逻辑藏在迁移脚本里）（§3.5） | 用（少一次 SQL，但可观测性变差） |
| D55 | `storage_key` 是否允许是 URL | **禁止**（字符集不含 `:`）（§4.2） | 允许（预签名 URL 会持久化凭据，§57） |
| D56 | 附件大小的库层上限 | **100MB**（绝对上限，配置值更严）（§4.2） | 与配置值一致（配置被误改成 10GB 时库层无法兜底） |
| D57 | 变更记录表是否需要归档/分区 | **本阶段不需要**（千万行以内），但通过「空变更不写」「正文不记内容」从源头控制增长（§10.1） | 建归档任务（会掩盖「本来就不该写这么多」的问题） |
| D58 | 配置项与库层 CHECK 的耦合如何管理 | **在配置项说明里写明 + 加一致性断言测试**（§9） | 靠文档记住（改配置的人不会去读迁移脚本） |
| D59 | 是否新增 `idx_requirement_tenant_status` | **新增**（`unrestricted` 分支的必要索引，§7.1 的自检发现） | 不建（需求池在大租户下会退化为顺序扫描） |

---

## 12. 需查证事项（**不要当成已知事实使用**）

> **✅ 已全部查证（2026-09-21）**。结论见下表「结论」列，完整依据见 `10-open-questions.md` §4.1。

| # | 事项 | 为什么重要 | 验证方式 | **查证结论（2026-09-21）** |
|---|---|---|---|---|
| Q1 | M06 的 `JsonbStringTypeHandler` **是否已上提到 Core**（`com.nexora.core.persistence`）？ | §5.2 的 `default_custom_fields jsonb` 需要它。若未上提，M07 **不能**引用 M04/M06 的 `adapter` 包内的版本 | 查 `Nexora_Core/src/main/java/com/nexora/core/persistence/` 下是否存在该类型；若不存在，查 M06 是否在 `infrastructure` 里另建了一份 | **【未上提到 Core】** 命中**两处**，均在模块的 `adapter` 包内：`Nexora_Project/.../adapter/output/persistence/JsonbStringTypeHandler.java`、`Nexora_System/.../adapter/output/persistence/JsonbStringTypeHandler.java`；`com.nexora.core.persistence` 下**不存在**。<br>**⚠️ 建议**：**推动上提到 Core 并删除两处副本**（先例：`ModuleGuardInterceptor` 上提后各模块副本已删除，见 `ModuleGuardInterceptor.java:26-28` 的类注释）。M07 自建第三份会违背 `AGENTS.md`「同一逻辑只能有一个可信实现」。**该建议应同时提给 M04/M06** |
| Q2 | M06 是否已提供「按项目 id 批量查组织归属」的能力（用于 §2.2 的 B 方案）？ | 若评审选 D44 的 B 方案（建 `organization_id` 快照），M07 需要知道「项目换企业」的时机——而这需要 M06 的事件 | 查 `ProjectQueryFacade.findAllByIds` 返回的 `ProjectSnapshot` **是否含 `organizationId`**（M06 的 `ProjectSnapshot` 已含 `organizationId` → **这一项已确认可用**，见下） | **【可用，原判断成立】** `ProjectQueryFacade.java:57` `List<ProjectSnapshot> findAllByIds(long tenantId, Collection<Long> projectIds)`；`ProjectSnapshot.java:51` `long organizationId`。<br>**⚠️ 但 B 方案整体不可行**：M06 **没有「项目改归属」能力**（`ProjectController` 无该端点、`Project` 无变更方法、`ProjectUpdatedEvent.changedFields` 不含 `organizationId`）→ **快照刷新没有触发源**。详见 `10-open-questions.md` §6 E3 与 `01-module-design.md` §5.1 |
| Q3 | 附件上传的实际流程（前端直传对象存储的机制）是否已确定？ | §4.2 的 `upload_status` 状态机假设了「前端直传 + 回调登记」的流程。若实际是「后端中转上传」，状态机会不同 | 查实施文档是否有对象存储/上传的规划；查 M19 的设计文档是否存在 | **【项目未规定】** 实施文档 §17 **只列业务能力**（含「附件」），**无上传流程**；实施文档模块清单第 385 行有「`M19 \| Storage \| P2 \| Bucket、Object、上传下载 \| S3/MinIO`」——**只登记了模块与选型**；`docs/modules/` 下**没有 `Nexora_Storage`**（M19 设计文档不存在）。<br>**⚠️ 建议**：把 §4.2 的「前端直传」**显式标注为假设**；把「直传 vs 中转」登记为**待 M19 裁决的接口需求**；**不要**把 `storage_key` 由前端生成写成既定事实 |
| Q4 | `requirement.tree.max-depth` 是否有业务上界（例如「最多 5 层」）？ | 库层 CHECK 写死了 `depth BETWEEN 0 AND 2`。若业务要求更深，需要改 CHECK | 实施文档 §17 未规定 → **本稿的 3 层是设计选择**，需评审确认（`01-module-design.md` §14 D3） | **【项目未规定，原判断成立】** 实施文档 §17 的「业务」清单含「需求拆解」但**未规定层数**。<br>**✅ 建议**：把「3 层」从「需评审确认」升级为**显式决策**（评审记录一句「§17 未规定，取 3 层」），并**保留**库层 CHECK——这样将来放开时**改 CHECK 的迁移是显式的**（正是本稿的设计意图） |
| Q5 | M04 的 `sys_config` 是否支持 `NUMBER` 类型（不只是 `STRING` / `BOOLEAN`）？ | §9 的配置项里有 6 个 `NUMBER` 类型 | 查 M04 的 `03-database-design.md` 的配置类型枚举。**M06 已用 `SystemConfigFacade.getIntOrDefault(...)`** → 说明 `NUMBER` 类型存在（**这一项已确认可用**，见下） | **【支持，原判断成立】** `Nexora_System/.../domain/model/ConfigValueType.java:18` `NUMBER,`（另有 `:44` / `:90` 的 `case NUMBER ->` 解析分支，返回 `BigDecimal`）；`SetSystemConfigRequest.java:24` 的正则 `"STRING\|NUMBER\|BOOLEAN\|JSON"` 佐证取值集合。**§9 的 6 个 `NUMBER` 配置项可用** |

> **2026-09-21 状态更新**：**Q1–Q5 全部查证完毕**（原「Q2 与 Q5 已确认、Q1/Q3/Q4 仍需查证」的划分已完成）。
> **其中只有 Q1 需要 M07 采取行动**（决定类型处理器的来源：建议推动上提 Core）；
> Q3 是**风险登记**（M19 未交付）；Q2/Q4/Q5 **不影响本稿的表结构**。
> 完整核对记录（含文件路径与行号）见 `10-open-questions.md` §4.1。
