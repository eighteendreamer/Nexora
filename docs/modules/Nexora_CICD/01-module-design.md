# Nexora_CICD（M14）　01　模块设计

> 承接 `00-scope.md`（D1–D12 + 待拍板 6 项）。本文决策编号 **D101+**（与 `00` **独立编号**——既有模块同款纪律）。
> ⚠️ 待拍板 6 项**按 00 §八 的建议默认先行**（本文相应处标注「按建议默认」），拍板后只需回写标注。

---

## 一、包布局与分层职责

```text
com.nexora.cicd/
├── domain/
│   ├── model/
│   │   ├── GitProviderKind.java       GITEA / GITLAB / GITHUB（枚举——决定 webhook 载荷的解析分支）
│   │   ├── PipelineRevision.java      定义修订（yaml_text + parsed 快照 + revisionNo）
│   │   ├── PipelineDefinition.java    解析后的结构（stages[] → steps[]（name/run/timeoutSeconds））
│   │   ├── TriggerKind.java           MANUAL / WEBHOOK / SCHEDULE（⚠️ 运行记录的四值：+RETRY）
│   │   ├── RunStatus.java             PENDING / RUNNING / SUCCEEDED / FAILED / CANCELLED
│   │   ├── StepStatus.java            PENDING / RUNNING / SUCCEEDED / FAILED / SKIPPED
│   │   ├── PipelineRun.java           运行聚合（状态机 + 步骤进度 + 取消位）
│   │   └── ...（变量/秘密的值对象：VariableKey / SecretKey 等——形状校验在构造器）
│   ├── service/
│   │   ├── PipelineYamlParser.java    ⭐ YAML → PipelineDefinition（纯函数；含安全面：锚点/标签拒绝）
│   │   └── CommandAssembler.java      ⭐ 变量/秘密 → 命令前缀（POSIX 转义；纯函数）
│   ├── repository/                    （六表对应的仓储接口——`03` 定稿）
│   └── CiErrorCode.java               错误码族（数量 `04` 定稿）
├── application/
│   ├── RunOrchestrationService.java   ⭐⭐ **执行链的唯一编排点**（D101）
│   ├── PipelineCommandService.java    pipeline 增改删/启停（含 YAML 校验 + 修订号）
│   ├── PipelineQueryService.java      列表/详情（YAML 原文回显；秘密字段永不出现在视图）
│   ├── RunQueryService.java           run 列表/详情/分段日志
│   ├── TriggerService.java            三种触发的入口收敛（Manual 端点 / Webhook / Scheduler 共用）
│   ├── SecretCommandService.java      变量/秘密的写入（加密 + write-only）
│   ├── SecretQueryService.java        变量/秘密的**元数据**列表（键名 + 更新时间；无值）
│   ├── RunnerQueryService.java        runners 页（M10 服务器投影 + 使用计数）
│   ├── CiWriteSupport.java            写侧公共（乐观锁翻译 + 审计）
│   └── command/                       命令 record 组
├── adapter/
│   ├── input/web/                     PipelineController / RunController / TriggerController
│   │                                  （webhook 端点在这里——无会话路径）/ SecretController /
│   │                                  RunnerController / dto/
│   └── output/persistence/            `devops.ci_*` 五表 + 一组实体/Mapper/仓储实现
│                                      ⚠️ 执行通道**没有**本地适配器——它经 M10 的 api（见分层纪律）
├── infrastructure/
│   ├── CiSettings.java                配置键（单步超时/日志保留/并发开关等）
│   ├── RunExecutorConfiguration.java  **专用执行线程池**（D101 的异步外壳）
│   ├── CiSchedulerConfiguration.java  调度器（schedule 触发的扫描——D108）
│   ├── ScheduleScanTask.java          到期扫描任务
│   └── CiHousekeepingTask.java        保留期清理（run/log 的滚动删除）
└── api/
    ├── CiRunFacade.java                ⚠️ **v1 先留最小面**（0 调用方——D112 的声明守卫）
    └── RunResultSnapshot.java
```

