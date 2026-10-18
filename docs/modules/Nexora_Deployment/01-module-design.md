# Nexora_Deployment（M15）　01　模块设计

> 承接 `00-scope.md` 的 D1–D15。本文档的编号是 **D201–D215**（与 `00` 的 D1–D15 **独立编号**）。
> 每个决策写「是什么 / 为什么 / 不这么做会怎样」。

---

## 一、包布局与分层职责

```text
backend/modules/Nexora_Deployment/src/main/java/com/nexora/deployment/
├── domain/                          ← 无 Spring 依赖
│   ├── DeploymentErrorCode.java            20 个码（待 02 定稿）
│   ├── model/
│   │   ├── DeployEnvironment.java          聚合 1（含 protectionLevel）
│   │   ├── DeployTarget.java               聚合 2（四段命令 + 健康检查参数）
│   │   ├── DeploymentRelease.java          聚合 3（状态机 + 审批字段）
│   │   ├── DeploymentStep.java             append-only（每阶段一条）
│   │   ├── ReleaseStatus.java              PENDING_APPROVAL / APPROVED / RUNNING /
│   │   │                                   SUCCEEDED / FAILED / ROLLED_BACK / REJECTED / CANCELLED
│   │   ├── ReleaseStage.java               PRE_CHECK / BACKUP / DEPLOY / HEALTH_CHECK / ROLLBACK
│   │   ├── StepStatus.java                 SUCCEEDED / FAILED / SKIPPED
│   │   ├── ProtectionLevel.java            NORMAL / PROTECTED
│   │   ├── DeployStrategy.java             STOP_AND_REPLACE（**单值**——00 §1.2）
│   │   └── （值对象：EnvironmentName / TargetName / VersionLabel / ArtifactRef /
│   │        DeployCommand / TargetPath / DurationSpec）
│   ├── repository/                        5 个接口（3 聚合 + step + 只读查询）
│   └── service/
│       └── ReleasePlan.java                纯函数：由 target + release 生成五段计划
├── application/                     ← 编排（唯一入口）
│   ├── ReleaseOrchestrationService.java    ⭐ 五段编排（D201）
│   ├── ReleaseCommandService.java          发起 / 审批 / 拒绝 / 取消 / 回滚
│   ├── TargetCommandService.java           环境与目标的增改（含 PROTECTED 的保存校验）
│   ├── QueryService 若干（ReleaseQueryService / TargetQueryService）
│   ├── ReleaseWriteSupport.java            审计 + 并发冲突翻译 + 版本比对
│   └── ReleaseContextLoader.java           组装执行上下文（命令 + 环境变量）
├── adapter/
│   ├── input/web/                          4 个控制器 + DTO + CiWebConfiguration 同款的 ModuleGuard
│   └── output/
│       ├── persistence/                    3 实体 + 5 Mapper + 5 仓储实现
│       └── alert/DeploymentNotificationAdapter.java   失败通知（sendByEvent）
└── infrastructure/
    ├── DeployConfigKeys.java / DeploySettings.java     配置键（集中在 Keys）
    ├── ReleaseExecutorConfiguration.java              专用线程池（4 线程）
    └── （**没有调度器** —— 00 §五 第 3 条：v1 无定时任务）
```

⚠️ **没有 `api/` 包**（v1）—— 见 D213。

---

## 二、决策

### 2.1 D201　⭐⭐ 五段编排的唯一入口：`ReleaseOrchestrationService`

一个类负责 `PRE_CHECK → BACKUP → DEPLOY → HEALTH_CHECK → (ROLLBACK)` 的**全部**推进逻辑；
控制器、审批、回滚**都只调它**，不各自拼阶段。

**为什么唯一入口**（照 M14 D101 的同一理由，但形状不同）：
1. **阶段顺序不可配置**（`00` D4）—— 顺序一旦能从外面传，就能传出「先部署再备份」；
2. **审计与闸门必须每段都过** —— 两处实现必然有一处漏（`MEMORY.md` 1.8）；
3. **回滚是「同一台机器的第二段流程」**，不是另一条链路 —— 它复用同样的阶段执行器与闸门。

⚠️ **与 M14 的编排不合并**：M14 的阶段来自 YAML（数量可变、名字任意），
M15 的阶段是**固定的五段枚举**。形状相同 ≠ 概念相同（`MEMORY.md` 1.8）——
强行抽公共「阶段引擎」会得到一个两边都不好用的抽象。

### 2.2 D202　⚠️ 危险命令闸门：**每个阶段执行前**都过 `CommandGateFacade`，非 ALLOW 即失败

