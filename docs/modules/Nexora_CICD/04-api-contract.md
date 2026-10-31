# Nexora_CICD（M14）　04　API 契约

> 承接 `01-module-design.md`（D101–D113）与 `02/03`。信封与分页照全平台既有形状
> （`Result<T>` / `PageResult<T>` / ISO-8601 / 428 二次确认）。
> 前缀：**`/api/v1/ci/*`**；webhook 是**唯一无会话路径**（按 token 鉴权）。

---

## 一、通用约定（与全平台一致，只列本模块的特有处）

| 约定 | 本模块的落点 |
|---|---|
| 信封 | `Result<T>`；列表 `PageResult<T>`（`records/page/pageSize/total`） |
| **返回列** | `yamlText` **完整返回**（租户自己的资产）；日志段 `payload` 已脱敏；**secret 的任何值都不出现**（DTO 里没有该字段——形状即防线） |
| 二次确认（428） | **共 11 处**（⚠️ 由 `07` 校正：原写「7 处」——**漏了 4 处**，与下方端点表的「确认」列对不上）：**#2** 建仓 / **#3** 改仓 / **#4** 删仓 / **#5 轮换 token** / **#7** 建 pipeline / **#9** 改 pipeline / **#10** 删 pipeline / **#11** Manual 触发 / **#16 重试** / **#22 建秘密** / **#23 删秘密**。⚠️ **变量（#19/#20）刻意不确认**（明文值，非凭据——与秘密同权限点但不同危险面）；⚠️ **位置规则**（照 M17 的既有形状）：**有正文的走 body**（`confirmed: true`）；**无正文的动作/删除走 query**（`?confirmed=true`，#5 / #16 亦同）。⚠️ webhook/schedule **没有**交互面——确认发生在**配置时刻**，文案写明。⚠️ **实现期补充（2026-10-14）**：查询型的 `confirmed` 必须声明为**可选**（`@RequestParam(required = false)`）——否则「缺参」会被 Spring 参数绑定拦成 **400**，而契约要的是 **428**（`09` §九 第 17 条） |
| 幂等 | enable/disable 幂等（照 M17）；`cancel` 幂等（对已 CANCELLED 再取消 → 200 无操作） |
| 乐观锁 | pipeline / repository 的 **PATCH 与 DELETE** 都带 `version`（⚠️ DELETE 走 **query**——`07` §3.4，照 M17 的既有形状）；冲突 409 `CI_VERSION_CONFLICT`。⚠️ **实现期补充（2026-10-14）**：服务层必须**比对**客户端 `version` 与当前聚合版本（不一致 → 409）——**只判「非空」会让乐观锁形同虚设**（实测：`version:999` 的 PATCH 曾返回 200；`09` §九 第 18 条） |

## 二、端点清单（**25 条**，按组）

### 2.1 仓库（5 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 1 | GET | `/ci/repositories` | `ci:pipeline:view` | | 列表（含 enabled / provider / 默认分支；**不含 token 哈希**） |
| 2 | POST | `/ci/repositories` | `ci:repository:manage` | **是** | 新建——**响应回显一次** `webhookToken`（此后永不可见） |
| 3 | PATCH | `/ci/repositories/{id}` | `ci:repository:manage` | **是** | 改名/分支/启停（`version` 必填） |
| 4 | DELETE | `/ci/repositories/{id}` | `ci:repository:manage` | **是** | 软删（pipeline 与 run 历史保留）；⚠️ `?version=&confirmed=`（**query**——`07` §3.4） |
| 5 | POST | `/ci/repositories/{id}/rotate-webhook` | `ci:repository:manage` | **是** | 轮换 token（**旧 token 立即失效**；回显一次新 token） |

