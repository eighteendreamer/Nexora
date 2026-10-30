# Nexora_Task 数据库设计

> 依据：实施文档 §36（数据库总体分区）、§56（数据隔离）、§30（配置与租户规则）
> 同层：`02-domain-model.md`（不变式）、`04-api-contract.md`（查询场景）、`09-test-plan.md`（库层测试）
> 上游：`Nexora_Requirement/03-database-design.md`（**格式基准**）、`Nexora_Project/03-database-design.md`
> 状态：设计稿

---

## 0. schema 归属

**结论：M08 的全部表建在 `project` schema。**

| 依据 | 原文 |
|---|---|
| `V1__init_schemas.sql` | `COMMENT ON SCHEMA project IS '项目、需求、任务、缺陷、测试用例（M06-M09）'` |
| 该文件**没有** `task` / `issue` schema | 8 个 schema：`core` / `project` / `devops` / `infra` / `observability` / `data` / `platform` / `audit`（M08 无对应项） |
| `docs/CHECKLIST.md` D-1 | 「`project` 的注释写明『项目、需求、**任务、缺陷**、测试用例（M06-M09）』……**所以 O-14 的唯一争议点只是 M05 归属**……**结论：O-14 不阻塞 M08 开工**」 |

**与 O-14 的关系**：O-14（各模块的表建在哪个 schema）**对 M08 不构成阻塞**——
V1 里 `project` 的注释本就写了「任务、缺陷」。
**若**评审最终把 M06–M09 迁到别的 schema，改动**仅限迁移脚本的 schema 前缀**
（表名、列、索引、约束全部不变）。

> ⚠️ **同 schema 不构成跨模块读表的许可。**
> `project` schema 被 M06–M09 共用，但**表的所有权仍在模块**。
> **M08 的 SQL 不得 JOIN `project.project` / `project.requirement` /
> `project.project_label` / `project.project_cycle`**。
> 需要它们的数据时走 **M06 / M07 的 Facade**（`01-module-design.md` §4.2）。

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
| **M08** | **V800–V899** | **`db/migration/task/`** |
| M09 | V900–V999 | `db/migration/testcase/` |

### 1.2 四个脚本

| 脚本 | 内容 | 为什么在这个脚本里 |
|---|---|---|
| `V800__task_core_tables.sql` | `project.task` + `project.task_seq` | **两者在同一个事务里被写入**（创建任务要先生成编码）。分开会导致回滚后出现「序列表已建、主表未建」的中间态（M07 的原话） |
| `V801__task_collaboration.sql` | `task_comment` + `task_attachment` + `task_change_log` | 三张「协作痕迹」表，都与 `task` 有模块内外键 |
| `V802__task_link_and_worklog.sql` | `task_requirement_link` + `task_label` + `task_work_log` | 两组关联 + 工时明细（都是「按任务挂载」的从属数据） |
| `V803__task_estimated_hours_precision.sql` | `ALTER TABLE task ALTER COLUMN estimated_hours TYPE numeric(7,2)` | **缺陷修复，不是结构演进**：V800 的 `numeric(6,2)` 最大只有 9999.99，而 `ck_task_estimated_hours` 允许 10000 → 写入即 `numeric field overflow`（领域层已放行 → 用户看到 500 而非 400）。见 §1.3 |

### 1.3 V803：为什么加宽列而不是收紧上限

`numeric(6,2)` 的整数部分只有 4 位，最大 9999.99。三份文档（`01` §4.6 / `02` §2.2.6 / 本文件
`ck_task_estimated_hours`）一致把预估工时的上限写成 **10000（闭区间）**，没有任何一处写 9999.99。

| 方案 | 结论 |
|---|---|
| **加宽列到 `numeric(7,2)`**（采用） | 容量 99999.99，业务边界仍由 CHECK 的 `<= 10000` 决定。加宽 numeric 安全、不丢数据、不改已有值 |
| 把上限改成 9999.99 | 拒绝。9999.99 是 `numeric(6,2)` 的**溢出点**，不是业务规则；等于让存储精度定义产品语义 |
| 领域层拒绝 10000 | 同上，且会让「预估 10000」这种合法输入变成 400 |

**判据**：`约束` 表达业务规则，`列宽` 只表达容量。两者冲突时改容量。
`ck_task_estimated_hours` 保持原样（它本来就是对的）；`task_work_log.hours` 的
`numeric(5,2)` 也不动 —— 它的 CHECK 是 `<= 24`，3 位整数绰绰有余。

**复现与验证**（2026-10-30，本地 `nexora_test`）：

```text
select 10000::numeric(6,2);
ERROR:  numeric field overflow
DETAIL:  A field with precision 6, scale 2 must round to an absolute value less than 10^4.
```

修复后 `information_schema` 报 `numeric(7,2)`，`pg_get_constraintdef` 仍是
`CHECK (estimated_hours IS NULL OR (estimated_hours >= 0 AND estimated_hours <= 10000))`。

**为什么必须写集成测试而不是单测**：`EstimatedHours` 的单元测试**只证明领域层放行**，
它不知道列宽。缺陷在「领域层已通过、库层才炸」的缝里 —— 只有真正写一次库才看得见
（`TaskPersistenceIntegrationTest#预估工时上限可落库`，修复前报 `numeric field overflow`）。

### 1.4 为什么拆三个脚本