**分层纪律**（照既有模块）：
- `domain` 不依赖 Spring/适配器；`service/` 里两个纯函数是**可直测的**（照 M17 的检查器先例）；
- `application` 只经 repository 与 **M10 的 api**（`ServerExecutionFacade`）+ 平台 bean（策略/加密）；
- `adapter` 之间不互调；`api` 包有 `@NamedInterface("api")`。

---

## 二、决策

### 2.1 D101　⭐⭐ **执行链的唯一编排点：`RunOrchestrationService`**

```text
POST /ci/pipelines/{id}/runs（Manual）｜POST /ci/webhooks/{provider}/{token}｜Scheduler 扫描
   ↓ 三种触发**收敛到同一个入口**（TriggerService → RunOrchestrationService.submit）
① 触发鉴权（按来源分派：权限点+428 ｜ token 三段式 ｜ 内部调用）
   ↓
② pipeline 装载（**enabled 检查** + parsed 快照 + revisionNo）
   ↓
③ 并发闸门（**同一 pipeline 已有 RUNNING → 409**——见 D107；不排队）
   ↓
④ ci_run 落库（PENDING；triggerKind / triggeredBy / revisionNo 快照）
   ↓
⑤ 提交到**专用执行线程池** → **HTTP 立即 202 { runId }**（webhook 也立即 202——不同步等 CI）
   ⚠️ **实现期修正（2026-10-14，集成测试实测）**：投递必须发生在**本事务提交之后**
   （`TransactionSynchronizationManager.registerSynchronization` 的 `afterCommit`）——
   在事务体里直接投递时，工作线程会抢在提交前跑条件更新（`WHERE status='PENDING'`），
   而那一行对它**尚不可见**（PG 返回 0 行、不阻塞）→ 更新 0 行 → 静默退出 →
   **run 永远停在 PENDING**（202 = 永不执行）。详见 `09` §九 第 14 条。
   ⚠️ 同时在该任务里**绑定租户上下文**（执行线程没有 HTTP 拦截器的绑定；否则
   危险命令审计会落到「未解析租户」——`09` §九 第 15 条）。
   ↓
═══ 执行线程（专用池；不占 HTTP 线程——D1 的评估结论） ═══
⑥ RUNNING：stages[] 串行 → steps[] 串行，每步：
   a. CommandAssembler 组装命令（变量/秘密的 export 前缀 + 脚本；POSIX 转义）
   b. **CommandPolicy 判定**（注入 M10 的**同一单例** bean）——
      命中 CONFIRM 或 DENY → **该步 FAILED（fail-closed）** + run FAILED（D102）
   c. ServerExecutionFacade.execute(tenantId, runnerServerId, cmd, timeout, maxBytes, operator, origin)
      ⚠️ 同步调用（单步 timeout 夹在 **≤600s**——D1 的硬约束）；【异常分类】
      502/504 → 该步 FAILED（failureKind 记在日志段）
   d. **先脱敏、后落库**（D105）：输出中的秘密值 → `***`；落 ci_run_log 段
   e. exitCode ≠ 0 → 该步 FAILED → 后续步骤 SKIPPED → run FAILED（fail-fast）
   f. 步间检查**取消位**（D106）
   ↓
⑦ 终态（SUCCEEDED / FAILED / CANCELLED）+ 通知（D110）+ 审计（D111）
```

- **`api` 的 Facade 复用同一个 submit**（M15/M16 的将来入口）——不开旁路；
- 前端**永不**传：runnerServerId 之外的执行细节 / 任何「已校验」标记（只传 pipelineId + 变量覆盖值）。

### 2.2 D102　⚠️ 命令闸门：**`CommandPolicy` 同单例 + CONFIRM 也 fail-closed**