### 2.2 Pipeline（5 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 6 | GET | `/ci/pipelines` | `ci:pipeline:view` | | 列表。行含 `id`/`name`/`repositoryId` + **`repositoryName`**/`triggers`/`runnerServerId` + **`runnerServerName`**/`enabled`/**`version`**（行级动作的乐观锁）；**`lastRun` 子对象定稿 = `{runId, status, createdAt, finishedAt}`**（`null` = 从未运行）。⚠️ 两个补齐字段（`repositoryName` 本模块自补齐；`runnerServerName` 经 M10 `ServerQueryFacade`）——**M10 不可用 → `runnerServerName: null` + `degradations`**（不 500——`07` §十三 ④/⑤） |
| 7 | POST | `/ci/pipelines` | `ci:pipeline:manage` | **是** | 新建（**YAML 校验在服务层**——400 带行/列或规则说明） |
| 8 | GET | `/ci/pipelines/{id}` | `ci:pipeline:view` | | 详情（`yamlText` + `revisionNo` + `triggers` + `runnerServerId` + **`runnerServerName`**（补齐口径同 #6）+ `enabled` + **`version`**） |
| 9 | PATCH | `/ci/pipelines/{id}` | `ci:pipeline:manage` | **是** | 改定义/触发/runner/启停（`version` 必填；保存 = 解析 + revisionNo+1）。⚠️ **给出 `yamlText` 时 `triggers` 与 `runnerServerId` 必填**（见 §3.6 —— 定义 = YAML + 触发配置，整体替换） |
| 10 | DELETE | `/ci/pipelines/{id}` | `ci:pipeline:manage` | **是** | 软删（run 历史与修订保留）；⚠️ `?version=&confirmed=`（**query**） |

### 2.3 运行（6 条——含触发）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 11 | POST | `/ci/pipelines/{id}/runs` | `ci:run:trigger` | **是** | Manual 触发 → **202** `{runId}`（⚠️ 不等待——D101）；`variablesOverride` 可选（本次注入覆盖，**不落库**） |
| 12 | GET | `/ci/runs` | `ci:pipeline:view` | | 列表（筛选 `pipelineId`/`status`/`triggerKind`；`tenant + created_at DESC`） |
| 13 | GET | `/ci/runs/{id}` | `ci:pipeline:view` | | 详情（快照字段 + 状态 + **`cancelRequested`**（界面展示「已请求取消」——`07` §6.2）+ `runnerServerId` + **`runnerServerName`**（补齐口径同 #6）；**不含日志正文**） |
| 14 | GET | `/ci/runs/{id}/logs?afterSeq=` | `ci:pipeline:view` | | **分段日志增量拉取**（前端轮询：只取新段——D6 的「步骤级实时」） |
| 15 | POST | `/ci/runs/{id}/cancel` | `ci:run:trigger` | | 置取消位（**尽力而为**——文案与文档都不说「立即停止」，D106） |
| 16 | POST | `/ci/runs/{id}/retry` | `ci:run:trigger` | **是** | 重试 → **202** 新 `{runId}`（`retryOfRunId` 指向原 run；**从头跑**——待拍板 ③ 的建议默认） |

### 2.4 Webhook（1 条——**无会话**）

| # | 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|---|
| 17 | POST | `/ci/webhooks/{provider}/{token}` | **token** | 外部事件触发。⚠️ 不解析为严格契约（外部形状）——**只读固定字段**（见 §3.4）；命中/未命中都返回 **202**（命中触发=202+runId；未命中=202+`triggered:false`——**不向外部暴露「哪个条件没匹配」**） |

### 2.5 变量与秘密（6 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 18 | GET | `/ci/variables?pipelineId=` | `ci:pipeline:view` | | 列表（**key + scope + updatedAt**——value 回显？⚠️ 变量是明文：v1 **列表含 value**（变量本就非秘密，页面要显示）；secret 列表**无 value**） |
| 19 | POST | `/ci/variables` | `ci:secret:manage` | | 新建/更新（key + scope + value；同键冲突 409） |
| 20 | DELETE | `/ci/variables/{id}` | `ci:secret:manage` | | 删除 |
| 21 | GET | `/ci/secrets?pipelineId=` | `ci:pipeline:view` | | 列表（**只有 key + rotationNo + updatedAt**——无任何值字段） |
| 22 | POST | `/ci/secrets` | `ci:secret:manage` | **是** | 新建（key + scope + value——**write-only**） |
| 23 | DELETE | `/ci/secrets/{id}` | `ci:secret:manage` | **是** | 删除（与键冲突校验联动：删了 secret 后同键 variable 才可建） |

### 2.6 Runner 投影与限额（2 条）

