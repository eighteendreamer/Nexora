# Nexora_Notification　M20　API 契约

> 承接 `00-scope.md`（D1–D8）、`01-module-design.md`（D101–D109）、`02-domain-model.md`。
> 依据实施文档 **§44**（API 规范：`/api/v1/{module}/...`）、**§45**（返回规范）。
> ⚠️ §30 **没有给接口清单**（与 §29 给了 M19 五个接口不同），因此本清单是**本模块定的**。

---

## 一、通用约定（§44 的落点）

| 项 | 约定 |
|---|---|
| 前缀 | `/api/v1/notifications`（收件箱）与 `/api/v1/notification-<资源>`（管理） |
| 信封 | `Result<T>`（`{code, message, data, traceId}`）—— **平台统一，本模块不另造** |
| 分页 | `PageResult<T>`（`{records, page, pageSize, total}`）—— ⚠️ **不是 `PageSlice`**，那是内部类型 |
| 租户 | 从**服务端上下文**取，**不接受客户端传 `tenantId`** |
| 鉴权 | 走平台的权限拦截器（`@RequiresPermission`） |
| 审计 | 见 `01` D106 的分工表 |

### 1.0 ⚠️ **租户 0（平台）不能用通知** —— 实测确认，**这是设计**

2026-10-09 端到端实测：平台管理员（租户 0）调
`POST /api/v1/notification-templates` 得到

```json
{"code":"NOTIFICATION_CONTENT_INVALID","message":"租户标识必须为正数，实际：0"}
```

⚠️ **这不是缺陷**，而是**两处刻意的设计**同时要求 `tenantId > 0`：
① 聚合的构造器（`02` §2.4 不变式 1）；② 库层的 `ck_notification_tenant_positive`（`V2000`）。

**理由**：通知是**租户级能力** —— 收件人是**租户内的账号**，
而「平台租户」没有自己的业务用户（它的 `admin` 是平台运维账号，不是通知的收件人）。

> ⚠️ **与 M19 同形**：平台管理员在租户 0 也无法使用对象存储
> （`STORAGE_KEY_TENANT_MISMATCH`）—— 同一条「租户级能力」的判据。
>
> ⚠️ **如实登记**：文档里**没有一句**明确写「平台租户不能用通知」——
> 它是从两条不变式**推出来**的。若要显式化，应在 `00-scope` 里补一句。

### 1.1 ⚠️ 「自己的收件箱」没有权限点 —— 它是**登录用户的固有能力**

收件箱的五个端点**不标 `@RequiresPermission`**，但**必须**在服务端强制
`recipient_user_id = 当前用户`。

⚠️ **为什么不造一个 `notification:inbox`**：它会是**死配置**（`00-scope` §六 已说明）——
每个登录用户都有，勾不勾都一样。**这与 M11 的 `resource:view` 那类不同**：
后者是「能不能看别人的资源」，前者是「只能看自己的」。

⚠️ **代价（如实登记）**：漏掉 `recipient_user_id` 过滤 = **任何人能读全租户的通知**。
因此 `09-test-plan` 必须有一条**跨用户越权**的集成测试。

---

## 二、端点清单（**16 个**）

### 2.1 收件箱（**自己的**，无权限点 —— 见 §1.1）

| # | 方法 | 路径 | 权限点 | 说明 |
|---|---|---|---|---|
| 1 | `GET` | `/notifications` | **无** | 列表（自己的），支持 `unreadOnly` / 分页 |
| 2 | `GET` | `/notifications/{id}` | **无** | 详情（**只能看自己的**） |
| 3 | `POST` | `/notifications/{id}/read` | **无** | 标记已读（幂等） |
| 4 | `POST` | `/notifications/read-all` | **无** | 全部已读 |
| 5 | `GET` | `/notifications/unread-count` | **无** | 未读数（顶栏红点） |

⚠️ **端点 3/4 用 `POST` 而不是 `PATCH`**：它们**不接受请求体**（没有可改的字段），
`PATCH` 语义上要求「部分修改」。⚠️ 这是**动作**端点，不是资源端点。

