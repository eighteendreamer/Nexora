# Nexora_CICD（M14）　02　领域模型

> 承接 `00-scope.md`（D1–D12）与 `01-module-design.md`（D101–D113）。本文决策编号 **D201+**。
> 核心纪律：**不变式放进构造器**（唯一不可绕过处）；**状态机的非法转换逐条列出**；
> **每个字段的读写方向写清楚**（写-only 的秘密与只读快照）。

---

## 一、聚合清单（**3 个聚合 + 1 个 append-only + 2 个配置记录 + 2 个纯函数服务**）

| 类别 | 对象 | 落库 | 说明 |
|---|---|---|---|
| 聚合 1 | `GitRepository`（含 `GitProvider` 值对象）| `devops.ci_repository` | 外部 Git 的引用 + webhook token（哈希） |
| 聚合 2 | `CiPipeline` | `devops.ci_pipeline` | 定义（YAML 原文 + parsed 快照 + revisionNo）+ 触发配置 + 启用态 |
| 聚合 3 | `PipelineRun` | `devops.ci_run` | 运行（状态机 + 快照字段 + 取消位）——**只存粗粒度进度**（D203） |
| append-only | `PipelineRevision` | `devops.ci_pipeline_revision` | 每次保存追加一版（run 回溯「当时用的定义」） |
| append-only | `RunLogSegment` | `devops.ci_run_log` | 步骤级分段日志（**先脱敏后落库**——D105） |
| 配置记录 | `CiVariable` / `CiSecret` | `devops.ci_variable` / `ci_secret` | 变量（明文）/ 秘密（密文，write-only） |
| 纯函数 | `PipelineYamlParser` | — | YAML → `PipelineDefinition`（D103 的三层防护在此） |
| 纯函数 | `CommandAssembler` | — | 变量/秘密 → 命令前缀（D104 的 POSIX 转义在此） |

**领域语言（词辨析——`00` §5.3 的落点在类型上）：**

| 词 | 含义 | 不是什么 |
|---|---|---|
| **Pipeline** | **定义**（YAML + 触发配置）——可编辑的资产 | 不是一次执行 |
| **Run** | **一次执行**（快照 + 状态机） | 不改定义；重试 = 新 Run |
| **Stage / Step** | 定义里的**两级串行**（D4） | v1 无并行 |
| **Revision** | 定义的**一次保存**（append-only） | 不是 Git 的 commit（那是用户脚本的事） |
| **Variable / Secret** | 注入脚本的**值**；前者明文可回显、后者 write-only | 都不是 M10 的 `server_credential`（执行通道的凭据是 M10 的事） |

---

## 二、`GitRepository` 聚合

### 2.1 字段

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` / `tenantId` / `version` | 标准四件套 | 乐观锁 + 租户隔离 |
| `name` | `RepositoryName` 值对象 | 租户内唯一（部分唯一索引，软删释放——照 M17） |
| `providerKind` | `GitProviderKind` 枚举 | `GITEA` / `GITLAB` / `GITHUB`（决定 webhook 载荷解析分支） |
| `repoUrl` | `RepoUrl` 值对象 | **只接受 `https://`**（写-only 语义：`ssh://` 的凭据管理是另一族问题——登记） |
| `defaultBranch` | `BranchName` 值对象 | 默认 `main`；触发匹配用 |
| `webhookTokenHash` | String | **只存哈希**（`SHA-256`）；签发时回显一次（D205） |
| `checkoutSecretKey` | String（可空）| ⚠️ **不是密文**——引用 `ci_secret` 的**键名**（脚本侧 `$NX_SECRET_<KEY>` 用）；无新存储 |
| `enabled` | boolean | 停用后不接受 webhook（触发在入口被拒） |
| `createdAt/By` `updatedAt/By` | 标准 | — |

### 2.2 不变式（构造器/领域方法强制；`03` 逐条与库层 CHECK 对账）

1. `repoUrl` 必须 `https://` 开头且不含空白（值对象层；**防「URL 里夹参数」的同族注入面**——照 M17 的 HostName 纪律）；
2. `webhookTokenHash` 非空（创建即签发）；
3. `checkoutSecretKey` 若有 → 形状合法（等于秘密键名的形状）；
4. 停用（`enabled=false`）→ **webhook 入口拒收**（`REPOSITORY_DISABLED`——不是静默忽略）。

### 2.3 行为