| # | 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|---|
| 24 | GET | `/ci/runners` | `ci:pipeline:view` | **M10 服务器投影**（id/name/在线 + 被哪些 pipeline 引用）；M10 不可用 → 200 + `degradations`（照 M13/M17 降级口径） |
| 25 | GET | `/ci/limits` | `ci:pipeline:view` | `{stepTimeoutSeconds, runRetentionDays, logSegmentMaxKb}`——**前端不硬编码**（照 M13/M17 端点 9/11） |

> ⚠️ 25 条与 `07` 的「**8 页**」对应：每页的交互都有端点落点（`05` 逐条核对——端点↔权限点的映射
> 也在那里；⚠️ 第 8 页「仓库」由 `07` 新增——`07` §一 的发现；端点总数**不变**：UI 的需求全部
> 落在既有端点的**字段**上，逐条见 `07` §十三 的回写清单）。

---

## 三、关键形状（只写有决策的）

### 3.1 `POST /ci/repositories`（响应回显一次 token）

```json
// 请求
{ "name": "主应用", "providerKind": "GITEA",
  "repoUrl": "https://git.example.com/team/app.git", "defaultBranch": "main",
  "checkoutSecretKey": "GIT_TOKEN", "confirmed": true }
// 响应（201）
{ "id": 3, "name": "主应用", "providerKind": "GITEA", "...": "...",
  "webhookToken": "whk_7f3a…",          // ⚠️ 全生命周期只出现这一次（库里只有哈希）
  "webhookUrl": "https://<平台>/api/v1/ci/webhooks/gitea/whk_7f3a…" }
```
- ⚠️ **列表/详情/后续任何响应都没有 `webhookToken`/`webhookTokenHash`**（DTO 里不存在）；
- `webhookUrl` 的 host 由前端拼接（后端只回相对路径 `/api/v1/ci/webhooks/...`——**不猜部署域名**）。

### 3.2 `POST /ci/pipelines/{id}/runs`（Manual 触发——**202 即返**）

```json
// 请求
{ "variablesOverride": { "BRANCH": "hotfix" }, "confirmed": true }
// 响应（202）
{ "runId": 88, "status": "PENDING" }
```
- ⚠️ **不等待执行**（D101）；重复触发（已有活跃 run）→ **409 `CI_RUN_ALREADY_RUNNING`**，message 带在跑 run 的 id；
- `variablesOverride` **只影响本次**（不落库、不进审计的值）。

### 3.3 `GET /ci/runs/{id}/logs?afterSeq=12`（轮询增量）

```json
{ "segments": [
    { "seq": 13, "kind": "STEP_OUTPUT", "stepName": "compile",
      "payload": "…已脱敏…", "truncated": false, "createdAt": "…" } ],
  "runStatus": "RUNNING", "nextAfterSeq": 21 }
```
- 前端按 `nextAfterSeq` 续拉；`runStatus` 让轮询**一次拿到「状态+新日志」**（少一半请求）；
- ⚠️ `payload` 是**已脱敏**的（D105——脱敏在写侧）；段上限见 `/limits`；
- ⚠️ **`STEP_FINISHED` 的失败文案样例（定稿——`07` §6.4；含错误码字样便于检索）**：

```json
{ "seq": 22, "kind": "STEP_FINISHED", "stepName": "compile",
  "payload": "失败：退出码 1", "truncated": false, "createdAt": "…" }
{ "seq": 23, "kind": "STEP_FINISHED", "stepName": "cleanup",
  "payload": "步骤被平台拒绝：命中危险命令规则 RM_RECURSIVE_ROOT（CI_STEP_DANGEROUS_COMMAND）——请改写或拆掉该步骤", "truncated": false, "createdAt": "…" }
{ "seq": 24, "kind": "STEP_FINISHED", "stepName": "deploy",
  "payload": "失败：无法连接执行器 / 执行超时", "truncated": false, "createdAt": "…" }
```

### 3.4 `POST /ci/webhooks/{provider}/{token}`（外部触发——形状是「我们读什么」）

- **鉴权**：`token` 的 SHA-256 与库中哈希比对（点查）——失败 **401**（不带更多信息）；
- **v1 只读两个字段**（其余忽略，不解析为契约——外部形状不可控）：
  - 事件类型：`X-Gitea-Event` / `X-Gitlab-Event` / `X-GitHub-Event` 头（按 `provider` 选一个）；
  - 分支：JSON body 的 **`ref`** 字段（`refs/heads/<branch>` → branch；缺失 = 不匹配分支过滤）；
