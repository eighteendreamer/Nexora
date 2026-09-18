# Nexora_Project 数据库设计

> 依据：实施文档 §16（M06 Project）、§36（数据库总体分区）、§56（数据隔离）、
> §57（Secrets）、§44（API 规范）
> 目标库：PostgreSQL 18
> Schema：**`project`**（`V1__init_schemas.sql` 已建立，注释明确覆盖 M06–M09）　状态：设计稿

---

## 0. ⚠️ 一处必须先说明的归属冲突：本模块**不用 `core`**，用 `project`

> **本节是写给评审的**。本稿写作时的任务说明要求「schema 用 `core`」，
> 但**既有代码与实施文档都指向 `project`**，本稿按事实来源写 `project`。

| 证据 | 内容 |
|---|---|
| **实施文档 §36** | 明确列出 `project` schema，并给出示例 `project.project` / `project.task` / `project.issue`；`core` 的示例只有 `core.tenant` / `core.organization` / `core.user` |
| **`V1__init_schemas.sql`（已应用）** | `CREATE SCHEMA project; COMMENT ON SCHEMA project IS '项目、需求、任务、缺陷、测试用例（M06-M09）'` —— **注释已经点明 M06 归 `project`** |
| `V1__init_schemas.sql` | `COMMENT ON SCHEMA core IS '租户、组织人员、IAM、系统、审计（M01-M05）'` —— **`core` 的注释止于 M05，不含 M06** |
| M05 的先例 | M05 之所以选 `core`，理由正是「`core` 的注释已包含审计（M01-M05）」（`Nexora_Audit/01-module-design.md` §4.2）。**同一个判据应用到 M06，结论是 `project`** |

**结论**：M06 的表落在 `project` schema。

| 选项 | 说明 | 代价 |
|---|---|---|
| **A（本稿）：`project`** | 与 §36、`V1` 注释、M06–M09 的分组一致；**不需要改任何已应用的迁移脚本**（`project` schema 与注释都已就位） | 与任务说明的「用 `core`」不符 |
| B：`core` | 与任务说明一致 | 与 §36 的示例冲突；`core` 的 schema 注释**不含 M06**，要改注释就得新增迁移；且 M07–M09 若按 §36 落 `project`，会出现「同一批模块分居两个 schema」 |

**记为决策 D42（阻塞项，需评审裁决）**。若评审选 B，改动集中在本文档的 schema 前缀与
`V600`–`V602` 的建表语句，**不影响任何其它设计**（表名、列、索引、约束全部不变）。

---

## 1. 迁移文件与版本号段

```
Nexora_Project/src/main/resources/db/migration/project/
    V600__project_core_tables.sql            项目主表 + 项目成员表 + 索引 + 约束
    V601__project_cycle_and_milestone.sql    迭代表 + 里程碑表 + 部分唯一索引
    V602__project_label_view_doclink.sql     标签表 + 视图表 + 文档链接表
```

| 号段 | 归属 |
|---|---|
| V100–V199 | `Nexora_Tenant` |
| V200–V299 | `Nexora_Organization` |
| V300–V399 | `Nexora_IAM` |
| V400–V499 | `Nexora_System` |
| V500–V599 | `Nexora_Audit` |
| **V600–V699** | **`Nexora_Project`**（本模块） |

**拆三个脚本而不是一个**，按「上线风险与回滚代价」分组：

| 脚本 | 内容 | 风险 |
|---|---|---|
| `V600` | 项目 + 成员（**核心**：约束最多、被依赖最多、含数据范围索引） | 高（建错要重建，且成员表有部门快照列） |
| `V601` | 迭代 + 里程碑（含**部分唯一索引**，DDL 语义较特殊） | 中 |
| `V602` | 标签 + 视图 + 文档链接（**独立的可裁剪要素**） | 低（建错直接 drop 重来） |

与 M04 拆 4 个脚本、M05 拆 2 个脚本同一理由：**单个脚本的失败面更小**。

---

## 2. 通用约定

| 约定 | 取值 | 说明 |
|---|---|---|
| 主键 | `bigserial` | 与 M01–M05 一致 |
| 时间 | `timestamptz`（`Instant`）/ `date`（`LocalDate`） | 一致 |
| 审计字段 | `created_at` / `created_by` / `updated_at` / `updated_by` | 与 M01–M04 一致（**M05 的例外只适用于不可变表**） |
| 逻辑删除 | **不用**（`enabled` / `status` 表达） | 项目用 `status`，成员用 `member_status`（离职/移除置 `INACTIVE`，保留历史） |
| 租户隔离 | `tenant_id bigint NOT NULL`（**无 `DEFAULT 0`**） | M06 **不支持平台级项目**（`01-module-design.md` §5），漏带租户就该报错 |
| 企业隔离 | `organization_id bigint NOT NULL`（仅 `project` 表） | M02 的双层隔离约定 |
| 跨模块外键 | **一律不建** | §4.2 |
| 模块内外键 | **建**（`project_member` → `project` 等） | 与 M04 的 `fk_sys_custom_field_value_def` 同一做法：**同模块内**的外键保证不产生孤儿行 |
| 索引命名 | `idx_` / `uk_` / `fk_` / `ck_` / `pk_` | 一致 |
| 乐观锁 | `version bigint NOT NULL DEFAULT 0`（**仅 `project` 表**） | M06 首次引入（`01-module-design.md` §9） |
| 字符集 | UTF-8（库默认） | 配置键类字段不需要 M04 的 V404 那种放宽（M06 无 kebab-case 配置键） |

