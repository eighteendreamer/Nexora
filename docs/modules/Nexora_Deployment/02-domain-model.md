# Nexora_Deployment（M15）　02　领域模型

> 承接 `01` 的 D201–D215。本文档定稿 **3 个聚合 + 1 个 append-only + 8 个枚举/值对象族**、
> **20 个错误码**、**4 个配置键**。

---

## 一、聚合清单

| # | 对象 | 表 | 一句话 |
|---|---|---|---|
| 聚合 1 | `DeployEnvironment` | `devops.deployment_environment` | 环境 = 分组 + **审批策略**（`PROTECTED` 的发布必须审批） |
| 聚合 2 | `DeployTarget` | `devops.deployment_target` | 目标 = M10 服务器 + 部署目录 + **四段命令** + 健康检查参数 |
| 聚合 3 | `DeploymentRelease` | `devops.deployment_release` | 一次发布（含审批字段与状态机） |
| append-only | `DeploymentStep` | `devops.deployment_step` | 每阶段一条（输出 / 耗时 / 结果）—— **部署历史** |

⚠️ **没有「Version」表**：`version` 是 `DeploymentRelease` 的一个字段（字符串），
不是独立实体（`00` §1.1 #4 —— 平台不管理制品版本栈，见 D8）。

---

## 二、`DeployEnvironment` 聚合

### 2.1 字段

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` | bigserial | —— |
| `tenant_id` | bigint | NOT NULL |
| `name` | varchar(64) | 租户内唯一（**软删后释放**）；`EnvironmentName` 值对象 |
| `protection_level` | varchar(16) | `NORMAL` / `PROTECTED`（枚举，CHECK） |
| `description` | varchar(200) | 可空 |
| `version` | bigint | 乐观锁（编辑冲突 → 409） |
| `created_at` / `updated_at` | timestamptz | —— |

### 2.2 不变式

1. `name`：1–64 字符，trim 后非空，**不含控制字符与换行**；
2. `protection_level` ∈ {`NORMAL`, `PROTECTED`}；
3. ⚠️ **`PROTECTED → NORMAL` 的降级是允许的，但必须留审计**（D214 的
   `DEPLOY_ENVIRONMENT_SAVE`）——它是「把一个受保护环境变成不受保护」，
  等于**关掉审批**（`05` §一 的判据：这个旋钮必须可查）。

### 2.3 行为

| 方法 | 语义 |
|---|---|
| `rename(name, operator, now)` | 改名（不变式 1） |
| `changeProtection(level, operator, now)` | 改保护级别（⚠️ 审计在服务层写） |
| `changeDescription(text, operator, now)` | 改描述 |

⚠️ **没有 `delete()`**：环境有历史发布引用 → **只停用？** 不 —— 环境没有 `enabled`
（停用环境会让「为什么这条发布不能再发」变得含糊）。
**决定**：环境**不可删、不可停用**；要「不再使用」就把它的目标都停用。
⚠️ 这与「有历史引用的实体不删、只停用」（`MEMORY.md` 4.14）**不冲突**：
它的意思是「不要物理删」；这里连「停用」都不给，是因为**环境本身没有行为**
（有行为的是 Target）。

---

## 三、`DeployTarget` 聚合

### 3.1 字段

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` | bigserial | —— |
| `tenant_id` | bigint | NOT NULL |
| `environment_id` | bigint | NOT NULL（FK 到本模块环境表） |
| `server_id` | bigint | NOT NULL（**M10 的 id，跨模块只存 id 不建 FK**） |
| `name` | varchar(64) | 同环境内唯一（软删后释放）；`TargetName` |
| `deploy_path` | varchar(512) | **绝对路径**、无 `..`、无换行；`TargetPath` |
| `pre_check_command` | text | 可空；≤ 4096；无 NUL |
| `backup_command` | text | 可空；⚠️ `PROTECTED` 环境的发布**必填**（D204，**发起时**校验） |
| `deploy_command` | text | **必填**；≤ 4096；无 NUL |
| `health_check_command` | text | 可空（空 = 不做健康检查） |
| `rollback_command` | text | 可空（空 = 失败后不自动回滚，直接 `FAILED`） |
| `health_check_retries` | int | [1, 10]，默认 3 |
| `health_check_interval_seconds` | int | [1, 60]，默认 5 |
| `enabled` | boolean | 停用后不能发起新发布（历史保留） |
| `version` | bigint | 乐观锁 |
| `created_at` / `updated_at` | timestamptz | —— |

### 3.2 不变式

