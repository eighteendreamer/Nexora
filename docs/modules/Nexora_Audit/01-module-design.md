# Nexora_Audit 模块设计

> 模块编号：M05　优先级：P0
> 依据：实施文档 §15（M05 Audit）、§4（模块化原则）、§36（数据库总体分区）、
> §38（Elasticsearch 使用边界）、§44/§45（API 与返回规范）、§57（Secrets）、§60（日志生命周期）
> 参考项目（§9 模块总表）：1Panel / Harbor
> 状态：设计稿，待评审后进入编码

---

## 1. 模块定位

Nexora_Audit 是**审计事实的唯一权威落库方与检索方**，负责回答三类问题：

1. **谁在什么时候做了什么**（操作日志、登录日志、权限拒绝）
2. **哪些动作是高危的、是否经过了二次确认**（§15「高危操作」）
3. **运维动作的执行痕迹**（SSH 命令、部署操作、文件操作、数据库查询）

实施文档 §15 列出的业务范围：

```text
登录日志 / 登录失败 / 操作日志 / 权限拒绝 / API 调用
高危操作 / SSH 命令 / 部署操作 / 文件操作 / 数据库查询
```

**它与其它模块的根本区别**：其它模块交付的是「业务能力」，本模块交付的是**对业务能力的不可否认记录**。
因此它的正确性标准不是「查询快、界面好看」，而是三条：

| 标准 | 含义 | 失败表现 |
|---|---|---|
| **不丢** | 发生过的事必须留下痕迹，包括那些「业务失败了」的事 | 登录失败被爆破却查不到记录 |
| **不改** | 写进去的记录没有任何路径能修改或删除 | 责任人可以把痕迹抹掉，审计失去意义 |
| **不串** | 租户 A 看不到租户 B 的任何记录 | 越权读取操作人、IP、操作对象 |

**这三条标准是矛盾的**，本模块的大部分设计决策都是在它们之间取舍（见 §4）。

---

## 2. 事实基线：M05 在现有代码中的确切位置

设计不能凭记忆，以下是本稿写作时仓库里的**既有事实**（`backend/`，均已存在）：

| 事实 | 位置 | 含义 |
|---|---|---|
| 审计事件载体 | `Nexora_Core` `com.nexora.core.audit.AuditEvent` | 一条 `record`，9 个字段（见 §3.1） |
| 审计发布**端口** | `Nexora_Core` `com.nexora.core.audit.AuditEventPublisher` | `@FunctionalInterface`，只有一个 `publish(AuditEvent)` |
| 端口当前实现 | `Nexora_Core` `LoggingAuditEventPublisher` | 只打日志（logger 名 `NEXORA_AUDIT`） |
| 端口注册方式 | `NexoraCoreConfiguration.auditEventPublisher()` | **`@ConditionalOnMissingBean`** |
| 调用入口 | `Nexora_Core` `CommandSupport.audit(publisher, resourceType, action, resourceId, highRisk, detail)` | 各模块命令服务在**持久化之后**调用 |
| 已有调用方 | M01/M02/M03/M04 共 **14 个命令服务** | 已产生真实的审计流量 |
| 权限拒绝 | `Nexora_IAM` `PermissionCheckerImpl.publishDenied(...)` → `PermissionDeniedEvent` | **只发领域事件，不调审计端口** |
| 可用的运行期上下文 | `TenantContext`（String，可空）、`TraceContext`（traceId，可空） | `AuditEvent` 里**没有** IP 与 traceId |
| 已有约定 | `tenant_id = 0` 表示平台级（M03 角色 scope、M04 两级配置） | 本模块沿用 |
| 已有 Schema | `V1__init_schemas.sql` 建立了 `core`（注释覆盖 M01–M05）与独立的 `audit` schema | **两者都存在**，归属需决策（D2） |

**结论（本模块的边界）**：

```
写入方向：M05 是【提供方】——提供 AuditEventPublisher 的实现（落库）
         各业务模块是【调用方】——通过 CommandSupport.audit(...) 推送事件

读取方向：M05 是【提供方】——提供 AuditQueryFacade + HTTP 查询接口

订阅方向：M05 是【消费方】——但只订阅极少数「没有端口调用点」的领域事件（见 06-event-contract.md §3）
```

> **一处必须先纠正的认识偏差**：M03/M04 的设计稿里都写着「M05 订阅本模块**全部**事件」。
> 这与代码事实不符——M03 的登录、改密、角色变更**已经**通过端口调用了审计，
> 若 M05 再去订阅 `UserLoggedInEvent`，同一次登录会落**两条**审计记录。
> 本稿的处理见 §4.4 与 `06-event-contract.md` §3。

### 2.1 兜底实现如何被替换（不需要改 Core）

`NexoraCoreConfiguration` 用 `@ConditionalOnMissingBean` 注册 `LoggingAuditEventPublisher`。
因此 M05 只需在自己的 `ModuleConfiguration` 里声明一个 `AuditEventPublisher` Bean，
兜底实现自动让位——**Core 一行都不用改**。

**但兜底实现不能删**：它是「M05 未装配 / 启动失败」时审计信息仍进可检索日志的最后一层保险
（AGENTS.md「任何核心路径都必须保留可检索日志」）。M05 的落库实现**在写入失败时同样降级到同一个 logger**（§4.1）。

---

## 3. 输入契约：`AuditEvent` 的字段与缺口

### 3.1 现有字段

| 字段 | 类型 | 可空 | 说明 |
|---|---|---|---|
| `action` | `String` | 否 | 形如 `iam.user.disable` / `system.menu.delete` |
| `resourceType` | `String` | 否 | 各模块传自己的模块名（`iam` / `system` / `organization` / `tenant`） |
| `resourceId` | `String` | 是 | 资源标识，登录失败时是**登录名** |
| `tenantId` | `String` | **是** | 来自 `TenantContext.get()`，**未绑定时为 null** |
| `operatorId` | `String` | **是** | 现有调用点一律传 `null`（`CommandSupport.audit` 硬编码） |
| `success` | `boolean` | 否 | `CommandSupport.audit` 硬编码为 `true` |
| `highRisk` | `boolean` | 否 | 高危标记 |
| `detail` | `String` | 否 | 人类可读说明，**禁止含敏感值** |
| `occurredAt` | `Instant` | 否 | 事件发生时间 |

### 3.2 三个缺口（本模块必须处理，不能假装不存在）

| 缺口 | 影响 | 本稿处理 |
|---|---|---|
| **G1：`tenantId` 是 `String` 且可为 null** | 库中 `tenant_id` 是 `bigint`；登录失败、权限拒绝发生在租户解析之前 | 落库时**归一为 `bigint`**，无法解析 → `0`（平台级）。见 `02-domain-model.md` §5 |
| **G2：没有 IP / User-Agent** | §15 要求登录日志，而「从哪台机器登录」是登录审计的核心 | M05 **自行注册 `AuditContextFilter`** 采集，落库时补全；采集不到时为 `null`（非 HTTP 触发本就无 IP）。见 §5.3 |
| **G3：没有 `operatorId`** | 「谁做的」是审计第一问 | M05 在落库时**从 `CurrentOperatorResolver` 兜底解析**；仍为空则记 `anonymous` 并计入指标。见 `02-domain-model.md` §6 |
| **G4：`success` 恒为 `true`** | 无法区分「做成了」与「尝试了但被拒」 | 只依赖 `success` 位不足以表达三态。落库时映射为 `result` 三值（`SUCCEEDED` / `FAILED` / `DENIED`），`DENIED` 由权限拒绝事件提供。见 `02-domain-model.md` §4 |

> **为什么缺口不通过改 `AuditEvent` 来补**：`AuditEvent` 属于 M00 Core，
> 是 14 个命令服务正在使用的**已发布契约**。为了 M05 的字段完整性去改它，
> 需要同步改 14 个调用点与它们的测试，且 Core 一旦带上「IP」这种 HTTP 概念就不再是纯领域契约。
> 本稿选择**在 M05 侧补全**，把「事件是业务语义的最小集，落库记录是完整的取证视图」这件事写清楚。
> 若评审认为应改 Core，代价与收益见 §14 D3。