### 2.2 发送

| # | 方法 | 路径 | 权限点 | 高危 | 说明 |
|---|---|---|---|---|---|
| 6 | `POST` | `/notifications/send` | `notification:send` | | 手动发一条（运维/调试用） |

### 2.3 模板

| # | 方法 | 路径 | 权限点 | 说明 |
|---|---|---|---|---|
| 7 | `GET` | `/notification-templates` | `notification:view` | 列表 |
| 8 | `POST` | `/notification-templates` | `notification:template:manage` | 新建 |
| 9 | `PATCH` | `/notification-templates/{id}` | `notification:template:manage` | 更新（含 `version` 乐观锁） |

### 2.4 工作流

| # | 方法 | 路径 | 权限点 | 说明 |
|---|---|---|---|---|
| 10 | `GET` | `/notification-workflows` | `notification:view` | 列表 |
| 11 | `PUT` | `/notification-workflows/{eventCode}` | `notification:template:manage` | **upsert**（按事件码） |

⚠️ **端点 11 用 `PUT` + 事件码而不是 `POST` + id**：工作流的身份**就是事件码**
（`uk_notification_workflow_event`），一个事件只应有一个工作流 ——
用 id 会让「同一个事件建两条」在 API 上看起来合法。
⚠️ `eventCode` 形如 `task.assigned`，**含 `.` 不含 `/`**，可以做路径变量 ✅。

#### ⚠️⚠️ 列表里会出现**预置项**（O-59，2026-11-01）

每个租户开箱就有**两条**工作流（`monitor.alert.fired` / `monitor.alert.resolved`）
与两个同名模板 —— 否则「告警响了但没人收到通知」（`OPEN-DECISIONS` O-59）。

| 用户想做的 | 怎么做 | ⚠️ 为什么 |
|---|---|---|
| 改文案 / 改渠道 / 改收件人 | 直接 `PUT` | 预置只在**缺失时**补，不会覆盖用户改过的值 |
| 不想收告警 | **停用**（`enabled = false`） | ⚠️ 停用**会被尊重** —— 重启后**不会**被悄悄重新启用 |
| 删掉它 | ❌ **做不到** | 本模块的模板与工作流**只有停用、没有删除**（`02` §一 第 3 条：历史通知的 `template_code` 指向本表，删掉会让引用悬空） |

⚠️ **「停用」就是「删除」的等价物** —— 但界面上要说清楚：
停用之后这个事件的通知**不会再发出**，而历史记录仍然可查。

⚠️ 新建的租户会在**建租户的那一刻**补上（订阅 `TenantCreatedEvent`），
不需要等下一次重启；存量租户在**应用启动时**补齐。

### 2.5 Provider

| # | 方法 | 路径 | 权限点 | 高危 | 说明 |
|---|---|---|---|---|---|
| 12 | `GET` | `/notification-providers` | `notification:view` | | 列表（⚠️ **不含凭据**） |
| 13 | `POST` | `/notification-providers` | `notification:provider:manage` | ✅ | 新建 |
| 14 | `PATCH` | `/notification-providers/{id}` | `notification:provider:manage` | ✅ | 更新（含 `version`） |

⚠️ **端点 13/14 是<u>高危</u>**：改 Provider 等于**改投递目标** ——
把 SMTP 指向攻击者的服务器，就能收到本平台发出的所有邮件。
因此它们**必须**走二次确认（§五）。

### 2.6 偏好（**自己的**）

| # | 方法 | 路径 | 权限点 | 说明 |
|---|---|---|---|---|
| 15 | `GET` | `/notification-preferences` | `notification:preference` | 查自己的 |
| 16 | `PUT` | `/notification-preferences` | `notification:preference` | **整体替换**自己的偏好 |