1. `name`：1–64，trim 非空，无控制字符；
2. `deploy_path`：**以 `/` 开头**、不含 `..` 段、不含换行、≤ 512；
3. 命令：trim 后非空（除可空的三段）、≤ `max-command-length`（配置，默认 4096）、**不含 `\0`**；
4. `health_check_retries` ∈ [1, 10]；`health_check_interval_seconds` ∈ [1, 60]；
5. ⚠️ **总时长上限**：`retries × (HEALTH_CHECK_ATTEMPT_TIMEOUT_SECONDS + intervalSeconds)` ≤
   `maxHealthCheckTotalSeconds`（默认 300）——
   ⚠️ **在保存时**就拒（D205），否则执行期才发现「健康检查要跑 20 分钟」；
   ⚠️⚠️ **单次尝试超时是常量 30 秒，不是「单段执行超时 600 秒」** ——
   设计稿最初写的是 `retries × (maxStepTimeoutSeconds + intervalSeconds)`，
   但**代入默认值就自相矛盾**：`3 × (600 + 5) = 1815 > 300`，即默认参数下
   **任何健康检查都保存不了**（M15 实现期实测发现，2026-10-18）。
   一个探活命令跑 10 分钟本身就是配置错误 → 给它独立的 30 秒常量。
   修正后：默认 `3 × (30 + 5) = 105 ≤ 300` ✓；上限 `10 × (30 + 60) = 900 > 300` → 被拒
   （这正是这条不变式要挡的情形）；
6. ⚠️ **`healthCheckCommand` 为空时，`retries` / `interval` 仍必须有合法值**
   （不是「无所谓」——它们要被序列化与展示；给默认值而不是 null）。

### 3.3 行为

| 方法 | 语义 |
|---|---|
| `update(...)` | 全量替换四段命令与健康检查参数（`PATCH` 的 `null` = 不改） |
| `enable(operator, now)` / `disable(operator, now)` | 幂等 |
| `softDelete(operator, now)` | 软删（发布历史保留 —— 历史里存了 `target_name_snapshot`） |

⚠️ **`softDelete` 而不是物理删**：`deployment_release` 引用它（历史要能解释「当时部署到哪」）。

---

## 四、`DeploymentRelease` 聚合（核心）

### 4.1 字段

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` | bigserial | —— |
| `tenant_id` | bigint | NOT NULL |
| `target_id` | bigint | NOT NULL |
| `target_name_snapshot` | varchar(64) | **快照**（目标改名/软删后历史仍可读） |
| `environment_id` | bigint | NOT NULL |
| `environment_name_snapshot` | varchar(64) | **快照** |
| `protection_snapshot` | varchar(16) | **快照**：发起时的保护级别（⚠️ 之后环境改级别**不影响**这条发布） |
| `version_label` | varchar(64) | `VersionLabel`（`[A-Za-z0-9._+-]{1,64}`） |
| `artifact_ref` | varchar(512) | 可空（`00` §1.3：M16 未交付，只记录不解析） |
| `kind` | varchar(16) | `DEPLOY` / `ROLLBACK` |
| `rollback_of_release_id` | bigint | 可空；⚠️ `kind='ROLLBACK'` 时**必填**（双向 CHECK） |
| `status` | varchar(24) | 八态（§4.2） |
| `requested_by` | varchar(128) | 发起人（审计形态：字符串 id） |
| `requested_at` | timestamptz | NOT NULL |
| `approved_by` | varchar(128) | 可空（`NORMAL` 环境的免审批发布 = **发起人自己**，见 §4.4） |
| `approved_at` | timestamptz | 可空 |
| `reject_reason` | varchar(200) | 可空；⚠️ `status='REJECTED'` 时**必填** |
| `started_at` / `finished_at` | timestamptz | 可空 |
| `failed_stage` | varchar(24) | 可空；`FAILED` / `ROLLED_BACK` 时必填 |
| `created_at` / `updated_at` | timestamptz | —— |

⚠️ **没有 `version` 列**：状态迁移用**条件更新**（`WHERE status = <期望>`），
影响 0 行 = 被别人抢先（`MEMORY.md` 4.15：「没有版本列且只能一个人领到 → 条件更新」）。
⚠️ 与 `DeployTarget` / `DeployEnvironment` 的乐观锁**是两回事**：那两个是**编辑冲突**，
这里是**状态竞争**。

### 4.2 ⚠️ 状态机（八态，**终态五个**）

```text
                 ┌─────────────── reject ──────────────> REJECTED  (终)
                 │
