# Nexora_CICD（M14）　09　测试计划

> 承接 `00`–`08` 的全部决策。编号沿用全仓共享池（实测占用：… M11 到 229、M12 到 550、
> M13 到 801、M17 到 **1050**）→ **本模块使用 1051–1350**。

---

## 一、⚠️ 本模块的测试重心：**不是 CRUD，是「执行链的闸门与步进 + 两个解析/转义面 + 无人触发的安全语义」**

| 重心 | 为什么 | 用例区间 |
|---|---|---|
| **① ⚠️⚠️ 执行链（唯一编排）** | ⚠️ **本模块独有**：触发 → 鉴权 → 闸门 → 落库 → 执行线程 → 步进 → 落日志 → 终态——判错的表现是「**跑错东西 / 该拒的跑了**」 | 1201–1240 |
| **② ⚠️⚠️ 命令闸门「CONFIRM 也拒」** | ⚠️ **实测（2026-10-13 读 M10 源码）**：门面路径的 `CONFIRM` **被视为已确认**（「按钮即确认」的假设）——而 M14 的触发**可能无人**（webhook）→ **预判是唯一闸门**（`01` D102 的实测补充） | 1201–1240 + 1313 段 |
| **③ ⚠️⚠️ 命令组装的注入面（POSIX 转义）** | E1a 实测：**未转义 = 注入成功**（`v; echo INJECTED` 真的被执行）——这不是理论风险 | 1076–1090 |
| **④ ⚠️⚠️ YAML 三层防护** | E2 实测的**静默扁平化**（`*c` → 字面 `"c"` 不报错）= 最危险的「不报错的错」；重复键与未知字段的默认行为也都是「不报错」侧 | 1051–1075 |
| **⑤ 日志：先脱敏后落库 + 三类失败文案** | 承重墙：**脱敏晚了 = 秘密已在库里**；失败原因（退出码 / 危险命令被拒 / 通道异常）的 meta 文案要与界面呈现对得上 | 1201–1240 |
| **⑥ webhook 无会话路径** | 平台唯一「没有身份」的入口：token 三段式 / **恒 202 不暴露原因** / 停用与软删即失效 | 1251–1260 |
| **⑦ 并发闸门（条件插入）+ 五态状态机 + 取消/重试的竞态** | 「同一 pipeline 至多 1 个活跃 run」靠**部分唯一索引的条件插入**；取消与启动可能同时发生 | 1241–1250 + 1106–1125 |
| **⑧ 快照可解释性** | `revisionNo` / 触发快照 / `retryOfRunId` 链——「这条 run 当时跑的是什么」必须可查 | 1181–1200 + 1201 段 |
| **⑨ 第 6 次权限四处注册** | 漏第 2 处 = 租户所有者**全 403 静默**；`TENANT_MEMBER` 恰好 12（11+1）要**逐行核对差集**（两次清单事故同型） | 1313–1330 |

> ⚠️ **重心 ①+②+③ 是评审重点**：其余模块没有「用户配置的脚本**在别人的机器上异步执行**」这一步，
> 也没有「触发**可能无人**、确认面**不存在**」这一步。

---

## 二、真实样本与实测事实

### 2.1 ✅ E2：YAML 解析实测（2026-10-13，真实依赖 `jackson-dataformat-yaml:3.1.5`）

四件事**全部实测**（`01` D103 逐字）：

| # | 实测 | 后果 |
|---|---|---|
| 1 | 类型标签**不被实例化**（映射层类型不匹配报错）——但**不是「拒绝一切 `!!`」** | 预检统一拒 `!!`（不从「解析器会拒」里找安全感） |
| 2 | **锚点/别名被静默扁平化**（`y: [*c, *c]` → `["c","c"]`，**不报错**）；`setMaxAliasesForCollections` 对本配置**无效果** | ⚠️ 危险面不是 billion laughs 而是**静默改写语义** → **必须原文预检** |
| 3 | 重复键**默认取后者**（不报错） | `allowDuplicateKeys(false)` **必须开**（实测可拒） |
| 4 | 未知字段**默认忽略** | `FAIL_ON_UNKNOWN_PROPERTIES` **必须开**（实测可拒） |

### 2.2 ✅ E1a：命令通道的脚本语义（本地 bash/sh 复刻 SSH exec，2026-10-13）

| # | 实测 | 落点 |
|---|---|---|
| 1 | 多行脚本 + `export` 前缀：bash 与 sh 均正确执行 | D104 成立 |
| 2 | POSIX 单引号转义对 `;`/单引号**正确**；⚠️ **未转义反例 = 注入真的成功** | 用例 1076–1090 钉死 |
| 3 | **rc = 末条命令**（`false; echo after` → rc=0） | 模板与文档要求 `set -e` / `&&`（**平台不代改写**） |
| 4 | 含**换行**的值：单引号能扛住，但**仍拒绝**（值对象层拒 `\n`/`\0`——安全侧的形状约束） | 值对象用例 |
| 5 | ⚠️ 容器命令输出的编码（2026-10-13 补测）：`bigdata-major` 的 `LANG=` 为空、locale=POSIX，但 `echo 中文测试` 的字节是**正确 UTF-8**（`e4 b8 ad …`）——命令字符串原样往返；e2e 断言中文字符串**可用**（仍建议输出断言优先 ASCII 以减少无关变量） | e2e 夹具 |

### 2.3 ⏳ 实现期的三件（各自验收方式）

| # | 事项 | 验收方式 |
|---|---|---|
| **E1b** | 真目标机全链（「零新增语义」） | **e2e**：一条 pipeline（`set -e` + 多行 + 中文 echo）在真实目标机跑通（§七） |
| **E3** | webhook 载荷 fixture | **不依赖真实 Gitea**（本机没有，`00` §七 已核）；用 Gitea/GitLab/GitHub 文档的**一手载荷形状**做解析 fixture（只读两个字段：事件头 + `ref`）；用例覆盖「字段缺失/形状不符 → 不匹配但不炸」 |
| **E4** | 日志脱敏（只做**原值**替换，**不做** base64 等变体） | 用例：注入值出现在输出 → `***`；变体（base64）**不在承诺内**（如实登记——误报 vs 漏报的权衡写进 `08`） |
| **E5** | 取消语义（步骤跑完才停） | 用例：**替身在 execute 里阻塞**（CountDownLatch）→ 主线程 cancel → 释放 → 断言「当前步跑完、后续 SKIPPED、终态 CANCELLED」——**文案与行为一致**（D106 不假装能杀掉） |