`rename` / `changeBranch` / `disable` / `enable`（幂等——照 M17）/ `rotateWebhookToken`（**旧 token 立即失效**——哈希替换）/ 软删。

---

## 三、`CiPipeline` 聚合

### 3.1 字段

| 字段 | 类型 | 说明 |
|---|---|---|
| `name` | `PipelineName` | 仓库内唯一（部分唯一索引 `(tenant, repo_id, name)`） |
| `repositoryId` | long | 归属仓库（不可换——**换仓库 = 新建**，照 M17 的「kind 不可变」精神） |
| `yamlText` | text | **原文**（审计/回显的事实来源）；≤ 64 KB（与 M17 的 SqlText 同尺） |
| `parsedJson` | jsonb | 解析快照（结构见 §3.2——**保存时由解析器产出**，触发时不再解析） |
| `revisionNo` | int | 每次保存 +1（从 1 起） |
| `triggers` | jsonb | 触发配置（`{manual: true, webhook: {events: ["push"], branches: ["main"]}, schedule: {cron: "0 2 * * *"}}`——形状见 `04`）|
| `runnerServerId` | long | ⚠️ **Runner = M10 服务器**（D2）；执行前**每次校验归属与存在**（M10 可删服务器——悬空引用要显式报错） |
| `enabled` | boolean | 停用 → 三种触发全拒 |
| `version` / 标准 | | 乐观锁 |

### 3.2 `PipelineDefinition`（parsed 的内存形状——也是 `parsed_json` 的读写形状）

```text
PipelineDefinition(stages: List<Stage>)
  Stage(name, steps: List<Step>)
    Step(name, run, timeoutSeconds?)          // run ≤ 单个 step 的命令原文
```

jsonb 往返的形状守卫：**JSON 键集合恰好 = record 分量**（照 M17 5.7 纪律——派生 getter 不存在）。

### 3.3 不变式

1. 解析成功是保存的**前置**（三层防护全过——D103）；
2. `stages` 至少一个；每 stage 至少一个 step；**step 名在 pipeline 内唯一**（运行日志与状态都按名寻址）；
3. `run` 非空、≤ 8 KB（单步命令上限——与 M10 的通道上限远低，留足余量）；
4. `runnerServerId > 0`；`triggers` 至少有一种（否则「建了但永远不会跑」——fail-closed）；
   ⚠️ **实现期细化（2026-10-13）**：`webhook` 存在时 `events` **非空**——匹配语义要求
   「events 含该事件名」，空 events = 永远不命中 = **静默失效的配置**（与第 4 条同判据，显式拒）；
   `branches` 空列表 = 全部分支（合法，`04` §3.4）；
5. `revisionNo` 由聚合的 `save()` 自增（**只在一处**——照 M17 的版本递增纪律）；
6. **enabled 不冻结编辑**（照 M17：停用不禁止改配置）。

### 3.4 行为

`update(yamlText, triggers, runnerServerId, operator, now)`（解析 + 校验 + revisionNo+1 + **追加 revision**）/
`disable` / `enable` / 软删（**运行历史保留**——快照字段的既有判据）。

---

## 四、`PipelineRun` 聚合

### 4.1 字段

| 字段 | 类型 | 说明 |
|---|---|---|
| `pipelineId` | long | 引用 |
| `pipelineNameSnapshot` / `repositoryId` | 快照 | 改名的既有判据（旧 run 不改史） |
| `revisionNo` | int | **这条 run 用的定义版本**（D201 的核心可追溯） |
| `runnerServerId` | long | 执行目标（当时的快照——runner 换台不改旧 run） |
| `triggerKind` | `TriggerKind` 枚举 | `MANUAL` / `WEBHOOK` / `SCHEDULE` / `RETRY` |
| `triggeredBy` | String | Manual = 操作者；webhook = `"webhook:<repoId>"`；schedule = `"scheduler"`；retry = 原操作者 |
| `status` | `RunStatus` 五态 | 见 §4.2 |
| `failedStepName` | String（可空）| 仅 FAILED 有值（**双向形状**——见 §4.3） |
| `cancelRequested` | boolean | 取消位（D106） |
| `startedAt` / `finishedAt` | Instant（可空）| **「曾经离开过 PENDING」的持久证据**（`startedAt != null`）——D202 |
| `retryOfRunId` | Long（可空）| 重试链 |
| 标准四件套 | | |