NORMAL 环境 ──> APPROVED ──start──> RUNNING ──ok──> SUCCEEDED (终)
                 │                    ├──fail（无 rollbackCommand）──> FAILED (终)
PROTECTED ──> PENDING_APPROVAL       └──fail（回滚成功）────────────> ROLLED_BACK (终)
                 │
                 ├──cancel──> CANCELLED (终)
                 └──approve──> APPROVED
APPROVED ──cancel──> CANCELLED (终)
```

| 当前 | 允许的动作 | 结果 |
|---|---|---|
| `PENDING_APPROVAL` | `approve` / `reject` / `cancel` | `APPROVED` / `REJECTED` / `CANCELLED` |
| `APPROVED` | `start` / `cancel` | `RUNNING` / `CANCELLED` |
| `RUNNING` | `finishSucceeded` / `finishFailed` / `finishRolledBack` | 三个终态 |
| 五个终态（`SUCCEEDED` / `FAILED` / `ROLLED_BACK` / `REJECTED` / `CANCELLED`） | ❌ **任何动作都拒**（409 `DEPLOY_RELEASE_STATE_INVALID`） | —— |

⚠️⚠️ **`RUNNING` **不可取消**（关键决定）**：
部署执行到一半时取消，会留下「目标机上不知道是哪个版本」的半成品状态 ——
比让它跑完再回滚**更危险**。要撤销请在结束后**发起回滚**（`kind=ROLLBACK`）。
→ `cancel` 在 `RUNNING` 上 → **409**，文案写明「执行中不能取消；结束后可发起回滚」。

⚠️ **`APPROVED` 是独立状态**（`00` D5）：审批与执行分开 ——
「批了但今天不发」合法；执行者可以是另一个人。

### 4.3 ⚠️ 双向形状（字段的「何时必有 / 必无」）

| 字段 | 必有 | 必无 |
|---|---|---|
| `approved_by` / `approved_at` | `APPROVED` / `RUNNING` / 三个执行终态 | `PENDING_APPROVAL` / `REJECTED` / `CANCELLED`（取消前没批） |
| `reject_reason` | `REJECTED` | 其余全部 |
| `started_at` | `RUNNING` / 三个执行终态 | `PENDING_APPROVAL` / `APPROVED` / `REJECTED` / `CANCELLED` |
| `finished_at` / `failed_stage` | 三个执行终态（`SUCCEEDED` 的 `failed_stage` = null） | 其余 |
| `rollback_of_release_id` | `kind='ROLLBACK'` | `kind='DEPLOY'` |

⚠️ **库层 CHECK 逐条对账**（`03` §三）：双向形状必须**成对**写，
只写一半（「REJECTED 必须有 reason」）而漏另一半（「非 REJECTED 不能有 reason」）
会让「先拒绝再取消」留下一条自相矛盾的记录。

### 4.4 ⚠️ `NORMAL` 环境的免审批：`approved_by` = **发起人自己**

- `NORMAL` 环境发起 → 直接 `APPROVED`，`approved_by = requested_by`、`approved_at = requested_at`；
- ⚠️ 这不是「自批」（四眼只对 `PROTECTED` 生效）—— 它是**如实记录「免审批」**：
  `protection_snapshot='NORMAL'` + `approved_by == requested_by` 这两条一起读，
  就能看出「这次没有第二个人」。
- ⚠️ **仍然写审计**（`DEPLOY_RELEASE_CREATE`）—— 「免审批」本身要能查（`00` D5）。

### 4.5 行为

| 方法 | 前置 | 语义 |
|---|---|---|
| `approve(operator, now)` | `PENDING_APPROVAL`；`operator != requested_by` | → `APPROVED` |
| `reject(operator, reason, now)` | `PENDING_APPROVAL`；`operator != requested_by` | → `REJECTED`（reason 必填） |
| `cancel(operator, now)` | `PENDING_APPROVAL` / `APPROVED` | → `CANCELLED` |
| `markRunning(now)` | `APPROVED` | → `RUNNING`（`started_at`） |
| `markSucceeded(now)` | `RUNNING` | → `SUCCEEDED` |
| `markFailed(stage, now)` | `RUNNING` | → `FAILED`（`failed_stage`） |
| `markRolledBack(stage, now)` | `RUNNING` | → `ROLLED_BACK`（`failed_stage` = 失败的那一段） |

⚠️ **所有方法都 `requireStatus(...)`**（照 M14 `PipelineRun` 的形状）；
非法迁移抛 `DEPLOY_RELEASE_STATE_INVALID`（409）。

### 4.6 工厂

```java
DeploymentRelease.request(target, environment, versionLabel, artifactRef, kind,
                          rollbackOfReleaseId, operator, now)