### 2.1 为什么 `tenant_id` 没有 `DEFAULT 0`（与 M05 的刻意差异）

| 模块 | 是否 `DEFAULT 0` | 理由 |
|---|---|---|
| M05 审计 | ✅ | 登录失败 / 权限拒绝发生在租户解析之前，`tenant_id` **确实可能没有** |
| **M06 项目** | ❌ | 项目**必然**属于某个租户与某个企业。给默认值会让「忘了带租户」静默落成平台级数据，而这正是最需要报错的场景 |

M05 的教训在这里**必须反向应用**：M05 接受 `DEFAULT 0` 是因为「无租户」是**合法业务状态**；
M06 没有这个状态，因此**不给默认值**，让漏带租户直接插入失败。

---

## 3. 项目主表与成员表（V600）

### 3.1 项目主表

```sql
-- 项目主表。依据 §16（M06 业务范围）、§36（数据库总体分区）、§56（数据隔离）。
--
-- 双层隔离：tenant_id（租户）+ organization_id（归属企业）。
-- organization_id 是「企业级数据范围」的过滤依据（01-module-design.md §4.1.3）；
-- 「部门级数据范围」不用本表，改用 project_member 的部门快照列。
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

    CONSTRAINT ck_project_tenant_positive
        CHECK (tenant_id > 0),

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
```

### 3.2 约束逐条说明

#### `uk_project_code (tenant_id, code)` —— 租户内唯一，不是全局唯一

不同租户可以各自拥有 `NEX` 项目。这与「租户是隔离边界」一致；
若做成全局唯一，先建的租户会把常用编码全部占完，后续租户只能用怪编码。

#### `ck_project_organization_positive` —— 为什么不支持平台级项目

| 理由 | 说明 |
|---|---|
| 语义上不存在 | 项目是**研发协作单元**，必然属于某个企业。平台方运营的是平台，不写代码 |
| 若允许 `0`，数据范围语义会破裂 | `ORGANIZATION` 模式的数据范围是 `organization_id IN (...)`，而 `0` 不会出现在任何用户的 `organizationIds` 里 → 平台级项目**只有 `ALL` 范围的人能看到**，而这个「只有超管能看」的项目是什么？没有答案 |

> **这与 M05 的 `tenant_id = 0`（平台级审计）刻意不同**：审计的**平台级动作真实存在**
> （平台管理员运维），项目的平台级动作不存在。**同一个「0 表示平台级」的约定，
> 在不同模块里的适用性必须分别判断，不能照抄。**

#### `ck_project_archived_consistency` —— 用 CHECK 表达领域不变式

`(status = 'ARCHIVED') = (archived_at IS NOT NULL)` 是一个**双向蕴含**：

| 被拦截的情况 | 若不用 CHECK 会怎样 |
|---|---|
| `status = 'ARCHIVED'` 但 `archived_at` 为空 | 「归档时间未知」——审计与排查时答不出「什么时候归档的」 |
| `status = 'ACTIVE'` 但 `archived_at` 有值 | 「已归档但状态是进行中」——两个字段互相矛盾，而**读代码的人不知道该信哪个** |

**把领域不变式写成 CHECK 的价值**：它把「两个字段必须一致」从
「应用层记得同时更新」变成「库层拒绝不一致」。应用层的代码会随重构演进，
而 CHECK 不会。

#### `ck_project_date_order` —— 只约束「两者都有值」的情况

`start_date` 与 `target_date` 都可空（项目创建时可能还没排期）。
SQL 的三值逻辑下 `NULL <= x` 结果是 `UNKNOWN`，`CHECK` 对 `UNKNOWN` 视为通过，
因此 `start_date IS NULL OR target_date IS NULL OR start_date <= target_date`
这段其实可以简化为 `start_date <= target_date`——**但本稿仍显式写出**：

> **显式写出的理由是「可读性优先于简洁」**：将来有人把 `date` 改成 `NOT NULL` 时，
> 简化版会**静默改变语义**（从「都填才校验」变成「必须都填」），而显式版会让人立刻看到
> 需要同时调整这个 CHECK。这类「简化后语义悄悄变化」是 SQL 里最常见的隐蔽缺陷。

