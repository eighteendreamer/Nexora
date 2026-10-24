# Nexora_Audit 事件契约

> 依据：实施文档 §4.2（模块之间只允许 Public API / Domain Event / Adapter 通信）、
> §15（M05 业务）、§57（Secrets）、§40（Agent 架构）
> 状态：设计稿

---

## 1. 本模块的特殊性：审计有**两种**输入机制

其它模块的事件契约只有一种机制（Spring Modulith 进程内事件）。
M05 必须同时说清**两种**，否则会把「审计的可靠性」讨论成一团浆糊：

| 机制 | 载体 | 方向 | 事务语义 | 可靠性来源 |
|---|---|---|---|---|
| **A. 审计端口**（§4.2 的 Infrastructure Adapter） | `AuditEventPublisher`（M00 Core 声明） | 各模块 → M05 | **同步方法调用**，M05 实现决定事务边界 | M05 的实现（独立事务 + 降级） |
| **B. 领域事件**（§4.2 的 Domain Event） | `ApplicationEventPublisher` + `@ApplicationModuleListener` | 各模块 → M05 | 发布方事务**提交后** | Spring Modulith 的进程内事件总线 |

**现有代码的实际情况**：

```text
机制 A：已在使用 —— 14 个命令服务通过 CommandSupport.audit(...) 调用
机制 B：M05 尚未订阅任何事件
```

### 1.1 为什么审计的主路径是端口而不是事件（**关键澄清**）

| 维度 | 端口（A） | 领域事件（B） |
|---|---|---|
| 事务语义 | 调用点可决定（M05 用独立事务立即提交） | 发布方事务提交后才投递 |
| 「失败类」审计 | ✅ 可落库（独立事务不受业务回滚影响） | ❌ **业务回滚则事件根本不投递** |
| 载荷 | `AuditEvent` 固定 9 字段 | 各模块自定，形态不一 |
| 调用方成本 | 传 6 个参数 | 定义一个事件类 + 发布 |
| 失败可见性 | 调用方立即知道（但按契约不抛异常） | 静默（订阅方异常不回传） |

**决定性差异在第二行**：§15 明确要求「登录失败」「权限拒绝」审计，
而这两类恰恰发生在**即将回滚的事务**里（`01-module-design.md` §4.1.1）。
若走事件，`AuthCommandService.login()` 抛异常 → 事务回滚 → `UserLoginFailedEvent`
**根本不会投递**（`@ApplicationModuleListener` 默认 AFTER_COMMIT）→ **登录失败审计永远为空**。

> **所以：端口是主路径不是设计偏好，而是「失败类审计必须能落库」的唯一可行机制。**
> 这一点必须在评审时讲清楚，否则很容易被「统一走事件更符合模块化原则」说服，
> 从而把审计里最重要的安全信号弄丢。

---

## 2. 事件机制（机制 B 的通用约定）

| 规则 | 说明 |
|---|---|
| 机制 | Spring Modulith 进程内事件，订阅方用 `@ApplicationModuleListener` 接收 |
| 事务边界 | 事件在**业务事务提交后**发布（M01–M04 已确立） |
| 载荷 | 只含标识与必要标量，不含实体对象 |
| **敏感值禁令** | 禁止携带密码、Token、配置值、**以及 `detail` 自由文本**（§57） |
| 幂等 | 订阅方必须自行保证幂等（见 §5） |
| 命名 | `{聚合}{过去式动词}Event` |
| 第一阶段 | **不引入外部消息中间件**（与 M01–M04 一致） |

### 2.1 跨模块事件可见性（实现前提）

Spring Modulith 默认 `Type.CLOSED`，模块内部包对外不可见，**发布方必须显式导出事件包**：

| 发布方 | 事件包 | 导出方式 | 现状 |
|---|---|---|---|
| **M05 Audit**（本模块） | `com.nexora.audit.domain.event` | `@NamedInterface("events")` | ⚠️ **编码时需加**（首次编码就加，不重复 M02/M04 踩过的坑） |
| M03 IAM | `com.nexora.iam.domain.event` | `@NamedInterface("events")` | ✅ 已导出（M05 订阅 `PermissionDeniedEvent` 的前提） |

> M01/M02/M04 都踩过「未导出就无法订阅、且 `ApplicationModules.verify()` 直接让构建失败」这个坑。
> M05 在**首次编码时**就把自己的事件包声明好，不重复第四次。

---

## 3. M05 订阅的事件

### 3.1 唯一订阅：`PermissionDeniedEvent`（M03）