**为什么拆三个而不是一个**：单个脚本会超过 400 行（M07 也是拆三个）。
**为什么按这个维度拆**：按「谁和谁在同一个事务里被写」拆——
`task` 与 `task_seq` 必须同脚本；关联表与工时是独立操作，可以晚一个脚本。

---

## 2. 通用约定

### 2.1 `tenant_id`：`bigint NOT NULL`，**无 `DEFAULT 0`**

```sql
tenant_id bigint NOT NULL,
CONSTRAINT ck_task_tenant_positive CHECK (tenant_id > 0)
```

**为什么无默认值**（与 M07 的 `V700` 逐字同源）：
给默认值会让「忘了带租户」**静默**落成平台级数据（`tenant_id = 0`）。
`CHECK (tenant_id > 0)` 让这个错误**立刻失败**而不是产生一条查不到的记录。

### 2.2 **不建 `organization_id`**

企业维度由「项目可见性」传递（`01-module-design.md` §5.2）。
存一份 `organization_id` 就是**第二个真相来源**：项目换归属企业后会漂移，
而漂移的后果是静默的越权或漏读。

### 2.3 标准审计字段

| 字段 | 类型 | 哪些表有 |
|---|---|---|
| `created_at timestamptz NOT NULL DEFAULT now()` | 所有表 | |
| `created_by varchar(64)` | 所有表 | |
| `updated_at timestamptz NOT NULL DEFAULT now()` | 可变表 | |
| `updated_by varchar(64)` | 可变表 | |
| `version bigint NOT NULL DEFAULT 0` | **需要乐观锁的表**：`task` / `task_work_log` | |

**不可变表没有 `updated_at` / `updated_by` / `version`**：
`task_change_log`（只追加）。
**这是「标准审计字段」的例外，M05 的 `audit_log` 是第一次，M07 的 `requirement_change_log` 是第二次。**

### 2.4 **没有 `jsonb` / 数组 / `inet` 列**

`01-module-design.md` §6.4 已说明。三条理由浓缩：

1. M08 没有任何「形状随数据变化」的字段（标签是引用、关联需求是引用、
   自定义字段由 M04 存、附件元数据是固定 5 个字段）
2. **不为覆盖一个测试项而给生产表加一个永远为空的列**
3. 与 M07 的 `requirement` 主表一致（`RequirementEntity` 注释：「没有特殊类型列」）

**连带**：M08 **不需要** `JsonbStringTypeHandler`（M04/M06/M07 各有一份副本，
M08 不加第四份）。00-scope §5 坑 #5 的落点改为「枚举列 + 数值/日期列」（§9.5）。

### 2.5 字符串列的长度约定

| 语义 | 长度 | 依据 |
|---|---|---|
| 标题 | `varchar(256)` | 与 M06 的 `project.name`、M07 的 `requirement.title` 一致 |
| 描述 / 长文本 | `varchar(20000)` | 与 M07 的 `requirement.description` 一致 |
| 理由 / 备注 | `varchar(1000)` | 与 M07 的 `reject_reason` / `cancelled_reason` 一致 |
| 评论正文 | `varchar(4000)` | 与 M07 的 `requirement_comment.content` 一致 |
| 短标识（状态 / 类型 / 角色） | `varchar(16)` | 最长取值 `TECHNICAL_DEBT` = 14 |
| 优先级 code | `varchar(32)` | M04 字典的 item code |
| 对象键 / 文件名 | `varchar(512)` / `varchar(256)` | 与 M07 的附件表一致 |
| 审计字段（用户标识） | `varchar(64)` | 全平台一致 |

---

## 3. V800：任务主表 + 编码序列表

### 3.1 `project.task`

```sql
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
    estimated_hours         numeric(7,2),   -- V800 原为 (6,2)，V803 加宽（见 §1.3）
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
    -- 改配置必须同时新增迁移修改本条 CHECK，§10）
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
```

### 3.2 索引

```sql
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
```

### 3.3 编码序列表

```sql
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
CREATE TABLE project.task_seq (
    tenant_id  bigint      PRIMARY KEY,
    next_seq   bigint      NOT NULL DEFAULT 1,
    updated_at timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT ck_task_seq_positive
        CHECK (next_seq > 0)
);
```

### 3.4 与 M07 的 `requirement` 表的**逐列差异表**（**编码前必须读这张表**）

M08 的表是「照抄 M07 的形状 + 这些差异」。**只看差异比看两遍完整 DDL 更不容易抄错。**

