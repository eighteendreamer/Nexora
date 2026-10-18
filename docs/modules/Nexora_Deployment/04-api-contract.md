# Nexora_Deployment（M15）　04　API 契约

> 承接 `01`（D201–D215）与 `02`/`03`。信封与分页照全平台既有形状
> （`Result<T>` / `PageResult<T>` / ISO-8601 / 428 二次确认）。
> 前缀：**`/api/v1/deployment/*`**；**没有无会话端点**（本模块全部需要登录）。

---

## 一、通用约定（只列本模块的特有处）

| 约定 | 本模块的落点 |
|---|---|
| 信封 | `Result<T>`；列表用 `PageResult<T>`（**环境例外**：个位数，返回 `List` —— 与 `/ci/runners` 同款） |
| **返回列** | 环境 / 目标 / 发布全字段回显（⚠️ 命令原文**回显** —— 它是「这次发布做了什么」的解释材料，`01` D215）；部署历史带 `output`（**已截断**） |
| 二次确认（428） | **共 9 处**：**#2** 建环境 / **#3** 改环境 / **#5** 建目标 / **#7** 改目标 / **#8** 删目标 / **#10** 发起发布 / **#13** 审批 / **#16** 开始执行 / **#18** 回滚 |
| 幂等 | `enable` / `disable` 幂等（照 M14）；**`cancel` 幂等**（对已 `CANCELLED` 再取消 → 200 无操作）；**`approve` 不幂等**（第二次 → 409，因为「谁批的」是事实） |
| 乐观锁 | **环境 / 目标**的 `PATCH` 与 `DELETE` 带 `version`（⚠️ DELETE 走 **query** —— 照 M17/M14 的既有形状）；冲突 409 `DEPLOY_VERSION_CONFLICT` |
| ⚠️ **没有 `version` 的写** | **发布单的全部动作**（approve / reject / cancel / start / rollback）—— 它们用**状态机**做并发控制（`02` §4.1），不接受客户端传 `version` |
| ⚠️⚠️ **状态不能由客户端置位** | 发布状态**只能**通过动作端点迁移（§五）。`PATCH /releases/{id}` **不存在** —— 「把状态改成 SUCCEEDED」这种请求在契约上就不该有入口（`MEMORY.md` 4.8） |

---

## 二、端点清单（**18 条**）

### 2.1 环境（3 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 1 | GET | `/deployment/environments` | `deployment:view` | | **不分页**（个位数）；含 `protectionLevel` 与目标数 |
| 2 | POST | `/deployment/environments` | `deployment:config:manage` | **是** | 建环境（`201`） |
| 3 | PATCH | `/deployment/environments/{id}` | `deployment:config:manage` | **是** | 改名 / 改保护级别 / 改描述（`version` 必填） |

⚠️ **没有 DELETE**：环境不可删（`02` §2.3）。

### 2.2 部署目标（5 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 4 | GET | `/deployment/targets?environmentId=&page=&pageSize=` | `deployment:view` | | 分页；含环境名与服务器名（M10 补齐） |
| 5 | POST | `/deployment/targets` | `deployment:config:manage` | **是** | 建目标（`201`） |
| 6 | GET | `/deployment/targets/{id}` | `deployment:view` | | 详情（五段命令全文） |
| 7 | PATCH | `/deployment/targets/{id}` | `deployment:config:manage` | **是** | 改命令 / 目录 / 健康检查 / 启停（`version` 必填） |
| 8 | DELETE | `/deployment/targets/{id}?version=&confirmed=` | `deployment:config:manage` | **是** | **软删**（发布历史保留） |

### 2.3 发布（9 条）