### 4.2 ⚠️ 状态机：`PENDING → RUNNING → {SUCCEEDED | FAILED | CANCELLED}`

| # | 转换 | 谁触发 | 非法转换（显式拒绝） |
|---|---|---|---|
| 1 | `（新建）→ PENDING` | submit（落库） | — |
| 2 | `PENDING → RUNNING` | 执行线程启动（置 `startedAt`） | `PENDING → 终态`（除 CANCELLED——**未启动前可取消**） |
| 3 | `RUNNING → SUCCEEDED` | 全部步骤 0 退出码 | — |
| 4 | `RUNNING → FAILED` | 任一步非零 / 闸门拒 / 通道异常（置 `failedStepName`） | — |
| 5 | `RUNNING → CANCELLED` | 步间检查取消位命中 | — |
| 6 | `PENDING → CANCELLED` | 取消位在启动前命中（**允许**——没跑过就停是干净的） | — |
| 7 | 终态 → 任何 | — | **全部拒绝**（`RUN_ALREADY_FINISHED`——重试 = 新 run，D7） |

- ⚠️ **自转换**（`RUNNING → RUNNING` 等）在领域方法里显式拒绝（照 5.10 的「自转换最易漏」纪律）；
- ⚠️ 竞态：`PENDING → RUNNING` 的条件更新带 `WHERE status='PENDING'` 式条件（谁的更新命中谁执行——
  防止「取消与启动同时发生」时两者都成功）。

### 4.3 ⚠️ 双向形状（字段的「何时必有/必无」——照 M17 历史表的判据）

| status | `startedAt` | `finishedAt` | `failedStepName` |
|---|---|---|---|
| `PENDING` | 必空 | 必空 | 必空 |
| `RUNNING` | **必有** | 必空 | 必空 |
| `SUCCEEDED` | 必有 | 必有 | **必空** |
| `FAILED` | 必有 | 必有 | **必有** |
| `CANCELLED` | 可空（D6：未启动前可取消）| 必有 | 必空（取消不是失败） |

→ 库层 CHECK **双向**（`03` 定稿；五态各一条或合写——像 M17 的 `status_shape`）。

### 4.4 行为

`markRunning(operator, now)` / `markSucceeded(now)` / `markFailed(failedStepName, now)` /
`requestCancel(operator)`（只置位——幂等）/ `markCancelled(now)`——每个都做**前置状态校验**（§4.2 的表）。

---

## 五、`CiVariable` / `CiSecret`（两个配置记录）

- `ci_variable`：`key`（`VariableKey` 值对象，`[A-Z][A-Z0-9_]{0,63}`）+ `value`（明文，≤ 4 KB，**拒 `\n`/`\0`**——E1a）；
  键在「租户级 / pipeline 级」二选一（`pipelineId` 可空——作用域），**同键同作用域唯一**；
- `ci_secret`：`key`（同形状）+ `encryptedValue`（**§57 的 `pipeline_secret`**：Core `SecretCipher` 密文）+
  `keyVersion` / `rotationNo`（照 M10/M17 的凭据形状）；**值拒 `\n`/`\0`**（E1a 的定型）；
- **解析优先级**（注入时）：pipeline 级覆盖租户级（同名键）；**同名 variable 与 secret 并存？**
  → 拒绝（创建时校验——**同键两形态 = 写错名字的静默陷阱**——`KEY_CONFLICT`）；
- **write-only 闭环**：API 只回 `key` + `updatedAt`（**没有任何值字段**——形状即防线，D113）。

## 六、`PipelineRevision` / `RunLogSegment`（append-only 两个）

- `ci_pipeline_revision`：`pipelineId + revisionNo`（唯一）+ `yamlText`（当时的原文）+ `createdAt/By`；
  **仓储无修改路径**（架构断言——照 M17 历史仓储）；保留 = 随 pipeline 生命周期（软删后仍可回溯）；
- `ci_run_log`：`runId + seq`（唯一）+ `kind`（`STEP_STARTED` / `STEP_OUTPUT` / `STEP_FINISHED` / `RUN_META`）
  + `stepName` + `payload`（text，段上限 256 KB——M10 的单步 4 MiB 输出**按段落切**）+ `truncated`；
  **先脱敏后落库**（D105——脱敏在写侧，仓储不负责）；
  保留期 = `nexora.cicd.run.retention-days`（D109）。

