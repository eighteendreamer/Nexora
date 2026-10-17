# Nexora_Deployment（M15）　03　数据库设计

> 承接 `02-domain-model.md`。Schema：**`devops`**（`V1__init_schemas.sql` 的注释：
> 「CI/CD、部署、制品（M14-M16）」）。迁移文件：
> **`backend/modules/Nexora_Deployment/src/main/resources/db/migration/deployment/V1500__deployment_core.sql`**
> （版本段 **1500–1599** —— M14 占 1400–1499，M16 将占 1600–1699）。

---

## 一、四张表总览

| # | 表 | 类型 | 行数级 | 说明 |
|---|---|---|---|---|
| 1 | `devops.deployment_environment` | 主表 | 个位数 | 环境 = 分组 + **审批策略** |
| 2 | `devops.deployment_target` | 主表 | 十位数 | 目标 = M10 服务器 + 目录 + 五段命令 |
| 3 | `devops.deployment_release` | 主表（状态机） | 千位数 | 发布单（八态 + 审批字段 + 快照） |
| 4 | `devops.deployment_step` | **append-only** | 万位数 | 部署历史（每阶段一条） |

⚠️ **没有第 5 张表**：没有「制品」表（M16 的领域）、没有「版本栈」表（`02` §一）、
没有「审批流」表（v1 一级审批 = `deployment_release` 上的两个字段）。

---

## 二、DDL 定稿

> 完整 DDL 见迁移文件（**以文件为准**，本节只摘「有决策的部分」）。
> ⚠️ 迁移文件是**唯一可信实现** —— 本节的摘录若与文件不一致，**以文件为准并修本节**。

### 2.1 环境（`deployment_environment`）

```sql
CREATE TABLE devops.deployment_environment (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    name VARCHAR(64) NOT NULL,
    protection_level VARCHAR(16) NOT NULL DEFAULT 'NORMAL',
    description VARCHAR(200),
    version BIGINT NOT NULL DEFAULT 0,
    created_at / updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_deploy_env_name_shape CHECK (
        btrim(name) <> '' AND btrim(name) = name AND name !~ '[[:cntrl:]]'),
    CONSTRAINT ck_deploy_env_protection CHECK (protection_level IN ('NORMAL','PROTECTED'))
);
CREATE UNIQUE INDEX uk_deploy_env_name ON devops.deployment_environment (tenant_id, name);
```

⚠️ **`btrim(name) = name`**（规范形态）：不写它时 `' prod'` 与 `'prod'` 在唯一索引里是**两个名字**——
一个静默的重复陷阱。值对象会 trim，库层再兜一层（**同一规则两处生效，不是两套实现**：
库层是「最后的门」，不是「另一个判断」）。

⚠️ **环境没有 `deleted_at`**：`02` §2.3 决定「不可删、不可停用」。

### 2.2 目标（`deployment_target`）

关键约束（其余见文件）：

```sql
CONSTRAINT ck_deploy_target_path_shape CHECK (
    deploy_path ~ '^/'
    AND deploy_path !~ '\.\.'
    AND position(chr(10) in deploy_path) = 0
    AND position(chr(13) in deploy_path) = 0
    AND length(deploy_path) <= 512),
CONSTRAINT ck_deploy_target_deploy_command CHECK (
    btrim(deploy_command) <> '' AND length(deploy_command) <= 4096),
CONSTRAINT ck_deploy_target_optional_commands CHECK (
    (pre_check_command IS NULL OR (btrim(pre_check_command) <> '' AND length(pre_check_command) <= 4096))
    AND ... 其余三段同形 ...),
CONSTRAINT ck_deploy_target_health_params CHECK (
    health_check_retries BETWEEN 1 AND 10 AND health_check_interval_seconds BETWEEN 1 AND 60);

CREATE UNIQUE INDEX uk_deploy_target_name
    ON devops.deployment_target (tenant_id, environment_id, name)
    WHERE deleted_at IS NULL;
```

⚠️ **`position(chr(10) in ...)` 而不是 `!~ '[\n\r]'`**：后者依赖
`standard_conforming_strings` 与正则的转义解释（两个开关叠在一起，读的人容易判错）；
`position(chr(10) in x) = 0` 是**无歧义**的写法。