⚠️ **端点 16 是「整体替换」而不是「逐条改」**（与 M09 的标签替换同形）：
偏好是一张**小表**（渠道 × 分类 ≤ 几十行），整体替换让「取消勾选」有明确语义
（逐条改的话，「删除一条」与「没这条」无法区分）。

---

## 三、请求与响应形状（关键端点）

### 3.1 端点 1：收件箱列表

```json
GET /api/v1/notifications?unreadOnly=true&page=1&pageSize=20
{
  "code": "SUCCESS", "message": "success",
  "data": {
    "records": [
      { "id": 501, "title": "任务已分配", "body": "「登录优化」已分配给你",
        "templateCode": "task.assigned", "status": "DELIVERED",
        "readAt": null, "createdAt": "2026-10-09T05:00:00Z" }
    ],
    "page": 1, "pageSize": 20, "total": 1
  },
  "traceId": "…"
}
```

⚠️ **`body` 是渲染后的快照**（`02` §2.3）—— 用户看到的**就是当时发出去的字**。

### 3.2 端点 6：手动发

```json
POST /api/v1/notifications/send
{
  "recipientUserId": 100,
  "templateCode": "system.notice",
  "variables": { "name": "张三", "content": "系统将于今晚维护" },
  "channels": ["IN_APP", "EMAIL"]
}
```

⚠️ **不接收渲染后的正文**：调用方给**变量**，服务端渲染 ——
否则「渲染规则」会有第二份实现（`00-scope` §4.3 第 3 条）。

⚠️ **`channels` 可省略**：省略时按 `notification_workflow` 的配置。
⚠️ **用户偏好**会在此基础上**再过滤**一次（`02` §五 的 `ChannelPreferencePolicy`）——
两者**不冲突**：workflow 说「应该发什么」，偏好说「这个人愿不愿意收」。

### 3.3 端点 14：更新 Provider（**高危**）

```json
PATCH /api/v1/notification-providers/7
{
  "config": { "host": "smtp.example.com", "port": 587 },
  "secret": "smtp-password",
  "enabled": true,
  "confirmed": true,
  "version": 3
}
```

⚠️⚠️ **`secret` 是凭据口令本身**（2026-10-31 **O-49** 拍板后改的）。

**旧设计（已废弃）**：`credentialRef` 被定义成「密钥管理里的键名」，而平台**没有**那个存储
⇒ `SmtpChannelTransport` 见到它就 fail-closed、`findUsableByChannel` 又要求它非空
⇒ **真实投递永远发不出去**（功能空壳）。现改为复用 M10 的既有约定：
`SecretCipher` 加密后存 `notification_provider.encrypted_secret`（密文形态 `^v[0-9]+:`）。

`secret` 的**三种语义**（必须分开，混起来会让运维以为清了其实没清）：

| 取值 | 含义 |
|---|---|
| **省略** | 不改（编辑时最常见 —— 响应不回显，前端拿不到原值） |
| **空串** | **清空**凭据（`hasSecret` 变 false，该 Provider 立刻不再「可用」） |
| **非空** | 覆盖为新口令 |

⚠️ 接口**仍然不接受**把 `password` / `apiKey` 混进 `config` —— 传了会 **400**
`NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED`（`config` 会**原样回显**给读接口，
放进去等于把口令发给所有能看配置的人）。

⚠️ **响应里不回显凭据**：只有 `hasSecret`（有没有），**连掩码都不给** ——
掩码泄露长度与前缀，且会诱导「把掩码当值提交」从而覆盖真口令。

⚠️ `credentialRef`（旧字段）仍被接受，只为兼容旧客户端，只写库留痕、**不再参与任何判定**。

### 3.3.1 ⚠️⚠️ `config` 的键名清单（**2026-10-10 实现适配器时定**）

契约的示例里出现过 `host` / `port` / `url`，但**从未逐条列出**过。
适配器实现时必须知道读什么键，因此这里**定死**（⚠️ 这是一处「契约缺口 + 实现期补」，
与 `channels` 省略时按什么键查是同一类，`MEMORY.md` 4.7）：