- 调用 M10 的 `CommandGateFacade.decide(command)`（M14 已把它作为**纯新增**交付，M15 直接复用）；
- `verdict != ALLOW`（含 `CONFIRM`）→ 该阶段 `FAILED` + **审计**（安全事件永远留痕）；
- ⚠️ **审批不能豁免闸门**：审批的是「这次变更」，闸门管的是「这条命令」——
  两件事（`MEMORY.md` 1.8「权限相同 ≠ 语义相同」的同族）。
- ⚠️ 闸门**不可用**（M10 模块缺失）→ 阶段失败（**fail-closed**），不是跳过。

### 2.3 D203　PreCheck：**平台两项 + 可选脚本**

平台自带（不依赖用户脚本，**不能被关掉**）：
1. **目标服务器存在且属于本租户**（`ServerQueryFacade`）；
2. **目标目录存在且可写**（用一条固定命令 `test -d <path> && test -w <path>`，**由平台组装**）。

可选：`preCheckCommand`（用户脚本，最后跑）。

⚠️ **为什么平台自带两项**：这两条是「部署会不会砸到别的地方」的最低保证；
把它们交给用户脚本 = 用户忘了写就没人检查（而「忘写」是最常见的）。

### 2.4 D204　Backup：`PROTECTED` 环境的发布**必须**有 `backupCommand`

- 校验时机 = **发起发布时**（不是保存 Target 时）——
  因为环境可以从 `NORMAL` 改成 `PROTECTED`，而 Target 没变；在发起时校验才拦得住。
- 缺失 → **400**，文案指向「到这个环境的目标里补上备份命令」。
- ⚠️ 备份**失败** → 直接 `FAILED`，**不进入 DEPLOY**（没有备份就没有退路）。

### 2.5 D205　HealthCheck：重试 + 间隔，**总时长受 M10 的超时上限约束**

- `healthCheckRetries` ∈ [1, 10]（默认 3）、`healthCheckIntervalSeconds` ∈ [1, 60]（默认 5）；
- 每次尝试是一次独立的命令执行（`exitCode == 0` 即通过）；
- ⚠️ **总时长上限**：`retries × (单步超时 + interval)` 必须 ≤ 平台上限，
  超出在**保存 Target 时**就拒（400）——否则会在执行期才发现「这次健康检查要跑 20 分钟」。

### 2.6 D206　审批：`PROTECTED` 必须审批，**不能自批**（四眼）

- `PROTECTED` → 发起后落 `PENDING_APPROVAL`；`NORMAL` → 直接 `APPROVED`（仍留审计）；
- 审批人 ≠ 发起人（同一人 → **409 `DEPLOYMENT_SELF_APPROVAL`**）；
- 拒绝（`reject`）→ `REJECTED`（终态），需给理由（审计留痕）；
- ⚠️ **审批不自动执行**：`APPROVED` 是独立状态，执行由「开始」动作触发
  （可以是同一个人、也可以是之后某个时刻）—— 见 `00` D5。

### 2.7 D207　并发闸门：同一 Target **同时至多一个活跃发布**

- 条件插入撞部分唯一索引
  `uk_deployment_release_active ON deployment_release (tenant_id, target_id) WHERE status IN ('PENDING_APPROVAL','APPROVED','RUNNING')`；
- 撞索引 → 反查在跑的那条 id 进消息 → **409**（照 M14 `CI_RUN_ALREADY_RUNNING` 的文案形状）；
- ⚠️ **诊断查询必须走 `REQUIRES_NEW`**：PG 唯一冲突后当前事务已中止，同事务后续语句全报
  `25P02`（M14 实测踩过 —— `MEMORY.md` 2.24③）。**这条在设计阶段就写死，不等实现期再踩**。

### 2.8 D208　⚠️⚠️ 异步执行**必须**在事务提交后投递（M14 的实测教训，设计期固化）

「开始执行」是一个 `@Transactional` 方法：它把 `APPROVED → RUNNING` 落库后，把五段流程交给
专用线程池。**直接在方法体里 `executor.execute(...)` 会踩 M14 那个坑**：

> 工作线程可能在**提交之前**就跑到「条件更新 `WHERE status='APPROVED'`」，
> 而那一行对它**尚不可见**（PG 对未提交的行返回 **0 行且不阻塞**）→ 更新 0 行
> → 按「已被别人抢先」静默退出 → **发布永远停在 APPROVED**（界面 202 但永不执行）。

→ **必须** `TransactionSynchronizationManager.registerSynchronization(afterCommit)` 再投递
（无事务时直接投递）。⚠️ **判据**：冷池首个成功、热池后续全卡（M14 的指纹）。