---

## 4. 五个关键设计决策

### 4.1 决策 D1：写入路径与可靠性（**本模块最重要的决策**）

#### 4.1.1 问题

`AuditEventPublisher` 是一个**同步方法调用**，不是消息、也不是 `ApplicationEventPublisher`。
调用点在业务 `@Transactional` 方法内部（`CommandSupport.audit` 的注释明确要求「位于持久化之后」）。

于是「审计的宿主事务**可能马上就要回滚**」是一个**真实且高频**的场景：

```java
// M03 AuthCommandService.login()，真实代码
@Transactional
public LoginResult login(long tenantId, LoginCommand command) {
    ...
    recordLoginFailure(tenantId, rawUsername, "密码错误");   // 内部调用 CommandSupport.audit(...)
    throw new NexoraException(IamErrorCode.IAM_INVALID_CREDENTIALS);  // ← 事务回滚
}
```

**如果审计与业务共用同一个事务，这条「登录失败」审计会随回滚一起消失。**
而 §15 把「登录失败」列为第一类审计需求——它恰恰是安全审计里最需要留下的东西。

#### 4.1.2 备选

| 方案 | 不丢 | 不改 | 性能 | 结论 |
|---|---|---|---|---|
| **A. 同事务写入**（`PROPAGATION_REQUIRED` + SAVEPOINT 隔离） | ❌ **失败类审计必丢**（随业务回滚） | ✅ | 好（同连接） | **否决** |
| **B. 独立事务写入**（`PROPAGATION_REQUIRES_NEW`） | ✅ 业务回滚不影响 | ✅ | 中（挂起外层事务 + 新连接） | **采纳** |
| **C. 异步内存队列 + 批量落库** | ❌ 进程崩溃丢内存中事件 | ✅ | 最好 | 仅用于高频流式审计（§4.1.4） |
| **D. 写本地文件 WAL 再异步搬运** | ✅ | ✅ | 差（本地盘不可靠，容器里更不可靠） | 否决（第一阶段的复杂度不划算） |

#### 4.1.3 本稿选择：**独立事务 + 失败降级 + 明确的偏差方向**

```text
CommandSupport.audit(publisher, ...)
   └─ M05 PersistentAuditEventPublisher.publish(event)      ← @ConditionalOnMissingBean 覆盖兜底
        ├─ 1. 归一化：tenantId → bigint(0 兜底)、operatorId 补全、IP/UA/traceId 补全
        ├─ 2. 脱敏：detail / resourceId / action 过敏感值黑名单（§4.5）
        ├─ 3. 写入：REQUIRES_NEW 事务，单条 INSERT，立即提交
        │      └─ 成功 → 结束
        └─ 4. 失败降级（不抛异常）：
               a. 结构化日志（logger NEXORA_AUDIT，与兜底实现同一 logger 名）
               b. 递增 audit_write_failure 计数器（Micrometer）
               c. 发布 AuditWriteFailedEvent（进程内事件，供告警，不依赖 DB）
```

**为什么可以接受「业务回滚但审计已提交」这个偏差方向**：

| 偏差 | 严重性 | 为什么可接受 |
|---|---|---|
| 审计多一条「未真正生效」的记录 | 低 | 排查时能看到「有记录但业务没成」；配合 `trace_id` 可与业务日志核对 |
| 审计少一条记录 | **高** | 无法事后补录，合规上不可接受 |

> **方向性选择是刻意的：宁可多记，不可漏记。**
> 这也解释了为什么不用方案 A——方案 A 把偏差方向搞反了（漏记失败类操作，而多记的是「业务回滚后的成功记录」）。
>
> 这条偏差**必须在文档里写明**，否则将来有人看到「审计说改了、实际没改」会当成 bug 去改回方案 A，
> 把「登录失败审计」又弄丢一次。`09-test-plan.md` §3.4 用两条**对立**用例锁住这个方向：
> 「业务事务回滚后审计仍在」+「审计写入失败不阻断业务」。

**代价与缓解（已按 10-open-questions 修正）**

| 代价 | 如实说明 | 缓解 |
|---|---|---|
| 每次审计多一个数据库连接/事务 | 独立事务是**另一条连接**，不是复用业务那条 | 命令类审计本就是「一次业务写 = 一条审计」，与业务同量级；连接池必须按「业务峰值 + 审计峰值」配置（见 §4.1.5） |
| 挂起外层事务持有其连接 | 挂起**不等于归还**：外层事务在挂起期间仍持有自己的连接，嵌套期间同一线程占 **2 条**连接（**已按 10-open-questions 修正**，原文「不额外占连接直到真正需要」与官方文档不符 → 见 [10-open-questions.md](10-open-questions.md) Q16 与 §3.2） | 见 §4.1.5：连接池容量核算 + 写入降级 |
| 审计表写入失败无法回滚业务 | 这是设计目标，不是缺陷：**审计不该成为业务可用性的单点**（AGENTS.md「不因缓存故障导致业务不可用」同理） | 降级日志 + 指标 + `AuditWriteFailedEvent`（§4.1.3 第 4 步） |

#### 4.1.4 两条通道

§15 的十类审计可以按「是否由命令服务产生」分成两组，它们的数据量与事务特征完全不同：

| 通道 | 适用 | 事务 | 写入方式 | 第一阶段 |
|---|---|---|---|---|
| `COMMAND` | 操作日志、登录、权限拒绝、高危操作（§15 前六类） | 独立事务，立即提交 | 单条 INSERT | ✅ 实现 |
| `STREAM` | API 调用、SSH 命令、部署操作、文件操作、数据库查询（§15 后四类 + API 调用） | 无业务事务 | **有界队列 + 批量 INSERT** | ⚠️ **只定义接口，不实现** |

**`STREAM` 通道第一阶段不做实现，理由**：

- 「API 调用审计」如果全量开启，量级是「每个 HTTP 请求一条」，与命令类审计差 2–3 个数量级。
  在还没有真实流量数据时拍一个批量大小与队列上限，等于凭空造参数（AGENTS.md：不凭空造配置）。
- §15 列了「API 调用」，但**未说明是全量还是采样**（**已查证：项目未规定** → 见 [10-open-questions.md](10-open-questions.md) Q3）。
  本稿给出决策点 D4，默认**关闭**，由 Feature Flag（M04 `audit.api.enabled`）控制，先只对「写操作 + 权限拒绝」生效。
- 关掉它不会让审计出现空档：**写操作本来就有 `COMMAND` 通道的审计**；`STREAM` 通道补的是「读操作的访问痕迹」，属合规增强而非必需。

#### 4.1.5 独立事务的连接开销与容量约束（**已按 10-open-questions 修正**）

> 本节是对 §4.1.3「代价与缓解」的展开。**原稿把这条代价写反了**
> （「`REQUIRES_NEW` 不额外占连接直到真正需要」），已按
> [10-open-questions.md](10-open-questions.md) Q16 与 §3.2 修正为中性且可核算的表述。
> **D1 的选型结论不变**（独立事务仍是正确方向）——被修正的只是代价评估与连接池配置。

**事实**：Spring 官方文档只说 `REQUIRES_NEW` 会**挂起**当前事务
（`AbstractPlatformTransactionManager#doSuspend` 返回「an object that holds suspended resources」），
**从未说「不额外占连接」**。挂起的资源是被**持有**、不是被释放。
因此当 `publish` 在业务 `@Transactional` 内被调用时，同一线程在嵌套期间占用 **2 条**连接：

```text
业务事务（占 1 条连接）
   └─ publish → REQUIRES_NEW
         ├─ 挂起业务事务：业务那条连接**仍被持有**，不归还池
         └─ 新事务：从池中**再取 1 条**连接   ← 同一时刻 2 条
```

**这是真实的容量约束，不是理论风险**：

