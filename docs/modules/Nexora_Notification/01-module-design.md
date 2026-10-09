# Nexora_Notification　M20　模块设计

> 承接 `00-scope.md`（**两处决策独立编号**，不要混用：`00` 是 D1–D8，本稿从 D101 起）。
> 依据：实施文档 §30 / §53 / §54、`ROADMAP.md` §4.2、既有模块（尤其 **M19 Storage**）的成例。

---

## 一、模块结构（包布局）

```text
com.nexora.notification
├── api/                          ⚠️ 对外唯一契约（@NamedInterface("api")）
│   ├── package-info.java         必须声明 @NamedInterface("api")
│   ├── NotificationFacade.java   被 M12/M13/M14 用：发一条通知
│   └── NotificationRequest.java  入参（**不含渲染后的正文**，只给模板码 + 变量）
├── domain/                       ⚠️ 不依赖 Spring 框架、不依赖任何 SDK
│   ├── model/                    Notification / NotificationTemplate /
│   │                             NotificationWorkflow / NotificationProvider /
│   │                             NotificationDelivery / NotificationPreference
│   ├── repository/               仓储接口（**全部带 tenantId**）
│   ├── port/                     NotificationSender（**唯一的外部系统端口**）
│   ├── event/                    ⚠️ 必须带 package-info.java + @NamedInterface("events")
│   └── service/                  纯规则（模板渲染、偏好过滤、重试策略）
├── application/                  用例编排（事务边界在这里）
│   ├── NotificationDispatchService.java   一次通知的完整编排
│   ├── NotificationCommandService.java    模板 / Provider / 偏好的写用例
│   ├── NotificationQueryService.java      收件箱读用例
│   └── NotificationWriteSupport.java      审计 + 事件 + 版本冲突的**唯一落点**
├── adapter/
│   ├── input/web/                控制器 + DTO
│   └── output/
│       ├── persistence/          实体 + Mapper + 仓储实现
│       └── sender/               ⚠️ **三个端口实现**（Email / SMS / Webhook）
└── infrastructure/               Spring 装配、配置、定时任务、门面实现
```

⚠️ **与 M19 同构**：`adapter/output` 下除了 `persistence` 还有**第二个子包**（M19 是 `storage`，
本模块是 `sender`）—— 那是「外部系统」的落点，**领域层只认端口**。

---

## 二、决策

### 2.1 D101　⭐ **`NotificationSender` 是<u>一个</u>端口，不是三个**

**决策**：端口只有一个方法：

```java
DeliveryResult send(RenderedMessage message, ProviderConfig config);
```

三个渠道由 `message.channel()` 决定，实现在同一个 `sender` 包下按渠道分文件。

⚠️ **为什么不做三个端口**（`EmailSender` / `SmsSender` / `WebhookSender`）：
编排层（重试、限流、投递日志）对三个渠道**完全一样** ——
三个端口会让那段编排**复制三遍**（`MEMORY.md` 1.12）。
**差异只在「怎么把字节交给对方」，那正是适配器内部的事。**

### 2.2 D102　⭐ **一次通知的完整编排：先落库、再投递、后记账**

```text
① 调用方 → NotificationFacade.send(request)        → 落 notification 行（PENDING）
② 编排    → 按 workflow 选模板 + 按偏好过滤渠道
③ 编排    → 每个渠道落一行 notification_delivery（PENDING）
④ 定时任务 → 取 PENDING 的投递 → 标 SENDING → 调 provider.send(...)
⑤ 定时任务 → 成功：DELIVERED + 记 provider 响应码
             失败：按重试策略回 PENDING 或转 FAILED（并发事件）
```

⚠️ **第 ④ 步必须是<u>定时任务</u>，不能在第 ① 步同步发**：

| 为什么 | 后果（若同步发） |
|---|---|
| 调用方的**事务**会被外部调用拉长 | 一次 SMTP 超时会把业务事务拖到超时 |
| 失败后**要重试** | 同步路径里没有「重试」的位置 |
| 多渠道**扇出** | 一个渠道慢会阻塞另一个 |

⚠️ **代价**：投递有延迟（最坏 = 扫描间隔）。**这是刻意的** ——
`AGENTS.md` 说「不要让 Agent 承担业务规则」，同理**投递不该由调用方的请求线程承担**。