| 渠道 | 键 | 必填 | 说明 |
|---|---|---|---|
| `EMAIL` | `host` | ✅ | SMTP 服务器 |
| `EMAIL` | `port` | — | 缺省 25 |
| `EMAIL` | `from` | ✅ | **发件人**地址（不是收件人） |
| `WEBHOOK` | `url` | ✅ | 目标地址（`https`、无凭据、≤ 512 —— 第 1 道闸） |
| `SMS` | — | — | ⚠️ 第一阶段**只留端口**（`00-scope` D2），任何配置都不生效 |

⚠️ **凭据<u>不在</u>这里** —— 只有 `credentialRef`（密钥管理里的键名，`02` §四 第 4 条）。

### 3.4 端点 7/8/9：模板的响应形状（⚠️ 2026-10-09 补）

```json
GET /api/v1/notification-templates
{
  "id": 31, "code": "task.assigned", "title": "任务已分配",
  "body": "「${taskName}」已分配给你",
  "variables": ["taskName"],
  "enabled": true, "version": 2
}
```

⚠️ **`variables` 是服务端算出来的「本模板声明的变量名」** ——
**不是**让前端去 `body` 里正则匹配。

| 若让前端自己解析 | 后果 |
|---|---|
| 占位符的规则（`\$\{name}`）**出现第二份实现** | 后端放宽/收紧正则时，前端**不会跟着改**，而症状是「界面提示的变量与实际能用的不一致」——**不报错** |

> ⚠️ **判据：同一规则只能有一个实现**（`AGENTS.md`）——
> 界面要展示「这个模板能用哪些变量」，就让**渲染器**（`TemplateRenderer.declaredVariables`）
> 算给它，而不是让界面重写一遍正则。

### 3.5 端点 16：替换偏好

```json
PUT /api/v1/notification-preferences
{
  "items": [
    { "channel": "EMAIL", "category": "task", "enabled": true },
    { "channel": "EMAIL", "category": "system", "enabled": false },
    { "channel": "IN_APP", "category": "task", "enabled": true }
  ]
}
```

⚠️ **不在列表里的组合 = 默认开启**（不是「关闭」）——
否则「新加一个渠道」会让所有老用户默认收不到。
⚠️ 这条规则**必须写进响应**：`GET` 会回显「默认值来自哪里」。

---

### 3.6 ⚠️⚠️ 「停用」的入口：`enabled`（**2026-10-10 补，`§六` 的落点**）

§六 第 2/4 条写着「`DELETE /notification-providers/{id}` 与
`DELETE /notification-templates/{id}` **不存在**，**用 `enabled = false` 停用**」
（删除会让历史行的 `provider_code` / `template_code` 悬空）。

⚠️⚠️ **而在 2026-10-10 之前，<u>没有任何入口能设 `enabled`</u>** ——
三个写端点的请求体里都没有它。后果：

| # | 后果 |
|---|---|
| 1 | **管理员无法停用一个模板 / Provider** —— 只能删，而 §六 说不要删 |
| 2 | `enable()` / `disable()`（三个聚合）在生产里**零调用点** |
| 3 | `NOTIFICATION_TEMPLATE_DISABLED`（409）**永远不可达**（模板恒为 `enabled = true`） |
| 4 | `NotificationWorkflow.requireEnabled()` 同理 |

⚠️ 这是 **`OPEN-DECISIONS` O-51**；它与 O-37 / O-45 同族：
**设计描述了一个能力，而没有给它入口。**

#### 处置：给**现有**的写端点加一个可选 `enabled`

| 端点 | 请求体新增 |
|---|---|
| 端点 9 `PATCH /notification-templates/{id}` | `"enabled": true\|false`（**可省略**） |
| 端点 11 `PUT /notification-workflows/{eventCode}` | 同上（⚠️ **新建时忽略** —— 新工作流恒为启用） |
| 端点 13/14 `POST`/`PATCH /notification-providers[/{id}]` | 同上（⚠️ **新建时忽略**） |