```
构造器内决定初始状态：
- `environment.protectionLevel == PROTECTED` → `PENDING_APPROVAL`
- 否则 → `APPROVED`（`approved_by = operator`）

⚠️ **`kind='ROLLBACK'` 且目标没有 `rollbackCommand` → 400**（在工厂里拒：
「这个目标没有配置回滚命令」）。

---

## 五、`DeploymentStep`（append-only）

| 字段 | 类型 | 约束 |
|---|---|---|
| `id` | bigserial | —— |
| `tenant_id` | bigint | NOT NULL |
| `release_id` | bigint | NOT NULL |
| `stage` | varchar(24) | 五段枚举 |
| `status` | varchar(16) | `SUCCEEDED` / `FAILED` / `SKIPPED` |
| `exit_code` | int | 可空（`SKIPPED` 时必空） |
| `output` | text | 可空（`SKIPPED` 时必空）；**已截断**（D210） |
| `truncated` | boolean | NOT NULL DEFAULT false |
| `started_at` / `finished_at` | timestamptz | NOT NULL |
| `created_at` | timestamptz | NOT NULL |

⚠️ **append-only**：仓储**没有** `update` / `delete` 方法（照 M14 的 run log；
`09` 有一条守卫断言「仓储接口里不存在这两个方法」）。
⚠️ **顺序**：`(release_id, stage)` **不唯一**（健康检查重试会产生多条 `HEALTH_CHECK`）——
按 `id` 排序读。⚠️ 这一点在 `03` 的索引里体现（不能建 `(release_id, stage)` 唯一索引）。

---

## 六、值对象族

| 值对象 | 规则 | 违反的错误码 |
|---|---|---|
| `EnvironmentName` / `TargetName` | 1–64，trim 非空，无控制字符/换行 | `DEPLOY_NAME_INVALID` |
| `VersionLabel` | `^[A-Za-z0-9._+-]{1,64}$` | `DEPLOY_VERSION_LABEL_INVALID` |
| `ArtifactRef` | 可空；1–512；**无空白、无换行、无 `\0`** | `DEPLOY_ARTIFACT_REF_INVALID` |
| `DeployCommand` | 1–`maxCommandLength`；无 `\0` | `DEPLOY_TARGET_COMMAND_INVALID` |
| `TargetPath` | `/` 开头；无 `..` 段；无换行；≤ 512 | `DEPLOY_TARGET_PATH_INVALID` |

⚠️ **`ArtifactRef` 不做格式校验**（不校验 `docker://` / URL / 路径形态）：
M16 未交付 → 它的合法形态**未定**；现在校验等于**猜一个将来会被推翻的契约**
（`MEMORY.md` 1.11：结论对但理由错更麻烦）。只校验「能安全传给脚本」的形状。

---

## 七、错误码族（**20 个**；HTTP 码在 `04` 定稿）

| # | 码 | 场景 | HTTP（预告） |
|---|---|---|---|
| 1 | `DEPLOY_ENVIRONMENT_NOT_FOUND` | 不存在/跨租户 | 404 |
| 2 | `DEPLOY_ENVIRONMENT_NAME_DUPLICATE` | 租户内重名 | 409 |
| 3 | `DEPLOY_TARGET_NOT_FOUND` | 不存在/跨租户/软删 | 404 |
| 4 | `DEPLOY_TARGET_NAME_DUPLICATE` | 同环境内重名 | 409 |
| 5 | `DEPLOY_TARGET_DISABLED` | 对停用目标发起发布 | 409 |
| 6 | `DEPLOY_NAME_INVALID` | 环境/目标名形状 | 400 |
| 7 | `DEPLOY_TARGET_PATH_INVALID` | 部署目录形状 | 400 |
| 8 | `DEPLOY_TARGET_COMMAND_INVALID` | 命令空/超长/含 NUL | 400 |
| 9 | `DEPLOY_TARGET_HEALTH_INVALID` | 重试/间隔/总时长越界 | 400 |
| 10 | `DEPLOY_RELEASE_NOT_FOUND` | 发布不存在/跨租户 | 404 |
| 11 | `DEPLOY_RELEASE_ALREADY_ACTIVE` | 并发闸门（同目标已有活跃发布） | 409 |
| 12 | `DEPLOY_RELEASE_STATE_INVALID` | 状态机拒绝（含「执行中不能取消」） | 409 |
| 13 | `DEPLOY_SELF_APPROVAL` | 自批（四眼） | 409 |
| 14 | `DEPLOY_BACKUP_REQUIRED` | `PROTECTED` 缺备份命令 | 400 |
| 15 | `DEPLOY_VERSION_CONFLICT` | 乐观锁冲突（环境 / 目标的 `PATCH` 与 `DELETE`） | 409 |
| 16 | `DEPLOY_VERSION_LABEL_INVALID` | 版本号形状 | 400 |
| 17 | `DEPLOY_ARTIFACT_REF_INVALID` | 制品引用形状 | 400 |
| 18 | `DEPLOY_SERVER_NOT_FOUND` | M10 里服务器不存在 | 404 |
| 19 | `DEPLOY_EXECUTOR_UNAVAILABLE` | **执行通道不可用**（M10 模块缺失 / 命令被闸门拒） | 502 |
| 20 | `DEPLOY_STEP_DANGEROUS_COMMAND` | 某阶段命令命中危险规则 | 502 |