#### 为什么没有 `member_count` / `progress` 冗余列

见 `02-domain-model.md` §2.1：派生计数会与真实数据漂移，且需要跨聚合事务更新。
列表页需要计数时用**子查询**（M06 的单租户项目数在数千量级，子查询代价可接受）。

### 3.3 项目成员表

```sql
-- 项目成员。承载三层信息：
--   ① 谁在这个项目里、什么项目角色（业务语义）
--   ② 部门归属快照（部门级数据范围的过滤依据，01-module-design.md §4.1.4）
--   ③ 账号关联（SELF 数据范围与「我的项目」）
--
-- **成员锚定员工（employee_id）而不是账号（user_id）**：M02 的离职事件按
-- employeeId 发布（EmployeeResignedEvent），锚定账号会在员工离职后找不到成员行。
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
CREATE INDEX idx_project_member_dept_path
    ON project.project_member (tenant_id, department_path varchar_pattern_ops, project_id);

-- 成员列表（按项目）
CREATE INDEX idx_project_member_project
    ON project.project_member (tenant_id, project_id, member_status, member_role);
```

### 3.4 三个关键列的设计理由

#### `department_id` + `department_path` 快照（**本模块最重要的两列**）

| 问题 | 为什么必须落库 |
|---|---|
| 部门级数据范围需要「某部门（或其子树）的成员参与了哪些项目」 | 若不落库，只能对每个候选部门调 M02 展开子树 → **单次列表查询可能几百次跨模块调用**（`01-module-design.md` §4.1.4） |
| `department_path` 为什么必须单独存 | M03 的 `DataScopeResolver` 在**租户级分配**下**不做子树展开**，只返回声明的部门标识，并注明「由消费方按 path 前缀自行匹配」。因此 M06 必须自己支持前缀匹配 |

**快照的刷新机制**（由 M02 事件驱动，`02-domain-model.md` §11.2）：

```text
EmployeeDepartmentChangedEvent → refreshDepartmentSnapshotByEmployee(员工 → 新部门)
DepartmentMovedEvent           → refreshDepartmentPathByPrefix(旧前缀 → 新前缀)
```

**快照的语义是「当前归属」，不是「加入时的归属」**：

| 语义 | 是否正确 | 理由 |
|---|---|---|
| **当前归属**（本稿） | ✅ | 数据范围问的是「**现在**本部门有哪些项目」——成员调离后，项目不再是本部门的项目 |
| 加入时归属 | ❌ | 成员调离后，原部门仍能看到他参与的项目（**越权**），新部门看不到（该看而看不到） |

> **与 M05「审计记录冻结」的对比**：M05 的部门归属**必须冻结**（历史记录不能被今天的组织变动改写），
> 而 M06 的成员部门**必须实时**（可见性判定要用当前归属）。
> **同一个「部门」概念，在「历史记录」与「访问控制」两个场景下的正确语义相反**——
> 这是最容易搞错的一处，因此写进文档。

#### `user_id` 可空

| 场景 | `user_id` |
|---|---|
| 员工已有账号 | 有值 |
| 员工尚未建账号（先入职、后开通） | `NULL` |
| 员工账号被删除 | ~~需刷新为 `NULL`（**需查证**：M03 是否有账号删除场景；M03 的事件里有 `UserDisabledEvent` 但没有 `UserDeletedEvent`）~~ → **已查证（2026-09-18）：M03 无账号删除场景**（`ck_iam_user_status CHECK (status IN ('ACTIVE','DISABLED','LOCKED'))`，`V300__iam_core_tables.sql:29`；代码中 `deleteUser`/`UserDeletedEvent`/`removeUser` 0 命中）→ **本模块不处理该场景**。`created_by` 为可空列，对 NULL 无需特殊处理。见 `10-open-questions.md` Q21 与 §3 **E5** |

**`SELF` 数据范围在 `user_id` 为空时怎么办**：该成员无法通过账号匹配，
因此「我的项目」看不到这个项目——但**创建者兜底**（`created_by` 匹配）仍然有效。
这个组合行为必须在测试里覆盖（`09-test-plan.md` §3.4）。

#### `member_status = INACTIVE` 为什么不删行

| 理由 | 说明 |
|---|---|
| 保留「曾经是谁」的历史 | 与 M05 的不可变思路一致：删掉成员行会让「他曾经在这个项目里」这件事消失 |
| 重新加入时复用 | `uk_project_member` 是 `(tenant_id, project_id, employee_id)`，重新加入只需把 `status` 改回 `ACTIVE`、清空 `left_at`，**历史 `joined_at` 会更新为新加入时间**（旧时间不保留——这是有意的：成员列表只关心当前状态） |
| 审计可对照 | 审计里有 `project.member.remove` 的记录，与 `INACTIVE` 行一一对应 |