| # | 方法 | 路径 | 权限 | 确认 | 说明 |
|---|---|---|---|---|---|
| 9 | GET | `/deployment/releases?targetId=&environmentId=&status=&page=&pageSize=` | `deployment:view` | | 分页（租户 + `created_at DESC`） |
| 10 | POST | `/deployment/releases` | `deployment:release:create` | **是** | **发起发布**（`201`）→ `{id, status}`；⚠️ 状态可能是 `PENDING_APPROVAL` 或 `APPROVED` |
| 11 | GET | `/deployment/releases/{id}` | `deployment:view` | | 详情（快照 + 审批字段 + 状态） |
| 12 | GET | `/deployment/releases/{id}/steps` | `deployment:view` | | **部署历史**（按 `id` 升序；含 `output` / `truncated`） |
| 13 | POST | `/deployment/releases/{id}/approve` | `deployment:release:approve` | **是** | 审批 → `APPROVED`；⚠️ **自批 → 409** |
| 14 | POST | `/deployment/releases/{id}/reject` | `deployment:release:approve` | | 拒绝（body 带 `reason`，**必填**）→ `REJECTED`；⚠️ **不要 428**（「不做」是安全方向） |
| 15 | POST | `/deployment/releases/{id}/cancel` | `deployment:release:operate` | | 取消（仅 `PENDING_APPROVAL` / `APPROVED`）→ `CANCELLED`；⚠️ **`RUNNING` → 409** |
| 16 | POST | `/deployment/releases/{id}/start` | `deployment:release:operate` | **是** | **开始执行** → `202`（异步；状态转 `RUNNING` 由服务端做） |
| 17 | POST | `/deployment/releases/{id}/rollback` | `deployment:release:operate` | **是** | **发起回滚** → `201` **新发布**（`kind=ROLLBACK`，`rollbackOfReleaseId` = 本单） |
| 18 | GET | `/deployment/limits` | `deployment:view` | | `{maxOutputKb, maxCommandLength, maxHealthCheckRetries, maxHealthCheckIntervalSeconds, maxHealthCheckTotalSeconds}` |

⚠️ **#17 返回的是「新发布」而不是「原发布变成 ROLLED_BACK」**：
手动回滚是**一次新的变更**（它有自己的五段与历史）—— 原发布保持 `SUCCEEDED`（历史事实）。
⚠️ **`ROLLED_BACK` 只用于「同一单内的自动回滚」**（健康检查失败后 `rollbackCommand` 成功）——
两条路径的语义不同，`02` §4.2 有图示。

---

## 三、关键形状

### 3.1 `POST /deployment/releases`（发起）

```json
// 请求
{ "targetId": 7, "versionLabel": "1.2.3",
  "artifactRef": "harbor.example.com/app:1.2.3",   // 可空
  "rollbackOfReleaseId": null,                      // 回滚类才填（普通发起用 #17）
  "confirmed": true }
// 响应（201）
{ "id": 31, "status": "PENDING_APPROVAL",           // PROTECTED 环境
  "targetNameSnapshot": "web", "environmentNameSnapshot": "prod",
  "protectionSnapshot": "PROTECTED", "requestedBy": "12", "requestedAt": "…" }
```

- ⚠️ **`artifactRef` 不解析、不下载**（`00` §1.3）：它只被记录 + 作为
  `NX_RELEASE_ARTIFACT` 传给脚本；
- ⚠️ **`NORMAL` 环境** → `status: "APPROVED"`、`approvedBy == requestedBy`（免审批但如实记录）；
- ⚠️ 同目标已有活跃发布 → **409 `DEPLOY_RELEASE_ALREADY_ACTIVE`**（message 带在跑那条的 id）。

### 3.2 `POST /deployment/releases/{id}/approve`

```json
// 请求（无正文也可以 —— 用 query 的 confirmed）
POST /deployment/releases/31/approve?confirmed=true
// 响应（200）
{ "id": 31, "status": "APPROVED", "approvedBy": "9", "approvedAt": "…" }
```

- 自批 → **409 `DEPLOY_SELF_APPROVAL`**，文案：「不能审批自己发起的发布（四眼原则）—— 请让其他人处理」；
- 非 `PENDING_APPROVAL` → **409 `DEPLOY_RELEASE_STATE_INVALID`**。