⚠️ **为什么是「加一个字段」而不是「加一个端点」**：§2.3/§2.5 明确写了
「模板 / Provider 各 **3 个端点**」—— 加端点会破坏那条约束。
而「要能停用」（§六）与「只有 3 个端点」（§2.3/§2.5）这两条规则的**交集**
就是：**在现有的 `PATCH`/`PUT` 上开一个字段**（`MEMORY.md` 1.17）。

⚠️ **`enabled` 的语义是「`null` = <u>不改</u>」**（PATCH 语义）——
**不是**「缺省 = 启用」。若实现成后者，管理员**改一次标题就会静默地把模板重新启用**。
`NotificationApiIntegrationTest.不传enabled时不改动` 断言这一点。

⚠️ **新建时忽略 `enabled`**：新模板 / 工作流 / Provider 恒为**启用**
（先建好再停用，而不是建一个停用的 —— 那会让「为什么新建的没有生效」成为一个新谜题）。

---

## 四、错误码清单

| 错误码 | HTTP | 说明 |
|---|---|---|
| `NOTIFICATION_NOT_FOUND` | 404 | 不存在**或不属于自己** —— ⚠️ **刻意不区分**（区分会外泄「这条通知存在」） |
| `NOTIFICATION_TEMPLATE_NOT_FOUND` | 404 | 同上 |
| `NOTIFICATION_TEMPLATE_CODE_DUPLICATE` | 409 | 模板码在租户内重复 |
| `NOTIFICATION_TEMPLATE_DISABLED` | 409 | 模板已停用（不能用于发送） |
| `NOTIFICATION_VARIABLE_MISSING` | 400 | 变量缺失，**且渲染后仍残留 `${`** |
| `NOTIFICATION_BODY_TOO_LONG` | 400 | 渲染后正文 > 4000 |
| `NOTIFICATION_CHANNEL_UNSUPPORTED` | 400 | 渠道不在四个之内 |
| `NOTIFICATION_PROVIDER_NOT_CONFIGURED` | **409** | 该渠道没有启用的 Provider |
| `NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED` | 400 | 请求体里出现了凭据字段 |
| `NOTIFICATION_WEBHOOK_URL_INVALID` | 400 | 不是 `https://` / 带用户名密码 / 超长 |
| `NOTIFICATION_WEBHOOK_TARGET_BLOCKED` | 400 | ⚠️ 解析后的 IP 落在**私网/回环/链路本地**段（`01` D105 第 2 道闸） |
| `NOTIFICATION_VERSION_CONFLICT` | 409 | 乐观锁冲突 |
| `NOTIFICATION_PROVIDER_NOT_FOUND` | 404 | Provider 不存在或不属于本租户 |
| `NOTIFICATION_STATUS_INVALID` | 409 | 通知状态不允许该流转（`02` §3.3） |
| `NOTIFICATION_DELIVERY_STATUS_INVALID` | 409 | 投递状态不允许该流转（`02` §3.3 的 10 条非法边） |
| `NOTIFICATION_CONTENT_INVALID` | 400 | 标题或正文为空 |
| `NOTIFICATION_TEMPLATE_CODE_INVALID` | 400 | 模板码格式非法 |
| `NOTIFICATION_CATEGORY_INVALID` | 400 | 偏好分类格式非法 |
| `CONFIRMATION_REQUIRED` | 428 | **取自 `Nexora_Core.ErrorCode`** —— ⚠️ **本模块不新造**（`MEMORY.md` 4.7） |

> ⚠️ **`CONFIRMATION_REQUIRED` 是平台级 code**（`CommandSupport.requireConfirmed` 抛的就是它）——
> 与 M08/M09/M10/M11/M19 同一个，**复用**。

> ⚠️ **2026-10-09 实现命令服务时又补了 1 个**：`NOTIFICATION_PROVIDER_NOT_FOUND`（404）——
> 端点 14（更新 Provider）必须区分「不存在」与「渠道不支持」，而初稿只有后者。