⚠️ **可选命令用「IS NULL OR 非空白」**：`''`（空串）**不被接受**（要么 `NULL`，要么非空白）——
空串会让「有没有配备份」变得不可判断（`00` D204 依赖「有没有配」）。

⚠️ **`server_id` 不建跨模块外键**：M10 的表不在本模块的迁移里，
跨模块 FK 会让「模块自持数据库对象」这条边界破掉（AGENTS.md）。

### 2.3 发布（`deployment_release`）

四条**双向**形状约束（`02` §4.3）：

```sql
-- ① 审批字段
CONSTRAINT ck_deploy_release_approval_shape CHECK (
    (status IN ('APPROVED','RUNNING','SUCCEEDED','FAILED','ROLLED_BACK')
        AND approved_by IS NOT NULL AND approved_at IS NOT NULL)
    OR (status IN ('PENDING_APPROVAL','REJECTED')
        AND approved_by IS NULL AND approved_at IS NULL)
    OR (status = 'CANCELLED')),

-- ② 拒绝理由
CONSTRAINT ck_deploy_release_reject_shape CHECK (
    (status = 'REJECTED' AND reject_reason IS NOT NULL AND btrim(reject_reason) <> '')
    OR (status <> 'REJECTED' AND reject_reason IS NULL)),

-- ③ 开始时间
CONSTRAINT ck_deploy_release_start_shape CHECK (
    (status IN ('RUNNING','SUCCEEDED','FAILED','ROLLED_BACK') AND started_at IS NOT NULL)
    OR (status IN ('PENDING_APPROVAL','APPROVED','REJECTED','CANCELLED') AND started_at IS NULL)),

-- ④ 结束时间 + 失败阶段
CONSTRAINT ck_deploy_release_finish_shape CHECK (
    (status IN ('SUCCEEDED','FAILED','ROLLED_BACK') AND finished_at IS NOT NULL)
    OR (status IN ('PENDING_APPROVAL','APPROVED','RUNNING','REJECTED','CANCELLED')
        AND finished_at IS NULL)),
CONSTRAINT ck_deploy_release_failed_stage CHECK (
    (status IN ('FAILED','ROLLED_BACK')
        AND failed_stage IS NOT NULL
        AND failed_stage IN ('PRE_CHECK','BACKUP','DEPLOY','HEALTH_CHECK','ROLLBACK'))
    OR (status NOT IN ('FAILED','ROLLED_BACK') AND failed_stage IS NULL));
```

⚠️⚠️ **① 的 `OR (status = 'CANCELLED')` 是刻意留白**：
`CANCELLED` 可能来自 `PENDING_APPROVAL`（没批过）**或** `APPROVED`（NORMAL 免审批后取消）——
两种都合法。**用一条「必须 NULL」的约束会把后一种变成非法**。
→ 「双向形状」不等于「每个状态都必须被某一支覆盖」：**先枚举每种状态的真实来源，再写约束**。

⚠️⚠️ **④ 的 `failed_stage IS NOT NULL` 是预实测抓出来的**（见 §四）：
`failed_stage IN (...)` 在 `failed_stage IS NULL` 时求值为 **NULL 而不是 FALSE**，
`NULL OR false` = NULL → **CHECK 通过**（CHECK 只拒绝 FALSE）。
→ **凡是 `IN (...)` / `BETWEEN` / 比较表达式参与 CHECK，都要问「左边的列可空吗」**；
可空就必须显式写 `IS NOT NULL`。

⚠️ **`artifact_ref` 只校验「能安全传给脚本」**（非空白、≤512、无任何空白字符），
**不校验形态**（`02` §六：M16 未交付，形态未定）。

### 2.4 部署历史（`deployment_step`）

```sql
CONSTRAINT ck_deploy_step_skip_shape CHECK (
    (status = 'SKIPPED' AND exit_code IS NULL AND output IS NULL AND truncated = FALSE)
    OR (status <> 'SKIPPED' AND exit_code IS NOT NULL)),
CONSTRAINT ck_deploy_step_time CHECK (finished_at >= started_at);
CREATE INDEX idx_deploy_step_release ON devops.deployment_step (release_id, id);
```