| 列 | M07 `requirement` | M08 `task` | 差异原因 |
|---|---|---|---|
| `project_id` | `bigint`（**可空**） | `bigint NOT NULL` | 任务必然属于一个项目（§4.3） |
| `code` | `^[A-Z][A-Z0-9]{1,9}$`，`REQ` 前缀 | `^TASK[0-9]{6,12}$` | 编码前缀统一 `TASK`（§4.1 D1b） |
| `requirement_type` / `task_type` | `EPIC/STORY/SUBTASK` | `TASK/BUG/INCIDENT/IMPROVEMENT/TECHNICAL_DEBT` | §4.1 |
| `status` | 8 态（`DRAFT`…） | 7 态（`TODO`…） | §4.4 |
| `owner_employee_id` | 有 | 改名 **`assignee_employee_id`** | 「负责人」在任务语境下是「经办人」 |
| `reporter_employee_id` | **无**（只有 `created_by_employee_id`） | **有** | §2.1 的说明（报告人 ≠ 创建者，且标识空间不同） |
| `cycle_id` | **无** | **有** | 任务要挂迭代（§18「关联需求」之外的 M06 引用） |
| `estimated_hours` | **无** | **有** | §4.6（预估 ≠ 实际） |
| `submitted_at` / `approved_at` | 有 | **无** | M08 的状态机没有「提交/批准」两个时间戳（`start` / `submit-review` 不改时间戳） |
| `reject_reason` | 有 | **无**（改为 `reopen_reason`） | M08 的「打回」是 `REVIEW → IN_PROGRESS`，不改时间戳；`reopen_reason` 属于 Bug 的重新打开 |
| `reopened_at` / `reopen_reason` | **无** | **有** | §4.4（Bug 专属） |
| `verified_at` / `verified_by_employee_id` | **无** | **有** | §4.4（Bug 专属） |
| `ck_..._project_required_after_draft` | 有 | **无** | M08 的 `project_id` 恒非空 |
| `ck_..._approved_required` | 有 | **无** | 无「批准」概念 |
| `ck_..._verified_only_for_bug` | **无** | **有** | §2.4 第 1 条（M08 新增的库层约束） |
| `ck_..._self_parent` | **无** | **有** | 本稿补上（M07 靠应用层；库层能表达就表达） |

### 3.5 两步插入（`path` 回填）

```text
第 1 步：INSERT INTO project.task (..., path, depth, ...) VALUES (..., '/0/', 0, ...)
         RETURNING id;
第 2 步：UPDATE project.task SET path = '/' || ? || '/' WHERE id = ? AND tenant_id = ?;
```

- **同一个事务**内完成（`TaskRepository.insert` 的契约）
- `'/0/'` 匹配 `^/(\d+/)+$`，因此**不违反** `ck_task_path_format`
- **`depth` 在第 1 步就要写对**（`ck_task_depth_parent` 要求 `parent_id IS NULL ⇔ depth = 0`），
  因此 `parent_id` 与 `depth` 必须同时确定（`parent_id` 由层级策略算出）
- **不写**「`path` 末段必须等于 `id`」的 CHECK：它在第 1 步就会失败
  （CHECK 看不到「同一行即将被更新」这件事）。这条不变式**只能靠两步插入保证**，
  因此 `09-test-plan.md` §3.3 会**专门测它**（插入后立刻回读，断言末段 = `id`）

### 3.6 一条必须写下的**没有**建的约束

| 想法 | 为什么不做 |
|---|---|
| `CHECK (due_date >= created_at::date)` | `created_at` 是 `timestamptz`，`::date` 依赖时区 → 同一行在不同时区下**可能违反**约束。这类「看起来合理但依赖会话设置」的 CHECK 是**恢复时的定时炸弹**。截止日期早于创建日期在业务上**也可能合法**（补录历史任务） |

---

## 4. V801：协作痕迹表

### 4.1 `project.task_comment`

```sql
-- Nexora_Task 协作痕迹表（评论 + 附件 + 变更记录）
-- 依据：docs/modules/Nexora_Task/03-database-design.md §4（V801）

-- ── 任务评论 ──────────────────────────────────────────────────────
--
-- **软删除**（deleted_at）：讨论的上下文会因删除而断裂；且审计里记了
-- task.comment.delete，物理删除会让审计指向一个不存在的 id
-- （02-domain-model.md §4.2，与 M07 的 requirement_comment 同源）。
--
-- **只支持一级回复**：parent_comment_id 只能指向「顶层评论」（parent_comment_id IS NULL 的行）。
-- 库层无法表达「父的父必须为 NULL」（CHECK 看不到另一行）→ 应用层校验；
-- 查询时用 COALESCE(parent_comment_id, id) 分组，让「顶层评论 + 它的所有回复」自然相邻。
CREATE TABLE project.task_comment (
    id                bigserial     PRIMARY KEY,
    tenant_id         bigint        NOT NULL,
    task_id           bigint        NOT NULL,
    content           varchar(4000) NOT NULL,
    parent_comment_id bigint,
    created_at        timestamptz   NOT NULL DEFAULT now(),
    created_by        varchar(64),
    deleted_at        timestamptz,
    deleted_by        varchar(64),

    CONSTRAINT fk_task_comment_task
        FOREIGN KEY (task_id) REFERENCES project.task (id) ON DELETE CASCADE,

    CONSTRAINT fk_task_comment_parent
        FOREIGN KEY (parent_comment_id) REFERENCES project.task_comment (id)
        ON DELETE CASCADE,

    CONSTRAINT ck_task_comment_content_not_blank
        CHECK (length(btrim(content)) > 0),

    CONSTRAINT ck_task_comment_deleted_consistency
        CHECK ((deleted_at IS NULL) = (deleted_by IS NULL)),

    -- 回复不能指向自己
    CONSTRAINT ck_task_comment_self_parent
        CHECK (parent_comment_id IS NULL OR parent_comment_id <> id)
);

CREATE INDEX idx_task_comment_task
    ON project.task_comment (tenant_id, task_id, created_at);
```

> **`ck_task_comment_self_parent` 是 M08 新增的**（M07 的 `requirement_comment` 没有）。
> 理由：库层能表达「不能自回复」，就不该留给应用层。

### 4.2 `project.task_attachment`