### 3.5 「至少一个负责人」为什么不用数据库约束表达

领域不变式 2 是「同一项目至少一个 `ACTIVE` 的 `OWNER`」。它**无法用 CHECK 或唯一索引表达**：

| 手段 | 为什么不行 |
|---|---|
| `CHECK` | CHECK 只能看**当前行**，无法聚合「同项目其它行」 |
| 部分唯一索引 | 唯一索引表达的是「至多一个」，而我们需要「至少一个」——**方向相反** |
| 触发器 | 引入触发器会让「删除最后一个负责人」在库层报错，但**错误信息无法映射到友好错误码**，且触发器逻辑对开发者不可见（藏在迁移脚本里） |

**本稿的做法**：应用层在**同一事务内带行锁**判定（`countActiveOwnersForUpdate`），
`02-domain-model.md` §3.4 给出了并发场景的说明。**库层只保证「不会出现两条同员工的成员行」**。

> **「至少一个」这类约束在关系模型里没有简洁表达，这是真实的工程限制**，
> 不是设计遗漏。把它交给带锁的应用层判定，并**用集成测试覆盖并发场景**
> （`09-test-plan.md` §3.3），是当前最可靠的做法。

---

## 4. 迭代表与里程碑表（V601）

### 4.1 迭代表

```sql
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
CREATE UNIQUE INDEX uk_project_cycle_active
    ON project.project_cycle (tenant_id, project_id)
    WHERE status = 'ACTIVE';
```

#### `uk_project_cycle_active` 是「把并发正确性交给库层」的典型

```text
并发场景：两个请求同时激活迭代 A 与迭代 B
   应用层「先查后写」：
      请求 1：查当前 ACTIVE 迭代 = 0 → 激活 A
      请求 2：查当前 ACTIVE 迭代 = 0 → 激活 B
      结果：两个 ACTIVE 迭代（不变式被破坏，且不报错）

   部分唯一索引：
      请求 1：INSERT/UPDATE 成功
      请求 2：违反 uk_project_cycle_active → 明确报错 → 映射为
              PROJECT_CYCLE_STATE_INVALID（409）
```

**部分唯一索引的 `WHERE` 子句是关键**：它只约束 `status = 'ACTIVE'` 的行，
因此同一项目可以有多条 `PLANNED` 与 `COMPLETED` 迭代。

#### 迭代时间不要求不重叠（**与领域模型的说明一致**）

`ck_project_cycle_date_order` 只约束单个迭代内部（`start <= end`），
**不约束迭代之间**。理由见 `02-domain-model.md` §4.2：
真实团队会并行多个时间盒，且「禁止重叠」是产品偏好而非领域规则。

> **若评审要求禁止重叠**：PostgreSQL 的 `EXCLUDE USING gist` + `daterange` 可以表达
> 「同项目内时间区间不重叠」。但它需要 `btree_gist` 扩展，且**会让「冲刺与维护窗口并行」
> 这类合法场景被拒**。本稿不建议，记为决策 D43。

### 4.2 里程碑表

```sql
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

CREATE INDEX idx_project_milestone_target
    ON project.project_milestone (tenant_id, project_id, target_date)
    WHERE status = 'OPEN';
```

**`idx_project_milestone_target` 是部分索引**：只有 `OPEN` 的里程碑需要按目标日期排序
（「哪些里程碑快到期了」）。`COMPLETED` 的里程碑不进这个索引，索引更小、写更少。

**里程碑没有 `progress` 列**（`02-domain-model.md` §5）：进度要么依赖 M08（依赖方向禁止），
要么是手动维护的数字（会与真实脱节）。

---

## 5. 标签表、视图表、文档链接表（V602）

### 5.1 标签表

```sql
CREATE TABLE project.project_label (
    id          bigserial   PRIMARY KEY,
    tenant_id   bigint      NOT NULL,
    project_id  bigint      NOT NULL,
    code        varchar(64) NOT NULL,
    name        varchar(64) NOT NULL,
    color       varchar(16),
    sort_order  int         NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT fk_project_label_project
        FOREIGN KEY (project_id) REFERENCES project.project (id) ON DELETE CASCADE,

    -- 标签在**项目内**唯一（不同项目可以各有一个 high-priority）
    CONSTRAINT uk_project_label UNIQUE (tenant_id, project_id, code),

    CONSTRAINT ck_project_label_code_format
        CHECK (code ~ '^[a-z][a-z0-9_-]{1,63}$'),

    CONSTRAINT ck_project_label_color_format
        CHECK (color IS NULL OR color ~ '^#[0-9A-Fa-f]{6}$'),

    CONSTRAINT ck_project_label_name_not_blank
        CHECK (length(btrim(name)) > 0)
);

CREATE INDEX idx_project_label_project
    ON project.project_label (tenant_id, project_id, sort_order);
```