### 2.4 集成测试的前置

- 照惯例带 `-Dnexora.test.datasource=local`；
- ⚠️⚠️ **执行目标机 = `ServerExecutionFacade` 的测试替身**（不是真 SSH）：真通道（SSH 传输本身）的
  正确性是 **M10 已交付并已测**的范围（M10 `09` 的假 SSH 服务器）；M14 要测的是
  「**调用门面时传了什么 + 拿到结果后做了什么**」——替身可以脚本化退出码 / 502 / 504 / 大输出 / 阻塞
  （取消用例需要它），这正是「注入依赖 → 断言调用方收到什么」的落点；
- ⚠️ **替身注册方式**：测试配置里替换 `ServerExecutionFacade` bean（照 `ProjectVisibilityFacadeIntegrationTest`
  的 `@MockitoBean` 手法）；**`CommandPolicy` 与 `SecretCipher` 用真 bean**（`nexoraCommandPolicy` /
  `nexoraSecretCipher`——策略与加密不桩，它们是被测语义的一部分）；
- ⚠️ **执行线程是异步的** → 集成测试**轮询等终态**（带超时上限；失败时打印当前状态与日志段——
  不准 `sleep` 猜固定时长）；每个用例用**独立 pipeline**（避免并发闸门互相干扰）；
- **e2e 的真实目标机（现成资源，不新建基础设施）**：`bigdata-major` 容器**已运行 sshd**
  （22 → 宿主 `127.0.0.1:2222`，`PermitRootLogin yes`，`/root/.ssh/authorized_keys` 已存在）
  ——⚠️ **用它之前先与用户确认**「为 M14 生成一对专用测试密钥并把公钥追加进容器」这个动作
  （改动用户的既有环境，不先斩后奏）；⚠️ 不拉镜像、不起新容器。

---

## 三、单元测试（用例 1051–1180）

### 3.1 ⚠️⚠️ `PipelineYamlParser`：三层防护 + 误拒边界（用例 1051–1075）⭐

| # | 用例组 | 期望 |
|---|---|---|
| 1051–1058 | **正例**：单 stage 单 step / 多 stage 多 step / `timeoutSeconds` 可选 / step 名与 stage 名自由 / 注释与空行 / 多行 `run`（`|` 折叠）/ 路径里的冒号（`run: ./a:b`）| ✅ 全部解析成功 |
| 1059–1064 | **原文预检**（① 层）：`key: *anchor` / `[*a, *b]` / `- *anchor` / `defaults: &default …` / `!!str x` / `!!java.util.Properties` | ❌ 400 `CI_YAML_FORBIDDEN_SYNTAX`（带行号与命中的 token） |
| 1065–1068 | ⚠️ **误拒边界（已登记的代价）**：`run: ls *.txt`（`*` 后非字母 → **放行**）/ `make && make install`（**放行**）/ ⚠️ `a&&b` 与 URL 里的 `&b=2`（按 `&[A-Za-z_]` 会**拒**——hit 代价，用例**钉住行为**）/ `echo '**'`（放行） | 按实测矩阵钉死（不假装没有代价） |
| 1069–1070 | ⚠️ `!custom` 单标签（E2 **未测**）——实现期补一条实测后**按结果定型**（预检拒 或 映射层拒，二者其一钉住） | 定型后钉 |
| 1071–1072 | **重复键**（② 层）：`stages` 出现两次 → 拒（`Duplicate Object property`）；嵌套对象重复键同样拒 | ❌ |
| 1073–1074 | **未知字段**（③ 层）：顶层未知键 / step 里的未知键（如 `image:`——Woodpecker 风格的误抄会撞在这里） | ❌ |
| 1075 | 错误信息**带行/列**（`line: N, column: M`）——照 E2 实测的原始报错（不加工） | ✅ 含位置 |

### 3.2 ⚠️⚠️ `CommandAssembler`：转义与注入面（用例 1076–1090）⭐

| # | 用例组 | 期望 |
|---|---|---|
| 1076–1079 | `export NX_VAR_<KEY>=…` / `NX_SECRET_<KEY>=…` 前缀形状 + 顺序（变量在前、秘密在后——定型）；多步共用一份前缀 | ✅ 精确字符串断言 |
| 1080–1084 | **转义矩阵**：值含 `;` / 单引号 / `$` / 反引号 / 双引号 / 空格——全部经 POSIX 单引号转义后**原样进环境** | ✅ |
| 1085–1086 | ⚠️ **反例（E1a 的注入成功复现）**：**故意不转义**的值 → 断言「注入会成功」的机制演示（防「以为转义是可选」）；生产路径的同一输入 → 注入**不成立** | 两个对照 |
| 1087–1088 | 值含 `\n` / `\0` → **值对象层就拒**（组装器收不到）| ❌（构造失败） |
| 1089–1090 | 多行脚本原文 + 前缀 → 拼接结果精确断言（`;` 连接、换行保留） | ✅ |

### 3.3 值对象（用例 1091–1105）

`RepositoryName` / `PipelineName`（租户/仓库内唯一是库层责任——值对象只管形状）；
`BranchName`（禁空白与 `~^:?*[`）；`RepoUrl`（**只接受 `https://`**、不含空白）；
`VariableKey` / `SecretKey`（`[A-Z][A-Z0-9_]{0,63}`——小写起手/连字符/超 64 全拒）；
`VariableValue`（≤4KB、拒 `\n`/`\0`）；`CronExpression`（5 段形状）；`WebhookToken`（生成形状 + 只存哈希的**类型事实**：没有明文 token 字段）。

### 3.4 `PipelineRun` 状态机（用例 1106–1125）