| 项 | 内容 |
|---|---|
| 事件 | `com.nexora.iam.domain.event.PermissionDeniedEvent` |
| 载荷 | `tenantId`（可空）、`userId`（可空）、`permission`、`occurredAt` |
| 发布点 | `PermissionCheckerImpl.publishDenied(permission)` |
| 订阅方 | **M05（本模块）** |
| 落库映射 | `action = "iam.permission.denied"`、`resourceType = "iam"`、`resourceId = permission`、`result = DENIED`、`actorType = USER`（有 userId）/ `ANONYMOUS`（无） |

```text
M03 PermissionCheckerImpl 判定失败
   → eventPublisher.publishEvent(PermissionDeniedEvent.of(tenantId, userId, permission))
   → 事务提交后投递
   → M05 PermissionDeniedAuditListener
        → 归一（tenantId 可空 → 0；userId 可空 → ANONYMOUS）
        → 落库（独立事务，与机制 A 相同的写入通道）
```

**为什么这个事件必须订阅**（`01-module-design.md` §4.4）：

权限拒绝发生在**拦截器**（`RequiresPermissionInterceptor` → `PermissionCheckerImpl`），
那里**没有命令服务、拿不到 `AuditEventPublisher`**。
§15 明确要求「权限拒绝」审计，因此这是「单一写入路径」规则下**唯一允许的例外**。

**`tenantId` / `userId` 可空是真实情况，不是设计缺陷**：
`PermissionCheckerImpl` 的注释写明「未登录或缺少租户上下文时对应字段为 null——拒绝才是主结果，不因此阻断」。
M05 按 `02-domain-model.md` §5.2 归并为 `0` + `actorType = ANONYMOUS`。

### 3.2 明确**不**订阅的事件（**这一节比上面那节更重要**）

| 不订阅 | 原因 |
|---|---|
| `UserLoggedInEvent` / `UserLoginFailedEvent` / `UserLoggedOutEvent` | **已有端口调用**（`AuthCommandService` 三处 `CommandSupport.audit`）。再订阅会**同一动作落两条记录** |
| `UserCreatedEvent` / `UserDisabledEvent` / `UserPasswordChangedEvent` 等 | 同上（`UserCommandService` 已有端口调用） |
| `RoleCreatedEvent` / `RoleAssignedEvent` / `RolePermissionChangedEvent` 等 | 同上（`RoleCommandService` / `RoleAssignmentCommandService` 已有端口调用） |
| M01 `TenantCreatedEvent` / `TenantStatusChangedEvent` 等 | 同上（`TenantCommandService` 已有端口调用） |
| M02 `DepartmentCreatedEvent` 等 | 同上（`DepartmentCommandService` 已有端口调用） |
| M04 `ConfigChangedEvent` / `MenuCatalogChangedEvent` / `ModuleToggledEvent` 等 | 同上（M04 的 7 个命令服务已有端口调用） |

**重复落库的具体后果**（不是理论风险）：

| 后果 | 说明 |
|---|---|
| 列表页出现成对重复行 | `iam.auth.login`（端口）+ `USER_LOGGED_IN`（事件）并排出现，用户以为系统出 bug |
| 「审计条数」指标不可用 | 每条操作算两次，安全分析（如「登录失败次数」）全部翻倍 |
| 排查时的噪声 | 一次操作两条记录，且 `action` 命名风格不同（`iam.auth.login` vs `USER_LOGGED_IN`） |
| **跨模块耦合加深** | M05 需要理解每个模块的每个事件语义，才能判断它是否已被端口覆盖——而这正是「审计不应该依赖被审计方」的反面 |

**本稿规则（复述 `01-module-design.md` §4.4）**：

> **一个业务动作只允许有一条审计落库路径，默认是端口。**
> 只有当该动作**没有命令服务调用点**时，才允许用领域事件订阅补齐。

### 3.3 未来模块的判定流程（给 M06+ 的指导）

```
新模块要做审计？
   │
   ├─ 动作发生在命令服务 / 应用服务里？
   │     → 用机制 A：CommandSupport.audit(auditPublisher, ...)   ✅ 默认
   │
   └─ 动作发生在拦截器 / Filter / 异步链路 / Agent 回调里？
         → 该处没有 AuditEventPublisher
         → 用机制 B：发领域事件，M05 订阅
         → **必须先在 06-event-contract.md 登记**（避免与已有的端口调用重复）
```

**`SSH 命令` / `部署操作` / `文件操作` / `数据库查询`（§15 后四项）的预判**：