### 2.3 D103　⭐ **「先标 `SENDING` 再发」—— 幂等的唯一实现**

**决策**：投递前先把 `notification_delivery` 置 `SENDING`（带 `attempt_count + 1`），
**再**调 `provider.send(...)`。

⚠️ **为什么不能「发完再标记」**：进程在「已发出、未标记」之间崩溃时，
下一次扫描会**重复发送**（用户收到两封）。而「先标记」最多**漏发一次**
（标记了但没发出去）—— 漏发可以被重试策略与人工补齐，**重复发送无法撤销**。

> ⚠️ **判据：不可逆的副作用要「先记账后执行」；可补偿的失败要「先执行后记账」。**
> 发信不可逆（收件人已经看到了），所以选前者。

### 2.4 D104　⚠️ **模板渲染：只做变量替换，不做模板语言**

**决策**：模板正文里的占位符固定为 `${name}`，**只做字符串替换**。
- ❌ **不做**：条件、循环、函数调用、表达式求值（Thymeleaf / FreeMarker / SpEL）；
- ✅ **做**：未声明的占位符**原样保留**（不报错、不替换成空）——
  报错会让「模板里多写了一个 `$`」变成投递失败；替换成空会让用户看到「尊敬的 」这样的残句。

⚠️ **为什么不做模板语言**：模板**由租户管理员编辑**，而表达式求值等于
**把模板变成代码**（`MEMORY.md`：默认不信任外部输入）。

### 2.5 D105　⚠️ **Webhook 出站的四道闸**（`00-scope` D6 的落点）

| # | 闸 | 实现落点 |
|---|---|---|
| 1 | 只允许 `https://` | 领域层（值对象 `WebhookUrl` 的构造器） |
| 2 | **解析后校验 IP** | 适配器（`WebhookSender`）—— ⚠️ 领域层做不了 DNS |
| 3 | 超时 + 响应体上限 | 适配器（`HttpClient` 的 `timeout` + 流式截断） |
| 4 | **不跟随重定向** | 适配器（`HttpClient.Redirect.NEVER`） |

⚠️ **第 2 条为什么必须在适配器**：它要**发 DNS 查询**，而领域层不允许有 I/O。
⚠️ **第 2 条不能只查域名**：`evil.com` 可以解析到 `127.0.0.1`
（**DNS rebinding** 是同一族）—— 必须**解析出 IP 再判私网段**。

### 2.6 D106　⚠️ **投递日志与审计的分工**（`00-scope` D7 的落点）

| 动作 | 进审计（M05） | 进投递日志（本模块表） |
|---|---|---|
| **谁触发了通知** | ✅ `notification.send` | ❌ |
| 每个渠道的每次尝试 | ❌ | ✅ |
| 模板 / Provider 的变更 | ✅（高危） | ❌ |
| 用户偏好变更 | ✅ | ❌ |

⚠️ **重试不进审计** —— 否则一次失败 3 次重试会在审计里留下 4 条「某人发了通知」。

### 2.7 D107　⚠️ **降级矩阵**（外部投递服务挂掉时）

| 能力 | 表现 |
|---|---|
| In-App 收件箱（读） | ✅ **仍可用**（只读数据库） |
| In-App 收件箱（写） | ✅ **仍可用**（它不依赖外部服务） |
| Email / SMS / Webhook 投递 | ❌ 投递行停在 `PENDING`，由定时任务重试 |
| 手动发通知（`notification:send`） | ⚠️ **接受**（落库即返回），投递延后 |
| 模板 / Provider 管理 | ✅ 仍可用 |

⚠️ **与 M19 的差异**：M19 的写路径**必须失败**（503），因为「没有字节就没有意义」；
本模块的写路径**接受并延后** —— 因为**投递是可重试的**，而「先记下来再投」正是
D102 那个结构给的能力。

> ⚠️ **判据：降级到「接受但延后」还是「直接失败」，取决于「这个动作是否可补偿」。**

### 2.8 D108　**定时任务：一个，不是三个**

**决策**：**一个** `@Scheduled` 任务（`NotificationDispatchJob`）扫两种待办：
1. `PENDING` 的投递（新投递 + 待重试）；
2. 超过保留期的投递日志（清理）。