| # | 用例组 | 期望 |
|---|---|---|
| 1106–1110 | 合法转换五条（`02` §4.2 的表逐条） | ✅ |
| 1111–1115 | 非法转换：终态 → 任何 / `PENDING → SUCCEEDED`（跳态）/ `RUNNING → RUNNING`（**自转换**） | ❌ 显式拒（`RUN_ALREADY_FINISHED` 等） |
| 1116–1118 | **双向形状**：五态各自的 `startedAt/finishedAt/failedStepName` 必有/必空矩阵（`02` §4.3 逐格） | ✅ 逐格断言 |
| 1119–1121 | 取消位：`requestCancel` 幂等（重复调 → 仍 true 不炸）；`PENDING → CANCELLED` 允许；终态取消 → 拒 | ✅ |
| 1122–1125 | 快照字段：`pipelineNameSnapshot` 不随改名变；`retryOfRunId` 链（重试的 run 指向原 run） | ✅ |

### 3.5 聚合不变式（用例 1126–1145）

`GitRepository`：`https` 强约束、停用不冻结编辑、`rotateWebhookToken` 换哈希（旧值失配）；
`CiPipeline`：至少一个 stage / 每 stage 至少一个 step / **step 名 pipeline 内唯一** / `run` 非空 ≤8KB /
`runnerServerId > 0` / **triggers 至少一种** / 保存 → `revisionNo` 只在一处自增（连续两次保存 = 1→2→3）；
`CiVariable` / `CiSecret`：作用域二选一、**同键两形态拒绝**（`KEY_CONFLICT`——双向：先建变量后建秘密、反过来）。

### 3.6 `CiSettings`（用例 1146–1155）

四个键的缺省/夹取（`step.timeout-seconds` 硬上界 600）；非法值（0/负/超大）→ 缺省 + WARN；
M04 不可用 → 缺省 + WARN（**触发与执行绝不因此失败**）；`retention-days` 默认 30（待拍板 6 的建议默认）。

### 3.7 webhook 匹配（纯函数部分——用例 1156–1180）

抽成可直测的判定（事件名 + 分支）：命中/未命中矩阵（events 含/不含、branches 空=全部/精确匹配/
不匹配、`ref` 缺失、`refs/heads/` 前缀解析）；⚠️ `triggers.webhook` 缺失（只有 manual）→ 恒不命中。

---

## 四、集成测试（用例 1181–1300）

### 4.1 库层形状（用例 1181–1200）—— V1400 的 39 项转永久

按 `03` §三 的账逐条转（合法插入 / 非法对应约束名）；**迁移真的跑过**（`flyway_schema_history` 的
`V1400 success=true`——不是「Flyway 报成功」）；⚠️ **并发闸门部分唯一索引**：先插一条 `RUNNING`，
再插第二条同 pipeline 的 `PENDING` → 被 `uk_ci_run_active` 拒（**影响 0 行的条件插入**的正例）；
软删释放索引（部分索引 `WHERE status IN (...)` 与软删的交互逐条）；`ci_run_log (run_id, seq)` 唯一。

### 4.2 ⭐⭐ 执行链（用例 1201–1240）—— **门面替身 + 轮询终态**

| # | 用例组 | 期望 |
|---|---|---|
| 1201–1204 | **正常链**：触发 → 202 `{runId}` → PENDING 落库 → 替身收到**精确的命令文本**（前缀 + 脚本原文）/超时/operator/origin 参数 → 全部步 success → SUCCEEDED + `startedAt/finishedAt` | ✅ 参数精确断言 |
| 1205–1208 | **fail-fast**：第 2 步 rc≠0 → 该步 FAILED、**第 3 步 SKIPPED（没有段）**、run FAILED、`failedStepName` = 第 2 步 | ✅ |
| 1209–1211 | ⚠️ **闸门 CONFIRM 也拒**：命令命中 `nexoraCommandPolicy` 的 CONFIRM 规则 → **步骤 FAILED 且 `verify never` 调门面** + meta 文案含规则 id（`01` D102 的实测补充——预判是唯一闸门） | ✅ |
| 1212 | ⚠️ **门面内判兜底**：替身**抛 403**（模拟门面侧 DENY——第二层）→ 步骤按「被拒」呈现（不是普通 502） | ✅ |
| 1213–1215 | 通道异常分类：替身抛 502 / 504 / 返回 `Optional.empty()`（服务器不存在）→ 该步 FAILED + 三种 failureKind 文案；**run 无审计**（触发时已有）/ 被拒步骤**永远写审计** | ✅ |
| 1216–1219 | ⚠️ **脱敏（写侧）**：秘密值出现在替身输出 → 库里的段是 `***`（**直查库断言**，不只看 API）；变量（明文）**不脱敏**（对照）；meta 三类失败文案与 `07` §6.4 对账 | ✅ |
| 1220–1223 | **日志分段**：每步三条（STARTED/OUTPUT/FINISHED）+ `RUN_META`；大输出（>256KB）切段 + `truncated=true`；`seq` 连续唯一 | ✅ |
| 1224–1227 | **取消（E5 的落点）**：替身阻塞中 cancel → 置位；释放后：当前步跑完、后续 SKIPPED、终态 CANCELLED、`finishedAt` 非空；`PENDING` 时 cancel → 直接 CANCELLED（未启动） | ✅ |
| 1228–1230 | **重试**：终态 retry → 新 run（202）+ `retryOfRunId` 指向原 run + **从头跑**（替身收到第一步）；重试**不是**从失败点 | ✅ |
| 1231–1234 | **快照**：触发后改 pipeline（revisionNo+1）→ **旧 run 的 revisionNo 不变**、新 run 用新修订；改名后旧 run 的 `pipelineNameSnapshot` 不变 | ✅ |
| 1235–1237 | **暂停的调度**：计划触发的扫描（到期的 cron 命中 → 提交；不补跑——错过的档期**不提交**） | ✅ |
| 1238–1240 | **保留期清理**：超期 run + 日志段被清、未超期不动；逐租户独立（一个租户的配置不影响另一个）；`epoch` 算术判界 | ✅ |

### 4.3 并发闸门与竞态（用例 1241–1250）

同 pipeline 第二次触发（PENDING 或 RUNNING 在）→ 409 `CI_RUN_ALREADY_RUNNING`（带在跑 run id）；
终态后可再触发；**取消与启动的竞态**：`PENDING → RUNNING` 的条件更新（`WHERE status='PENDING'`）
与 cancel 同时发生——**恰好一方成功**（两种交错顺序各一个用例）；`max-concurrent-per-tenant`（若 03 定型为需要）。

### 4.4 webhook 无会话路径（用例 1251–1260）