```sql
-- ── 任务附件 ──────────────────────────────────────────────────────
--
-- **只存元数据 + 外部对象键**，不存文件内容（M19 Storage 未交付）。
-- 形状与 M07 的 requirement_attachment **逐字相同**（02-domain-model.md §5）。
--
-- storage_key **不允许是 URL**（字符集不含 ':'）：预签名 URL 带签名，
-- 写进库就等于把访问凭据持久化（§57）。这与 M06 的 project_doc_link.url
-- **方向相反**——因为那里的链接**是**用户提供的可点击 URL，
-- 这里的键**是**对象存储的内部标识。
CREATE TABLE project.task_attachment (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    task_id       bigint       NOT NULL,
    file_name     varchar(256) NOT NULL,
    file_size     bigint       NOT NULL,
    content_type  varchar(128),
    storage_key   varchar(512) NOT NULL,
    upload_status varchar(16)  NOT NULL DEFAULT 'PENDING',
    created_at    timestamptz  NOT NULL DEFAULT now(),
    created_by    varchar(64),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    updated_by    varchar(64),

    CONSTRAINT fk_task_attachment_task
        FOREIGN KEY (task_id) REFERENCES project.task (id) ON DELETE CASCADE,

    -- 100MB 是库层兜底（绝对上限）；实际上限由配置项
    -- nexora.task.attachment.max-size-bytes 控制（默认 20MB，更严）
    CONSTRAINT ck_task_attachment_size
        CHECK (file_size > 0 AND file_size <= 104857600),

    -- file_name 是**用户提供的**（可能恶意）：不允许路径分隔符与 '..'
    CONSTRAINT ck_task_attachment_name_no_path
        CHECK (file_name !~ '[/\\]' AND file_name !~ '\.\.'),

    CONSTRAINT ck_task_attachment_name_not_blank
        CHECK (length(btrim(file_name)) > 0),

    -- storage_key 是**后端生成的**，但仍要防「生成逻辑被改坏」：
    -- 只允许安全字符集（**不含 ':'** → 不可能是 URL）
    CONSTRAINT ck_task_attachment_key_format
        CHECK (storage_key ~ '^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$'),

    -- 正则允许了 '.'，因此 a/../b 能通过；拆成第二条 CHECK 拒绝连续的点
    -- （PostgreSQL 正则不支持 lookahead，无法在一条里表达「不含 ..」）
    CONSTRAINT ck_task_attachment_key_no_dotdot
        CHECK (storage_key !~ '\.\.'),

    CONSTRAINT ck_task_attachment_status
        CHECK (upload_status IN ('PENDING', 'READY', 'FAILED'))
);

CREATE INDEX idx_task_attachment_task
    ON project.task_attachment (tenant_id, task_id, created_at);

-- 「处理中的附件」（运维巡检：超过 24 小时仍 PENDING 的附件）
CREATE INDEX idx_task_attachment_pending
    ON project.task_attachment (tenant_id, created_at)
    WHERE upload_status = 'PENDING';
```

### 4.3 `project.task_change_log`

```sql
-- ── 任务变更记录 ──────────────────────────────────────────────────
--
-- **只追加、不可变**（02-domain-model.md §7.2）：仓储接口不提供 update / delete，
-- 用接口形状强制不可变（与 M05 的审计表、M07 的 requirement_change_log 同一做法）。
--
-- **没有 created_at / updated_at 标准审计字段**：本表用 changed_at 作为唯一时间戳
-- （「不可变表无 updated_*」这条例外在这里**第三次**适用）。
--
-- old_value / new_value 的内容禁令（02-domain-model.md §7.3）：
--   ✗ 任务描述正文（可能 20000 字，写进 varchar(512) 会被截断，截断后的「旧值」比没有更误导）
--   ✗ 评论正文
--   ✗ 自定义字段的值（脱敏只认键值形态，认不出「一段看起来正常的敏感信息」）
--   ✗ 附件的 storage_key
--   ✓ 状态名、task_type、优先级 code、负责人/报告人 id、截止日期、标题、标签 id、需求 id、预估工时
CREATE TABLE project.task_change_log (
    id                   bigserial   PRIMARY KEY,
    tenant_id            bigint      NOT NULL,
    task_id              bigint      NOT NULL,
    change_type          varchar(16) NOT NULL,
    field_name           varchar(64),
    old_value            varchar(512),
    new_value            varchar(512),
    operator_id          varchar(64) NOT NULL,
    operator_employee_id bigint,
    as_role              varchar(16) NOT NULL,
    changed_at           timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT fk_task_change_log_task
        FOREIGN KEY (task_id) REFERENCES project.task (id) ON DELETE CASCADE,

    CONSTRAINT ck_task_change_log_type
        CHECK (change_type IN ('FIELD', 'STATUS', 'HIERARCHY', 'LINK')),

    -- FIELD 类型必须有 field_name；其它类型必须没有（双向蕴含）
    CONSTRAINT ck_task_change_log_field
        CHECK ((change_type = 'FIELD') = (field_name IS NOT NULL)),

    -- GOVERNOR 是治理者（数据范围 ALL 的用户在项目内被视作隐式 OWNER）
    CONSTRAINT ck_task_change_log_as_role
        CHECK (as_role IN ('OWNER', 'MEMBER', 'VIEWER', 'GOVERNOR', 'SYSTEM')),

    CONSTRAINT ck_task_change_log_operator_not_blank
        CHECK (length(btrim(operator_id)) > 0)
);

-- 变更记录列表（按时间倒序，最新的在前）
CREATE INDEX idx_task_change_log_task
    ON project.task_change_log (tenant_id, task_id, changed_at DESC);
```

---

## 5. V802：关联表 + 工时表

### 5.1 `project.task_requirement_link`