- **匹配语义**（对每个该仓库下的启用 pipeline 逐一判）：
  - `triggers.webhook.events` 含该事件名（`push` / `tag` / `pull_request`——**按 provider 原样字符串**）；
  - `triggers.webhook.branches` 为空**或**含该分支；
  - 命中 → 触发（`triggerKind=WEBHOOK`，`triggeredBy="webhook:<repoId>"`）；
- 响应：**恒 202**：`{ "triggered": true, "runIds": [88] }` 或 `{ "triggered": false }`
  （⚠️ 未命中不解释原因——防**用 webhook 探测配置**）；
- ⚠️ v1 **无重放防护**（登记 `08`/`02` §九-5）。

### 3.5 错误码 HTTP 映射（**20 个码** —— `02` §七 的落点；⚠️ 由实现期校正：`02` §七 是 **17 行**，其中两行各承载两个码（仓库 NOT_FOUND/DISABLED、SECRET_INVALID/VARIABLE_INVALID）；另有**第 20 个** `CI_RUN_TENANT_LIMIT` 是**实现期补**的 —— 原清单漏了「租户并发运行数上限」，而 `submit` 必须有地方拒绝它，否则超限时只能静默排队或抛 500）

| 码 | HTTP | 场景 |
|---|---|---|
| `CI_PIPELINE_NOT_FOUND` / `CI_REPOSITORY_NOT_FOUND` / `CI_RUN_NOT_FOUND` / `CI_RUNNER_SERVER_NOT_FOUND` | 404 | 不存在/跨租户/软删（**不区分**） |
| `CI_PIPELINE_NAME_DUPLICATE` / `CI_REPOSITORY_NAME_DUPLICATE` / `CI_SECRET_KEY_CONFLICT` / `CI_VERSION_CONFLICT` / `CI_RUN_ALREADY_RUNNING` / `CI_RUN_ALREADY_FINISHED` | 409 | 各类冲突（`ALREADY_RUNNING` 带在跑 run id） |
| `CI_RUN_TENANT_LIMIT`（⚠️ **实现期补**，第 20 个） | 409 | 租户并发运行数达上限（`nexora.cicd.run.max-concurrent-per-tenant`）；message 同时给出「等正在跑的结束」与「调高配置」两条出路 |
| `CI_PIPELINE_DISABLED` / `CI_REPOSITORY_DISABLED` | 409 | 停用后触发（三种触发共用——webhook 也是 202? ⚠️ **webhook 的停用**：**静默 202 triggered:false**（外部不告知）——**只有界面路径给 409**） |
| `CI_YAML_INVALID` / `CI_YAML_FORBIDDEN_SYNTAX` / `CI_DEFINITION_INVALID` / `CI_SECRET_INVALID` / `CI_VARIABLE_INVALID` | 400 | 定义/值形状（YAML 带行/列；预检命中给「不支持锚点/别名/标签」） |
| `CI_STEP_DANGEROUS_COMMAND` | 502 | **步骤命中危险命令**——它发生在**执行期**（不是保存期）：save 时不拦（用户不知道目标机策略变化），**执行到该步时该步 FAILED + 错误码**；message 指「改脚本」，**不指「找管理员确认」**（M14 无确认面） |
| `CI_WEBHOOK_TOKEN_INVALID` | 401 | 无会话路径的唯一鉴权失败 |

⚠️ 平台码复用：`CONFIRMATION_REQUIRED`(428) / `FORBIDDEN`(403) / `TENANT_REQUIRED`(400) / `UNAUTHORIZED`(401)。

### 3.6 ⚠️ `PATCH /ci/pipelines/{id}`：保存定义 = **整体替换**（实现期定稿，2026-10-17）

**规则**：只要请求里给了 `yamlText`，`triggers` 与 `runnerServerId` 就**必填**
（缺 `triggers` → 400「保存定义时必须给出触发配置」；缺 `runnerServerId` → 400 同类）。