> ⚠️⚠️ **2026-10-09 实现领域层时补了 5 个码**（初稿漏了它们）：
> `NOTIFICATION_STATUS_INVALID` / `NOTIFICATION_DELIVERY_STATUS_INVALID` /
> `NOTIFICATION_CONTENT_INVALID` / `NOTIFICATION_TEMPLATE_CODE_INVALID` /
> `NOTIFICATION_CATEGORY_INVALID`。
>
> **为什么初稿会漏**：初稿是**从「端点」往下想**的（每个端点会返回什么），
> 而它们是**从「值对象与状态机」往上冒**的 —— 两条状态机各有「流转非法」，
> 三个值对象各有「形状非法」。⚠️ **这类码在写代码前想不全**，
> 因为它们由**不变式的数量**决定，而不变式在实现时才落地。
> ⚠️ 已回写本表（**改正文**，`MEMORY.md` 4.6）——
> 而不是让实现里出现契约没有的码（那会让「契约 vs 实现」的审计报漂移）。

---

## 五、二次确认（`confirmed`）

**两个高危动作**（`00-scope` §六 的 `notification:provider:manage`）：

| 动作 | 为什么要确认 |
|---|---|
| 新建 Provider | 填错主机 = 所有邮件发给错误的服务器 |
| **更新 Provider** | ⚠️ **最重的一处**：把 SMTP 指向攻击者的服务器，就能收到本平台发出的所有邮件 |

`confirmed` 不为 `true` → **428**，实现走 `CommandSupport.requireConfirmed`。

---

## 六、⚠️ 本模块**没有**的端点（逐条说明为什么）

| # | 没有的端点 | 为什么 |
|---|---|---|
| 1 | **`DELETE /notifications/{id}`** | 通知是**收件人的历史**，删掉会让「我到底收到过没有」不可考。清理走**保留期**（`01` D108 的定时任务） |
| 2 | **`DELETE /notification-providers/{id}`** | 用 `enabled = false` 停用（**入口见 §3.6**）。⚠️ 删除会让**历史投递行的 `provider_code` 悬空**（`01` D106：投递日志要能回答「当时是谁发的」） |
| 3 | **`POST /notifications/{id}/retry`** | ⚠️ 重试是**定时任务**的职责（`01` D102）。人工触发会绕过「重试上限」（`02` §3.3）—— 人工重发**必须是新的一行**，而那要走端点 6 |
| 4 | **`DELETE /notification-templates/{id}`** | 用 `enabled = false`（**入口见 §3.6**）。同上：删除会让历史通知的 `template_code` 悬空 |
| 5 | **任何「批量发送」端点** | ⚠️ 批量群发需要**限流 + 二次确认 + 影响预览**，本模块**没有**做（`00-scope` §八 第 2 条已登记：`notification:send` 定位为运维/调试） |
| 6 | **`GET /notification-deliveries`** | 投递日志是**运维视图**，不是租户功能。第一阶段只留**表**，界面留到有真实需求时（M12 接入时一并评估）。⚠️ **表里现在有四种事实**（O-50）：`DELIVERED` / `FAILED` / `PENDING`·`SENDING` / **`SUPPRESSED`（被偏好拦掉，从未尝试，带 `suppressed_reason`）** —— 将来做这个视图时**不要只认前两种**，否则「用户说没收到」仍旧查不到原因 |

---

## 七、⚠️ 对其它模块的契约影响

| # | 模块 | 影响 |
|---|---|---|
| 1 | **M03 IAM** | 必须在 `IamPermissionCatalog` 注册 **5 个权限点**（`00-scope` §六）。⚠️ 不注册则端点**全部 403**（`MEMORY.md` 2.22 的形态） |
| 2 | M04 System | 租户级开关的配置键（`00-scope` D8） |
| 3 | M12 Monitor（未开工） | ⚠️ 它的告警**走本模块还是自己发**，开工前必须定（`00-scope` §八 第 1 条） |