### 2.9 D209　⚠️ 执行线程**必须**绑定租户上下文（M14 的实测教训）

`TenantContext` 只由 HTTP 拦截器绑定在请求线程上。部署执行线程里的
**审计写入**（尤其「危险命令被拒」这种安全事件）会落到「未解析租户 0」——
**租户的审计检索看不到它**。→ 投递时 `TenantContext.set(tenantId)`，`finally` 里 `clear()`
（线程池复用，不清会串租户）。

### 2.10 D210　输出：**截断**，且**不承诺脱敏**

- 每段输出上限 `maxOutputKb`（配置，默认 64）；按 UTF-8 边界保守截断，记 `truncated` 位；
- ⚠️ **不做脱敏**（`00` D9 / D15）：平台不向部署脚本注入任何秘密 → **没有「已知明文」可脱**；
  假装脱敏会让读者以为「日志里的凭据都被遮了」——**比不脱敏更危险**。
- ⚠️ 因此 UI 上必须写明「部署输出**未脱敏**，请勿在脚本里打印凭据」（`07` 有落点）。

### 2.11 D211　命令组装：**上提到 Core**（`CommandScript`）—— 登记 `TD-16`

M14 的 `CommandAssembler` 做三件事：`export <前缀><键>='值';` + **POSIX 单引号转义** + **按键排序**。
M15 需要**同一个形状**（`NX_RELEASE_VERSION` / `NX_RELEASE_ARTIFACT` / `NX_ROLLBACK_TO`）。

⚠️ **不能复制**：转义规则复制一份，第二份迟早漏掉某个形态
（M14 的 E1a 实测：未转义的值会**真的被执行**）——这是 `AGENTS.md`「同一规则只能有一个可信实现」的典型。

→ **上提到 `com.nexora.core.command.CommandScript`**：
```java
public static void appendExports(StringBuilder out, String prefix, Map<String, String> values)
public static String quote(String value)          // ' → '\''
```
- **M14 改为委托**（行为一字不变 —— 三个前缀/排序细节全部保留：
  先 VAR 组（组内按键排序）再 SECRET 组（组内按键排序），**不合并成一个排序**，
  否则 M14 的精确命令断言会变）；
- **M15 用同一份**（前缀 `NX_RELEASE_`）。

⚠️ 登记 **`TD-16`**（`ROADMAP`）：命令组装上提 —— 与 TD-12（SSRF 策略）/ TD-13（数组类型处理器）/
TD-15（代码编辑器）**同一手法**：趁第 2 份还没写出来时上提。

### 2.12 D212　专用执行器：4 线程 + `afterCommit`（D208 的落点）

`releaseExecutor`（`deploy-release-*`），与 M14 的 `ciRunExecutor` 同款但**独立**：
- ⚠️ **不复用 M14 的池**：一个模块的池被另一个模块占满 = 跨模块的隐式耦合
  （部署把 CI 堵住，或反过来）；
- 池大小是**资源帽**不是业务闸门 —— 真正的闸门是 D207 的数据库唯一索引。

### 2.13 D213　**不建 `api/` 包**（v1 无消费者）—— 如实登记

M14 建了 `api`（`CiRunFacade`）是因为「M15/M16 的将来接口」。**M15 反过来**：
它没有已确认的消费者（M16 是制品、M18 是报表，都不需要读「发布单」）。

⚠️ 按 `MEMORY.md` 2.18：「没有消费者的对外契约」**无法被边界测试验证** ——
建一个空壳 `api` 包只会得到一条「声明面恰好是 {X}」的守卫在保护一个没人用的东西。

→ **v1 不建**；将来出现第一个消费者时，按 M14 的形状加（`@NamedInterface("api")` +
`package-info` 契约表 + 「声明面恰好 N 个」守卫）。**登记**在 `02` §九。

### 2.14 D214　审计动作（**10 个**，清单进 `CiWriteSupport` 同款常量类）

| 常量 | 何时 |
|---|---|
| `DEPLOY_ENVIRONMENT_SAVE` | 新建 / 修改环境（含改 `PROTECTED` —— **最敏感**） |
| `DEPLOY_TARGET_SAVE` | 新建 / 修改部署目标（**改命令 = 改「跑什么」**） |
| `DEPLOY_RELEASE_CREATE` | 发起发布 |
| `DEPLOY_RELEASE_APPROVE` | 审批通过 |
| `DEPLOY_RELEASE_REJECT` | 审批拒绝（含理由） |
| `DEPLOY_RELEASE_EXECUTE` | 开始执行 |
| `DEPLOY_RELEASE_ROLLBACK` | 手动回滚 |
| **`DEPLOY_TARGET_DELETE`** | 删除部署目标（软删 —— 历史保留） |
| **`DEPLOY_RELEASE_CANCEL`** | 取消发布（`PENDING_APPROVAL` / `APPROVED → CANCELLED`） |
| `DEPLOY_STEP_DANGEROUS_COMMAND` | **某阶段命令命中危险规则**（安全事件，**永远写**） |