| 动作 | 预计机制 | 说明 |
|---|---|---|
| SSH 命令（M10） | **B** | 命令经 Agent 执行，结果由 Agent 异步回报；主控进程的命令服务只发起，不含执行结果 |
| 部署操作（M15） | **A** | 部署是命令服务驱动的（发起、回滚、审批都是命令） |
| 文件操作（M10/M19） | A 或 B | 取决于是否经 Agent（上传/下载可能由主控直接处理） |
| 数据库查询（M17） | **B** | 查询在只读连接上执行，结果集大；且 §62 有行数/超时限制，适合异步回报 |
| API 调用 | 不走事件 | 属于 `STREAM` 通道（`01-module-design.md` §4.1.4），由 Filter 层采集 |

> 这张表是**预判**，各模块交付时**必须回来更新**（每个新登记的订阅都要写明「为什么不用端口」）。

---

## 4. M05 发布的事件

### 4.1 `HighRiskOperationRecordedEvent`

| 项 | 内容 |
|---|---|
| 触发 | 落库一条 `high_risk = true` 的记录 |
| 载荷 | `tenantId`、`operatorId`、`action`、`resourceType`、`resourceId`、`result`、`occurredAt` |
| 订阅方 | M20 通知（高危操作实时告警）、M12 监控 |

> ✅ **发布点已接线（2026-10-25）**：`AuditCommandService.record(...)` 在**落库成功后**、
> 且 `highRisk = true` 时发布。⚠️ 此前该事件类**从未被发布**（零发布零订阅）——
> 契约写了触发条件和订阅方，代码里却没人发。守卫 `DomainEventPublicationGuardTest` 钉住。

**载荷刻意不含 `detail`**：detail 是自由文本，可能被上游误塞入敏感值
（这正是 `ck_audit_log_detail_no_secret` 要防的情况）。告警只需要
「谁在什么时候做了什么高危动作」；需要细节的去看审计详情页——
那里有权限校验，且文本已脱敏。

**`result` 必须在载荷里**：`DENIED`（尝试但被拒绝）与 `SUCCEEDED`（执行成功）
是完全不同的安全信号。只看 `action` 无法区分「有人试图重启生产服务器但没权限」
与「有人重启了生产服务器」。

### 4.2 `AuditWriteFailedEvent`

| 项 | 内容 |
|---|---|
| 触发 | 审计落库失败（降级到结构化日志时） |
| 载荷 | `action`、`resourceType`、`tenantId`、`failureReason`、`occurredAt` |
| 订阅方 | M12 监控、M13 日志 |

**这个事件的价值在于它不依赖数据库**：

审计写入失败**最常见的原因就是数据库不可用**（连接耗尽、磁盘满、约束拒绝）。
此时若告警链路也要写库，告警和审计会一起消失——而「审计在丢」这件事恰恰是最需要立刻知道的。

因此 `AuditWriteFailedEvent` 的消费方**必须能在不写库的前提下处理它**：
M12 记为指标、M13 记为日志、M20 发通知。这是本模块唯一要求
「订阅方不得写库」的事件（**已查证：M12/M13 尚未交付，无法查证；该约束是 M05 单方要求，需在 M12/M13 设计时显式移交** → 见 [10-open-questions.md](10-open-questions.md) Q10）。

### 4.3 `AuditArchiveCompletedEvent`

| 项 | 内容 |
|---|---|
| 触发 | 归档批次到达 `DETACHED` 或 `PURGED` |
| 载荷 | `batchId`、`partitionName`、`rangeStart`、`rangeEnd`、`rowCount`、`status` |
| 订阅方 | M12、M13、运维 |

> ✅ **发布点已接线（2026-10-25）**：`AuditArchiveService` 在批次到达 `DETACHED` / `PURGED`
> 时发布（`publishCompleted(saved)`）。⚠️ 此前该事件类**从未被发布**（零发布零订阅）——
> 而契约原文说得很清楚：「归档是**唯一能删除审计的动作**，『哪个时间段的数据已经不在
> 在线表里了』必须可被监控与通知，否则『查不到某个月的审计』会被当成系统故障」。

**为什么归档完成要发事件**：归档是**唯一能删除审计的动作**。
「哪个时间段的数据已经不在在线表里了」这件事必须可被监控与通知——
否则「查不到某个月的审计」会被当成系统故障，而实际是正常归档。

---

## 5. 幂等

| 事件 | 幂等策略 | 理由 |
|---|---|---|
| `PermissionDeniedEvent` | **不做去重**，接受重复 | 见下 |
| 其它 | 不适用（M05 不订阅） | — |