---

## 八、⭐ 2026-10-12 追加：`sendByEvent`（**按事件码发送**）

> **依据**：M12 Nexora_Monitor 的 `00-scope` §9.4 —— **用户 2026-10-12 拍板**
> 「告警通知发给谁」→ **让本模块的工作流支持收件人**。
> ⚠️ 本节的改动**由 M12 的需求驱动**，而它改的是**本模块的契约** ——
> 因此必须写在这里，不能只记在 M12 那边（`AGENTS.md`：改已交付模块必须同步更新它的设计文档）。

### 8.1 新增的门面方法

```java
EventSendResult sendByEvent(long tenantId, String eventCode, Map<String, String> variables);
```

| 维度 | `send(...)`（既有） | `sendByEvent(...)`（新增） |
|---|---|---|
| 收件人 | **调用方指定**（`NotificationRequest.recipientUserId` 必填） | ⚠️ **工作流配置**（`V2002` 的 `recipient_user_ids`） |
| 失败表达 | 抛异常（交互式调用，用户要看见） | ✅ **返回值**（后台任务没有人接异常） |
| 调用方 | 业务模块的**用户动作** | **后台任务**（M12 的告警投递） |

⚠️ **为什么必须新增而不是让调用方自己查工作流**：`recipientUserId` 是**必填**的，
而收件人现在由**本模块**解析 → 调用方**给不出那个字段**。
⚠️ **这不是「加一个字段」能解决的：它是<u>接口形状</u>的变化。**

### 8.2 ⚠️⚠️ 六种结果必须分得开

| 状态 | 含义 | 运维要做什么 |
|---|---|---|
| `SENT` | 全部收件人都发出去了 | — |
| `PARTIALLY_SENT` | 部分成功 | 看日志里的 `failedCount` |
| `FAILED` | ⚠️ **试了，全挂了** | 查**投递链路** |
| `NO_WORKFLOW` | 这个事件**根本没配工作流** | 配一个 |
| `DISABLED` | 工作流**有意停用** | 什么都不用做（**预期行为**） |
| `RECIPIENTS_MISSING` | ⚠️⚠️ 启用着但**没配收件人** | ⚠️ **这是配置错误** |

⚠️ **合成一个「没发出去」会让最后一行彻底消失** —— 而它正是**唯一需要人去修**的那一行。
⚠️ 同一条判据：**`FAILED`（试了全挂）与「根本没试」是两件事** ——
前者要查投递链路，后者要改配置（`MEMORY.md` 4.17 的同族：
「**我连得上**」与「**它开着**」是两个事实）。

### 8.3 ⚠️ 扇出与「不中止」

- **一次事件 → N 个收件人**，每人**各一条通知**（各自走偏好过滤、各自的投递行）——
  合成一条会让「谁收到了」**不可追溯**；
- ⚠️ **一个收件人失败不中止其余** —— 失败条数进 `failedCount`。
  ⚠️ 若让异常中止整批，一次「某个收件人的模板渲染失败」会让**其余人一条都收不到**。

### 8.4 ⚠️ 库层**刻意没有**「收件人非空」的 CHECK（如实登记）

见 `03-database-design.md` §八 —— `enabled = true` + 收件人为空**在旧路径下是合法的**
（`send(...)` 的收件人由调用方给）→ 加 CHECK 会让**既有部署的迁移失败**。
→ 由**本节的 `RECIPIENTS_MISSING`** 拦（`domain` 比库层严是**安全**方向）。

---

## 九、下一步

1. 本稿待确认 —— 特别是 **§1.1**（收件箱不设权限点）、**§六 第 5 条**（不做批量发送）；
2. 写 `05-permission-matrix.md`（⚠️ **按前缀匹配**核实内置角色，`MEMORY.md` 4.3）；
3. 写 `06-event-contract.md`（2 个事件，⚠️ **建包时就加 `@NamedInterface("events")`**）。