⚠️ **为什么不拆成两个任务**：它们的**执行者、锁、失败处理完全一样**，
拆开会让「谁跑清理」这个问题在 M19 上已经出现过一次（`09-test-plan` §八 第 5 条
至今挂着「清理任务由谁跑还没定」）。**本模块不复制那个缺口。**

⚠️ **单实例假设**：多实例部署时需要分布式锁 —— **第一阶段单实例**，
并在 `02-domain-model` 里把这个前提**写进不变式**。

### 2.9 D109　**`api` 与 `events` 两个包都必须有 `@NamedInterface`**

⚠️ **M19 踩过**：它的 `domain/event` 包**没有** `@NamedInterface("events")`，
而因为**没有任何订阅方**所以构建全绿，直到 M07 第一次订阅才炸
（`MEMORY.md` 2.21 / 2.24）。

**本模块的对策**：**建包时就加 `package-info.java`**，并写一条
**直接检查声明本身**的守卫测试（不指望边界测试）。

---

## 三、与其它模块的边界

### 3.1 本模块依赖谁

| 依赖 | 用途 | 形态 |
|---|---|---|
| `Nexora_Core` | `Result` / `ErrorCode` / `CommandSupport` / `AuditEventPublisher` | 直接依赖 |
| `Nexora_IAM`（`api`） | 权限点 | `infrastructure` 适配 |
| `Nexora_System`（`api`） | 租户级配置（`00-scope` D8） | `infrastructure` 适配 |
| 外部投递服务 | 发信 / 短信 / Webhook | **`NotificationSender` 端口**（D101） |

### 3.2 谁依赖本模块

⚠️ **当前为零**（`00-scope` §二 已逐条核实：M12/M13/M14 都未开工）。
因此 `api` 包的形状要**先写清「给谁用、怎么用」**，否则会重演 M10 的缺口。

### 3.3 ⚠️ 本模块**不改**任何已交付模块

与 M19 不同（M19 要改 M07/M08/M09），本模块**没有跨模块改动** ——
因为它的调用方都还没交付。

⚠️ **但 M03 要改**（注册权限点，`MEMORY.md` 4.11 的三处）—— 那属**交付时**的动作，
见 §四。

---

## 四、需同步修改的其它模块（**本模块自己不改，先登记**）

| # | 模块 | 改什么 | 为什么 |
|---|---|---|---|
| 1 | **M03 IAM** | `IamPermissionCatalog` **三处**（见 `00-scope` §六） | 不做则端点**全部 403** |
| 2 | M04 System | 租户级开关的配置键 | `00-scope` D8 |

---

## 五、判定实验的结果（**已执行，2026-10-09**）

⚠️ **`00-scope` D2 要求「实现的第 1 步先做判定实验」——已做，结论如下。**

| 项 | 结果 |
|---|---|
| 候选 | **GreenMail 2.1.3**（`com.icegreen:greenmail-junit5`，**Apache-2.0**） |
| 实验 | 用 **`spring-boot-starter-mail` 的 `JavaMailSender`**（生产栈）发一封信，断言桩收到 |
| 结果 | ✅ **通过**（`Tests run: 1, Failures: 0`，约 10 s） |
| 结论 | **不需要自写桩，也不需要容器**（用户偏好「不拉镜像」得以保持） |

⚠️ **为什么用真实的 `JavaMailSender` 而不是直接调 GreenMail 的 API**：
后者只能证明「桩自己能用」，证明不了**它和 `spring-boot-starter-mail` 能共存** ——
而**后者才是会出问题的地方**（M19 的 S3Mock 就炸在这一层）。

⚠️ **`jakarta.mail` 的 License**：**EPL-2.0 / GPL-2.0+CE 双许可**（弱 copyleft，可用）——
`§53` 要求记 License，已写进 `08-reference-projects.md` 的待办。

---

## 六、下一步

1. 本稿待确认 —— 特别是 **D102**（先落库再投递）、**D103**（先标 SENDING）、
   **D108**（单实例假设）；
2. 写 `02-domain-model.md`（**状态机是核心**：`Notification` 与 `NotificationDelivery` 两条）；
3. ⚠️ **在写 `03-database-design.md` 之前**要先定状态机 —— 库层 CHECK 是它的落点。