- ⚠️ **实现期修正（2026-10-13）：经 M10 的 api 级门面 `CommandGateFacade` 判定**——
  原稿写「注入 `nexoraCommandPolicy` 同一个 bean」，但该 bean 的类型
  （`CommandPolicy`）位于 M10 的 `domain.service` 包（**模块内部**），
  按 AGENTS.md 的模块边界（「模块只通过 Public API / Facade / Event / Adapter 通信」）
  **消费方不得直接 import**。处置：**M10 加一个纯加法**（`api/CommandGateFacade` +
  实现 `CommandGateFacadeImpl`——**委托给同一个 `nexoraCommandPolicy` 实例**，不新建策略；
  M10 侧新增 `CommandGateFacadeImplTest` 断言委托）。M14 只做**判定**；
  「同一份策略」的事实由 M10 自己的测试守住（不再是「两个模块都注入同一个 bean」的约定）；
- 命中（无论 CONFIRM 还是 DENY）→ **拒绝该步**，错误信息带规则 id 与 reason
  （「该步命中危险命令规则 `RM_RECURSIVE_ROOT`：递归强制删除绝对路径——请拆掉或改写该步骤」）；
- ⚠️ **实测补充（2026-10-13，写 `09` 时逐行核实 M10 的既有实现）**：
  **门面路径对 `CONFIRM` 是放行的**——`ServerConnectionService` 的判定注释逐字：
  「**`CONFIRM` 视为已确认**……调用方是**平台**（用户点了按钮，**按钮本身就是确认**）」，
  只有 `DENY` 才抛 403。⚠️ 而 M14 的触发**可能无人**（webhook）——「按钮即确认」的假设**不成立**
  → **M14 的预判不是冗余，是唯一闸门**：漏掉它 = webhook 可以执行 CONFIRM 级危险命令。
  用例钉死两件事（`09` §三）：① 命中 CONFIRM → 步骤 FAILED 且**不调用门面**（`verify never`）；
  ② 门面内判兜底（策略在预判后变化的那类竞态）→ 步骤按「被拒」呈现。

### 2.3 D103　YAML 解析：**Jackson 3 的 yaml 模块**（`tools.jackson.dataformat`，3.1.5 同版）——**E2 实测定型**

- 坐标已核：`tools.jackson.dataformat:jackson-dataformat-yaml:3.1.5`（中央仓在）；⚠️ 它仍依赖
  **`com.fasterxml.jackson.core:jackson-annotations:2.21`**（**annotations 保持 2.x 组坐标**——
  databind 3.1.5 的 pom 注释逐字；平台依赖树里就是 2.21）；snakeyaml-engine 3.0.1（传递）；
- ⚠️⚠️ **E2 的关键实测（三层防护因此定型——不是「照文档设想」）**：
  1. **类型标签 `!!java.util.Properties` / `!!javax.script.…`：不会被实例化**
     （映射层直接类型不匹配报错）——**但不是「拒绝一切 `!!`」**（`!!str` 等标准标签语义未穷举）
     → 预检统一拒；
  2. **锚点/别名在本配置下被「静默扁平化」**：`*c` 被**当作标量字符串 `"c"`** 存下
     （E2 实测：`y: [*c, *c]` → `["c","c"]`）——**没有 billion laughs 展开面**（无引用=无爆炸），
     但这是**静默改写语义**（用户写 `*defaults` 会得到字面 `"defaults"` 且**不报错**）——
     ⚠️ 这正是平台纪律里最危险的「不报错的错」→ **必须原文预检拒绝**；
     （`setMaxAliasesForCollections` 旋钮因「不解析引用」而对本配置无效果——**不作为安全依据**，登记）；
  3. **重复键默认取后者**（`stages` 写两次 → 第二次生效、**不报错**）——
     `LoadSettings.allowDuplicateKeys(false)` **实测可拒**（报 `Duplicate Object property`）→ **必须开**；
  4. **未知字段默认忽略** → **必须 `FAIL_ON_UNKNOWN_PROPERTIES`**（实测可拒）；
  5. 语法错误带完整行/列（`line: 1, column: 9`）——错误信息直出，不加工；