## 七、错误码族（D207；HTTP 码在 `04` 定稿）

> ⚠️ 下表 **17 行 = 19 个码**（第 7 与第 15 行各含两个码）——实现期校正（2026-10-13）；
> 枚举常量与守卫断言数的是 **19**（`CiErrorCode`）。

| # | 码 | 方向（调用方拿到往哪查） |
|---|---|---|
| 1 | `CI_PIPELINE_NOT_FOUND` | 404：不存在/跨租户/软删（不区分） |
| 2 | `CI_PIPELINE_NAME_DUPLICATE` | 409：同仓库重名 |
| 3 | `CI_PIPELINE_DISABLED` | 409：停用后触发被拒（三种触发共用） |
| 4 | `CI_YAML_INVALID` | 400：解析失败（带行/列）——**message 指位置** |
| 5 | `CI_YAML_FORBIDDEN_SYNTAX` | 400：原文预检命中（`*`/`&`/`!!`——D103 ①） |
| 6 | `CI_DEFINITION_INVALID` | 400：语义校验（空 stages / 重复 step 名 / 无触发） |
| 7 | `CI_REPOSITORY_NOT_FOUND` / `CI_REPOSITORY_DISABLED` | 404 / 409 |
| 8 | `CI_REPOSITORY_NAME_DUPLICATE` | 409 |
| 9 | `CI_WEBHOOK_TOKEN_INVALID` | 401（**无会话路径的唯一鉴权**——不带更多信息） |
| 10 | `CI_RUN_NOT_FOUND` | 404 |
| 11 | `CI_RUN_ALREADY_RUNNING` | 409：并发闸门（D107——带在跑 run 的 id） |
| 12 | `CI_RUN_ALREADY_FINISHED` | 409：对终态 run 的非法动作（取消/重试的重复） |
| 13 | `CI_RUNNER_SERVER_NOT_FOUND` | 404：M10 里服务器没了（执行前每次校验） |
| 14 | `CI_STEP_DANGEROUS_COMMAND` | 400/502：**步骤命中危险命令规则**（消息带规则 id 与 reason——D102 的 fail-closed 出口） |
| 15 | `CI_SECRET_INVALID` / `CI_VARIABLE_INVALID` | 400：键形状/值含换行等 |
| 16 | `CI_SECRET_KEY_CONFLICT` | 409：同键 variable 与 secret 并存 |
| 17 | `CI_VERSION_CONFLICT` | 409：乐观锁（既有族） |

⚠️ 逐条问过「方向」：`CI_STEP_DANGEROUS_COMMAND` 的文案要指向「**改脚本**」而不是「找管理员确认」
（M14 无交互确认面——与 M10 的 428 语义不同，防误导）。

## 八、配置键（`CiSettings`，键集中在 `CiConfigKeys`——照 M12/M13/M17）

| 键 | 缺省 | 用途 |
|---|---|---|
| `nexora.cicd.run.retention-days` | 30 | run/log/revision 的保留（D109） |
| `nexora.cicd.step.timeout-seconds` | 600 | 单步缺省超时（**上界=600s 硬约束**——D1；用户可在 step 里给更小值） |
| `nexora.cicd.run.max-concurrent-per-tenant` | 3 | 租户级并发 run 上限（D107 的同族闸门——**待 03 时确认是否需要**；先登记） |
| `nexora.cicd.log.segment-max-kb` | 256 | 单个日志段上限 |

⚠️ 非法值夹回缺省 + WARN（M12/M13/M17 同款）；键不种植到 M04（代码内缺省 + 租户覆盖）。

## 九、⚠️ 已知边界与登记（如实，不冒充已覆盖）

1. **无容器隔离**（D2）——步骤在目标机系统 shell 执行；隔离 = 目标机本身的边界（登记的代价）；
2. **取消是「请求」**（D106）——进行中的步骤跑完才停；
3. **重试从头**（D7 待拍板 ③ 的建议默认）——从失败点重试需要幂等假设，平台不代用户假设；
4. **不带 `set -e` 的脚本**：rc = 末条（E1a 实测）——平台**不代写** `set -e`（改写脚本会让「执行的就是校验的」失真）；
   示例与文档明确提示；
5. **webhook 无重放防护**（v1）：token 是对的即可触发——重放窗口的处置（时间戳/签名头解析）
   登记第二阶段（如实写进 `08`）。