token 正确 + 事件命中 → 202 `{triggered: true, runIds}`；未命中 → 202 `{triggered: false}`（**不含原因**）；
token 错 → 401（不带更多信息）；轮换后旧 token → 401；仓库停用/软删 → **静默 202 `triggered: false`**；
**无会话也能建立 `triggeredBy="webhook:<repoId>"` 快照**；E3 的三 provider fixture 各一条；
⚠️ **不在响应里泄露「有哪个 pipeline / 哪个条件不匹配」**（断言响应体形状恰好两字段）。

### 4.5 API 状态码与 19 错误码（用例 1261–1285）

**19 个码**（`02` §七 的 17 行——两行各含两个码；实现期校正）逐一触发路径 + 状态码映射（`04` §3.5 的表）；**428 全查**（`04` §一 校正后的 **11 处**：
有正文走 body、无正文走 query——#5/#16 的 query 形状单测）；**cancel 不要 confirmed**（正例）；
202 三处（触发/重试/webhook）；乐观锁 409；**响应永不含**：`webhookTokenHash` / 秘密任何值 /
命令原文外的执行细节（序列化断言：响应体不含这些键名）。

### 4.6 租户隔离与越权（用例 1286–1292）

跨租户：仓库 / pipeline / run / 日志段 / 秘密 全部 **404**（不泄露存在性）；请求体/参数夹带
`tenantId` 被忽略；`runnerServerId` 用**别人租户的服务器** → 404 `CI_RUNNER_SERVER_NOT_FOUND`
（执行前每次校验归属——02 §3.1）；无 `ci:*` 权限 → 403。

### 4.7 M10 降级（用例 1293–1297）

runners 页：M10 不可用（门面/查询 facade 替身抛）→ **200 + `degradations`**（照 M13/M17 口径）；
pipelines/run 的 `runnerServerName` 补齐失败 → `null` + `degradations`（**不 500**）；
`/ci/limits` 在 M04 不可用时 → 缺省值 + WARN。

### 4.8 通知（用例 1298–1300）

run **FAILED** → 替身收到 `sendByEvent("ci.run.failed", …)` 的**变量精确断言**
（pipelineName/repositoryName/runId/failedStepName/failedAt；⚠️ **不含命令原文与日志内容**）；
SUCCEEDED/CANCELLED **不发**；M20 不可用（`ObjectProvider` 空）→ 跳过 + WARN（不影响 run 终态）。

---

## 五、架构测试（用例 1301–1312）

领域层不依赖 Spring/适配器；`api` 包 `@NamedInterface("api")` 且**声明面恰好** =
{`CiRunFacade`, `RunResultSnapshot`}（**且验证守卫会红**——零调用方的声明守卫）；
**没有 `events` 包**（`06` 的 0 事件——断言不存在，不是「空包」）；
`PipelineRevision` / `RunLogSegment` 仓储**无 update/delete 方法**（append-only 断言）；
控制器不调控制器；服务类 ≤500 行（checkstyle）；`NexoraModulithTest` 跨模块只经 api。

---

## 六、守卫测试（用例 1313–1330）—— 回报最高的一组

| # | 断言 | 落点 |
|---|---|---|
| 1313 | `ci:*` 权限点**恰好 5 个** | `IamPermissionCatalogTest` |
| 1314 | `high_risk` 恰好 4 个（view 之外的全部） | 集合相等 |
| 1315 | ⚠️ `TENANT_MEMBER` 恰好 **12 个**（11+1）全集 + 对 5 个 `ci:` 点**逐点断言**（view ✅ / 其余 ❌） | 全集守卫 + 逐点 |
| 1316 | `PLATFORM_ADMIN` 持有全部已注册 `ci:*`；（通用守卫） | 已有守卫确认覆盖 |
| 1317 | `ORG_*` 一条 `ci:*` 都没有（④ 处清单） | ④ 处清单守卫 |
| 1318 | 不存在四段的 `ci:*` | 命名约束 |
| 1319 | 错误码**恰好 19 个** + HTTP 码与 `04` §3.5 逐条一致 | 清单漂移 |
| 1320 | `CiConfigKeys` **恰好 4 个键**、前缀正确 | 清单守卫 |
| 1321 | 审计动作集合恰好 N 个（`ci.repository.*` / `ci.pipeline.*` / `ci.run.triggered` / `ci.secret.*` / 被拒步骤——N 由实现期对账定） | 清单守卫 |
| 1322 | 前端 `MODULE_PREFIXES` 含 `CI_` + `BACKEND_ENUMS` 含 `CiErrorCode` | `error-message-parity` |
| 1323 | ⚠️ **红验证**：临时把 `ci:run:trigger` 塞进成员清单 → 1315 **必须变红** → 复原 | 纪律 |
| 1324 | 前端 navItems **恰好 6 项**（`module.test.ts`） | M12 教训的守卫化 |
| 1325 | ⚠️ **TD-15 上提后**：`code-editor-single-home.test.ts`（`select-none`+`font-mono` 同行 / `spellCheck` 只允许共享层）+ **红验证** | `07` §12.4 |
| 1326–1330 | （预留：实现期发现的清单类守卫） | — |

### 6.1 ✅ 已落地：`CiEnumConsistencyTest`（21 项，2026-10-30）

**测试类不抄库层字面量，而是从迁移文件里解析出来比对。** 抄一份副本只能证明「我抄得对」。

> 与 §四 4.1 的关系：4.1 是「真插一条」的**集成**验证（证明库层真的这样判，需要数据库）；
> 本节是**不依赖数据库的静态守卫**（证明领域层与库层同源，`mvn test` 就跑）。
> 两者互补：4.1 抓「DDL 写错了」，本节抓「改了一边没改另一边」。