| 项 | 现状 |
|---|---|
| 连接池上限 | `spring.datasource.hikari.maximum-pool-size: 10`（`Nexora_App/src/main/resources/application.yml`） |
| 后果 | 最坏情况下**并发审计写入能力减半**，且审计与业务**争抢同一个池** |
| 与设计目标的冲突 | 本稿要求「审计不该成为业务可用性的单点」（§4.1.3），而共享连接池恰好把审计做成了业务的一个争抢方 |

**应对（按代价从低到高，第一阶段取 ①，②③ 视实测决定）**：

| 序号 | 手段 | 说明 | 第一阶段 |
|---|---|---|---|
| ① | **连接池容量核算 + 提高 `maximum-pool-size`** | 按「业务并发峰值 × 2」估算，而不是沿用默认 10；同时给 `connection-timeout` 配等待超时告警，避免排队静默变成超时 | ✅ 在部署配置里显式核算（不在本模块硬编码） |
| ② | **写入降级** | 已有能力（§4.1.3 第 4 步）：审计写入失败**不抛异常**、不阻塞业务，降级为结构化日志 + 指标 + `AuditWriteFailedEvent`。连接池打满时的表现是「审计降级告警」，而**不是业务 500** | ✅ 已实现 |
| ③ | **审计独立的小 DataSource / 独立连接池** | 与业务池隔离，审计打满不会挤占业务 | ❌ 第二阶段（新增数据源牵动 Flyway、事务管理器与部署配置） |
| ④ | **改为业务事务提交后写入**（`TransactionSynchronization#afterCommit`） | 外层事务已结束、连接已归还，`REQUIRES_NEW` 不再嵌套 | ❌ **会推翻 D1**：回滚的业务不触发 afterCommit，**失败类审计（登录失败）会丢**——这正是本模块最不能丢的一类。**不要为省一条连接做这个交换** |

**必须实测的量**（10-open-questions Q16 要求，属编码阶段验收项）：

```text
在外层 @Transactional 内调用 publish，断言 HikariPoolMXBean.getActiveConnections()
在调用前后的差值 —— 用于确认「嵌套期间确实占 2 条」，而不是相信任何一方的表述。
```

**另一处同样需要如实标注的嵌套场景**：`PermissionDeniedEvent` 的订阅方
（`@ApplicationModuleListener` 自身带 `REQUIRES_NEW`）再调用 `publish` 时，
会形成「Modulith 事务 → 审计 REQUIRES_NEW」的两层嵌套，同样占 2 条连接。
权限拒绝是低频路径，第一阶段接受这个开销并计入上面的容量核算；
**不要**为了省这条连接把订阅方改成写库前的同步调用——那会让审计依赖 M03 的事务边界。

> **结论**：独立事务的**正确性收益**（失败类审计不随业务回滚消失）远大于
> **一条连接的代价**；但这条代价必须被写进容量核算，而不是被一句
> 「不额外占连接」掩盖过去。**这是本模块最容易被低估的一处工程约束。**

### 4.2 决策 D2：Schema 归属（`core` 还是 `audit`）

`V1__init_schemas.sql` **两个 schema 都建了**：

```sql
CREATE SCHEMA IF NOT EXISTS core;   COMMENT ... '租户、组织人员、IAM、系统、审计（M01-M05）';
CREATE SCHEMA IF NOT EXISTS audit;  COMMENT ... '审计日志归档与检索（M05）';
```

而 §36 的建议列表里 `core` 与 `audit` 也同时出现，并说「是否最终物理拆 Schema，由实际迁移成本决定；逻辑模块边界必须先建立」。

| 选项 | 说明 | 代价 |
|---|---|---|
| **A（本稿）：`core`** | 与 M01–M04 一致，`core` 的注释已写明覆盖 M01–M05 | 与 §36 的 `audit` schema 建议不符 |
| B：`audit` | 与 §36 建议一致，语义更清晰 | 与 M01–M04 不一致；`core` 注释需改；跨 schema 查询/权限管理更复杂 |

**本稿选 A（`core`）**，理由：

1. **既有模块的迁移脚本全部落在 `core`**（`core.tenant` / `core.iam_user` / `core.sys_menu` …）。
   M05 单独一个 schema，会让「同一个应用两套 schema 命名习惯」——而 §36 明确说
   「逻辑模块边界必须先建立」，M05 的逻辑边界是**表名前缀 `audit_`**，不是 schema。
2. `core` 的 schema 注释是 `'租户、组织人员、IAM、系统、审计（M01-M05）'`，**已经包含审计**。
   选 `core` 不需要改任何已应用的迁移脚本（硬约束：不改已应用迁移）。
3. `audit` schema **保留不动**，作为「归档批次将来独立存放」的预留位（§4.6）——
   它已经建好且无表，不产生成本，也不删（删了要改已应用迁移）。

> **已查证**：§36 **不要求**物理隔离——§36 末句明确「是否最终物理拆 Schema，由实际迁移成本决定」；
> 但 `V1__init_schemas.sql` 的 `core` 与 `audit` 两处 schema 注释**互相冲突**（`core` 注释已含审计、`audit` 注释也指向 M05），
> 归属仍需评审裁决。详见 [10-open-questions.md](10-open-questions.md) Q2。
>
> **原待查项（保留以便追溯）**：§36 列出 `audit` schema 是否意味着「审计必须物理隔离」（例如为了独立备份/独立权限）。
> 若是出于**备份与保留期策略不同**的考虑，用「同 schema 不同表 + 分区 + 独立归档批次」也能满足。
> 若评审要求物理隔离，代价是改 `core` 注释 + 迁移脚本目录，收益是备份策略可分离。见 D2。

### 4.3 决策 D3：只增不改（不可变性）

**不提供任何修改与删除接口**，包括内部仓储也不提供：

```java
public interface AuditLogRepository {
    void append(AuditLog log);                       // 唯一写方法
    Optional<AuditLog> findById(long tenantId, long id, Instant occurredAt);
    List<AuditLog> query(AuditLogQuery query);       // 必须带租户 + 时间窗口
    long count(AuditLogQuery query);
    // 刻意没有 update / delete / deleteById
}
```

**为什么连「归档用的 delete」也不给仓储**：归档是**分区 DDL**（`DETACH PARTITION` / `DROP TABLE`），
不是行级 `DELETE`。行级删除在分区表上会扫描全部分区且留下死元组，且给出一条「能删审计」的代码路径——
这条路径一旦存在，迟早会被某个「清理任务」调用。**不可变性靠「没有方法」保证，而不是靠「约定不要调用」。**

配套的四道防线：

| 防线 | 手段 |
|---|---|
| 代码 | 仓储接口没有写以外的方法（架构测试守住，见 `09-test-plan.md` §4） |
| 数据库 | 不给应用账号 `DELETE` 权限（**已查证：当前不可行** —— 单一 `postgres` 超级用户账号、无读写分离，此防线尚未生效 → 见 [10-open-questions.md](10-open-questions.md) Q8）；表上无 `ON DELETE` 级联 |
| 表结构 | **没有 `updated_at` / `updated_by` 列**——不可变表带更新字段本身就是自相矛盾 |
| 界面 | 列表与详情**不渲染编辑/删除按钮**，并在页面上显式写明「审计记录不可修改」（见 `07-ui-pages.md` §4.4） |

> **与其它模块通用约定的刻意差异**：M01–M04 的表一律带 `created_at/created_by/updated_at/updated_by`。
> 审计表**只带 `occurred_at`（事件发生）与 `created_at`（落库）**，不带 `updated_*`。
> 这个差异必须在评审时被看见，否则会被当成「忘了加」而在某次重构里补上。

### 4.4 决策 D4：单一写入路径（禁止重复落库）

**问题**：同一个业务动作现在有**两条**可能被 M05 看到的路径：

```text
路径 1（端口，已实现）：CommandSupport.audit(...) → AuditEventPublisher.publish(...)
路径 2（领域事件，设计稿里写着）：UserLoggedInEvent → M05 @ApplicationModuleListener
```