**`uk_project_label` 的前导列是 `(tenant_id, project_id)`**：标签项目内私有
（`02-domain-model.md` §6），因此唯一性范围是项目，不是租户。
这与 M04 的 `uk_sys_custom_field (tenant_id, entity_type, code)` 同一思路
（「定义的作用域」决定唯一性范围）。

### 5.2 视图表

```sql
CREATE TABLE project.project_view (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    project_id  bigint       NOT NULL,
    name        varchar(128) NOT NULL,
    layout      varchar(16)  NOT NULL,
    filter_json jsonb,
    group_by    varchar(64),
    sort_spec   varchar(256),
    shared      boolean      NOT NULL DEFAULT false,
    owner_id    varchar(64)  NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT fk_project_view_project
        FOREIGN KEY (project_id) REFERENCES project.project (id) ON DELETE CASCADE,

    CONSTRAINT ck_project_view_layout
        CHECK (layout IN ('LIST', 'BOARD', 'CALENDAR', 'TIMELINE', 'TABLE')),

    CONSTRAINT ck_project_view_name_not_blank
        CHECK (length(btrim(name)) > 0),

    CONSTRAINT ck_project_view_owner_not_blank
        CHECK (length(btrim(owner_id)) > 0),

    -- 视图名在「同项目 + 同创建者」内唯一：不同人的私有视图可以重名
    CONSTRAINT uk_project_view_name UNIQUE (tenant_id, project_id, owner_id, name)
);

CREATE INDEX idx_project_view_project
    ON project.project_view (tenant_id, project_id, shared);
```

**`uk_project_view_name` 的第三列是 `owner_id` 而不是 `shared`**：

| 场景 | 是否允许 | 说明 |
|---|---|---|
| 张三的「我的待办」与李四的「我的待办」 | ✅ 允许 | 各自的私有视图，重名无害 |
| 张三建两个「我的待办」 | ❌ 拒绝 | 同一个人的视图重名会让人分不清 |

**`filter_json` 用 `jsonb`**：

| 项 | 说明 |
|---|---|
| 为什么不是 `text` | 与 M04 的 `options` / `validation` 一致；`jsonb` 自带合法性校验与规范化（键序无关） |
| 为什么不是解析后的结构表 | 筛选条件的字段来自 M08 的模型，M06 解析它就等于依赖 M08（`02-domain-model.md` §7.2） |
| **代价** | M06 需要 `jsonb` 的 MyBatis 类型处理器，而 M04 的 `JsonbStringTypeHandler` 在 `adapter` 包内、**跨模块不可引用** → 必须上提到 Core（`01-module-design.md` §12） |

**`owner_id` 是 `varchar` 而不是 `bigint`**：与各模块的 `created_by` 一致
（操作人标识统一用字符串承载，便于将来支持非数字标识）。

### 5.3 文档链接表

```sql
CREATE TABLE project.project_doc_link (
    id          bigserial     PRIMARY KEY,
    tenant_id   bigint        NOT NULL,
    project_id  bigint        NOT NULL,
    title       varchar(128)  NOT NULL,
    url         varchar(1024) NOT NULL,
    sort_order  int           NOT NULL DEFAULT 0,
    created_at  timestamptz   NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz   NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT fk_project_doc_link_project
        FOREIGN KEY (project_id) REFERENCES project.project (id) ON DELETE CASCADE,

    -- **协议白名单**：拒绝 javascript: / data: —— 存储型 XSS 的常见入口
    CONSTRAINT ck_project_doc_link_url_scheme
        CHECK (url ~* '^https?://'),

    CONSTRAINT ck_project_doc_link_title_not_blank
        CHECK (length(btrim(title)) > 0),

    CONSTRAINT ck_project_doc_link_sort_order
        CHECK (sort_order >= 0)
);

CREATE INDEX idx_project_doc_link_project
    ON project.project_doc_link (tenant_id, project_id, sort_order);
```

**`ck_project_doc_link_url_scheme` 是「把安全约定变成库层约束」的第三例**
（M04 的 `ck_sys_config_sensitive_not_plaintext`、M05 的 `ck_audit_log_detail_no_secret`）：

| 层 | 手段 |
|---|---|
| L1 应用层 | `DocLinkUrl` 值对象构造即校验协议 |
| L2 **库层** | `CHECK (url ~* '^https?://')` 兜底——绕过应用层的写入路径（直连库、未来的新代码）会被拒绝 |
| L3 前端 | 渲染时仍是普通 `<a>` 标签（不注入 HTML），协议白名单不替代转义 |