| # | 用例 | 守的约束 |
|---|---|---|
| 1 | 仓库提供商与库层一致 | `ck_ci_repository_kind` + DTO 的未知值 → 400 |
| 2 | 触发来源与库层一致 | `ck_ci_run_trigger`；**触发配置三态 == 四值 − RETRY** |
| 3 | 运行状态与库层一致 | `ck_ci_run_status` + `isActive` 集合 **== `uk_ci_run_active` 的谓词** |
| 4 | 日志种类与库层一致 | `ck_ci_run_log_kind` + `requiresStepName` == `STEP_` 族 |
| 5 | **★★ 运行状态形状与库层一致** | `ck_ci_run_status_shape` 五态 × 8 组合穷举 |
| 6 | **★ 密文前缀与密钥格式一致** | `ck_ci_secret_prefix`（V1003 教训的本地对照） |
| 7 | 键形状与库层一致 | `ck_ci_variable_key_shape` == `ck_ci_secret_key_shape` + 错误码方向 |
| 8 | 变量值与库层一致 | `ck_ci_variable_value_shape`（拒换行/NUL、≤4 KB 字节） |
| 9 | 秘密值与变量值同源 | redact 是设计差异；形状判定逐探针一致 |
| 10 | 仓库地址与库层一致 | `ck_ci_repository_url_shape`（https、无空白、≤512） |
| 11 | 名称与分支与库层一致 | 三个 `*_not_blank` + `ck_ci_repository_name_length` |
| 12 | checkout 密钥键名与库层一致 | `ck_ci_repository_secret_key_shape`（可空 + 空白归一） |
| 13 | webhook 令牌与库层一致 | `ck_ci_repository_token_shape` + token **全局**唯一索引 |
| 14 | yaml 大小与库层一致 | `ck_ci_pipeline_yaml_size` / 两个 `*_yaml_not_blank` |
| 15 | 解析快照与触发配置是对象 | `ck_ci_pipeline_parsed_object` / `_triggers_object` + cron 裸字符串 |
| 16 | 修订号与标识为正 | 两个 `revision_no >= 1` + repo / runner 正数 |
| 17 | 运行快照与触发者长度 | 四个 `*_positive` + 三处列宽 64/128/128 |
| 18 | 日志段与库层一致 | `seq >= 1` / `run_id > 0` / `payload` 非空 + step_name 双向形状 |
| 19 | 版本号非负 | 五处 `>= 0`；rotation 只有轮换会 +1 |
| 20 | 作用域与库层一致 | 两个 `*_scope_positive` + **`COALESCE(pipeline_id, 0)` 表达式索引** |
| 21 | 租户正数与领域层一致 | 七处 `tenant_id > 0` |

#### ★★ 用例 5 是这组里最值钱的一条

`ck_ci_run_status_shape` 是本模块唯一一条**跨三列的条件约束**：`started_at` /
`finished_at` / `failed_step_name` 的「必有 / 必空」按 `status` 分成五条分支。

漂移的后果**不是报错**——少一条 `IS NULL` 会让「成功的 run 带着失败步名」这种矛盾行
能写进去，而界面照常渲染、告警照常发。用例 5 的做法：

1. 把五条分支解析成 `Clause(required, forbidden)`；
2. 穷举 `2^3 = 8` 种组合，断言每种状态放行的组合数**恰好是 `2^可选列数`**
   （PENDING/RUNNING/SUCCEEDED/FAILED 各 1 种，**CANCELLED 2 种**）；
3. 走**真实状态机**（不是 `restore`——`restore` 不校验形状）把 run 驱到每个状态，
   断言产出的非空列落在放行集合里；
4. CANCELLED 的**两条路径**分别验证：`PENDING → CANCELLED`（只有 `finished_at`）与
   `RUNNING → CANCELLED`（`started_at` + `finished_at`）——库层的 `started_at` 可空
   正是为前者留的。

> ⚠️ 写这条时踩到一个事实错误：我一开始以为 `PENDING → CANCELLED` 是「两个时间都没有」，
> 但 `markCancelled` 会置 `finishedAt`，库层也要求 `finished_at IS NOT NULL`。
> **「可空」的是 `started_at`，不是 `finished_at`** —— 这正是穷举断言能抓住的东西。

#### ★ 用例 3 的交叉断言：`isActive()` 必须与并发闸门同谓词

`uk_ci_run_active` 是「同一 pipeline 至多一个活跃 run」的**库层**闸门，
而 `isActive()` 是**应用层**的同一概念。两者分叉 = 闸门漏或误拒。
用例 3 因此把索引的 `WHERE status IN (...)` 解析出来，与 `isActive()` 的集合**直接比较**。

#### ★ 用例 15：`CronExpression` 的 `@JsonValue` 是刻意的

单值 record 默认序列化成 `{"value": ...}`，进 `triggers` jsonb 会变成
`{"schedule":{"cron":{"value":"0 2 * * *"}}}`——而 `04` §3.1 的目标形状是裸字符串。
去掉 `@JsonValue` **不会编译报错**，只会让前端与 `TriggerService` 读不到 cron。
用例 15 因此同时断言序列化形状与**读回相等**（`@JsonCreator` 配对）。

#### ⚠️ 三处「库层管不了」——如实登记，不编假守卫

| 事 | 为什么库层管不了 | 落点 |
|---|---|---|
| `RUN_META` 必空步骤名 / `STEP_*` 必填 | `step_name` 只是可空 `varchar(128)`，**没有 CHECK** | `RunLogKind#requiresStepName` + `RunLogSegment` 构造器（**单侧守卫**，用例 18 穷举 4 kind × 3 形态） |
| 同键的 variable 与 secret 不能并存 | 跨两张表 | 应用层 `CI_SECRET_KEY_CONFLICT`（§四 4.5） |
| 五个聚合不校验 `tenantId` | 它来自租户上下文、请求体里没有它，因此 `0` 不可达 | 库层 `tenant_id > 0` 是兜底；只有两个 append-only 记录（`PipelineRevision` / `RunLogSegment`）在领域层校验（用例 21） |

#### ⚠️ 刻意不对称：领域层更严（方向安全）

- `ck_ci_variable_value_shape` 的 `btrim` **只去空格**，因此 `"\t"` 库层放行、
  领域层（`isBlank`）拒绝 → **400 而非 500**。用例 8 用一条显式断言钉住这个方向，
  并用「领域层接受 ⇒ 库层接受」的子集关系覆盖其余探针。
- `RepoUrl` 用 `Character.isWhitespace`（含 Unicode 空白）而库层 `\s` 只含 ASCII——
  同样是领域层更严。
- `char_length` 数字符、Java `length()` 数 UTF-16 单元：含 emoji 时领域层更严。

#### 变异验证：18 次，18 红