若两条都落库，一次登录会得到两条记录，且 `action` 不同（`iam.auth.login` vs `USER_LOGGED_IN`），
**列表页会出现成对的重复行**，而「审计条数」这个指标从此不可用。

**本稿规则**：

> **一个业务动作只允许有一条审计落库路径，默认是端口（路径 1）。**
> 只有当该动作**没有命令服务调用点**时，才允许用领域事件订阅补齐（路径 2）。

按此规则逐项核对 §15：

| §15 业务 | 现有落库路径 | 结论 |
|---|---|---|
| 操作日志 | 路径 1（M01–M04 的 14 个命令服务） | 保持 |
| 登录日志 / 登录失败 | 路径 1（`AuthCommandService`） | 保持 |
| 高危操作 | 路径 1（`highRisk = true`） | 保持 |
| **权限拒绝** | **无路径 1**（`PermissionCheckerImpl` 只发 `PermissionDeniedEvent`） | **需要路径 2 补齐** |
| API 调用 | 无 | `STREAM` 通道（§4.1.4，第一阶段关闭） |
| SSH 命令 / 部署 / 文件 / 数据库查询 | 所属模块未交付（M10/M15/M11/M17） | 交付时用路径 1；若走 Agent 异步链路则用路径 2（见 `06-event-contract.md` §3.2） |

**M05 只订阅一个事件：`PermissionDeniedEvent`。** 其余业务事件一律不订阅。

> **这条规则要求改 M03/M04 的设计稿**：它们的 `06-event-contract.md` §4 都写着
> 「`Nexora_Audit`(M05) 订阅本模块全部事件」——需要改成「**不订阅**（已由审计端口覆盖）」。
> 这是设计阶段的跨模块一致性修正，记录在 `06-event-contract.md` §6。

### 4.5 决策 D5：敏感值禁令的二次防护

§57 与 AGENTS.md 都要求 Secrets 不写审计明文。已有模块的 `CommandSupport.audit` 注释也写明
「禁止写入密码、散列、密钥或配置值」——**但这是靠人遵守的约定，没有机器强制**。

M05 是落库方，必须做**二次防护**（不能只靠上游自觉）：

| 层 | 手段 | 拦截什么 |
|---|---|---|
| L1 应用层**脱敏** | 敏感模式黑名单正则，命中即整段替换为 `***REDACTED***` | `password=xxx`、`token: xxx`、`Bearer xxx`、`vault://`、JWT、`-----BEGIN ... PRIVATE KEY-----`、`postgresql://u:p@`、`AKIA...` |
| L2 应用层**截断** | `detail` 超长截断并置 `truncated = true` | 意外把整个请求体塞进 detail |
| L3 数据库 **CHECK** | `detail` 不得匹配敏感赋值形态，否则拒绝写入 | 绕过 L1 的写入路径（如直连库、未来的新代码） |
| L4 **架构测试** | `AuditLog` / `AuditEvent` 不得出现名为 `password`/`token`/`secret`/`credential` 的字段 | 结构性风险：有人「顺手」加个 `configValue` 字段 |

**L1 的黑名单必须锚定「键值形态」而不是裸关键词**，否则会大面积误伤：

| 写法 | 判定 | 理由 |
|---|---|---|
| `重置了用户密码` | ✅ 放行 | 不含 `key=value` 形态，是正常描述 |
| `token 刷新失败` | ✅ 放行 | 同上 |
| `password=Abc123!` | ❌ 脱敏 | 键值形态 |
| `token: eyJhbGci...` | ❌ 脱敏 | 键值形态 + JWT 特征 |
| `Authorization: Bearer xxx` | ❌ 脱敏 | 键值形态 |
| `vault://smtp-password` | ⚠️ **放行**（仅引用，不是明文） | §57 明确 `vault://` 是**引用**而非明文，脱掉它反而丢失「改的是哪个密钥」这一信息 |

> 最后一行是最容易搞反的：`vault://` 前缀是**合规的存储形态**（M04 的
> `ck_sys_config_sensitive_not_plaintext` 强制它），把它当敏感值脱掉，
> 会让「谁改了哪个密钥」查不出来。**脱敏的目标是「值」，不是「引用的名字」。**

**L3 与「不阻断业务」的冲突**：CHECK 拒绝会抛异常，而 `publish` 不得抛异常影响主流程。
因此 L3 的效果不是「业务失败」，而是「审计写入失败 → 降级日志 + 告警」（§4.1.3 第 4 步）。
**这个组合是刻意的**：L1 已经在应用层把绝大多数情况处理掉，走到 L3 说明 L1 有漏网，
此时「丢一条审计 + 立刻告警」比「静默存下一条带密码的记录」正确得多。

### 4.6 决策 D6：保留期与归档（§36 分区要求）（**已按 10-open-questions 修正**）

**保留期数字在实施文档里没有规定**——§59 给的是监控数据（Raw 7d / 5m 30d / 1h 180d / 1d 2y），
§60 给的是日志（Hot 7d / Warm 30d / Archive 180d），**两者都不是审计**
（**已查证：项目对审计保留期没有任何规定** → 见 [10-open-questions.md](10-open-questions.md) Q1）。

#### 4.6.1 必须先分清的两个层（**原稿在这里读错了 §60**）

原稿写「**上取 §60 日志 Archive 的 180 天作为「在线」下限**」——
这是**层语义错配**：§60 的三层是 `Hot: 7 days` / `Warm: 30 days` / `Archive: 180 days`，
其中 **`Archive` 是「归档层保留 180 天」，不是「在线可查 180 天」**。
把归档层的数字读作在线层的下限，**数值上恰好可用，但依据不成立**
（评审若追问「§60 哪一句说在线是 180 天」，文档无法自证）。

| 层 | 语义 | 物理形态 | 谁来读 | 本稿默认 | 依据（修正后） |
|---|---|---|---|---|---|
| **在线保留期**（Hot） | 记录**留在在线表里、可被审计接口直接查到**的时间 | `core.audit_log` 的按月分区 | 应用（SQL 查询） | **180 天** | **建议值**，理由见下；**不再引用 §60** |
| **归档保留期**（Archive） | 记录**已 detach 成文件后仍必须留存**的时间 | 导出文件 / 对象存储（第二阶段 M19） | 人（离线恢复） | **≥ 3 年（1095 天）** | **建议值**，非法定依据（见下） |
| Detached 表保留窗口 | 已 detach 但**尚未 drop**、可 `ATTACH` 回滚的窗口 | 独立的 `audit_log_YYYY_MM` 表 | 运维 | 30 天 | 工程取值（可回滚窗口） |

**在线保留期 180 天的理由（修正后的表述）**：

```text
① 覆盖法规下限：网络安全法第二十一条第（三）项要求网络日志「留存不少于六个月」
   —— 180 天 ≈ 6 个月，是**下限之上的取整**（该条对象是「网络日志」，
   是否等同「审计日志」需法务确认；未取得一手来源，不得当作法定依据引用）。
② 覆盖一次半年度审计周期：在线可查范围跨过两个季度，日常取证不必走离线恢复。
③ 量级参考：§60 归档层取 180 天，说明 180 天在本项目里是「一个被用过的量级」，
   本稿与它**量级一致**——但**依据是 ①②，不是 §60 的层语义**。
```

> **数值未变（仍是 180 天），被修正的只有依据表述**——这正是 10-open-questions §3.3 的建议。
> 「层语义读错」与「数值取错」是两回事：前者会让文档在评审时无法自证，后者才需要改数字。

**归档保留期 ≥ 3 年的依据必须如实标注**：

| 项 | 说明 |
|---|---|
| 能用的理由 | 「比 6 个月法规下限更宽、且覆盖一次年度审计周期」的**工程建议值** |
| **不能用的理由** | **「等保三级要求 3 年」**——本次查证**未能从一手来源**（GB/T 22239-2019 原文）核到该条款，检索结果全为博客与厂商页面，按查证纪律不予引用。**故不得作为设计依据** |