### 3.3 `POST /deployment/releases/{id}/start`（202 即返）

```json
// 请求
POST /deployment/releases/31/start?confirmed=true
// 响应（202）
{ "id": 31, "status": "RUNNING" }
```

- ⚠️ **不等待五段跑完**（一次健康检查重试就可能 3 分钟）；
- ⚠️ **执行前的拒绝全部前置**：目标停用 / 环境 `PROTECTED` 但未审批 / 缺备份命令 /
  服务器不存在 —— 这些在 `start` 的**同步段**就返回 4xx，**不会**变成「202 之后才失败」
  （`MEMORY.md` 4.19：多步写入前把所有能提前发现的拒绝全部前置）。

### 3.4 `GET /deployment/releases/{id}/steps`（部署历史）

```json
{ "steps": [
    { "id": 101, "stage": "PRE_CHECK", "status": "SUCCEEDED", "exitCode": 0,
      "output": "目录可写", "truncated": false,
      "startedAt": "…", "finishedAt": "…" },
    { "id": 102, "stage": "BACKUP", "status": "SKIPPED", "exitCode": null,
      "output": null, "truncated": false, "startedAt": "…", "finishedAt": "…" },
    { "id": 103, "stage": "HEALTH_CHECK", "status": "FAILED", "exitCode": 1,
      "output": "curl: (7) Failed to connect", "truncated": false, "…": "…" },
    { "id": 104, "stage": "HEALTH_CHECK", "status": "SUCCEEDED", "exitCode": 0,
      "output": "", "truncated": false, "…": "…" },
    { "id": 105, "stage": "ROLLBACK", "status": "SUCCEEDED", "exitCode": 0,
      "output": "已恢复到 1.2.2", "truncated": false, "…": "…" } ] }
```

⚠️ **`SKIPPED` 的 `exitCode` / `output` 都是 `null`**（不是 0 / 空串）——
「没跑」与「跑了但没输出」必须能区分（`MEMORY.md` 5.7 的同族判据）。
⚠️ **同 stage 多条是正常的**（健康检查重试，S8 实测过）；客户端**按 `id` 排序**，不要按 stage 分组。

### 3.5 ⚠️ 命令与 `NX_RELEASE_*` 环境变量（执行的形状）

平台在执行每段命令前，注入**四个**环境变量（`01` D211 的 `CommandScript`）：

| 变量 | 值 | 何时 |
|---|---|---|
| `NX_RELEASE_VERSION` | `versionLabel` | 全部阶段 |
| `NX_RELEASE_ARTIFACT` | `artifactRef`（可空 → 注入空串） | 全部阶段 |
| `NX_DEPLOY_PATH` | `deployPath` | 全部阶段（⚠️ **平台不自动 `cd`** —— 见下） |
| `NX_ROLLBACK_TO` | **该目标上一次成功发布的 `versionLabel`** | **仅** `ROLLBACK` 阶段（无上一次成功发布 → 空串） |

⚠️⚠️ **实现期补充（2026-10-18）：`NX_DEPLOY_PATH` 是第 4 个变量，且平台<u>不</u> `cd`**

设计稿只写了三个变量，没有说明 `deployPath` 在执行时起什么作用 —— 而它是**必填字段**，
不解释就等于让用户猜。定稿：**以环境变量注入，脚本自己决定怎么用**
（`cd "$NX_DEPLOY_PATH"` / `rsync ... "$NX_DEPLOY_PATH"`）。

**为什么不自动 `cd`**（两条独立理由）：
1. **首次发布时目录可能还不存在** → `cd` 会让<strong>连前置检查都跑不起来</strong>，
   而前置检查的职责恰恰是「把目录准备好」；
2. **平台不代用户改写命令文本**（M14 的教条「执行的就是校验的」）——
   自动拼 `cd` 会让「用户看到的脚本」与「实际执行的脚本」不再逐字相同。

⚠️ 变量值一律 **POSIX 单引号转义**（`CommandScript.quote`）—— 未转义的值会被当作命令执行
（M14 的 E1a 实测）。
⚠️ **不注入任何秘密**（`00` §1.7）：凭据由目标机上的既有配置提供。