| # | 变异 | 红 |
|---|---|---|
| 1 | `RunStatus.isActive` 去掉 `RUNNING` | 1 |
| 2 | `RunStatus.isTerminal` 去掉 `CANCELLED` | 1 |
| 3 | `RunLogKind.requiresStepName` 放过 `STEP_FINISHED` | 2 |
| 4 | `CiShapes` 配置值上限 4096→2048 | 1 |
| 5 | `CiShapes` 键正则 `{0,63}`→`{0,62}` | 1 |
| 6 | `RepoUrl` 上限 512→500 | 1 |
| 7 | `BranchName` 不再拒绝 `[` | 1 |
| 8 | checkout 键名允许小写开头 | 1 |
| 9 | webhook 哈希改大写十六进制 | 1 |
| 10 | `CiPipeline` YAML 上限 65536→32768 | 1 |
| 11 | `CronExpression` 去掉 `@JsonValue` | 1 |
| 12 | `PipelineRun` 快照上限 64→32 | 1 |
| 13 | `RunLogSegment` 放过 `RUN_META` 带步骤名 | 1 |
| 14 | `CiVariable` 作用域放行 `0` | 1 |
| 15 | 迁移：`PENDING` 分支 `started_at IS NULL`→`IS NOT NULL` | 1 |
| 16 | 迁移：密文前缀 `[0-9]+`→`[0-9]*` | 1 |
| 17 | 迁移：并发闸门谓词加上 `CANCELLED` | 1 |
| 18 | 迁移：日志种类删掉 `STEP_FINISHED` | 1 |

> 迁移变异必须**字节级还原**（`cp` 备份 → 跑 → `cp` 回），否则 Flyway 报
> `checksum mismatch`。每轮结束用 `git diff --stat -- src/main` 核验为空。

#### ⚠️ 首轮 16/18：两处假绿暴露了探针缺口（本节最该记住的部分）

| 变异 | 首轮 | 为什么没红 | 修法 |
|---|---|---|---|
| 8 checkout 键名允许小写开头 | **0 红** | 探针 `"git_token"` **整串**都含小写，把首字符规则从 `[A-Z]` 放宽到 `[A-Za-z]` 也过不了——测不出这条规则 | 补 `"aTOKEN"`（首字符小写、其余合法） |
| 10 `CiPipeline` YAML 上限 65536→32768 | **0 红** | 只测了「超限被拒」；恰好 65536 的接受侧没测，而边界用例用的是 `PipelineRevision`（**另一个** 65536 常量） | 补 `填充到(limit)` 必须被接受 |

修好后两者各 1 红（`checkout密钥键名与库层一致` / `yaml大小与库层一致`）。

> **判据：探针必须打在「这条规则」上，而不是「这条规则的邻近现象」上。**
> `"git_token"` 违反的是「只能含大写/数字/下划线」，不是「首字符必须大写」——
> 用它测首字符规则，两条规则会互相掩护。
> 这与 M10 变异 9（`HostAddress` 只测超限、没测恰好等于上限）是**同一族**：
> **边界的接受侧不测，收窄永远全绿。**

> ⚠️ 另有一条运维教训：`re.subn` 会替换**全部**匹配（`V1400` 的注释里也写着
> `'^v[0-9]+:'`，一并被改）；且**前台超时/被杀会留下未还原的变异文件**
> （本轮就被 900s 超时杀了一次，`CiShapes` 与 `V1400` 各留一处变异）。
> 批量变异一律**后台跑**，结束必查 `git diff --stat -- src/main`。

#### 解析陷阱（与 M05 / M13 / M10 同一族）

| 陷阱 | 本模块的落点 | 解法 |
|---|---|---|
| 同一约束定义多次 | 本模块**没有** | 仍统一走「取最后一次」 |
| 约束名**前缀重叠** | `ck_ci_run_status` 是 `ck_ci_run_status_shape` 的前缀 | 词边界 `CONSTRAINT\s+<name>\b` |
| `DROP` / `COMMENT ON` 干扰 | 本模块**没有** | 仍统一排除 |
| 索引谓词与枚举分叉 | `uk_ci_run_active` | 解析 `WHERE ... IN (...)` 直接比集合 |

> ⚠️ `ck_ci_run_status` / `ck_ci_run_status_shape` 这一对**必然踩前缀重叠**：
> `_shape` 后缀族是这个陷阱的高发区。

---

## 七、前端测试（用例 1331–1345 + e2e）

- `module.test.ts`：navItems 恰好 6 项 / `order: 150` / 三处与后端一致；
- `ci-display.test.ts`：五态中文映射 / `formatDuration`（含进行中）/ 相对时间 / `describePipelineTriggers`；
- `ci-error-messages`：`describeCiError` 回落后端 message（设计内）；关键映射逐条；
- 组件用例：触发弹窗（409 `ALREADY_RUNNING` 文案）/ 日志流四 kind 渲染（**只经文本节点**）/
  **自动滚动的「底部才跟随」**（jsdom 里模拟 scrollTop）/ TokenRevealDialog（关闭即不再有入口）；
- ⚠️ **e2e（真实浏览器 + 真实目标机——本模块最重的验证）**：
  1. **从侧栏进入 6 个页面**（不是直接跳 URL）；
  2. 建仓库（**token 一次性回显**出现）→ 建 pipeline（YAML 模板）→ **保存 → revisionNo=2**（编 YAML 再存）；
  3. **触发 → 202 → 自动跳运行详情 → 步骤日志出现**（E1b：`set -e` + 多行 + 中文 echo 的真目标机执行）；
  4. 日志轮询**出现新段**（活跃 run 的 `afterSeq` 增量）；失败运行呈现「失败于步骤 X」；
  5. 变量/秘密页的写路径（秘密**新建后列表无值**）。

---

## 八、⚠️ 本模块**不做**的测试（如实登记，不冒充已覆盖）