| 项 | 本稿默认 | 依据 / 说明 |
|---|---|---|
| 保留期是否可按租户配置 | **是** | `AGENTS.md:118-124`（配置与租户规则，**注：原引「§30」有误，实施文档 §30 是 M20 Notification**）：只要配置影响租户行为就必须支持按租户生效 |
| 租户级保留期的作用范围 | **只影响「查询可见窗口」，不影响物理归档** | 分区是物理的、租户是逻辑的（`02-domain-model.md` §7.4 与 10-open-questions Q14）——必须在租户可见处写明，否则会被误解为「数据被删了」 |

**保留期走 M04 的两级配置，不另建策略表**：

```
audit.retention.online-days    默认 180     两级配置（平台默认 + 租户覆盖）
audit.retention.archive-days   默认 1095    两级配置
```

通过 M04 的 `SystemConfigFacade` 读取（`04-api-contract.md` §10 已定义该 Facade 的读取语义）。
理由：AGENTS.md 明确「不把可管理参数硬编码进代码」，且「配置读取必须走 Facade」——
M05 自建一张策略表就是**两套配置真相**。

**归档实现（分区 DDL，不是行删除）**：

```text
1. 导出分区数据（COPY 到文件 / 对象存储）
2. 校验（行数 + SHA-256 比对）
3. ALTER TABLE core.audit_log DETACH PARTITION core.audit_log_2026_03
4. 保留 detached 表 N 天（可回滚窗口）
5. DROP TABLE core.audit_log_2026_03
每一步写入 core.audit_archive_batch 留痕（含操作人）
```

| 项 | 第一阶段 | 说明 |
|---|---|---|
| 分区 detach + 批次留痕 | ✅ 做 | 核心能力，不依赖其它模块 |
| 导出到**对象存储** | ❌ 不做 | 依赖 M19 Storage（P2，未交付）。第一阶段导出到**本地/挂载路径**，并把 URI 记录为 `file://` |
| 自动归档调度 | ⚠️ 提供幂等运维脚本 | 不引入调度器（项目尚未选型定时任务方案，**已查证：§46 未规划，且仓库当前零定时任务** → 见 [10-open-questions.md](10-open-questions.md) Q4） |

> **归档动作本身必须留审计**：一个能删审计的动作如果不被审计，整个不可变性就白做了。
> 归档批次表记录操作人，同时发 `AuditArchiveCompletedEvent`（`06-event-contract.md` §2.2）。

---

## 5. 租户隔离与平台级审计

### 5.1 三种归属

| 归属 | `tenant_id` | 产生场景 | 谁能看 |
|---|---|---|---|
| 租户级 | `> 0` | 租户内的业务操作（命令服务在租户上下文中执行） | 该租户持有 `audit:log:view` 的角色 |
| 平台级 | `0` | 平台管理员的运维动作、`tenantId` 无法解析的登录失败/权限拒绝 | 仅持有 `audit:platform:view`（平台方） |
| 未识别 | `0`（归并） | `TenantContext.get()` 返回 null/blank/非数字 | 同平台级，并计入 `audit_tenant_unresolved` 指标 |

**为什么把「未识别」并进平台级而不是新建第 4 类**：三值比四值好理解，
且「无法识别租户」在语义上就是「平台视角的匿名访问」，与平台级审计的可见范围一致（都只给平台方）。
**代价**：平台级审计里会混有「本该属于某租户、但当时没解析出租户」的记录。
这个代价可接受，因为**它只影响可见范围（更严），不影响可见性（不丢）**。

### 5.2 读取隔离：不接受客户端传 `tenantId`

沿用 M04 已确立并写进契约的原则（`Nexora_System/04-api-contract.md` §1.2 决策 D30）：

> **租户一律取自服务端上下文（`TenantContext`），任何接口都不接受客户端指定 `tenantId`**
> ——查询参数、请求体、请求头都不行。

**为什么这条对审计比其它模块更关键**：审计记录里有**操作人、IP、User-Agent、操作对象**，
跨租户读取等于把别人的组织内部行为、人员姓名、登录地点全部暴露。
而这类越权**不会报错**，只会静默串数据。

唯一的例外是平台方的跨租户查看，**另开一个受平台级权限保护、且自身带审计的接口**
（`GET /api/v1/audit/platform/logs`，见 `04-api-contract.md` §5），而不是放宽现有接口。

### 5.3 客户端信息（IP / User-Agent）的采集

`AuditEvent` 不带 IP（§3.2 G2），M05 自行采集：

```text
M05 注册 AuditContextFilter（OncePerRequestFilter）
   → 从请求取 clientIp（X-Forwarded-For 首个非私有地址 / RemoteAddr）与 User-Agent
   → 写入 M05 自己的 ThreadLocal（AuditRequestContext）
   → PersistentAuditEventPublisher 落库时读取并补全
   → Filter finally 中 clear（与 TraceContext 同样的清理纪律，避免线程复用串数据）
```

| 项 | 说明 |
|---|---|
| 注册方式 | M05 自己注册 Filter，**不需要改 Core**（Spring 模块可注册自己的 `FilterRegistrationBean`） |
| Filter 顺序 | **已按 10-open-questions 修正**（原表述的两个前提都不成立）：① 仓库中**没有任何 Sa-Token 拦截器**（Sa-Token 只被「读」，登录态由业务代码显式 `StpUtil.login()` 建立）；② **Filter 永远早于 HandlerInterceptor**（前者由容器在 `DispatcherServlet` 之前执行，后者在其之内），因此「把 Filter 排在拦截器之后」**在 Servlet 模型下不可能实现**。修正后：`AuditContextFilter` **只采集 IP / UA，不依赖登录态与租户**，因此顺序不敏感；用 `@Order(Ordered.HIGHEST_PRECEDENCE + 10)` 排在 `TraceIdFilter` 之后（它需要 `traceId` 已就绪）、`Ordered.LOWEST_PRECEDENCE` 之前。租户 / 操作人解析保留在**落库时**（见 §5.4）。详见 [10-open-questions.md](10-open-questions.md) Q7 与 §3.1 |
| `X-Forwarded-For` 的信任 | **只信任已知反向代理**。直接取 XFF 首项等于让客户端伪造来源 IP，而伪造出来的 IP 会进审计——比没有 IP 更糟。配置 `nexora.audit.trusted-proxies`，不匹配时用 `RemoteAddr` |
| 非 HTTP 场景 | 定时任务、Agent 回调、事件订阅者 → IP 为 `null`，这是**正常**的，不告警 |

> 最后一条容易被当成缺陷：看到一批 IP 为空的记录就以为是采集失败。
> 文档必须写明「IP 为空 = 非 HTTP 触发」，并在界面上显示为「—（非请求触发）」而不是空白（`07-ui-pages.md` §5）。

### 5.4 租户上下文在哪一层写入才可靠（**已按 10-open-questions 修正**）

> 本节回答 §5.3 修正后留下的问题：既然 Filter 拿不到租户，那**租户上下文应该在哪一层写**？
> 依据 [10-open-questions.md](10-open-questions.md) Q7 与 §3.1。

**先明确一个容易搞混的点：M05 不需要「写」租户上下文，只需要「读」它。**

| 动作 | 归属 | 本稿做法 |
|---|---|---|
| 请求级租户上下文的**写入** | **M03 IAM 的认证链路**（`TenantContext` 的 Javadoc 已写明「由认证链路写入，业务代码只读」） | **M05 不参与**，不注册自己的拦截器去写 |
| 租户上下文的**读取** | 落库方（M05） | `PersistentAuditEventPublisher` 落库时读 `TenantContext.get()`，**读不到就归一为 `0`（平台级）** |

**为什么写入不能放在 Filter 层**：

| 理由 | 说明 |
|---|---|
| 阶段不对 | Filter 在 `DispatcherServlet` **之前**执行，此时既没有 `HandlerMethod`、也没有拦截器链的解析结果；把租户解析提前到这一层，等于把 M03 的职责复制一份到 M05 |
| 会形成两套租户解析 | M03 已有自己的租户/组织上下文解析链路。M05 再写一次 `TenantContext`，就会出现「两个地方都写、值不一致」——而这类不一致**不会报错**，只会让审计记录归到错误的租户下（越权可见性风险） |
| 顺序不可控 | 各模块 `WebConfiguration.addInterceptors(...)` **均未调用 `.order(...)`**，项目对拦截器顺序**没有显式约定**；依赖「我的 Filter 晚于别人的拦截器」在 Servlet 模型下也无从实现 |