- **三层防护（设计定型）**：
  ```text
  ① 原文预检（照 M17 `/*!` 同款思路）：YAML 值位置出现 `*`（别名）/ `&`（锚）/ `!!`（标签）
     → 400「平台不支持锚点/别名与类型标签」——绕过解析器行为的不确定性，简单可预期；
  ② LoadSettings.allowDuplicateKeys(false) —— 重复键显式拒；
  ③ FAIL_ON_UNKNOWN_PROPERTIES —— 未知字段显式拒（fail-closed，照平台 4.7）。
  ```
- 解析结果：`stages[] → steps[]`（`name` / `run` / `timeoutSeconds?`）。

### 2.4 D104　命令组装：**export 前缀 + POSIX 单引号转义**——**E1a 实测定型**

- 每步命令 = `export NX_VAR_<KEY>=<值>; export NX_SECRET_<KEY>=<值>; <脚本原文>`；
- ⚠️ **E1a 实测（本地 bash/sh 复刻 SSH exec 的远端语义——`bash -c`/`sh -c` 行为一致）**：
  1. **多行脚本 + export 前缀**：bash 与 sh 下均正确执行（远端登录 shell 是哪个都成立）；
  2. **POSIX 单引号转义函数**对含 `;`/单引号的值**正确**（`v; echo pwned`、`it's a 'test'`
     都安全进环境）；**未转义的反例 = 注入成功**（`export SEC=v; echo INJECTED` 里
     `INJECTED` 真的被执行——**转义不是可选**）；
  3. **rc = 末条命令**（`false; echo after` → rc=0；中间失败被吞）——
     ⚠️ 与 M13 的「`tail` rc 坑」同族：**文档与示例要求多命令步骤用 `set -e` 或 `&&`**
     （平台按「一步一段脚本、rc 看末条」的语义，不代用户改写脚本）；
  4. **含换行的值**：单引号能扛住（实测值正确进环境），但**仍拒绝**（安全侧的形状约束——
     下游不引号用 `$SEC` 时会分裂、且日志脱敏与审计显示复杂）——
     值对象层拒 `\n` 与 `\0`（用例覆盖）；
  5. **E1b（真目标机全链）**：M14 实现期经 e2e 验证——**传输通道零新增语义**
     （完全复用 M10 已 e2e 验证过的通道），如实登记；
- ⚠️ 变量名单一来源：`NX_VAR_` / `NX_SECRET_` 前缀让脚本侧可判别（文档给例子）。

### 2.5 D105　日志：**分段（步骤级）+ 先脱敏后落库**

- 段结构：每步三条记录（`STEP_STARTED` meta / `STEP_OUTPUT`（stdout+stderr 合并截断至段上限）/
  `STEP_FINISHED` meta（exitCode/耗时/truncated））——`03` 定稿列形状；
- ⚠️ **脱敏时机 = 落库前**（D6 的承重墙）：用**本 run 注入的全部秘密值**逐一对输出做替换
  （原值明文替换为 `***`；⚠️ **不做** base64/编码变体——理由：误报 vs 漏报的权衡写进 `08`；
  变体漏报的后果如实登记）；
- 输出上限：M10 门面 4 MiB 上限**透传**；超出时 `truncated=true`（段 meta 上标）。

### 2.6 D106　取消：**尽力而为 + 「中止是请求不是保证」**

- `POST /ci/runs/{id}/cancel`：置 `cancel_requested = true`；
  执行线程**在步间**检查：若置位 → 当前不出新步、置 CANCELLED；
- ⚠️ 正在执行的那一步**等它跑完**（M10 门面无取消 API——`00` D7）；界面文案与 API 文档
  都不说「立即停止」；E5 把实际耗时行为测出来写进文案。

### 2.7 D107　并发闸门：**同一 pipeline 同时至多 1 个 RUNNING**（拒绝 409，不排队）

- 判据（fail-safe）：构建步骤常操作**同一目标机的同一工作目录**——两个并发 run 会互相踩；
- 排队语义（队列/容量/公平）留第二阶段——**不拖泥带水**：触发被拒时错误码与文案都指明
  「已有运行中的 run #N，等它结束或取消它」；
- ⚠️ 竞态：并发闸门用**条件插入**（唯一部分索引 `WHERE status IN ('PENDING','RUNNING')`——
  `03` 定稿；影响 0 行 = 被抢先 → 409——照「只能一个人领到」的条件更新先例）。
- ⚠️ **实现期补充（2026-10-14，集成测试实测）**：撞唯一索引后 PG 会**中止当前事务**——
  「反查在跑 run 的 id」这条**诊断**查询必须走 `REQUIRES_NEW` 独立事务（否则 409 变 500）；
  且**逐条提交的循环方法（`scanSchedules` / `handleWebhook`）不得加 `@Transactional`**——
  共用一个事务时，第一条被拒就把中止态传染给后续每一条（`09` §九 第 16 条）。

### 2.8 D108　调度：**专用调度器 + 每分钟扫描**（schedule 触发）

- 照 M10/M13/M20 先例：`CiSchedulerConfiguration` **自己声明 `@EnableScheduling`** +
  **独立 `ScheduledExecutorService`**（名字 `ciScheduleScanner`——避免顶掉平台默认；
  `MEMORY.md` 2.21④ 的教训逐字）；
- 扫描任务：对 `schedule_cron` 非空的启用 pipeline，判断「上一分钟内到期」→ 提交 run；
- ⚠️ **补跑语义**：平台停机错过的档期**不补跑**（CI 的时间语义是「现在」——补跑一个
  昨天的构建通常没有意义；文档写明，不留幻想）。

### 2.9 D109　保留与清理：`CiHousekeepingTask`（专用调度器，照 M10/M13/M17）

- run/日志/旧修订的滚动删除：键 `nexora.cicd.run.retention-days`（**按建议默认 30**——待拍板 6）；
- 逐租户读各自配置（M13/M17 同款）；独立容错（只捕可预期的两类——`IllegalCatch` 纪律）。

### 2.10 D110　通知与事件（D10 的重估——**实现期前的修正：0 事件**）

- ⚠️⚠️ **重估结论（2026-10-13，按项目纪律修正原稿的「事件先行」）**：
  **v1 发 0 个领域事件**——「订阅方必须真实存在」是硬纪律（`06` 的同一条：
  发一个没人听的事件会固定一个没有需求的方向）；M20 的「构建失败通知」需求**不依赖事件**：
  - **既有形态实测**：M12/M13 的通知**都不是「订阅事件」**——是 `adapter/output/alert/` 的
    `NotificationAlertNotifier` **直接调** `NotificationFacade.sendByEvent(tenantId, eventCode, vars)`
    （工作流驱动收件人/模板/渠道；不抛异常返回 `EventSendResult`）；
  - → M14 同款：**run 失败时**在读线程内同步调 `sendByEvent("ci.run.failed", …)`——
    ⚠️ **零 M20 代码改动**（开通通知 = 在通知页配一个工作流——数据而非代码）；
- **M20 的两处「未核实」登记就地核销**（回写 `Nexora_Notification/00-scope.md`）：
  结论 = 「用 `sendByEvent` + eventCode 工作流」——**无需订阅通道，无需模板预置**（模板码由
  M20 的工作流配置承载，缺工作流时 `EventSendResult` 的「没有工作流」状态可查）；
- ⚠️ **事件将来仍可加**（若 M15 的「pipeline 完成后自动部署」需要「听」而不是「调」）——
  到时按「订阅方真实存在」的纪律再评估（**不预留、先登记**）。

### 2.11 D111　审计：Manual 触发写审计；**被拒步骤永远写审计**；秘密值永不进审计

- 照 M10 的 `CommandOrigin` 分级先例：Manual（用户）→ 审计；webhook/schedule → 不写审计
  （**待拍板 ①** 按建议默认：复用 `SCHEDULER`——不新增枚举）；
- ⚠️ 「配置变更」类动作（pipeline 保存/启停、秘密写入）**永远写审计**（与触发无关——
  这些是用户动作）；
- detail 只写 pipeline 名/修订号/步名/退出码——**不写命令原文、不写变量与秘密值**。

### 2.12 D112　`api` 最小面（M15/M16 的将来接口）

- `CiRunFacade.submit(tenantId, pipelineId, triggerSource, operator)` → `Optional<Long>`（runId）；
  复用 D101 整链（闸门/策略/审计全在）；签名里没有「跳过闸门」开关；
- `RunResultSnapshot(status, revisionNo, startedAt, finishedAt, failedStepName)`——
  自包含（只引 JDK 类型）；`@NamedInterface("api")`；**现在零调用方 → 声明守卫**
  （清单恰好 = {CiRunFacade, RunResultSnapshot}，红验证）。

### 2.13 D113　前端可见/不可见（红线）

- **可见**：pipeline（YAML 原文——它是租户自己的资产）/ run 状态与耗时 / 步骤名与日志
  （已脱敏）/ 变量与秘密的**键名** / runners（服务器投影）；
- **不可见**：秘密的任何值/密文/指纹（DTO 里**没有**这些字段）、webhook token 的现值
  （只回显「已生成」；轮换 = 新 token）、M10 凭据的任何形态。

---

## 三、与其它模块的边界（逐条）

| 方向 | 模块 | 内容 | 方式 |
|---|---|---|---|
| 本模块 → | **M10** | `ServerExecutionFacade`（执行）/ `ServerQueryFacade`（runners 投影 + pipelines/run 补 `runnerServerName`）/ **`CommandGateFacade`（危险命令判定——实现期新增的 api 门面，见 D102 修正）**；`nexoraSecretCipher` bean | api + 平台 bean（⚠️ M10 改动 = **一处纯加法**：api 加 `CommandGateFacade` + 实现 + 测试——见 D102 修正） |
| 本模块 → | **M04** | 配置键 | api |
| 本模块 → | **M03** | 权限点注册（**第 6 次四处注册**——开工前置）+ `IamQueryFacade`（操作者快照） | 设计期注册 |
| 本模块 → | **M20** | ⚠️ **v1 不调用**（D110 的结论）；将来接事件 | 将来 |
| 谁 → 本模块 | M15/M16（将来） | 经 `api`（D112） | v1 零调用方 |

### 3.1 ⚠️ 本模块**改动**已交付模块的地方（回写清单）

| # | 对象 | 改动 | 状态 |
|---|---|---|---|
| 1 | `Nexora_Resource/00-scope.md` §八-2 | 「门面同步/异步」评估**结论 = 不加异步**（D1）——勾销 | 设计期回写 |
| 2 | `Nexora_Notification/00-scope.md` 两处「未核实」 | 构建通知**重估结论**（D110 修正后 = `sendByEvent` 直调、非事件）——核销表见 `06` §四 | 设计期回写 |
| 3 | M05 `06-event-contract.md` 预测表 | ⚠️ **不适用**（0 事件 = 无订阅方 = 无预测项——`06` §四 逐字） | — |
| 4 | `IamPermissionCatalog` | 四处注册（开工前置——`05` 定稿后执行） | **开工前置** |

---

## 四、下一步

`02-domain-model.md`（聚合与状态机：`PipelineRun` 的五态 + 步骤进度的双向约束）→
`03-database-design.md`（`devops.ci_*` 五表 + 「真插一条」预实测）→ 其余六份。
⚠️ **E1/E2 实验**（命令通道 / YAML 安全面）在写 `03` 前跑——它们决定 `01` 里 D103/D104 的细节定型。