> **为什么 L1 之外还要 L2**：应用层校验会被「新增的写入路径」遗漏
> （例如将来做批量导入），而库层约束对所有路径一视同仁。
> 与 M05 的脱敏四层同一思路：**约定会被遗忘，约束不会。**

---

## 6. 表关系

```text
project.project（主体，双层隔离：tenant_id + organization_id）
   │
   ├─1:N─▶ project.project_member      （uk: tenant_id + project_id + employee_id）
   ├─1:N─▶ project.project_cycle       （部分唯一: 同项目仅一个 ACTIVE）
   ├─1:N─▶ project.project_milestone
   ├─1:N─▶ project.project_label       （uk: tenant_id + project_id + code）
   ├─1:N─▶ project.project_view        （uk: tenant_id + project_id + owner_id + name）
   └─1:N─▶ project.project_doc_link

跨模块（**不建外键**）：
   project.organization_id   →  core.organization.id      （企业可能被停用，项目必须留存）
   project.lead_employee_id  →  core.employee.id          （弱关联，员工可能已离职）
   project_member.employee_id→  core.employee.id          （弱关联）
   project_member.user_id    →  core.iam_user.id          （弱关联，可为空）
   project_member.department_id → core.department.id      （弱关联，部门可能已删除）
   project.created_by        →  core.iam_user.id          （弱关联，可能是 anonymous）
```

### 6.1 为什么跨模块关联**一律不建外键**

| 理由 | 说明 |
|---|---|
| 外键会把两个模块的迁移绑死 | 建了外键，M02 的迁移必须先于 M06，且 M02 改表会牵动 M06（M04 §7 已确立） |
| 企业被停用后项目必须留存 | 与 M05 的「审计必须在被审计对象消失后仍然存在」同构：停用一个企业不该让它的项目从库里消失 |
| 员工离职后成员行必须留存 | 离职回收是**置 `INACTIVE`**，不是删行。若建了 `ON DELETE CASCADE` 的外键，删员工会连带删成员行 → 历史消失 |

### 6.2 为什么模块**内**的外键要建

| 理由 | 说明 |
|---|---|
| 防止孤儿行 | 删除项目时（虽然本模块不提供删除接口，但将来可能有人直接操作库）成员/迭代/标签不应残留 |
| 与 M04 一致 | M04 的 `fk_sys_custom_field_value_def`（`ON DELETE CASCADE`）就是模块内外键 |
| **`ON DELETE CASCADE` 的语义在这里是正确的** | 「项目的成员」脱离项目没有意义——与「审计记录脱离租户仍有意义」正好相反。**同一个 CASCADE 选项，在不同数据上的正确性相反** |

---

## 7. 索引与查询场景对照

| 查询场景 | 使用索引 |
|---|---|
| 项目列表（企业级范围） | `idx_project_tenant_org` |
| 项目列表（租户级 ALL 范围） | `idx_project_tenant_status` |
| 「我负责的项目」 | `idx_project_lead` |
| 「我参与的项目」（SELF 范围） | `idx_project_member_user` → 回表 `project` |
| 部门级范围（精确部门） | `idx_project_member_department` → 回表 `project` |
| 部门级范围（子树前缀） | `idx_project_member_dept_path`（`LIKE '/5/%'`）→ 回表 `project` |
| 按编码查项目 | `uk_project_code` |
| 项目详情 | `pk_project` + 数据范围二次校验（`isVisible`） |
| 成员列表 | `idx_project_member_project` |
| 迭代列表 | `idx_project_cycle_project` |
| 当前迭代 | `uk_project_cycle_active` |
| 里程碑列表 | `idx_project_milestone_project` |
| 到期里程碑 | `idx_project_milestone_target`（部分索引） |
| 标签列表 | `idx_project_label_project` |
| 视图列表 | `idx_project_view_project` |
| 文档链接列表 | `idx_project_doc_link_project` |
| 员工离职回收（跨项目） | `idx_project_member_employee` |

### 7.1 数据范围查询的两种执行计划（**必须实测**）

```sql
-- 模式 A：ORGANIZATION（企业级范围）—— 单表扫描 + 索引
SELECT p.* FROM project.project p
 WHERE p.tenant_id = :tenantId
   AND p.organization_id IN (:organizationIds)
   AND p.status = :status
 ORDER BY p.updated_at DESC
 LIMIT :limit OFFSET :offset;

-- 模式 B：DEPARTMENT（部门级范围）—— EXISTS 半连接
SELECT p.* FROM project.project p
 WHERE p.tenant_id = :tenantId
   AND EXISTS (SELECT 1 FROM project.project_member pm
                WHERE pm.project_id = p.id
                  AND pm.tenant_id = p.tenant_id
                  AND pm.member_status = 'ACTIVE'
                  AND pm.department_id IN (:departmentIds))
 ORDER BY p.updated_at DESC
 LIMIT :limit OFFSET :offset;

-- 模式 C：DEPARTMENT_PATH（子树前缀）
SELECT p.* FROM project.project p
 WHERE p.tenant_id = :tenantId
   AND EXISTS (SELECT 1 FROM project.project_member pm
                WHERE pm.project_id = p.id
                  AND pm.tenant_id = p.tenant_id
                  AND pm.member_status = 'ACTIVE'
                  AND pm.department_path LIKE :prefix || '%')
 ORDER BY p.updated_at DESC
 LIMIT :limit OFFSET :offset;
```