**为什么写入也不该放在 M05 自己的拦截器里**：那只是把上面的「两套解析」从 Filter 挪到 Interceptor，
问题一模一样；而且会让「租户从哪来」这件事在 M03 之外多出一个真相来源。

**本稿的可靠方案（即现有设计，位置正确，保持不变）**：

```text
M03 认证链路（唯一写入方）→ TenantContext.set(...)
        │
        ▼
业务命令服务 → CommandSupport.audit(...) → M05 publish
        │
        ▼
落库时（同一请求线程、已过拦截器）读 TenantContext.get()
   ├─ 能解析 → tenant_id = 该租户
   └─ 解析不到（登录失败/权限拒绝/非 HTTP）→ tenant_id = 0（平台级）+ 指标告警
```

> **这个位置之所以可靠**：落库发生在**业务调用链内部**（`CommandSupport.audit` 的调用点位于命令服务持久化之后），
> 此时该请求的租户上下文**该写的已经写完**，M05 只是读它。
> 换句话说——**M05 的可靠性来自「不自己决定租户」，而不是来自「排在谁后面」。**

**如果将来确实需要请求级租户解析**：只能在 Filter 内**自行解析请求头**（`X-Tenant-Id`，
`Nexora_IAM/WebSupport.java` 已确立该约定），**不能「等拦截器」**。
但这条路**本稿不建议走**：M03 的 `WebSupport` 明确把 `X-Tenant-Id` 标注为
「设计文档未覆盖的细节」「需要评审补充的契约」，把它提升为全平台 Filter 级依赖会放大这个未评审缺口。

---

## 6. 数据量与索引策略（高频写、低频查）

审计表的特征是**写入是常态、查询是例外**，这与 M01–M04 的表完全相反。所有索引决策都受此约束。

| 特征 | 后果 |
|---|---|
| 写入：每次业务写 + 每条审计，只追加 | **每个索引都是写放大**，索引数量必须少 |
| 查询：几乎总带「时间范围 + 租户」 | 分区裁剪 + 复合索引前导列 = 租户与时间 |
| 数据只增，老数据可离线 | 分区是唯一的清理手段（§4.6） |

### 6.1 分区

| 项 | 选择 | 理由 |
|---|---|---|
| 分区方式 | `PARTITION BY RANGE (occurred_at)` | 时间序列 + 查询总带时间范围 = 裁剪有效 |
| 粒度 | **按月** | 3 年 = 36 个分区，PostgreSQL 裁剪开销可控；按天 3 年 = 1095 个分区，规划开销显著上升 |
| 默认分区 | **建 `DEFAULT` 分区** | 忘记预建分区时不丢数据（不丢 > 整齐）。DEFAULT 分区非空时**告警**，运维补建后搬运 |
| 预建 | 启动时幂等预建未来 3 个月 | 幂等 `CREATE TABLE IF NOT EXISTS ... PARTITION OF`，与 M03/M04 的启动初始化同思路 |
| 切换阈值 | 单分区 > 2000 万行 → 改按天 | **已查证：项目未规定，且无可查证的量级数据** → 见 [10-open-questions.md](10-open-questions.md) Q5；本稿给出触发条件而不是提前按天分区 |

**`DEFAULT` 分区是「不丢」优先于「整齐」的体现**：PostgreSQL 会把它当作普通分区，
写入成功、数据在、只是位置不对。相比「找不到分区直接报错 → 降级日志 → 丢记录」，这个取舍方向正确。

### 6.2 索引（**只建 3 个**）

| 索引 | 支撑的查询 | 为什么不省 |
|---|---|---|
| `(tenant_id, occurred_at DESC)` | 列表页默认排序 | 最热路径，没有它每次都是分区全扫 + 排序 |
| `(tenant_id, operator_id, occurred_at DESC)` | 「某人做过什么」（合规取证第一问） | 排障与取证的高频入口 |
| `(tenant_id, action, occurred_at DESC)` | 「某类操作发生过几次」（安全分析） | 爆破检测、权限拒绝统计 |

**刻意不建的索引及其替代**：

| 不建 | 替代 |
|---|---|
| `resource_id` | 走 `(tenant_id, occurred_at DESC)` + 过滤；资源维度查询天然带时间范围（「这台服务器上周被谁重启过」） |
| `trace_id` | 部分索引 `WHERE trace_id IS NOT NULL` 可考虑，但 traceId 查询是**单次排障**（低频），先不建；量级上来再补 |
| `high_risk` | 高危操作量小，走 `action` 索引或直接过滤；若实测慢再补部分索引 `WHERE high_risk` |
| 全表 `GIN` 全文检索 | §38 明确「大规模审计检索」优先用 Elasticsearch → **第二阶段引入 ES**，第一阶段用结构化查询 |

**查询纪律（比索引更重要）**：

> **所有查询必须带时间范围，且窗口有上限（默认 90 天）。**
> 不带时间范围的查询直接拒绝（`AUDIT_QUERY_TIME_RANGE_REQUIRED`）。

这不是「为了快」的优化建议，而是分区表的**正确性要求**：不带分区键的查询会扫描**所有分区**
（36 个分区 × 各自的索引），单次请求可能打满 IO。M04 的教训是「配置读是热路径所以要缓存」，
M05 的对应教训是「审计查是重路径所以要限制窗口」——**用错误码把纪律变成契约**，
而不是写在文档里靠人记。

### 6.3 §38 Elasticsearch 的定位（第二阶段）

| 阶段 | 检索能力 |
|---|---|
| 第一阶段 | PostgreSQL 分区表 + 3 个索引 + 强制时间窗口；导出走流式 CSV |
| 第二阶段 | ES 作为**只读检索副本**（`detail` 全文、跨字段模糊、聚合分析）；**PostgreSQL 仍是唯一权威** |

**ES 永远不做写入权威**：审计的不可变性依赖数据库的事务与约束，
ES 没有事务、没有唯一约束、可以被重建——把权威放在 ES 上，等于把「不丢、不改」两条标准交给一个最终一致的系统。

---

## 7. 依赖关系

### 7.1 允许的依赖

```
Nexora_Audit
   ├── Nexora_Core            （审计端口、上下文、统一响应与异常）
   └── Nexora_System (M04)    （仅 api 包：SystemConfigFacade 读保留期配置）
```

| 依赖 | 用途 | 合法性 |
|---|---|---|
| `Nexora_Core` | `AuditEventPublisher` / `AuditEvent` / `TenantContext` / `TraceContext` / `CurrentOperatorResolver` / `Result` / `NexoraError` | §4.2 Public API |
| `Nexora_System` `api` | `SystemConfigFacade` 读 `audit.retention.*`（两级配置） | §4.2 Public API。M05 在 M04 之后交付，依赖方向与开发顺序一致 |

### 7.2 明确禁止

| 禁止 | 原因 |
|---|---|
| 依赖 M01/M02/M03 | 审计**不能依赖被审计方**：依赖 IAM 意味着「IAM 没起来就查不了审计」，而 IAM 出问题恰恰是最需要查审计的时候 |
| 被其它模块引用 Entity / Mapper | 只能通过 `AuditQueryFacade` 或 HTTP |
| 其它模块直接写审计表 | 唯一写入口是 `AuditEventPublisher` 端口 |
| M05 直接读 `sys_config` 表 | 必须走 `SystemConfigFacade`（M04 决策：回落逻辑只有一处） |

### 7.3 对外暴露

```
com.nexora.audit.api
   AuditQueryFacade            审计记录查询（只读快照，带强制时间窗口）
   AuditLogSnapshot            审计记录快照（不含内部实体）
   AuditQueryWindow            查询窗口值对象（租户 + 时间范围）

com.nexora.audit.infrastructure
   PersistentAuditEventPublisher   实现 Core 的 AuditEventPublisher（@ConditionalOnMissingBean 覆盖兜底）
```