---

## 四、错误码 HTTP 映射（**20 个** —— `02` §七 的落点）

| 码 | HTTP | 场景 |
|---|---|---|
| `DEPLOY_ENVIRONMENT_NOT_FOUND` / `DEPLOY_TARGET_NOT_FOUND` / `DEPLOY_RELEASE_NOT_FOUND` / `DEPLOY_SERVER_NOT_FOUND` | 404 | 不存在 / 跨租户 / 软删（**不区分**） |
| `DEPLOY_ENVIRONMENT_NAME_DUPLICATE` / `DEPLOY_TARGET_NAME_DUPLICATE` / `DEPLOY_VERSION_CONFLICT` / `DEPLOY_RELEASE_ALREADY_ACTIVE` / `DEPLOY_RELEASE_STATE_INVALID` / `DEPLOY_SELF_APPROVAL` / `DEPLOY_TARGET_DISABLED` | 409 | 各类冲突与状态竞争 |
| `DEPLOY_NAME_INVALID` / `DEPLOY_TARGET_PATH_INVALID` / `DEPLOY_TARGET_COMMAND_INVALID` / `DEPLOY_TARGET_HEALTH_INVALID` / `DEPLOY_VERSION_LABEL_INVALID` / `DEPLOY_ARTIFACT_REF_INVALID` / `DEPLOY_BACKUP_REQUIRED` | 400 | 形状 / 配置缺失（**发起时**才校验备份） |
| `DEPLOY_EXECUTOR_UNAVAILABLE` | 502 | **执行通道**不可用（M10 模块缺失） |
| `DEPLOY_STEP_DANGEROUS_COMMAND` | 502 | 某阶段命令**命中危险规则**（发生在**执行期**，不是保存期） |

⚠️ 平台码复用：`CONFIRMATION_REQUIRED`(428) / `FORBIDDEN`(403) / `TENANT_REQUIRED`(400) / `UNAUTHORIZED`(401)。

⚠️ **`DEPLOY_STEP_DANGEROUS_COMMAND` 为什么是 502 而不是 400**：
保存 Target 时**不拦**（策略可能变化，且用户不知道目标机的规则库）——
它发生在**执行期**，那时 HTTP 响应早已是 202。「502」是给**同步调用方**
（例如将来从 API 直接触发的场景）与**审计**用的；页面上它是**部署历史里的一行**。
⚠️ message 指「**改脚本**」，**不指「找管理员确认」**（本模块的审批面是「发布审批」，
不是「命令放行」—— 两者不能混）。

---

## 五、⚠️ 状态迁移 = **动作端点**（不是 `PATCH status`）

| 当前状态 | 可用动作 | 端点 |
|---|---|---|
| `PENDING_APPROVAL` | 审批 / 拒绝 / 取消 | #13 / #14 / #15 |
| `APPROVED` | 开始 / 取消 / 回滚 | #16 / #15 / #17 |
| `RUNNING` | ❌ **无**（执行中不能取消） | —— |
| 五个终态 | ❌ **无** | —— |

⚠️ **为什么不做 `PATCH /releases/{id} { status: "APPROVED" }`**：
1. **状态是结果不是输入**（`MEMORY.md` 4.8：`PENDING → READY` 不能由客户端置位）；
2. 每个迁移都带**额外的必需信息**（审批人 / 拒绝理由 / 回滚目标）—— 塞进一个
   `status` 字段会让「谁批的」「为什么拒」变成可选字段（而它们是审计的关键）；
3. 动作端点让**权限可以分开**（`approve` vs `operate`）—— 一个 PATCH 只能挂一个权限点。

---

## 六、下一步

`05-permission-matrix.md`：5 个权限点的逐条论证 + **M03 第 7 次四处注册**（`deployment:` 前缀）
+ 端点 ↔ 权限点逐条映射（18 条全覆盖）。