```sql
-- Nexora_Task 关联表与工时表
-- 依据：docs/modules/Nexora_Task/03-database-design.md §5（V802）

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
```

### 5.2 `project.task_label`

```sql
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
```

### 5.3 `project.task_work_log`

```sql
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
```

---

## 6. 表关系与外键策略

### 6.1 模块内建外键，跨模块**不建**

| 外键 | 建吗 | 理由 |
|---|---|---|
| `task.parent_id → task.id` | ✅ `ON DELETE CASCADE` | 模块内。父任务被删时整棵子树一并删除 |
| `task_comment.task_id → task.id` | ✅ `ON DELETE CASCADE` | 模块内 |
| `task_comment.parent_comment_id → task_comment.id` | ✅ `ON DELETE CASCADE` | 模块内。**注意**：软删除只改 `deleted_at`，**不触发** CASCADE；CASCADE 只在运维直连库物理删除时生效 |
| `task_attachment.task_id → task.id` | ✅ | 模块内 |
| `task_change_log.task_id → task.id` | ✅ | 模块内 |
| `task_work_log.task_id → task.id` | ✅ | 模块内 |
| `task_requirement_link.task_id → task.id` | ✅ | 模块内 |
| `task_label.task_id → task.id` | ✅ | 模块内 |
| `task.project_id → project.project.id` | ❌ | **跨模块**（M06） |
| `task.cycle_id → project.project_cycle.id` | ❌ | **跨模块**（M06） |
| `task.assignee_employee_id → organization.employee.id` | ❌ | **跨模块**（M02） |
| `task_requirement_link.requirement_id → project.requirement.id` | ❌ | **跨模块**（M07） |
| `task_label.label_id → project.project_label.id` | ❌ | **跨模块**（M06） |

**为什么不建跨模块外键**（M07 的规则）：外键会把两个模块的表**在数据库层面焊死**——
一个模块的迁移（改表名、改主键类型、换 schema）会**直接失败**，而失败发生在部署时。
模块边界靠**应用层 Facade**维护，不靠数据库。

**代价与对策**：

| 缺口 | 对策 |
|---|---|
| 需求被物理删除 → 孤儿关联行 | M07 不提供物理删除 → 正常路径不会出现；巡检 SQL（§11.2） |
| 标签被删除 → 孤儿标签行 | 读时容错（显示「标签已删除」）+ 巡检 SQL（§11.3） |
| 迭代被删除 → `task.cycle_id` 悬空 | 读时容错（迭代解析不到 → 显示空）+ 巡检 SQL（§11.4） |
| 员工被删除 → `assignee_employee_id` 悬空 | 员工是**软删除**（`INACTIVE`），不物理删除 → 不会悬空；读时用 `membersOf` 判断「是否仍是项目成员」 |

### 6.2 表关系图

```text
                        ┌──────────────┐
                        │ project.task │◀── 主表（自引用：parent_id → id）
                        └──────┬───────┘
             ┌─────────────┬───┴────┬──────────────┬─────────────┐
             ▼             ▼        ▼              ▼             ▼
      task_comment  task_attachment  task_change_log  task_work_log  task_requirement_link
                                                                     task_label
                                          （以上全部 ON DELETE CASCADE）

  跨模块引用（**无外键**）：
      task.project_id          → M06 project
      task.cycle_id            → M06 project_cycle
      task.assignee/reporter   → M02 employee
      task_requirement_link.requirement_id → M07 requirement
      task_label.label_id      → M06 project_label
```

### 6.3 M13 取数的路径（**必须写清，否则会被绕过**）

```text
M13 Report 要工时汇总
  ✗ 直接 SELECT project.task_work_log      ← 跨模块读表，禁止
  ✓ 调 TaskQueryFacade.workLogsOf(...)     ← 04-api-contract.md §13 定义
```

**为什么必须走 Facade**：直读表会绕过**租户隔离**（Facade 的每个方法都要求 `tenantId`）
与**可见性**（虽然 Facade 不做可见性过滤，但它至少保证了租户边界）。
且直读会让 M08 的表结构变成事实上的公共契约——改列就是跨模块破坏性变更。

---

## 7. 索引与查询场景

### 7.1 八个查询场景与它们的索引

| # | 场景 | SQL 形状 | 用到的索引 | 断言 |
|---|---|---|---|---|
| 1 | 项目内任务列表 | `WHERE tenant_id=? AND project_id=? AND status=? ORDER BY updated_at DESC` | `idx_task_project` | **不出现 `Sort` 节点**（索引已有序） |
| 2 | 缺陷列表 | `... AND project_id=? AND task_type IN ('BUG','INCIDENT','IMPROVEMENT','TECHNICAL_DEBT')` | `idx_task_project_type` | 不出现 `Seq Scan` |
| 3 | 任务池（跨项目） | `WHERE tenant_id=? AND status=? ORDER BY updated_at DESC` | `idx_task_tenant_status` | **★ 不用 `idx_task_project`**（前导列含 `project_id`，用不上） |
| 4 | 子树 | `WHERE tenant_id=? AND path LIKE '/12/45/%'` | `idx_task_path` | `Bitmap Index Scan`（不是 `Seq Scan`）。**若改成 `LIKE '%...%'` 则必然 `Seq Scan`** |
| 5 | 直接子任务 | `WHERE tenant_id=? AND parent_id=?` | `idx_task_parent` | — |
| 6 | 我负责的 | `WHERE tenant_id=? AND assignee_employee_id=? AND status=?` | `idx_task_assignee` | — |
| 7 | 即将到期 | `WHERE tenant_id=? AND project_id=? AND due_date<=? AND status NOT IN ('DONE','CANCELLED','VERIFIED')` | `idx_task_due` | — |
| 8 | 某需求的任务（**反查**） | `WHERE tenant_id=? AND requirement_id=?` | `idx_task_requirement_link_req` | — |