**`AuditQueryFacade` 的签名必须体现租户与时间窗口**（与 M04 的「仓储方法必须显式带 `tenantId`」同一纪律）：

```java
public interface AuditQueryFacade {
    List<AuditLogSnapshot> query(AuditQueryWindow window);   // window 内含 tenantId，不可缺省
    long count(AuditQueryWindow window);
}
```

> 不提供「不带 `tenantId` 查全部」的重载——否则调用方很容易写出「忘了带租户」的查询，
> 表现为跨租户读到别人的审计记录。

---

## 8. 模块内部分层（依据 §6）

```text
Nexora_Audit/
├── api/                                   对外契约
│   ├── AuditQueryFacade
│   ├── AuditLogSnapshot
│   └── AuditQueryWindow
├── application/
│   ├── command/                           AuditArchiveService（归档批次）、AuditRetentionService（保留期判定）
│   └── query/                             AuditQueryService、AuditExportService、AuditStatisticsService
├── domain/
│   ├── model/                             AuditLog（聚合）、AuditArchiveBatch（聚合）、
│   │                                      AuditAction / AuditResult / ActorType / AuditTenant（值对象）
│   ├── repository/                        AuditLogRepository（只 append）、AuditArchiveBatchRepository
│   ├── service/                           SensitiveValueRedactor（脱敏）、TenantIdNormalizer（归一）、
│   │                                      AuditQueryWindowPolicy（窗口校验）、AuditRetentionPolicy（保留期判定）
│   └── event/                             HighRiskOperationRecordedEvent、AuditArchiveCompletedEvent、
│                                          AuditWriteFailedEvent
├── adapter/
│   ├── input/
│   │   ├── web/                           AuditLogController、AuditArchiveController、DTO
│   │   └── event/                         PermissionDeniedAuditListener（唯一的领域事件订阅）
│   └── output/
│       ├── persistence/                   AuditLogEntity、AuditArchiveBatchEntity、Mapper、仓储实现、
│       │                                  AuditPartitionMaintainer（分区预建）
│       └── external/                      （无；归档导出第一阶段走本地文件系统）
├── infrastructure/
│   ├── PersistentAuditEventPublisher      端口实现（独立事务 + 降级）
│   ├── AuditContextFilter                 IP / UA 采集
│   ├── AuditRequestContext                请求上下文 ThreadLocal
│   └── AuditModuleGuardInterceptor        模块启停守卫
└── ModuleConfiguration.java
```

---

## 9. 缓存策略（**本模块刻意不缓存**）

| 项 | 选择 | 理由 |
|---|---|---|
| 审计记录读 | **不缓存** | 审计查询是低频、强一致诉求（「刚才那个操作有没有记录」必须立刻看到）。缓存会让「刚发生的事查不到」，而这正是审计最常见的用法 |
| 保留期配置读 | 走 M04 的缓存 | 配置读是热路径且变更极少，M04 已有缓存与失效链路 |
| 分区预建结果 | 进程内标记，不缓存 | 启动时执行一次 |

> 与 M04「配置是热路径所以要缓存」相反：**审计是冷路径，缓存只会引入陈旧性风险而没有收益**。
> 这个差异是有意的，不是遗漏。

---

## 10. 非功能要求

| 项 | 要求 |
|---|---|
| 写入延迟 | `publish` 的 P99 < 20ms（不含业务事务开销）；超时即降级，不阻塞业务 |
| 查询延迟 | 带时间窗口（≤ 90 天）的分页查询 P95 < 500ms |
| 查询窗口 | **必须带时间范围**，默认上限 90 天；不带或超限返回 400 |
| 默认排序 | `occurred_at DESC`（最新的在最上面，审计的第一使用场景是「刚才发生了什么」） |
| 导出上限 | 单次导出 ≤ 100,000 行（流式 CSV）；超限返回 400（**已查证：项目未规定**；§62 的 10,000 行属 M17 数据库查询，不适用本模块 → 见 [10-open-questions.md](10-open-questions.md) Q6） |
| 不可变性 | 无修改/删除接口；仓储无写以外方法；表无 `updated_*` 列 |
| 敏感值 | 四层防护（§4.5）；库层 CHECK 兜底 |
| 审计的审计 | 归档、导出、平台级查询**自身**产生审计记录 |
| 模块守卫 | 模块禁用后写操作（归档/导出）返回 `MODULE_DISABLED`；**读操作放行**——查不了审计比审计模块被禁用更糟 |
| 启动初始化 | 分区预建（未来 3 个月）幂等；不做任何数据预置（审计表不该有初始数据） |

---

## 11. 本阶段交付范围

| 交付物 | 本阶段 |
|---|---|
| 9 份设计文档 | 本次 |
| 领域模型与仓储 | 编码阶段 |
| 数据库迁移（V500–V599，含分区与预建） | 编码阶段 |
| `PersistentAuditEventPublisher` + 脱敏 + 降级 | 编码阶段 |
| `PermissionDeniedEvent` 订阅 | 编码阶段 |
| 查询 / 详情 / 导出 API + `AuditQueryFacade` | 编码阶段 |
| 归档批次（detach + 留痕，导出到本地路径） | 编码阶段 |
| 前端页面（审计日志 / 登录日志 / 高危操作 / 归档批次） | 编码阶段 |
| 单元 / 集成 / 架构测试 | 编码阶段 |
| `STREAM` 通道（API 调用 / SSH / 部署 / 文件 / 数据库查询审计） | **不在本阶段**，只定接口 |
| Elasticsearch 检索副本（§38） | **不在本阶段** |
| 对象存储归档（依赖 M19） | **不在本阶段** |
| 自动归档调度 | **不在本阶段**，先给幂等脚本 |

---

## 12. 需要同步修改的其它模块（**必做**）

| 模块 | 改动 | 原因 |
|---|---|---|
| M03 `IamPermissionCatalog` | `TENANT_LEVEL_CROSS` 补 `audit:log:view`；`TENANT_OWNER` 单独补 `audit:log:export`；`PLATFORM_ADMIN` 补 `audit:` | 否则「权限点注册了但没人有」——管理员进不去审计页且**不报错**（M04 已踩过同类问题） |
| M03 `06-event-contract.md` §4 | 「M05 订阅本模块全部事件」→「M05 **不订阅**（已由审计端口覆盖）」 | 避免同一次登录落两条审计（§4.4） |
| M04 `06-event-contract.md` §4 | 同上 | 同上 |
| M04 `05-permission-matrix.md` §4 | 复核 `system:` 前缀已补（当前代码已含 `system:` 与三个 `system:xxx:`） | 若 `audit:` 也走前缀授予需一并确认粒度 |
| M00 Core | **无需改动**（`@ConditionalOnMissingBean` 已支持替换） | — |

---

## 13. 与既有代码的对齐检查

| 项 | M00–M04 现状 | M05 的对齐动作 |
|---|---|---|
| 审计载体 | `AuditEvent`（record，9 字段） | **不改**，M05 侧补全缺口（§3.2） |
| 审计端口 | `AuditEventPublisher`（`@FunctionalInterface`） | 提供实现，`@ConditionalOnMissingBean` 自动让位 |
| 调用方式 | `CommandSupport.audit(...)`（14 个命令服务） | **不改任何调用点** |
| 错误码 | 各模块自定义 `XxxErrorCode implements NexoraError` | `AuditErrorCode`，定义在 `com.nexora.audit.domain` |
| Schema | M01–M04 全在 `core` | `core`（§4.2） |
| 迁移号段 | V100 / V200 / V300 / V400 | **V500–V599**，目录 `db/migration/audit/` |
| 事件可见性 | `domain.event` + `@NamedInterface("events")` | 同（M05 发布事件需导出） |
| 模块守卫 | 各模块 `XxxModuleGuardInterceptor` | 同（读放行、写拒绝） |
| 租户隔离 | 仓储签名带 `tenantId` | 同，且**额外强制时间窗口** |
| 操作人解析 | M03/M04 用 Core 的 `CurrentOperatorResolver` | 用 Core 版本 |
| 数据范围 | M03 提供 `DataScopeSnapshot` | **不接入**（§14 D7） |
| 审计字段 | `created_at/created_by/updated_at/updated_by` | **只 `occurred_at` + `created_at`**，无 `updated_*`（§4.3） |