| # | 不做的事 | 理由 |
|---|---|---|
| 1 | **真 SSH 传输层的行为**（连接/超时/主机密钥） | **属于 M10 的测试面**（假 SSH 服务器已在 M10 测过）——M14 经门面调用，**零新增通道语义**；E1b 用一条 e2e 验「零新增」即可 |
| 2 | 容器隔离 / 并行 job / matrix / DAG | **功能不存在**（D2/D4）——不测不存在的东西 |
| 3 | webhook **重放防护** | v1 **无**（`08`/`02` §九-5 登记）——不写「以为拦住了」的假用例 |
| 4 | 单步 >600s | 门面硬约束（D1）——登记；不拖超时的测试 |
| 5 | 秘密的**编码变体**脱敏（base64 等） | **设计内不做**（D105）；用例只钉「原值替换」与「变体不在承诺内」的事实 |
| 6 | 取消**真的中止**进行中的步骤 | **做不到**（D106）——用例钉的是「请求的语义」（步骤跑完才停），不是「杀掉」 |
| 7 | YAML 编辑器的语法高亮 / 未保存校验 | 第二阶段增强（`07` §4.2 登记） |
| 8 | 多实例并发调度 | 第一阶段**单实例**（前提，不是缺口——M10/M13 同款登记） |

---

## 九、⚠️ 本模块已知的「坑」（**逐条，供实现时对照**）

1. ⚠️⚠️ **`ServerExecutionFacade` 路径的 `CONFIRM` 是放行的**（「按钮即确认」）——
   M14 的预判是**唯一闸门**；代码 review 见到「直接调 `ServerExecutionFacade`、没有先过
   `CommandGateFacade`」= **安全缺陷**（判定经 M10 的 api 门面——`01` D102 的实现期修正）；
2. ⚠️ **门面的失败一律抛异常、`Optional.empty` = 服务器不存在**——别把 empty 当成功；
   执行前**每次**校验 runner 归属与存在（`CI_RUNNER_SERVER_NOT_FOUND`）；
3. ⚠️ **YAML 的默认行为全在「不报错」侧**（重复键取后者 / 未知字段忽略 / 别名静默扁平化）——
   `allowDuplicateKeys(false)` 与 `FAIL_ON_UNKNOWN_PROPERTIES` **必须显式开**；
4. ⚠️ **E1a：rc = 末条命令**——模板与文档要求 `set -e` / `&&`；**平台不改写用户的脚本**
   （「执行的就是校验的」）；
5. ⚠️ **脱敏在写侧**（先脱敏后落库）——仓储不负责脱敏；直查库的用例是**唯一**能证明顺序的方式；
6. ⚠️ **`insertWithPk`**（M17 教训的默认继承：Auto 主键的显式值会被普通 `insert` 忽略）；
7. ⚠️ **并发闸门是条件插入**（影响 0 行 = 被抢先 → 409）——不是「先查后插」（那有竞态）；
8. ⚠️ **`COALESCE(pipeline_id, 0)` 表达式索引**（作用域键唯一——NULL 去重失效的既有坑）；
9. ⚠️ **保留期清理用 `epoch` 算术**（不用 `extract(...)`——会话时区）；
10. ⚠️ **`TaskStop` 只杀 shell 不杀 java**（2.20——执行线程池的测试收尾别留残留进程锁 fat jar）；
11. ⚠️ **M03 清单编辑**：逐行核对差集（两次清单事故同型）——四处注册对着 §六 的断言写；
12. ⚠️ **前端 `fetch` 的路径只有一处前缀**（`api-client` 的 `/api/v1`）——再拼会全 404 且不报错；
13. ⚠️ **YAML 求值顺序（实现期探针实测，2026-10-13）**：带类型读取时，构造器不变式
    （`ValueInstantiationException`，cause = IAE）**可能先于**重复键检测触发——「同一份 YAML
    同时犯语法与语义两类错时报哪个」**取决于求值顺序**（实测：空 `steps: []` + 重复键 → 先报
    不变式）。用例的输入**只保留一处违规**；`01` D103 的「三层防护」是三张**独立**的网，
    不是「按①→②→③依次报」的流水线。
14. ⚠️⚠️ **异步任务不能抢在事务提交前投递**（编排集成测试实测，2026-10-14；本批最重要的发现）：
    `submit` 是 `@Transactional`，若在方法体里直接 `executor.execute(...)`，工作线程可能在
    **提交之前**就跑到条件更新 `WHERE status='PENDING'`——那一行对它的快照**尚不可见**
    （PG 对「未提交 INSERT 的行」返回 **0 行且不阻塞**，不是「等锁」）→ 更新 0 行 → 执行链按
    「已被取消/被抢先」**静默退出** → **run 永远停在 PENDING**（触发返回 202 但永不执行）。
    实测指纹：冷池的首个 run 成功（线程创建 ~10ms，提交先到）、**热池的后续 run 全部卡死**
    （`ci-run-*` 线程空转、零日志段、run 非终态）。修法 = 注册 `afterCommit` 回调再投递。
    ⚠️ 反例守卫：`CicdOrchestrationIntegrationTest`（16 例）在修复前红 12 例——**这类竞态
    单测永远看不见**（它要「真的提交」与「真的另起线程」两件事同时发生）。
15. ⚠️ **执行线程没有租户上下文**（2026-10-13 实测）：`TenantContext` 只由 HTTP 拦截器绑定，
    而执行链里的审计（**危险命令被拒**——`CiWriteSupport.audit` → `CommandSupport.audit`）
    跑在专用线程池上 → 落到「未解析租户」（`tenant_id=0`）→ **租户审计检索看不到这个安全事件**。
    修法 = 投递任务时绑定 + `finally` 清理（线程池复用，不清理会让下一个任务顶着别人的租户跑）。
16. ⚠️⚠️ **撞唯一索引之后的诊断查询必须走独立事务**（2026-10-14 实测）：PG 在唯一冲突后把
    **当前事务标记为中止**，同一事务里的任何后续语句都报 `25P02`（`current transaction is aborted`）
    → 本该是「409 + 在跑 run 的 id」的闸门文案变成 **500**。⚠️ 更隐蔽的一半：`scanSchedules` /
    `handleWebhook` 若**整个循环共用一个事务**，第一条被闸门拒的 pipeline 就把中止事务传染给
    后续每一条（「逐条静默跳过」名存实亡，异常还会逃出方法）。修法 = 诊断查询 `REQUIRES_NEW`；
    **循环方法不加 `@Transactional`**（逐条各自成事务——这才是「逐条隔离」的实现）。