### 7.2 三条**必须写成 EXPLAIN 断言**的（`09-test-plan.md` §3.3 会执行）

```sql
-- 断言 1：子树查询走索引（00-scope §5 坑 #3 —— 方向写反会静默返回空集）
EXPLAIN (ANALYZE, BUFFERS)
SELECT id FROM project.task
 WHERE tenant_id = 1 AND path LIKE '/12/45/%';
-- 期望：Bitmap Index Scan on idx_task_path（**不是** Seq Scan）

-- 断言 2：任务池走 idx_task_tenant_status（不是 idx_task_project）
EXPLAIN (ANALYZE, BUFFERS)
SELECT id FROM project.task
 WHERE tenant_id = 1 AND status = 'TODO'
 ORDER BY updated_at DESC LIMIT 50;
-- 期望：Index Scan using idx_task_tenant_status

-- 断言 3：项目内列表不排序（索引已有序）
EXPLAIN (ANALYZE, BUFFERS)
SELECT id FROM project.task
 WHERE tenant_id = 1 AND project_id = 1 AND status = 'TODO'
 ORDER BY updated_at DESC LIMIT 50;
-- 期望：**没有 Sort 节点**
```

> **为什么这三条要写成 EXPLAIN 断言而不是「性能测试」**：
> 索引失效**不会报错**，只会在数据量上来后表现为「某个页面偶尔很慢」。
> 而 EXPLAIN 断言在 CI 里**立刻**能发现「索引没被用上」——即使测试数据只有 3 行
> （用小表 + `ANALYZE` 后仍能看出计划形状；数据量极小时可能需要
> `SET enable_seqscan = off` 辅助，见 `09-test-plan.md` §3.3 的实现说明）。

### 7.3 索引与查询的**一对多**检查（本稿的自检）

| 索引 | 被哪个场景用 | 有没有索引没被任何场景用？ |
|---|---|---|
| `idx_task_project` | 场景 1 | 否 |
| `idx_task_project_type` | 场景 2 | 否 |
| `idx_task_path` | 场景 4 | 否 |
| `idx_task_parent` | 场景 5 | 否 |
| `idx_task_assignee` | 场景 6 | 否 |
| `idx_task_reporter` | 「我提的 Bug」（D18 的过滤参数） | 否 |
| `idx_task_cycle` | 迭代看板 | 否 |
| `idx_task_due` | 场景 7 | 否 |
| `idx_task_tenant_status` | 场景 3 | 否 |
| `idx_task_comment_task` | 评论列表 | 否 |
| `idx_task_attachment_task` / `_pending` | 附件列表 / 巡检 | 否 |
| `idx_task_change_log_task` | 变更记录列表 | 否 |
| `idx_task_requirement_link_task` / `_req` | 场景 8 + 正向 | 否 |
| `idx_task_label_task` / `_label` | 标签展示 + 按标签筛选 | 否 |
| `idx_task_work_log_task` / `_employee` | 工时列表 / 「我的工时」 | 否 |

**没有冗余索引**（每条都有明确的消费者）。
**一个反例**：`uk_task_code (tenant_id, code)` 已能支撑「按编码查找」，
**不再重复建** `idx_task_code`（M07 的同类判断）。

---

## 8. 数据初始化

**M08 不预置任何业务数据。**

| 项 | 结论 |
|---|---|
| `task` | 任务与缺陷是租户的业务数据，**凭空造出来的任务比没有更糟** |
| `task_seq` | 由首次创建任务时的 `INSERT` 分支自动建立（`ON CONFLICT`） |
| 权限点 | 由 M03 的启动初始化器扫描 `@RequiresPermission` **自动收集**（不在本模块的迁移里） |
| 字典 | **复用 M04 的 `PRIORITY`**（低/中/高/紧急），**不新增字典** |
| 自定义字段定义 | 由租户在 M04 的界面里配置，**不预置** |

---

## 9. 配置项

| 配置项 | 默认 | 约束 | 与库层的耦合 |
|---|---|---|---|
| `nexora.task.tree.max-depth` | `2` | `[0, 10]` | **与 `ck_task_depth_range` 耦合**：改配置必须同时新增迁移改 CHECK |
| `nexora.task.verification.require-distinct-verifier` | `true` | 布尔 | 无（纯应用层，§4.4.4） |
| `nexora.task.link.max-requirements-per-task` | `20` | `[1, 200]` | 无 |
| `nexora.task.label.max-per-task` | `10` | `[1, 100]` | 无 |
| `nexora.task.attachment.max-size-bytes` | `20971520`（20MB） | `[1, 104857600]` | 库层兜底是 **100MB**（`ck_task_attachment_size`），配置只能更严 |
| `nexora.task.list.max-page-size` | `100` | `[1, 500]` | 无 |
| `nexora.task.worklog.max-hours-per-entry` | `24` | `(0, 24]` | **与 `ck_task_work_log_hours` 耦合** |