**为什么**（`02` §二 逐字：`CiPipeline` 的**定义** = 「YAML 原文 + parsed 快照 + `revisionNo`」+
**触发配置** + 启用态；§26 把它概括为「**定义（YAML + 触发配置）**——可编辑的资产」）：
「定义」在领域模型里是**一个整体**，保存它就该提交完整的一份 ——
只提交 YAML 会让「触发配置属于哪一版定义」变得不可解释（新 YAML 配旧触发，谁负责？）。

⚠️ 与 §一 的「PATCH 的 `null` = 不改」**不矛盾**：`null` 的语义是「这次不动它」，
而**一旦动了定义**，触发配置就随之进入「必须完整给出」的范围 —— 这是「整体替换」语义
（`MEMORY.md` 4.18：前端必须提交完整的一份、每格显式带值；本模块的详情页正是这么做的）。

⚠️ **`enabled` 可以单独给**（`{"enabled": false, "version": N, "confirmed": true}`）——
启停不改变定义，因此不需要 YAML 与触发配置。若既没给 `yamlText` 也没给 `enabled` → 400
「没有可修改的内容」。

⚠️ **这是 e2e 联调时发现「契约没写明」的规则**（不是实现缺陷 —— 实现与领域模型一致，
是本文档漏了）：`09` §九 第 21 条。

---

## 四、⚠️ 不做成错误码的四件事（容易想当然）

| 事 | 为什么不是错误码 |
|---|---|
| **run 未成功**（SUCCEEDED 之外的四态） | 它是**世界的结果**不是请求的问题——run 详情里读 `status`（照 M13/Loki 判据） |
| **步骤输出被截断** | 状态位 `truncated`（M17 同款判据） |
| **webhook 未命中触发条件** | 202 + `triggered:false`（外部不区分「无此 pipeline」与「条件不符」） |
| **M10 不可用（runners 页）** | 200 + `degradations`（读可降级——写路径不受影响） |

---

## 四之二、降级 `impact` 清单（**以源码为准**，2026-10-31 补齐）

本模块的 `impact` **不是常量**，而是控制器里就地写的字面量
（`CiRunnerController` / `CiPipelineController` 的 `Degradation.of("server", "…", "…")`）。
这一点很要紧：跨前后端的 impact 守卫最初只扫 `IMPACT_*` 常量声明，
**整个 M14 因此落在守卫视野之外**。

| 端点 | `impact` | 触发条件 | 用户看到什么 | 前端消费点 |
|---|---|---|---|---|
| `GET /ci/runners` | `CI_RUNNERS_UNAVAILABLE` | M10 不可用（执行器列表取不到） | 新建流水线对话框里执行器下拉为空 + 「暂时无法新建流水线」 | `describeRunnersDegradation`（`RunnersPage` / `PipelinesPage` 对话框） |
| `GET /ci/pipelines` | `CI_RUNNER_NAME_UNAVAILABLE` | M10 不可用（行内 `runnerServerName` 为 `null`） | 每行执行器显示 `#id（名称不可用）` + 表格上方一条原因提示 | `describeRunnerNameDegradation`（`PipelinesPage`） |

⚠️ **两个 impact 同因但后果不同**，不能合并：

- 前者影响「选不了执行器」，后者影响「已有行的名称读不到」；
- 只提示前者时，用户看到满屏 `#id（名称不可用）` 却不知道是 M10 挂了
  （行内后缀只说**结果**，说不出**原因**）。

⚠️ **2026-10-31 之前 `CI_RUNNER_NAME_UNAVAILABLE` 前端连常量都没有**：后端一直在发，
前端既没有文案分支、`GET /ci/pipelines` 也用的 `api.get`（信封在客户端第一层就被丢掉）。
判据：**「后端发得出」与「前端认不认得」必须机械比对**，靠读注释发现不了
（当时 `ci-error-messages.ts` 的注释写着「与后端 `CiRunnerController` 的 impact 逐字一致」——
那句话对，但它只覆盖了两个 impact 里的一个）。

## 五、下一步

`05-permission-matrix.md`（5 个权限点的论证 + **M03 第 6 次四处注册清单**）→
`06-event-contract`（`RunFinishedEvent` 的 D110 结论）→ `07-ui-pages`（**8 页**的交互细化，含 **YAML 编辑器**与**日志轮询**）→ `08/09`。