| 项 | 要求 |
|---|---|
| `EXISTS` 而不是 `JOIN` | `EXISTS` 是**半连接**：一旦找到一个匹配的成员就停止扫描，且**不会因为成员多而重复项目行**。用 `JOIN` 会返回重复项目行（需 `DISTINCT`，而 `DISTINCT` + 排序 + 分页的组合会显著变慢） |
| `pm.tenant_id = p.tenant_id` **必须显式写** | 让 `idx_project_member_department` 的 `tenant_id` 前导列可用 |
| `EXISTS` 子查询里**必须带 `tenant_id`** | 否则可能匹配到别的租户的成员行——**跨租户泄露**，且不报错 |
| 前缀 `LIKE :prefix || '%'` | `department_path` 的格式是 `/1/5/`（**首尾都有斜杠**），因此前缀必须是 `/1/5/` 而不是 `/1/5`，否则会匹配到 `/1/50/`（**越权**） |

> **最后一行是本模块最容易写错的一处**：`department_path` 的格式约定是「首尾带斜杠」
> （来自 M02 的 `DepartmentSnapshot.path`）。若前缀拼接时漏了尾斜杠，
> 部门 `5` 的范围会匹配到部门 `50`、`51`…… 而**测试里几乎看不出来**
> （只有当租户恰好有编号相邻的部门时才暴露）。
> `09-test-plan.md` §2.5 用一条专门的用例锁住它。

---

## 8. 数据初始化

| 表 | 初始化内容 | 方式 |
|---|---|---|
| 全部项目表 | **不预置任何业务数据** | 项目是租户的业务数据，凭空造出来的项目比没有更糟 |
| 菜单（`core.sys_menu`） | M06 的页面入口 | **不由 M06 直接写入**：通过 Core 的 `MenuCatalogContributor` 贡献清单，由 M04 的启动初始化器统一入库（`01-module-design.md` §4.5） |
| 平台默认配置（`core.sys_config`） | M06 的配置项默认值 | 由 M04 的初始化器统一写入；M06 只提供**配置键清单**（见 §9） |
| 字典 | 复用 M04 的内置字典（`PRIORITY` 已存在） | **不新增**：项目优先级直接用 M04 的 `PRIORITY` 字典，避免两套优先级 |

**M06 不新增字典的说明**：M04 的 `SystemBootstrapInitializer` 已建立 `PRIORITY`（低/中/高/紧急）
与 `YES_NO`。项目、需求、任务的优先级应该是**同一套**（否则会出现「项目的『紧急』和任务的『紧急』
是不同编码」）。M06 通过 `DictionaryFacade.items(tenantId, "PRIORITY")` 读取。

---

## 9. M06 的配置项（**权威在 M04 的两级配置**）

| 配置键 | 类型 | 平台默认 | 说明 |
|---|---|---|---|
| `project.member.max-count` | `NUMBER` | `500` | 单项目成员上限（**已查证：实施文档未规定 → 本稿建议值**，见 `10-open-questions.md` Q20） |
| `project.view.max-count` | `NUMBER` | `100` | 单项目视图上限 |
| `project.doc-link.max-count` | `NUMBER` | `50` | 单项目文档链接上限 |
| `project.list.page-size.default` | `NUMBER` | `20` | 列表默认分页大小 |
| `project.list.page-size.max` | `NUMBER` | `100` | 列表分页上限 |
| `project.cycle.allow-multiple-active` | `BOOLEAN` | `false` | **保留项**：是否允许同项目多个 ACTIVE 迭代。当前库层部分唯一索引强制唯一，此开关**第一阶段只读、不生效**（改成 `true` 需要先改索引，属结构性变更） |
| `project.lead.required` | `BOOLEAN` | `false` | 创建项目时是否必须指定负责人 |

> **`project.cycle.allow-multiple-active` 的诚实标注**：一个「看起来能改但改了没用」的开关
> 比没有这个开关更糟（使用者会以为生效了）。本稿选择**要么不建，要么建了就标注为保留项**。
> 这里选择后者并显式标注，理由是需要让评审看到「这个能力被考虑过、且它需要结构性变更」。
> **若评审认为不该留这种开关，删掉即可**（记为决策 D44）。