### 5.1 为什么 `PermissionDeniedEvent` 刻意不去重

Spring Modulith 的事件投递**可能重复**（重试、多实例、事务边界），
按惯例订阅方应保证幂等。但本事件的去重是**有害**的：

| 场景 | 去重后的表现 | 实际含义 |
|---|---|---|
| 用户连点 5 次「删除服务器」，每次都因无权限被拒 | 只留 1 条 | **这是真实的 5 次越权尝试**，去重后变成 1 次，安全信号被削弱 |
| 攻击者脚本用同一权限快速探测 | 只留 1 条 | 探测频率这个最有价值的信号丢失 |

**去重键无法区分「事件重复投递」与「真实的重复拒绝」**：
两者在载荷上完全相同（同样的 `tenantId`/`userId`/`permission`，时间戳可能只差毫秒）。

> **重复落库的代价（多几条记录）远小于误去重的代价（丢失真实的越权尝试频率）。**
> 因此本模块对 `PermissionDeniedEvent` **不做唯一约束、不去重**。
> 这是一个**刻意的取舍**，不是遗漏——`09-test-plan.md` §3.5 用用例把它锁住。

**唯一的例外**：若实测发现同一 `(tenantId, userId, permission, occurredAt)` 在
毫秒级内成批出现（明显是重试风暴），再引入「同毫秒去重」——
但**必须在文档里写明这是重试抑制，不是安全去重**。

---

## 6. 订阅关系总览（含**需要修正的其它模块文档**）

### 6.1 本模块的订阅

| 订阅方 | 订阅的事件 | 用途 |
|---|---|---|
| `Nexora_Audit` (M05) | M03 `PermissionDeniedEvent` | 权限拒绝审计（**唯一订阅**） |
| — | 其余模块事件**一律不订阅** | 已有端口调用覆盖（§3.2） |

### 6.2 需要同步修改的其它模块设计文档（**必做**）

M03 与 M04 的 `06-event-contract.md` §4「订阅关系总览」都写着
「`Nexora_Audit` (M05) 订阅**本模块全部事件** / 用途：落审计」。**这句话必须改**：

| 文档 | 位置 | 改为 |
|---|---|---|
| `Nexora_IAM/06-event-contract.md` | §4 表格 `Nexora_Audit (M05)` 行 | `PermissionDeniedEvent`（**仅此一个**）／用途：权限拒绝审计 |
| `Nexora_System/06-event-contract.md` | §4 表格 `Nexora_Audit (M05)` 行 | **不订阅**（审计已由 `CommandSupport.audit` 端口覆盖） |
| `Nexora_Organization/06-event-contract.md` | 同上（若存在） | **不订阅** |
| `Nexora_Tenant/06-event-contract.md` | 同上（若存在） | **不订阅** |

**同时建议在各模块的事件契约里补一条说明**：

> M05 的审计落库**不经本模块的事件**，而是经 `CommandSupport.audit(...)` 端口
> （见 `Nexora_Audit/06-event-contract.md` §1.1）。
> 本模块的事件订阅方**不含 M05**——若新增事件需要被审计，
> 请在命令服务里调用 `CommandSupport.audit`，而不是指望 M05 订阅。

> **不修正的后果**：M06 及之后的模块作者会照着 M03/M04 的文档
> 「发个事件就算审计了」，从而**只在事件路径上留痕**——
> 而这些事件在业务失败时不会投递，于是新模块的失败类操作审计**全部为空**，
> 且不会报错。这是一个会随模块数量增长而放大的系统性缺陷。

### 6.3 防环检查

`HighRiskOperationRecordedEvent` 会不会触发新的审计，进而再触发事件，形成环？

```text
高危操作落库
   → HighRiskOperationRecordedEvent
   → M20 通知（发通知）
   → 通知动作是否产生审计？
        否（发通知本身不是被审计的命令）→ 环断开
```

| 潜在环 | 检查结果 |
|---|---|
| M05 → M20 通知 → M05 | ❌ 无环：通知动作不产生审计 |
| M05 → M12 监控 → M05 | ❌ 无环：监控只读 |
| M05 → M13 日志 → M05 | ❌ 无环：日志写入不是审计事件 |
| M05 `AuditWriteFailedEvent` → M12 → ... → M05 | ❌ 无环：**订阅方不得写库**（§4.2） |

**若将来 M20 把「发送通知」也纳入审计**，就会形成 M05 → M20 → M05 的环。
**因此这里需要一条显式规则**：