⚠️ **`(release_id, stage)` 刻意<u>不</u>唯一**：健康检查重试会产生**多条** `HEALTH_CHECK`
（预实测 S8 专门验这一点）。读时间线按 `id` 排序。

---

## 三、约束与不变式**逐条对账**（`02` ↔ 库层）

| `02` 的不变式 | 库层落点 | 一致？ |
|---|---|---|
| 环境名 1–64、trim 非空、无控制字符 | `ck_deploy_env_name_shape` + `VARCHAR(64)` | ✅ |
| `protection_level` 两值 | `ck_deploy_env_protection` | ✅ |
| 环境名租户内唯一 | `uk_deploy_env_name` | ✅ |
| 目标名同环境唯一（软删释放） | `uk_deploy_target_name ... WHERE deleted_at IS NULL` | ✅ |
| 部署目录绝对路径、无 `..`、无换行、≤512 | `ck_deploy_target_path_shape` | ✅ |
| `deploy_command` 必填、≤4096 | `ck_deploy_target_deploy_command` | ✅ |
| 四段可选命令「NULL 或非空白」 | `ck_deploy_target_optional_commands` | ✅ |
| 重试 [1,10] / 间隔 [1,60] | `ck_deploy_target_health_params` | ✅ |
| ⚠️ 健康检查**总时长**上限 | ❌ **只在领域层** | ⚠️ **刻意**：它依赖 `maxStepTimeoutSeconds` 与 `maxHealthCheckTotalSeconds` 两个**配置值**；库层不知道配置（`MEMORY.md` 3.6：领域层可比库层严，反向危险） |
| 版本号 `^[A-Za-z0-9._+-]{1,64}$` | `ck_deploy_release_version_label` | ✅ |
| 制品引用形状 | `ck_deploy_release_artifact_ref` | ✅ |
| 回滚类必须指向原发布（双向） | `ck_deploy_release_rollback_shape` | ✅ |
| 审批字段双向 | `ck_deploy_release_approval_shape`（含 CANCELLED 留白） | ✅ |
| 拒绝理由双向 | `ck_deploy_release_reject_shape` | ✅ |
| 开始 / 结束时间双向 | `ck_deploy_release_start_shape` / `..._finish_shape` | ✅ |
| 失败阶段双向 | `ck_deploy_release_failed_stage` | ✅（**修过一次**，见 §四） |
| 状态八态 | `ck_deploy_release_status` | ✅ |
| `kind` 两值 | `ck_deploy_release_kind` | ✅ |
| 并发闸门（同目标至多一条活跃） | `uk_deployment_release_active`（部分唯一索引） | ✅ |
| step 的 SKIPPED 形状（双向） | `ck_deploy_step_skip_shape` | ✅ |
| step 时间单调 | `ck_deploy_step_time` | ✅ |
| ⚠️ **`RUNNING` 不可取消** | ❌ **只在领域层 + 状态机** | ⚠️ **刻意**：库层只能表达「CANCELLED 没有 started_at」；「从 RUNNING 不能走到 CANCELLED」是**迁移规则**，不是行形状 |

⚠️ **三条「只在领域层」的都在上表如实标注** —— 库层管不了「配置相关的上限」与「迁移规则」，
把它们硬塞进 CHECK 会得到一条「依赖会话变量」的约束（不可复现）。

---

## 四、✅「真插一条」预实测（2026-10-17）

**方法**：把 `V1500` 的 DDL 原样建到临时 schema `m15probe`（`devops.` → `m15probe.`），
逐项执行「合法必须成功 / 非法必须被拒」，用 PL/pgSQL 的 `BEGIN…EXCEPTION` 逐项记账。

**结果**：**52 项 = 20 合法 / 32 被拒，51 项首次符合预期，1 项不符 → 修复后 52/52**。

### 4.1 ⚠️⚠️ 抓到的那 1 项（**会静默放行的缺陷**）