⚠️ **19 与 20 分开**：19 是「通道坏了」（配置/部署问题），20 是「你的脚本里有危险命令」
（**用户要改脚本**）—— 两者的「下一步动作」不同，不能合成一个码
（`MEMORY.md` 4.5：复用前问「调用方拿到它会往哪个方向查」）。

---

## 八、配置键（`DeployConfigKeys`，**恰好 4 个**）

| 键 | 默认 | 用途 |
|---|---|---|
| `nexora.deployment.release.max-output-kb` | 64 | 每阶段输出截断上限 |
| `nexora.deployment.health.max-retries` | 10 | 健康检查重试**上限**（值对象用它夹取） |
| `nexora.deployment.health.max-interval-seconds` | 60 | 间隔上限 |
| `nexora.deployment.command.max-length` | 4096 | 单段命令长度上限 |

⚠️⚠️ **不登记「不打算接线」的键**：M14 登记了
`max-concurrent-per-tenant` 却从未有执行点（`O-54`）——那是**看起来可配、实际无效**的坑。
→ M15 的并发闸门是**数据库唯一索引**（D207），**没有**「租户级并发上限」这个配置。

⚠️ 上限类配置的**读处夹取**（`MEMORY.md` 4.16）：值对象构造时用配置值，
但**硬上限**（如 `retries` 的 10）是常量 —— 配置只能**收紧**，不能突破常量。

⚠️ **两个上限是常量而不是配置键**（否则就变成 6 个键）：
`HEALTH_CHECK_ATTEMPT_TIMEOUT_SECONDS = 30`（健康检查单次尝试超时）与
`MAX_HEALTH_CHECK_TOTAL_SECONDS = 300`（健康检查总时长）——
前者是「探活命令该多快返回」的工程判断，后者是 §3.2 不变式 5 的右端。

---

## 九、⚠️ 已知边界与登记（如实，不冒充已覆盖）

| # | 边界 | 说明 |
|---|---|---|
| 1 | **不消费 M14 的 pipeline** | `00` D2；`ROADMAP` M15 块登记为 v1.1 |
| 2 | **只有 `STOP_AND_REPLACE`** | `00` §1.2；Rolling 需要实例模型 |
| 3 | **不管理制品版本栈** | 回滚只能回到「上一次成功发布的 `version`」（D8） |
| 4 | **不注入秘密** | `00` §1.7；凭据由目标机既有配置提供 |
| 5 | **部署输出不脱敏** | D210；UI 必须写明 |
| 6 | **`RUNNING` 不可取消** | §4.2；半成品状态比跑完更危险 |
| 7 | **无 `api` 包** | `01` D213；v1 无消费者 |
| 8 | **无定时任务 / 无保留期** | `00` §五 #3；部署历史是审计材料 |
| 9 | **多机批量发布不做** | 需要「批次 + 部分失败」语义（M16 的分发） |
| 10 | **一级审批（一人）** | 多级 / 会签是 v1.1 |
| 11 | **健康检查只支持「命令 + 退出码」** | 不做 HTTP 探针 / 端口探针（那是 M12 的探测能力；本模块不重复造） |

---

## 十、下一步

`03-database-design.md`：**V1500 起**（M14 占 1400–1499），`devops` schema；
写完 DDL 立刻在**临时 schema** 里做「真插一条」（逐条验双向 CHECK / 部分唯一索引 /
`(release_id, stage)` 不唯一 / 路径与命令的 CHECK）。