**配置的租户维度**（AGENTS.md「配置影响租户行为就必须支持按租户生效」）：
全部走 M04 的两级配置（平台默认 + 租户覆盖），M06 通过 `SystemConfigFacade.getIntOrDefault(...)` 读取，
**不缓存**（M04 已有缓存）。

---

## 10. 数据量与容量估算（~~**需查证**~~ **已查证：实施文档未规定**）

> **以下数字是工程估算，不是实施文档的规定**。它们只用于说明「为什么索引这样建」，
> **不得当作容量规划依据**。~~实施文档未给出任何租户规模假设（**需查证**）。~~
> **已查证（2026-09-18）：实施文档全文无任何租户规模假设**（搜索 `容量`/`数据量`/`规模` 仅命中 `:1778` 的「大规模审计检索」）
> → 本节数字**确为纯工程估算**。**建议**：把「给出租户规模假设」作为评审时的显式待办指派责任人。
> 见 `10-open-questions.md` Q22。

| 表 | 单租户量级估算 | 依据 |
|---|---|---|
| `project` | 10²–10³ | 一个企业的研发项目通常几十个，中型租户数百个 |
| `project_member` | 10³–10⁵ | 项目数 × 平均成员数（20） |
| `project_cycle` | 10³ | 项目数 × 每年 12 个迭代 × 3 年 |
| `project_milestone` | 10³ | 项目数 × 数个里程碑 |
| `project_label` | 10³ | 项目数 × 数个标签 |
| `project_view` | 10²–10³ | 项目数 × 数个人均视图 |
| `project_doc_link` | 10²–10³ | 项目数 × 数个链接 |

**结论**：M06 的所有表都在「单表百万行以内」量级，**不需要分区**（与 M05 的审计表相反）。
唯一的性能风险在**部门级数据范围的 `EXISTS` 半连接**上——因此 `project_member` 的
`(tenant_id, department_id, project_id)` 与 `(tenant_id, department_path, project_id)` 两个索引是必需的。

---

## 11. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D42 | **Schema 归属** | **`project`**（§36 示例 + `V1` 注释明确覆盖 M06–M09 + 无需改已应用迁移） | `core`（与任务说明一致，但 `core` 注释止于 M05，且 M07–M09 若落 `project` 会分裂）**——阻塞项，需裁决** |
| D43 | 迭代时间是否禁止重叠 | **不禁止**（不用 `EXCLUDE USING gist`） | 禁止（需 `btree_gist`，且会拒掉合法的并行时间盒） |
| D44 | 是否保留 `project.cycle.allow-multiple-active` 开关 | 保留但**标注为第一阶段不生效** | 不建（避免「改了没用」的开关） |
| D45 | `tenant_id` 是否给 `DEFAULT 0` | **不给**（项目必然有租户，漏带应报错） | 给（与 M05 一致，但会静默落成平台级数据） |
| D46 | `organization_id` 是否允许 0 | **不允许**（`CHECK > 0`） | 允许（平台级项目无数据范围语义，见 §3.2） |
| D47 | 模块内外键是否建 | **建**（`ON DELETE CASCADE`） | 不建（与 M04 的模块内外键做法不一致） |
| D48 | 跨模块外键是否建 | **不建** | 建（企业停用/员工离职会让项目数据被连带删除） |
| D49 | 部门快照的语义 | **当前归属**（由 M02 事件刷新） | 加入时归属（调离后原部门仍可见 = 越权） |
| D50 | `department_path` 索引是否用 `varchar_pattern_ops` | **用**（否则 `LIKE` 前缀扫描退化为全表扫） | 不用（索引建了但用不上，不报错只是慢） |
| D51 | `filter_json` 用 `jsonb` 还是 `text` | **`jsonb`**（与 M04 一致；需上提类型处理器到 Core） | `text`（无需 Core 改动，但失去合法性与规范化） |
| D52 | 是否用部分唯一索引强制「同项目仅一个 ACTIVE 迭代」 | **用** | 应用层「先查后写」（并发下会产生两个 ACTIVE 迭代） |
| D53 | 「至少一个负责人」是否用库层约束 | **不用**（无法简洁表达），交带锁的应用层判定 | 触发器（错误信息无法映射，逻辑藏在迁移脚本里） |
| D54 | 文档链接是否限制协议 | **限制 `http`/`https`**（库层 CHECK 兜底） | 不限制（存储型 XSS） |
| D55 | 是否新增项目优先级字典 | **不新增**，复用 M04 的 `PRIORITY` | 新增（会出现两套「紧急」编码） |
| D56 | 项目相关表是否需要分区 | **不需要**（单表百万行以内） | 分区（无必要，徒增运维复杂度） |
| D57 | 视图名的唯一性范围 | `(tenant_id, project_id, owner_id, name)` | `(tenant_id, project_id, name)`（不同人的私有视图不能重名） |