> **`HighRiskOperationRecordedEvent` 的订阅方，其处理动作不得产生新的审计事件。**
> 需要留痕时，写自己的业务日志（M13），不要调 `AuditEventPublisher`。

理由：审计的审计会造成无限递归（每一次记录都产生一次记录），
而这类环在开发环境（量小）不会暴露，只在生产量级下变成雪崩。

---

## 7. 与「审计的可靠性」的关系（回答一个必然会被问到的问题）

**问**：既然审计走的是进程内同步调用，进程崩溃时正在处理的审计会不会丢？

**答**：会丢，但这是**已实现路径里代价最小的选择**。完整的可靠性分层：

| 层 | 手段 | 能防住什么 | 防不住什么 |
|---|---|---|---|
| L1 | **独立事务 + 立即提交** | 业务回滚导致的丢失（**最常见的丢失原因**） | 进程在提交前崩溃 |
| L2 | **同步调用**（不是异步队列） | 进程崩溃导致的内存中事件丢失 | 数据库不可用 |
| L3 | **失败降级到结构化日志**（logger `NEXORA_AUDIT`） | 数据库不可用导致的丢失（日志仍在） | 日志采集链路同时故障 |
| L4 | **`AuditWriteFailedEvent` + 指标** | 静默丢失（有人会被告警） | — |

**为什么不上「持久化事件表 + 重试」（Spring Modulith 的 Event Publication Registry）**：

| 项 | 说明 |
|---|---|
| 它解决什么 | 「发布方事务提交后、订阅方处理前进程崩溃」的事件丢失 |
| 本模块为什么不需要 | 审计走**同步调用**，不存在「提交后、处理前」的窗口——调用返回时审计已提交 |
| 若改走事件会怎样 | 反而**引入**该窗口，并且**丢掉失败类审计**（§1.1）。要补回来就必须上持久化事件表 |
| 当前依赖 | 项目只引入了 `spring-modulith-events-api`，**未引入** `events-jpa` / `events-jdbc`（持久化实现）。引入它需要加依赖 + 建 `event_publication` 表 |
| 结论 | **第一阶段不引入**。若将来审计量级导致同步写入成为瓶颈，正确方向是 `STREAM` 通道（批量），而不是把主路径改成异步事件 |

> **这是一处容易被「看起来更可靠」的方案误导的决策**：
> 「持久化事件 + 异步消费」在**投递可靠性**上确实更强，但审计的问题不是投递不可靠，
> 而是**失败类操作根本不会产生事件**。把主路径改成事件，是用一个更强的投递机制
> 换掉一个能覆盖失败路径的机制——**净效果是变差**。

---

## 8. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D74 | 审计主路径用端口还是领域事件 | **端口**（同步调用 + 独立事务） | 领域事件（失败类审计永远为空，见 §1.1） |
| D75 | 是否订阅业务事件来落审计 | **不订阅**（会重复落库，§3.2） | 订阅全部（成对重复行 + 跨模块耦合） |
| D76 | 是否订阅 `PermissionDeniedEvent` | **是**（唯一例外：无端口调用点） | 否（§15 的「权限拒绝」无法覆盖） |
| D77 | `PermissionDeniedEvent` 是否去重 | **不去重**（去重会削弱越权尝试频率信号） | 去重（无法区分重复投递与真实重复拒绝） |
| D78 | 高危事件载荷是否含 `detail` | 不含（自由文本可能含敏感值） | 含（告警更详细，泄露面更大） |
| D79 | `AuditWriteFailedEvent` 的订阅方是否可写库 | **不可**（DB 可能正是故障源） | 可（告警会与审计一起消失） |
| D80 | 是否要求订阅方「不得产生新审计」 | **要求**（防无限递归环） | 不要求（生产量级下雪崩） |
| D81 | 是否引入 Modulith 持久化事件表 | **不引入**（同步调用无该窗口） | 引入（需加依赖 + 建表，且要改主路径） |
| D82 | 是否修正 M03/M04 事件契约文档的「M05 订阅全部事件」 | **必须修正**（否则新模块照抄会系统性丢失失败类审计） | 不修正 |
| D83 | 未来模块用 A 还是 B 机制的判定 | 有命令服务调用点 → A；否则 → B，且**必须登记** | 自由选择（会重复落库） |
| D84 | `HighRiskOperationRecordedEvent` 的载荷是否含 `result` | 含（区分「尝试被拒」与「执行成功」） | 不含（两类安全信号混同） |