> **两个「与库层耦合」的配置项**（`tree.max-depth` / `worklog.max-hours-per-entry`）
> **不能只改配置**：CHECK 是写死在迁移里的。**改配置必须同时新增一条迁移**。
> 这条纪律要写进 `07-ui-pages.md` 之外的运维文档——`09-test-plan.md` §3.5 会断言
> 「配置默认值 == 库层 CHECK 的边界值」，让漂移在 CI 里可见。

---

## 10. 容量估算

### 10.1 单行大小与单表规模

| 表 | 单行（含索引开销） | 单租户 3 年行数 | 单租户 3 年磁盘 |
|---|---|---|---|
| `task` | ~1.2 KB | 10 万 – 100 万 | 120 MB – 1.2 GB |
| `task_work_log` | ~0.4 KB | 100 万 – 500 万 | 400 MB – 2 GB |
| `task_comment` | ~0.5 KB | 50 万 – 300 万 | 250 MB – 1.5 GB |
| `task_change_log` | ~0.3 KB | 100 万 – 500 万 | 300 MB – 1.5 GB |
| `task_attachment` | ~0.5 KB | 5 万 – 20 万 | 25 MB – 100 MB |
| `task_requirement_link` | ~0.1 KB | 10 万 – 50 万 | 10 MB – 50 MB |
| `task_label` | ~0.1 KB | 10 万 – 50 万 | 10 MB – 50 MB |
| `task_seq` | ~0.1 KB | 1 | — |

### 10.2 三个需要注意的增长点

| # | 增长点 | 为什么 | 对策 |
|---|---|---|---|
| 1 | **`task_change_log` 是「每次状态流转都追加」** | 一个任务从 `TODO` 走到 `DONE` 至少 3 次流转 → 3 行；加字段修改平均 10 行/任务 | 索引 `(tenant_id, task_id, changed_at DESC)` 保证「取最近 N 条」是索引扫描；**不提供全量导出**（§45） |
| 2 | **`task_work_log` 是「按人按天」** | 100 人团队 × 每工作日 1 条 × 250 天 × 3 年 = **7.5 万行/团队** | 已按 `(tenant_id, employee_id, work_date DESC)` 建索引 |
| 3 | **`task` 的 `description` 是 `varchar(20000)`** | PostgreSQL 的 `varchar(n)` 是**变长**存储（不预分配），但长描述会触发 **TOAST** | 无需处理；但**列表查询必须 `SELECT` 明确列**（不要 `SELECT *`），否则会把描述一起读出来 |

### 10.3 一条必须写下的纪律

> **列表查询必须显式列出需要的列，禁止 `SELECT *`。**
> `task` 表有 `description varchar(20000)`，`SELECT *` 会让每个列表请求
> 都可能读出一大批 TOAST 数据。**这个缺陷的表现是「列表偶尔很慢」**，
> 而它不会在功能测试里暴露——`09-test-plan.md` §3.3 的 EXPLAIN 断言会覆盖它。

---

## 11. 运维巡检 SQL

### 11.1 `task` 的树完整性

```sql
-- ① depth 与 path 段数不一致（应用层 bug 或手工改库）
SELECT id, tenant_id, path, depth
  FROM project.task
 WHERE depth <> (length(path) - length(replace(path, '/', '')) - 1);

-- ② path 末段 ≠ id（两步插入失败）
SELECT id, path FROM project.task
 WHERE substring(path from '/(\d+)/$')::bigint <> id;

-- ③ 孤儿 parent_id（父任务被物理删除后遗留；正常路径不会出现）
SELECT c.id, c.parent_id FROM project.task c
  LEFT JOIN project.task p ON p.id = c.parent_id
 WHERE c.parent_id IS NOT NULL AND p.id IS NULL;

-- ④ 父子的 project_id 不一致（应用层校验被绕过）
SELECT c.id FROM project.task c
  JOIN project.task p ON p.id = c.parent_id
 WHERE c.project_id <> p.project_id;
```

### 11.2 需求关联的孤儿行

```sql
-- 关联的需求已不存在（M07 不提供物理删除，正常路径不会出现）
SELECT l.id, l.task_id, l.requirement_id
  FROM project.task_requirement_link l
  LEFT JOIN project.requirement r ON r.id = l.requirement_id
 WHERE r.id IS NULL;
```

### 11.3 标签的孤儿行

```sql
-- 标签已被 M06 删除（**这是预期的**：M06 提供标签删除）
-- 结果用于评估「有多少任务挂着已删除的标签」
SELECT l.label_id, count(*) AS task_count
  FROM project.task_label l
  LEFT JOIN project.project_label p ON p.id = l.label_id
 WHERE p.id IS NULL
 GROUP BY l.label_id
 ORDER BY task_count DESC;
```

### 11.4 迭代悬空

```sql
-- cycle_id 指向的迭代已不存在
SELECT t.id, t.cycle_id
  FROM project.task t
  LEFT JOIN project.project_cycle c ON c.id = t.cycle_id
 WHERE t.cycle_id IS NOT NULL AND c.id IS NULL;
```

> **§11.2–§11.4 是「跨模块无外键」的代价。** 这三条 SQL 是**接受这个代价的对价**：
> 不建外键换来了模块解耦，代价是**缺口只能靠巡检发现**。
> 把它们写进运维手册（M20/M21 的监控）而不是「希望它不发生」。

### 11.5 附件与状态一致性

```sql
-- 超过 24 小时仍 PENDING 的附件（走 idx_task_attachment_pending）
SELECT id, tenant_id, task_id, file_name, created_at
  FROM project.task_attachment
 WHERE upload_status = 'PENDING' AND created_at < now() - interval '24 hours'
 ORDER BY created_at;
```