⚠️⚠️ **实现期（2026-10-18）从 8 补到 10**：设计稿漏了「删除目标」与「取消发布」。
两者的判据与其余动作相同 —— **它们都要能回答「谁做的」**：
- 删目标 = 拆掉一条部署通道（比改命令更彻底）；
- 取消发布 = 「谁把这条待发的生产变更撤了」，与「谁发起的」同等重要。

⚠️ 10 个动作的**数量守卫**进 `09`（「恰好 10 个」）。

### 2.15 D215　前端可见性：命令对 `view` 可见，写按钮按权限**不渲染**

- **部署目标的四段命令对 `deployment:view` 可见** —— 它是「这次发布到底做了什么」的
  解释材料（与 M14 的 YAML 只读档同一判据：**看得见结果、但不该动它**）；
- ⚠️ 但**写按钮**（保存目标 / 发起 / 审批 / 回滚）按权限点**不渲染**（不是禁用）；
- ⚠️ **唯一「禁用 + 说明」的落点**：审批按钮在「自己发起的发布」上
  —— 用户看得见它、但点了会被 409（四眼），前端**禁用并说明「不能批自己的发布」**
  （比「不渲染」好：不渲染会让人以为「没有审批功能」）。

---

## 三、与其它模块的边界（逐条）

| 模块 | 本模块怎么用 | 边界纪律 |
|---|---|---|
| **M10 Server** | `ServerQueryFacade`（校验服务器归属/存在）、`ServerExecutionFacade`（执行）、`CommandGateFacade`（闸门） | ⚠️ **只走 `api` 包**；不引用 M10 的 Entity/Mapper |
| **M14 CICD** | ❌ **不接线**（`00` D2） | 不读 `ci_run` / 不订阅事件 / 不复用秘密表 |
| **M16 Artifact** | ❌ 未交付；`artifactRef` 只是字符串 | 不假设它的格式 |
| **M03 IAM** | 权限点第 **7** 次四处注册 | 见 `05` §三 |
| **M05 Audit** | `AuditEventPublisher`（端口） | 10 个动作（D214） |
| **M20 Notification** | `NotificationFacade.sendByEvent`（**直接调用，不是事件**） | 事件码 `deployment.release.failed` / `deployment.release.rolled_back` |
| **Core** | **新增** `com.nexora.core.command.CommandScript`（D211 / TD-16） | 纯静态函数，无 Spring |

### 3.1 ⚠️ 本模块**改动**已交付模块的地方（回写清单）

| # | 对象 | 改什么 | 为什么 |
|---|---|---|---|
| 1 | `Nexora_Core` | **新增** `common/command/CommandScript.java` + 测试 | D211 / TD-16 |
| 2 | `Nexora_CICD` | `CommandAssembler` 改为**委托** Core（行为一字不变；它的 7 例测试必须全绿） | 同上 |
| 3 | `Nexora_IAM` | 权限点 5 个 + 前缀 3 处 + 排除清单（第 7 次） | `05` §三 |
| 4 | 实施文档 §34 | 新增 `## 部署` 段（4 项） | `00` §三 |
| 5 | `ROADMAP` | M15 块 + `TD-16` | —— |
| 6 | `docs/OPEN-DECISIONS.md` | 若发现新待拍板项 | 实现期 |

⚠️ **第 1/2 条是本模块唯一的「改别人的代码」** —— 且是**纯新增 + 纯委托**，
M14 的行为与测试断言**一字不变**（`MEMORY.md` 1.8 的判据：公开 API 一字不改 ⇒ 调用方零改动）。

---

## 四、下一步

`02-domain-model.md`（3 聚合 + 1 append-only + 状态机 + 20 个错误码 + 配置键）→
`03`（`devops` schema / **V1500 起** / 「真插一条」预实测）→ `04`（端点与 428 清单）→
`05`（5 个权限点 + 第 7 次注册）→ `06`（事件：预计 0 + 通知两条）→ `07`（4 页）→
`08`（Coolify）→ `09`（用例与坑，含 D207/D208/D209 三条已固化的教训）。