---

## 14. 待评审确认的设计决策

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D1 | 审计写入的事务边界 | **独立事务（`REQUIRES_NEW`）+ 失败降级日志**，偏差方向为「宁多记不漏记」 | 同事务（会丢登录失败审计，否决）／异步队列（会丢内存事件） |
| D2 | 审计表的 Schema | `core`（与 M01–M04 一致，`core` 注释已含审计） | `audit`（§36 建议，需改已应用迁移的注释） |
| D3 | 补全 `AuditEvent` 缺口的方式 | M05 侧补全（不改 Core 契约） | 扩展 Core 的 `AuditEvent` 加 IP/traceId/operatorId（需改 14 个调用点） |
| D4 | 「API 调用」审计的范围 | **默认关闭**，由 Feature Flag 控制；第一阶段只审计写操作 | 全量审计每个请求（量级**已查证：项目未规定** → [10-open-questions.md](10-open-questions.md) Q3） |
| D5 | 同一动作是否允许两条落库路径 | 不允许；默认端口，无命令服务时才用事件订阅 | 允许（会产生成对重复行） |
| D6 | 敏感值防护的层次 | 四层（应用脱敏 + 截断 + 库 CHECK + 架构测试） | 仅应用层（上游漏了就漏了） |
| D7 | 是否接入 M03 数据范围 | **不接入**（审计粒度就是租户，无企业/部门维度） | 接入（无适用维度，徒增复杂度） |
| D8 | 保留期数字 | Hot 180 天 / Archive ≥ 3 年（**已查证：项目未规定**，为建议值 → [10-open-questions.md](10-open-questions.md) Q1） | 沿用 §60 日志的 7/30/180 天（审计太短） |
| D9 | 保留期配置的存放 | M04 两级配置 `audit.retention.*` | M05 自建策略表（两套配置真相） |
| D10 | 分区粒度 | 按月，DEFAULT 分区兜底 + 非空告警 | 按天（3 年 1095 分区，规划开销大） |
| D11 | 查询是否强制时间窗口 | **强制**，上限 90 天，超限 400 | 不强制（分区表全扫，可打满 IO） |
| D12 | 审计记录是否缓存 | **不缓存**（冷路径，强一致） | 缓存（「刚发生的事查不到」） |
| D13 | `X-Forwarded-For` 是否直接信任 | **不信任**，配置可信代理白名单，否则用 `RemoteAddr` | 直接取首项（客户端可伪造来源 IP） |
| D14 | 是否引入 Elasticsearch | 第一阶段不引入；PG 为唯一权威，ES 第二阶段做只读副本 | 第一阶段就上 ES（多一个一致性问题） |
| D15 | 导出上限 | 100,000 行，流式 CSV（**已查证：项目未规定** → [10-open-questions.md](10-open-questions.md) Q6） | 无上限（打满内存） |
| D16 | 归档的导出目标 | 第一阶段本地/挂载路径（`file://`），对象存储待 M19 | 等 M19 交付再做归档（保留期无法落地） |
| D17 | 归档调度方式 | 幂等运维脚本，不引入调度器（**已查证：§46 未规划、仓库当前零定时任务** → [10-open-questions.md](10-open-questions.md) Q4） | 内置调度器 |
| D18 | 审计模块被禁用后读操作是否放行 | **放行**（查不了审计比模块禁用更糟） | 读写全拒 |
| D19 | `operatorId` 为空的处理 | 记 `anonymous` 并计入指标，不拒绝 | 拒绝写入（登录失败等场景会被拒，否决） |
| D20 | 租户标识无法解析时的归属 | 归并为 `tenant_id = 0`（平台级）+ 指标告警 | 新建「未识别」第 4 类（三值比四值好） |

---

## 15. 已按 [10-open-questions.md](10-open-questions.md) 修正的三处前提

本节是**修正记录**（不是新决策）。三处修正都不改变 D1–D20 的**选型结论**，
只改「依据表述」与「代价评估」——即：**判断是对的，理由写错了 / 代价写轻了**。

| # | 原前提（错误） | 位置 | 修正后 | 决策是否变 |
|---|---|---|---|---|
| 1 | 「当前租户由 Sa-Token 拦截器写入，Filter 需排在租户/登录态解析之后」 | §5.3、§5.4 | **仓库里没有任何 Sa-Token 拦截器**；且 **Filter 永远早于 HandlerInterceptor**，该顺序要求在 Servlet 模型下不可能实现。修正为：`AuditContextFilter` 只采集 IP/UA、顺序不敏感（`@Order` 排在 `TraceIdFilter` 之后）；**租户上下文的写入归 M03 认证链路**，M05 只在**落库时读取**并归一 | **不变**（租户/操作人解析在落库时，原本就是正确位置） |
| 2 | 「`REQUIRES_NEW` 用 `SuspendedResourcesHolder` 挂起，**不额外占连接**直到真正需要」 | §4.1.3、§4.1.5 | 与官方文档不符：挂起是**持有**而非归还，嵌套期间同一线程占 **2 条**连接。连接池上限 10 → **并发审计写入能力最坏减半**，且审计与业务争抢同一个池。给出应对：① 连接池容量核算 ② 写入降级（已有）③ 独立池（第二阶段）④ **不做** afterCommit（会丢失败类审计） | **不变**（D1 独立事务仍是正确方向，只修正代价与连接池配置） |
| 3 | 「**上取 §60 日志 Archive 的 180 天**作为『在线』下限」 | §4.6.1、`03-database-design.md` §8.3 | **层语义误读**：§60 的 `Archive: 180 days` 是「**归档层**保留 180 天」，不是「**在线**可查 180 天」。修正为：在线保留期 **180 天** = 建议值（覆盖法规 6 个月下限 + 一次半年度审计周期，量级参考 §60 归档层）；归档保留期 **≥ 3 年** = 建议值（**不得以「等保 3 年」为法定依据**） | **不变**（数值仍是 180 天 / 1095 天，只改依据表述） |

**三处错误的共同点**：它们都是「**依据/代价**」层面的错误，而不是「**方向**」层面的错误。
这正是查证的价值所在——若不先修正就编码，会得到一套
**跑不起来**（第 1 处：永远取不到租户的 Filter）、
**容量不够**（第 2 处：连接池按错误前提配置）、
**无法自证**（第 3 处：评审追问依据时答不上来）的实现。

**保留原决策的合理部分（刻意没有被纠错推翻）**：

| 原判断 | 为什么仍然成立 |
|---|---|
| 「登录失败审计不能被业务回滚吃掉」→ 独立事务 | 这是本模块最重要的判断，**完全正确**。第 2 处修正的是它的**代价**，不是它的**结论**——代价可以缓解（连接池/降级），而丢掉的失败类审计无法事后补录 |
| 「租户/操作人解析放在落库时」 | 第 1 处修正后反而**强化**了它：既然 Filter 阶段拿不到租户，落库时读取就是唯一可靠位置 |
| 「保留期取 180 天 / 3 年」 | 第 3 处修正后**数值不变**：180 天与 3 年本身是合理的工程取值，错的只是「它们从 §60 推导而来」这个说法 |
| 「四道防线」 | 10-open-questions Q8 指出**库层防线当前不可行**（单一 `postgres` 超级用户账号），已在 §4.3 如实标注为「尚未生效」，但**其余三道防线与不可变性结论不变** |

> **指向**：逐项查证结论、依据与未取得一手来源的条目，
> 见 [10-open-questions.md](10-open-questions.md)（Q1 / Q7 / Q8 / Q16 与 §3.1–§3.5）。