| 用例 | 期望 | 首次实测 | 原因 |
|---|---|---|---|
| **R8** `FAILED` 但 `failed_stage IS NULL` | **拒** | **接受** ❌ | `failed_stage IN (...)` 在 NULL 时求值为 **NULL**；`NULL OR false` = NULL；**CHECK 只拒绝 FALSE** |

**修法**：加 `failed_stage IS NOT NULL`（`03` §2.3 ④ 已带注释）。
**复测**：R8 → 被拒 ✅，52/52。

⚠️ **为什么这条值得单独写**：它**不会**在任何「正向用例」里暴露
（正向用例都给 `failed_stage`），也**不会**在代码评审里显眼 ——
只有「**故意插一条非法的**」才会发现。这就是「真插一条」的全部价值。

### 4.2 逐组结果

| 组 | 项数 | 合法 | 被拒 | 覆盖的点 |
|---|---|---|---|---|
| 环境 E1–E7 | 7 | 2 | 5 | 规范形态 / 控制字符 / 枚举 / 租户内唯一 / **跨租户可同名** |
| 目标 T1–T12 | 12 | 3 | 9 | 五段齐全 / 相对路径 / `..` / 空白命令 / 重试与间隔边界 / **可选命令为空白串** / 同环境重名 / FK / **软删后同名可重建** |
| 发布 R1–R22 | 22 | 11 | 11 | 八态形状 / 审批双向 / 拒绝理由双向 / **CANCELLED 的两种来源** / 版本号 / `artifact_ref` / **回滚指向双向** |
| 历史 S1–S9 | 9 | 3 | 6 | SKIPPED 双向 / 非 SKIPPED 必须带退出码 / 段枚举 / 时间单调 / **同 stage 多条（重试）** / FK |
| 闸门 R23–R24 | 2 | 1 | 1 | **同目标第二条活跃发布被拒** / 收尾后可再发起 |

### 4.3 顺带验掉的「我不确定」的写法

| 写法 | 结论 |
|---|---|
| `position(chr(10) in x) = 0` | ✅ 可靠（比 `!~ '[\n\r]'` 少两个解释开关） |
| `x ~ '^[A-Za-z0-9._+-]{1,64}$'` | ✅ `{n}` 在 255 以内正常（`MEMORY.md` 3.1⑦） |
| `btrim(name) = name` | ✅ 能拦住首尾空白 |
| 部分唯一索引 `WHERE deleted_at IS NULL` | ✅ 软删后同名可重建（T12） |
| 部分唯一索引 `WHERE status IN (...)` | ✅ 活跃闸门生效、收尾后释放（R23/R24） |
| `TEXT` 列存 `\0` | ⚠️ **PG 直接报错**（`null character not permitted`）→ 不需要额外 CHECK（`02` §3.2 不变式 3 的 `\0` 由类型本身保证） |
| `finished_at >= started_at` | ✅ 能拦住倒序（S7） |

---

## 五、索引与保留

| 索引 | 用途 |
|---|---|
| `uk_deploy_env_name` | 环境重名 |
| `uk_deploy_target_name`（部分） | 目标重名（软删释放） |
| `idx_deploy_target_env`（部分） | 环境页的目标列表 |
| **`uk_deployment_release_active`**（部分） | **并发闸门**（`01` D207） |
| `idx_deploy_release_list` | 发布列表（租户 + 时间倒序） |
| `idx_deploy_release_target` | 目标下的发布历史 |
| `idx_deploy_step_release` | 时间线（`release_id, id`） |

⚠️ **没有保留期 / 没有清理任务**（`00` §五 #3）：部署历史是**审计材料**，
删它等于删证据。若将来要加，必须有独立的调度器 + 独立的保留期配置。

---

## 六、下一步

`04-api-contract.md`：端点清单（环境 4 + 目标 5 + 发布 7 + 限额 1 ≈ 17 条）、
428 清单、八态的状态迁移动作如何映射到端点（`approve` / `reject` / `cancel` / `start` /
`rollback` 是**动作端点**而不是 PATCH 状态字段 —— 状态不能由客户端置位，
`MEMORY.md` 4.8）。