---

## 12. 待评审确认

| # | 事项 | 本稿的倾向 |
|---|---|---|
| **D36** | `task` 表 30 列（M07 是 25 列）是否过宽 | 接受。多出的是 `reporter` / `cycle` / `estimated_hours` / `reopened_*` / `verified_*`，每一项都有 §18 的出处 |
| **D37** | `ck_task_completed_consistency` 用「集合蕴含」而非「等值」（因为 `DONE` 对 Bug 不是终态） | 采用集合蕴含 |
| **D38** | `ck_task_reopened_consistency` 用**单向**蕴含（因为 `reopened_at` 要保留为历史） | 采用单向 |
| **D39** | 不建「`path` 末段 = `id`」的 CHECK（只能靠两步插入保证） | 采用；`09-test-plan.md` §3.3 专门测 |
| **D40** | 不建 `CHECK (due_date >= created_at::date)`（时区依赖） | 采用；见 §3.6 |
| **D41** | `task_requirement_link` / `task_label` 不存 `updated_*`（只有 `created_*`） | 采用（关联没有「修改」动作） |
| **D42** | `task_work_log` 加 `version`（工时**可改可删**） | 采用 |
| **D43** | 配置项 `tree.max-depth` / `worklog.max-hours-per-entry` 与库层 CHECK 耦合，改配置要加迁移 | 接受；`09-test-plan.md` §3.5 断言两者一致 |
| **D44** | `project_id NOT NULL` 导致库层不写「草稿可无项目」的约束 | 采用（§4.3） |
| **D45** | 巡检 SQL 是否纳入 CI（还是只进运维手册） | **只进运维手册**；CI 里跑跨模块 JOIN 的巡检会违反模块边界 |

---

## 13. 需查证事项

| # | 需查证 | 本稿的核对结论（**核对日期 2026-09-24**） |
|---|---|---|
| **Q1** | `V1__init_schemas.sql` 里 `project` schema 的注释是否真的覆盖「任务、缺陷」？ | ✅ **已核对**。`COMMENT ON SCHEMA project IS '项目、需求、任务、缺陷、测试用例（M06-M09）'`，且该文件**没有** `task` / `issue` schema |
| **Q2** | `project` schema 是否已存在、无需新建？ | ✅ **已核对**。`V1__init_schemas.sql` 已建 8 个 schema，含 `project` |
| **Q3** | M07 的迁移号段到哪？M08 从 V800 开始是否冲突？ | ✅ **已核对**。M07 是 `V700`/`V701`/`V702`（`db/migration/requirement/`），**V800 起无冲突** |
| **Q4** | M07 的 `requirement_seq` 用的是 `ON CONFLICT DO UPDATE ... RETURNING` 吗？ | ✅ **已核对**。`V700__requirement_core_tables.sql` 第 185–189 行逐字如此，注释还写明「**不跳号**：生成编码的事务回滚时 next_seq 的更新一并回滚」 |
| **Q5** | M07 的 `path` 是两步插入吗？`'/0/'` 是合法中间态吗？ | ✅ **已核对**。`V700` 头部注释第 24–26 行：「path 的末段必须等于自身 id，而 id 由序列在 INSERT 时生成 → **两步插入**……`'/0/'` 是**合法的中间态**，因此**不写**拒绝它的 CHECK」 |
| **Q6** | M07 的附件表是否含 jsonb？形状是什么？ | ✅ **已核对**。`V701__requirement_collaboration.sql` 第 55–96 行：`file_name` / `file_size` / `content_type` / `storage_key` / `upload_status`，**无 jsonb、无数组**。M08 照抄 |
| **Q7** | M07 的 `requirement_change_log` 是否真的没有 `updated_*`？ | ✅ **已核对**。`V701` 第 111–112 行注释：「**没有 created_at / updated_at 标准审计字段**：本表用 changed_at 作为唯一时间戳（与 M05 的 audit_log 同理——『不可变表无 updated_*』这条例外在这里第二次适用）」 |
| **Q8** | M07 的 `RequirementEntity` 是否声明「没有特殊类型列」？ | ✅ **已核对**。注释原文：「**没有特殊类型列**：本表没有 `jsonb` / 数组 / `inet`」 |
| **Q9** | `JsonbStringTypeHandler` 在几个模块里有副本？ | ✅ **已核对**。`com.nexora.system` / `com.nexora.project` / `com.nexora.requirement` **各一份**（M08 不需要） |
| **Q10** | PostgreSQL 的 `CHECK` 里能否用 `CURRENT_DATE`？ | ⚠️ **语法允许，但不可取**。`CURRENT_DATE` 是非 IMMUTABLE 表达式，`pg_dump` 恢复时会因「约束不可重现」失败或产生不一致数据。**本稿把 `work_date` 的未来日期校验放在应用层**（§5.3）。**这是本稿最重要的一处「不写库层约束」的判断** |
| **Q11** | `bigserial` 与 M07 一致吗？ | ✅ **已核对**。M07 的 `requirement.id` 是 `bigserial` |
| **Q12** | M07 的 `varchar_pattern_ops` 索引用法是否照抄？ | ✅ **已核对**。`V700` 第 142–146 行，注释写明「默认操作符类下 LIKE 'prefix%' 用不上 btree 索引（不报错，只在数据量上来后表现为『树视图偶尔很慢』）」 |