17. ⚠️ **查询型二次确认的 `confirmed` 必须声明为可选**（2026-10-14 API 集成测试实测）：
    契约说「缺确认 → 428」，但 `@RequestParam Boolean confirmed`（**必填**）会让「缺参」
    先撞 Spring 的参数绑定 → **400**（不是 428）。实测：`DELETE /ci/repositories/{id}?version=0`
    （无 `confirmed`）得 400。平台既有形状是 `@RequestParam(required = false) Boolean confirmed`
    （M17 `DatabaseConnectionController`）——修法 = 五处查询参数全部改为非必填。
18. ⚠️⚠️ **乐观锁「只判非空」= 锁形同虚设**（2026-10-14 API 集成测试实测）：服务层
    `requireVersion(command.version())` 只判非空，而仓储的 `WHERE` 用的是**当前聚合的版本**——
    于是客户端传**任何**过期版本都会成功（实测：`{"version":999}` 的 PATCH 返回 **200**）。
    修法 = 比对客户端值与当前值（`CiWriteSupport.requireVersionMatches`，照 M17
    `ConnectionCommandService` 的形状：不一致 → 409 `CI_VERSION_CONFLICT`）。
19. ⚠️ **jdbc 夹具的 `parsed_json` 必须是合法快照**：写 `'{}'`（空对象）时，读回来重建
    `PipelineDefinition` 会因「stages 至少一个」不变式 **fail-closed** → 500
    「解析快照读取失败（数据异常）」（实测：webhook 用例）。夹具要写完整快照
    （`{"stages":[{"name":...,"steps":[{"name":...,"run":...}]}]}`）。
20. ⚠️ **一个用例最多一次「数据库级失败」且放在最后**：唯一冲突会把 PG 事务打成中止态，
    后续任何语句都报 `25P02`（D9.3 的「写失败后再发请求会 500」同源）——错误码用例必须拆开
    （每个用例的失败写收尾），否则第二个断言拿到的是 25P02 而不是期望的错误码。

### 9.1 前后端联调（真实后端 + 真实浏览器）的六条（2026-10-17 实测）

21. ⚠️ **`PATCH /ci/pipelines/{id}` 保存定义是「整体替换」**：给了 `yamlText` 就必须同时给
    `triggers` 与 `runnerServerId`（否则 400「保存定义时必须给出触发配置」）。
    这不是缺陷 —— `02` 把「定义」定义为「YAML + 触发配置」，但**本文档原先没写**，
    已回写 `04` §3.6。⚠️ 教训：**curl 联调要按契约的「完整形状」写请求**，
    只给一半字段时得到 400，很容易被误判成实现 bug（`MEMORY.md` 1.11 同族）。
22. ⚠️ **`triggeredBy` 的三种形态不是同一种东西**：`MANUAL` 是**操作人 id**（数字字符串）、
    `WEBHOOK` 是 `webhook:<repoId>`、`SCHEDULE` 是调度器标识。
    直接把字段渲染出来会得到「手动 · 2」—— 那个 `2` 是 `iam_user.id`，用户无法理解。
    → 必须有 `describeTriggeredBy()`（MANUAL 返回 `null` 不显示；webhook 翻译成
    「仓库 #N 的 webhook」；定时显示「定时扫描」）。⚠️ **单测与 curl 都发现不了它** ——
    只有「把页面打开看一眼」才会发现（这就是 e2e 的价值）。
23. ⚠️ **`ui-sweep` 的字符数不可信**：8 条路由全部返回「220 字符 ✓」—— 那是**渲染前**的
    SPA 外壳。判据必须是**主内容区文本**（本模块实测：`/ci` 的正文有表格行、
    徽标文案与按钮文案）。⚠️ 与 `web-app-integration-check` 技能里「不要用字符数判断」同源。
24. ⚠️ **Git Bash 会把 `/ci` 这类参数转成 Windows 路径**（变成 `A:/…/ci`）→
    浏览器脚本报 `Cannot navigate to invalid URL`。→ 命令前加 `MSYS_NO_PATHCONV=1`
    （`MEMORY.md` 6 已有此条，这次是**第二次**踩）。
25. ⚠️ **e2e 服务器未配置 SSH 凭据时，运行必然 FAILED** —— 但**失败路径也是真实路径**：
    `RUN_META` → `STEP_STARTED` → `STEP_FINISHED`（「失败：服务器「X」尚未配置凭据，无法连接」），
    且 `failedStepName` 已置位、`STEP_OUTPUT` 不存在（步骤没执行到产出）。
    → 联调脚本的日志断言必须**按结局分支**（成功验输出原文；失败验 §6.4 的文案族），
    否则会把自己环境的缺口当成模块缺陷。
    ⚠️ **成功路径**（`STEP_OUTPUT` + 「结束」文案）由 `CicdOrchestrationIntegrationTest`
    的门面替身 16 例覆盖；**真机 SSH 成功路径**仍待目标机凭据（见 §十）。
26. ⚠️ **浏览器里的「写操作」要用真实点击 + 原生 setter 填值**：React 受控输入必须
    `Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set` +
    `dispatchEvent(new Event('input',{bubbles:true}))`，否则 `el.value = x` 会被 React 忽略
    （表单看着填上了，提交时还是空）。⚠️ 本模块的 `TokenRevealDialog` 用它验证了
    「创建 → 回显一次 → 关闭后页面上再也找不到该 token」的完整仪式。

---

## 十、下一步：**9 份齐了 → 开工前后三件事**

| # | 事 | 状态 |
|---|---|---|
| 1 | **M03 四处注册**（5 点 / 4 高危 / member 12 / 排除清单） | ⏳ **开工前置**（`05` §三 清单 + §六 守卫） |
| 2 | `04` 字段级回写（`07` §十三 第 4–7 条：`runnerServerName` / `cancelRequested` / DELETE query / `STEP_FINISHED` 文案样例） | ✅ **已执行**（2026-10-13）|
| 3 | e2e 目标机（`bigdata-major` 的 sshd）的**密钥处置**——⚠️ 先与用户确认 | ⏳ e2e 前 |

**开工顺序建议**：`00`–`09` 定稿提交 → M03 注册（前置）→ 领域层（**纯函数优先**：
`PipelineYamlParser`（E2 矩阵平移）+ `CommandAssembler`（E1a 矩阵平移））→ 持久化 + V1400 →
`RunOrchestrationService`（替身可测）→ 适配器/Web → 调度与清理 → 前端（TD-15 上提先行）→
集成/守卫/前端测试 → 真实浏览器 e2e（真目标机）。
