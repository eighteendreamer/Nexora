# Nexora_CICD（M14）　00　范围与边界

> 上游：实施文档 **§24（M14 CI/CD）**、**§34**（页面）、**§54**（参考项目 Woodpecker）、
> **§57**（`pipeline_secret`）、**§58**（危险命令策略，经 M10 生效）；样例 `03–09` 同源自 M13/M17。
>
> **开工前机械核对（2026-10-13，逐项核实，不凭记忆）**
> - 骨架存在（`backend/modules/Nexora_CICD/`：`pom.xml` + `package-info.java`，包 `com.nexora.cicd`）；
>   `application.yml` 已注册：`cicd: { artifact: Nexora_CICD, display-name: 持续集成与交付, order: 150 }`；
>   父 `pom.xml` 已有 `<module>` 与依赖管理占位；
> - **schema 归属已定**：`V1__init_schemas.sql` 第 15 行注释逐字写着
>   `'CI/CD、部署、制品（M14-M16）'` → 本模块表落 **`devops`**，表名前缀 `ci_`
>   （与 `server_`（M10）/ `resource_`（M11）/ `database_`（M17）同族）；
> - 迁移号段 **V1400–V1499 空**（已核对全仓已用段：100–1300、1700、1900–2001）；
> - **权限目录实测**（`IamPermissionCatalog`）：**没有 `cicd:` / `ci:` / `pipeline:` 任何前缀** ——
>   本模块是**全新注册**（M03 第 6 次四处注册）；
> - **YAML 解析依赖已核**：`tools.jackson.dataformat:jackson-dataformat-yaml:3.1.5`
>   **在 Maven 中央仓存在**（与平台 Jackson 3.1.5 **同源同版**——本地仓库暂无，需拉取）。

---

## 一、上游原文**逐条归位**（不是概括）

### 1.1 §24 业务：原文 **17 项**

| # | §24 原文 | 归位 | 落点 / 说明 |
|---|---|---|---|
| 1 | **Git Provider** | ✅ 落库（轻）：`devops.ci_git_provider` | 「外部 Git 服务」的**引用**（Gitea/GitLab/GitHub 的 URL + 凭据）——⚠️ **平台不自建仓库**（§24 没有 Repository 托管语义），v1 只做「连接信息 + webhook 接收」 |
| 2 | **Repository** | ✅ 落库：`devops.ci_repository` | 仓库 = 「provider + owner/name + 默认分支 + checkout 凭据」；pipeline 挂在仓库下 |
| 3 | **Pipeline** | ✅ 落库：`devops.ci_pipeline` | 定义（YAML 原文 + 解析后的结构快照 + 触发配置 + 可执行开关）——见 D3 |
| 4 | **Workflow** | ✅ **模型内**（不单独落库） | §24 的 Workflow 与 Pipeline 在 v1 **归一并行**：「一个 pipeline 的 YAML 就是 workflow」；**独立的 workflow 图表（React Flow）属第二阶段**（§54 line 1720 已登记 React Flow 为编排期引入） |
| 5 | **Stage** | ✅ **模型内**（YAML 解析进 `stages[]`） | 串行阶段（§24 的示例 stages 就是串行清单）——见 D4 |
| 6 | **Job** | ✅ **模型内**（stage 内的 `steps[]`） | ⚠️ v1 **不做 job 级并行**（Woodpecker 的 agent 级并行需要多 runner 调度——登记第二阶段） |
| 7 | **Runner** | ⚠️ **重定义**：Runner = **M10 的服务器**（SSH 执行）| §24 的 Runner/Agent 自建不现实（且 Woodpecker 是 AGPL）——v1 的「在哪跑」= **选择一台 M10 服务器**，执行经 `ServerExecutionFacade`——见 D2 |
| 8 | **Trigger** | ✅ 落库：`ci_pipeline` 的触发配置 + `ci_run` 的触发记录 | §24 的 6 种：Push / Tag / Pull Request / Manual / Schedule / Webhook——见 D5 |
| 9 | **Variable** | ✅ 落库：`devops.ci_variable`（明文） | 作用域：租户级 / pipeline 级 |
| 10 | **Secret** | ✅ 落库：`devops.ci_secret`（**加密**，§57 的 `pipeline_secret`）| ⚠️ 复用 **M10 声明的 `nexoraSecretCipher` bean**（§57「统一 Secret Service」——M10/M17 同款） |
| 11 | **Build** | ✅ **执行动作**（step 类型）| `run:` 脚本里的构建命令；平台不内建构建语义 |
| 12 | **Test** | ✅ **执行动作**（step 类型）| ⚠️ 与 M19 的边界见 §5.3：**CI 的 test 步 = 在目标机跑测试命令**；M19 管的是**测试管理与用例**（各是各的领域） |
| 13 | **Package** | ✅ **执行动作**（step 类型）| 打包命令（mvn package / docker build） |
| 14 | **Publish** | ✅ **执行动作**（step 类型）| ⚠️ 推送到哪：**Harbor（M16 交付后对接）**；v1 的 publish = 脚本原样执行（推送目标的接线登记给 M16） |
| 15 | **Deploy** | ⚠️ **跨模块**：部署**归 M15** | M14 的 pipeline 可以有 `deploy` 步，但它**只是脚本**；「平台级部署编排（PreCheck/Backup/HealthCheck/Rollback）」是 M15——见 §5.3 辨析 |
| 16 | **Log** | ✅ **落库**：`devops.ci_run_log`（分段）| ⚠️ pipeline 运行日志**归 M14 自己**（§34 的辨析：「CI/CD 段里的 Logs 是 pipeline 运行日志（归 M14），与 M13 不是一回事」）——见 D6 |
| 17 | **Retry / Cancel** | ✅ **运行生命周期动作**（`ci_run` 状态机）| 重试 = **新建一次 run**（引用原 run）；取消 = 尽力中止（见 D7 的「取消语义」） |

### 1.2 §24 Pipeline 示例与 Trigger：**逐条归位**

```yaml
stages: [checkout, install, test, build, package, publish, deploy]
```

| 原文 | 归位 |
|---|---|
| `stages:` 为**串行清单** | ✅ v1 模型：`stages[]` 串行；stage 内 `steps[]` 串行（D4） |
| 六个样例 stage 名 | ✅ **只是示例**（不是固定枚举）——pipeline YAML 的 stage 名自由；平台**不硬编码**这七个名字 |
| Trigger 六种 | ✅ 归位见 D5：`Manual`（界面/API）/ `Webhook`（外部调用）/ `Schedule`（平台定时）/ `Push` `Tag` `Pull Request`（⚠️ **需要 Git provider 的 webhook 事件体解析**——见 D5 的 v1 取舍） |

### 1.3 §34 页面：**本模块有段落** ✅（8 项）

| # | §34 原文 | 归位 | 说明 |
|---|---|---|---|
| 1 | **Pipelines** | ✅ 页面 1 `/ci` | 流水线列表（仓库 + 触发配置 + 最近运行摘要） |
| 2 | **Pipeline Detail** | ✅ 页面 2 `/ci/pipelines/:id` | 定义（YAML）+ 运行历史 |
| 3 | **Workflow Editor** | ✅ **并入页面 2**（编辑态）| ⚠️ v1 = **YAML 文本编辑器 + 解析校验**（不做可视化拖拽——登记第二阶段；「React Flow」在 §54 是编排期的事） |
| 4 | **Runs** | ✅ 页面 3 `/ci/runs` | 运行列表（跨 pipeline；状态/触发/耗时筛选） |
| 5 | **Logs** | ✅ 页面 4 `/ci/runs/:id` | 运行详情 + **分段日志**（步骤级） |
| 6 | **Runners** | ✅ 页面 5 `/ci/runners` | ⚠️ **重定义**：Runner = M10 服务器（列表 + 哪些 pipeline 在用）——见 D2 |
| 7 | **Variables** | ✅ 页面 6 `/ci/variables` | 变量管理（明文） |
| 8 | **Secrets** | ✅ 页面 7 `/ci/secrets` | 秘密管理（write-only；**永不回显**——形状即防线） |

⚠️ 合计 **8 个页面**：Pipeline Detail 与 Workflow Editor 并一页（8 项→7 页），
再加 **`07` 发现的第 8 页「仓库」**（`/ci/repositories`——§34 原 8 项**没有仓库**，
而端点 1–5 必须要有页面落点：否则「第一个仓库建不出来」→ pipeline 无从创建；
发现与论证见 `07-ui-pages.md` §一，§34 的回写见同稿 §十三）。

### 1.4 §54 参考项目：**本模块有条目** ✅

- **Woodpecker**：`https://github.com/woodpecker-ci/woodpecker` —— §54 原文**该段无 License 字段**
  （对比：上一段 Harbor 有 `License：Apache-2.0`）→ **已一手核验**（2026-10-13，见 `08` §二）：
  ⚠️⚠️ 实测为 **Apache-2.0**（`LICENSE` 正文第 1–2 行 + `README` 的 License 段**双来源**）——
  **推翻了本行的原预判「AGPL-3.0」**；处置见 `08` §三（仍不抄代码——理由在语言/形态/纪律，
  不在许可）；⚠️ `docs/` 目录是 CC-BY-SA-4.0（不抄文档正文）。
- 用途清单（Pipeline / Workflow / Step / Agent / Runner / CI Plugin）——**逐条只作为「模型参照」**，
  不复刻其实现（§53 规则：不抄代码）。

### 1.5 §57 Secrets：`pipeline_secret` 的落点

- §57 原文逐字：`CI/CD Secret：pipeline_secret`、`统一 Secret Service 管理`；
- → 本模块的加密凭据落 **`devops.ci_secret`**（表名与 §57 的 `pipeline_secret` 的**语义一致**；
  ⚠️ 命名以本模块迁移为准，`03` 定稿时**逐字对照**并解释差异，避免「文档一个名、库里另一个名」）；
- 实现：**复用 M10 的 `nexoraSecretCipher` bean**（M10 `ModuleConfiguration` 的注释逐字预告：
  「M14（CI/CD 的 pipeline_secret）与 M17（database_credential）交付时**复用这一个 bean**」）。

### 1.6 §15 / §58：危险面归位

- §15 高危清单**无 M14 直接条目**（「删除制品」归 M16、「回滚部署」归 M15）；
  但**触发 pipeline = 在目标机执行用户配置的脚本**——与「SSH 命令」同族，**必须进高危论证**（D8）；
- §58 的九条危险命令（`CommandPolicy` bean，**M10 单例**）对本模块**生效**：
  pipeline 的每步命令**过同一个策略实例**——见 D8 的「无人确认 → fail-closed」。

---

## 二、本模块的真实定位：**「在有 SSH 通道的服务器上按 YAML 跑步骤」的流水线引擎**（执行在外，治理在内）

与 M17「只读工作台」同族的定位话术：

- **执行在外**：真正跑命令的是 M10 的 SSH 通道（`ServerExecutionFacade`）——**平台不自建 runner、
  不做容器隔离**（v1）；能在哪跑 = M10 里有哪些服务器；
- **治理在内**：触发鉴权、变量/秘密注入、危险命令闸门、运行留痕、限额与保留——
  全部在平台侧（这正是「企业一体化」相对裸 CI 的价值）；
- **定义是资产**：pipeline 的 YAML 是**租户的代码资产**（进库、可版本化演进——见 D3 的「修订号」）。

---

## 三、关键决策

### 3.1 D1　执行通道：**复用 `ServerExecutionFacade`（M10）**；不新建 Agent

- M11 的登记（`Nexora_Resource/00-scope.md` §八 第 2 项）**逐字要求**：
  「`ServerExecutionFacade` 是否该有同步/异步两种 —— **M14 开工前重新评估**」；
- M10 门面 javadoc 亦逐字预警：「M14 的构建命令是分钟级的——到那时需要一个**异步版本**
  （返回任务 id + 轮询），**而不是把超时调大**（那会让 HTTP 线程被占满）」；
- **本稿的评估结论（v1）**：
  1. **不给门面加异步**——异步的「任务 id + 轮询 + 状态存储」**正是 M14 自己要建的
     `ci_run` + 执行线程**；门面保持同步、由 M14 的**专用执行线程**调用（不占 HTTP 线程）；
  2. **`ci_run` 就是「异步外壳」**：触发端点 202 + `runId`，前端轮询运行状态与分段日志；
  3. ⚠️ **如实登记硬约束**：门面的 `timeout` 硬上限 **600s**（`CommandRequest` 夹紧）——
     单步构建超过 10 分钟需要拆步（v1 接受；「长步骤」的解除是 M10 的未来改动，
     本稿登记为跨模块前置**否**——不阻塞）；
  4. M13 的 `CommandOrigin` 已预留分级机制；M14 的触发来源映射见 **D5 的待拍板**。

### 3.2 D2　⚠️⚠️ Runner 模型：**Runner = M10 服务器**（重定义，写明理由）

- §24 的 Runner/Agent 若按 Woodpecker 语义自建（agent 注册、心跳、容器内执行）：
  ① 工程量=另一个模块；② AGPL 参照不可抄；③ 与 M10 的服务器体系**重复**（M10 已有服务器/凭据/心跳）；
- → v1：pipeline 的 `runner.serverId` 指向 **M10 服务器**；`/ci/runners` 页
  = 「可用服务器 + 使用情况」的**投影视图**（数据源 M10，不落本模块表）；
- ⚠️ 代价如实写：**无容器隔离**——步骤直接在目标机系统 shell 执行（与「执行任意 SSH 命令」
  同一风险等级——D8 的闸门因此是**承重墙**）；容器化 runner 登记第二阶段。

### 3.3 D3　pipeline 定义：**YAML 原文落库 + 解析快照 + 修订号**

- 落库两列：`yaml_text`（**原文**——审计与回显的事实来源）+ `parsed_json`（解析后的结构快照——
  避免每次触发都重解析；结构变更仅由「保存」触发）；
- **修订号**：每次保存 +1（运行记录挂修订号——「这条 run 用的是哪版定义」可追溯）；
- 解析器：**`tools.jackson.dataformat:jackson-dataformat-yaml`（3.1.5）**——
  与平台 Jackson 同源同版；⚠️ **只做数据映射**（目标 record/Map），
  **不启用 default typing / 不接受任意类型标签**（YAML 反序列化安全面——`08` 引用 snakeyaml 的已知课题）；
- 校验分层：解析失败 → 400（带行号列号）；语义校验（stage 空/step 无 run/变量引用不存在）→ 400 带字段。

### 3.4 D4　执行模型：**stage 串行 + step 串行**；失败即停（fail-fast）

- v1 不做并行（Woodpecker 的并行也依赖多 agent）；
- 失败的语义：某 step 非零退出 → 该 step `FAILED` → 后续 step `SKIPPED` → run `FAILED`；
- `continue-on-error` 类语法 **v1 不做**（登记）；
- **每步一条命令**：一个 `run:` 脚本 = **一条**复合命令（多行脚本经 M10 的既有通道执行——
  ⚠️ E1 实验要核：多行/引号/环境变量前缀在 M10 命令通道里的行为，照 M13 的复合命令先例）。

### 3.5 D5　Trigger：v1 **三种**（Manual / Webhook / Schedule）；Push/Tag/PR = **Webhook 的语义子集**

- **Manual**：`POST /ci/runs`（权限 + 变量覆盖）——触发来源 `CommandOrigin.USER`；
- **Webhook**：`POST /ci/webhooks/{provider}/{token}`（**无会话**——鉴权=每仓库的
  **webhook token**（随机串，落库哈希比对；照 M10 主机密钥确认的「三段式」思想——
  token 签发/登记/比对**只有一处实现**）；
- **Schedule**：平台定时（专用调度器，照 M10/M13/M20 先例）扫描「cron 到期」的 pipeline；
- **Push/Tag/PR**：⚠️ 归位为**对 webhook 事件体的解析**（Gitea/GitLab 的 push 载荷字段不同）——
  v1 **只做「事件名 + 分支匹配」两种字段的最小解析**，**不实现 PR 的完整语义**
  （「PR 事件」= webhook 的一个 `event` 值；分支过滤 `branches: [main]` 用 YAML 配置）——
  ⚠️ **待拍板 ②：v1 是否砍 Push/Tag/PR 的匹配，只留「任意 webhook 事件触发」**；
- ⚠️ **待拍板 ①：webhook/schedule 触发的执行用 `CommandOrigin` 的哪个值**
  （复用 `SCHEDULER`（非用户动作，不写审计）vs 新增枚举值）——倾向**复用**（枚举语义就是
  「USER vs 非用户」，新增值会让 M10 的 switch 再加一档；但 webhook 是**外部**动作、
  与「平台自己定时」的信任级不同——**双向理由都列，拍板时定**）。

### 3.6 D6　运行日志：**分段落库**（步骤级），不做行级流式（v1）

- M10 门面**一次性返回**全量输出（≤4 MiB，`CommandOutcome`）——**行级实时流需要门面回调，是大改**；
- → v1：**每个 step 的 stdout/stderr 落 `ci_run_log` 一段**（step 开始/结束各一条 meta）；
  前端**轮询**时看到的是「已完成步骤的日志 + 当前步骤的运行中提示」——**步骤级实时**；
- 保留期：`ci_run_log` 随 run 保留（配置键，默认 30 天——照 M17 的 history 先例）；
- ⚠️ 输出含秘密的风险：**注入的秘密在日志中出现必须脱敏**（把 secret 值从输出里替换为
  `***`——「日志脱敏是承重的」：CI 日志是最常见的泄密渠道；实现与用例进 `09`）。

### 3.7 D7　运行状态机：`PENDING → RUNNING → {SUCCEEDED | FAILED | CANCELLED}`（**四态终态**）；重试=新 run

- `cancel` 的语义如实写：**尽力中止**——M10 门面**没有取消 API**（同步调用进行中无法从外部停），
  v1 的取消 = ① 标记 `CANCELLED`（后续步骤 `SKIPPED`）+ ② 当前步骤**跑完后**才真正结束
  （「中止是请求不是保证」——文档与界面文案都这么说，**不假装能杀掉**）；
- ⚠️ 若 M10 未来加取消能力（`KILL QUERY` 式），M14 的 `cancel` 自然升级——登记；
- 重试：从失败点或从头（**拍板 ③：v1 默认从头重试**——从失败点重试需要「跳过已完成步骤」
  的幂等假设，而 CI 步骤的幂等性**不由平台保证**）。

### 3.8 D8　⚠️⚠️ 高危与闸门：pipeline 触发 = 高危；**危险命令 fail-closed**

- **权限点**：待定数量（见 D9），但「触发运行」「改 pipeline」「管 Secret」分别 ≥ 其一的行动权限；
- **二次确认**（428）：**保存/启用 pipeline**（配置即执行计划）与 **Manual 触发**要 `confirmed`；
  ⚠️ webhook/schedule 触发**没有交互面**——它们的「确认」= 配置时刻的确认（边界写进文档）；
- **危险命令**：每步执行前对命令跑 **`CommandPolicy`（注入 M10 的同一个 bean——单例、同源）**：
  - `DENY` → 拒绝该步（fail-closed）；
  - `CONFIRM` → ⚠️ **同样拒绝**（**无人可确认**：触发可能来自 webhook）——错误码明确
    「该步命中危险命令规则 X，请拆掉或改写」——**这是本模块与 M11「按钮即确认」的关键差别**，
    理由：M11 的命令是平台内建的只读发现命令，M14 的命令是**用户任意配置的脚本**；
- 审计：Manual 触发写审计（含 pipeline/仓库/触发者）；webhook 触发按待拍板 ① 的结论；
  **被拒步骤永远写审计**（安全事件——M10 的 DENY 分级先例）。

### 3.9 D9　权限点（初步）：**4 个**（待 05 逐条论证）

| # | 权限点 | 语义 |
|---|---|---|
| 1 | `ci:pipeline:view` | 看 pipeline / run / 日志（⚠️ 日志可能含业务输出——单独评估） |
| 2 | `ci:pipeline:manage` | pipeline 增改删/启停/触发（⚠️ **高危**：配置即「在目标机执行什么」） |
| 3 | `ci:secret:manage` | 变量与秘密的增改（⚠️ **高危**：秘密是给脚本的凭据） |
| 4 | `ci:runner:view` | 看 Runner（=M10 服务器投影）——⚠️ 可与 1 合并（待 05 裁决） |

⚠️ 与 M13/M17 的三段约束一致；**TENANT_MEMBER 的默认面**待 05 裁决（倾向：只读需论证——
pipeline 日志跨项目泄露面比 M13 日志更窄但更「内部」）。

### 3.10 D10　领域事件：**待 06 逐条核**（构建失败通知是 M20 的既有登记）

- M20 的 `00-scope` **逐字登记**：「M14 CI/CD → 构建失败通知 → ⚠️ **未开工** → ⏸ **未核实**」，
  并注明「M12/M14 接入前**重新评估**」；
- → M14 开工时按 06 的判据重估：**构建结果事件**（fired 时 M20 订阅发通知）是否成立；
  若成立 = 本模块**首个领域事件**；若不成立（M20 走同步调用）也要写明理由——**不能悬空**。

### 3.11 D11　页面：**8 页**（§34 的 8 项，Detail 与 Editor 并页 = 7；⚠️ **`07` 新增第 8 页「仓库」**——见 `07` §一）；侧栏 order **150**（读自 `application.yml`）

### 3.12 D12　变量与秘密的注入方式：**环境变量前缀**（`NX_VAR_<KEY>` / `NX_SECRET_<KEY>`）

- 命令构造时把变量/秘密以 `export` 前缀拼进该步命令（⚠️ **值必须经 POSIX 单引号转义**——
  M13 的 `'\''` 先例；含换行的秘密换行处理要过 E1 实验）；
- ⚠️ 秘密「不回显」的完整闭环：API 永不返回明文/密文；日志脱敏（D6）；审计不写值（§57）。

---

## 四、参考项目（§53 格式结论；`08` 定稿）

- **Woodpecker CI**（§54 条目）：用途 = Pipeline / Workflow / Step / Agent / Runner / CI Plugin；
  ⚠️ §54 该段**无 License 字段** → ✅ **已一手核验（2026-10-13）**：实测为 **Apache-2.0**
  （`LICENSE` 正文 + `README` 双来源）——**与原预判「AGPL-3.0」相反**，详见 `08` §二/§三；
  处置：**仍然不抄代码**（语言与形态不匹配 + 平台单一实现纪律；与许可无关），
  逐条「参考了什么 / 不采用什么」见 `08` §三；
- ⚠️ 与 M13 同一条安全论证：**不引入其代码/镜像/运行时**，只参照**模型形状**
  （pipeline/stage/step/trigger 的组织方式——那是公开的 CI 常识，不是某项目的独有表达）。

## 五、与其它模块的边界

### 5.1 本模块依赖谁

| 模块 | 依赖什么 | 方式 |
|---|---|---|
| **M10 Server** | `ServerExecutionFacade`（执行每一步）+ `ServerQueryFacade`（runners 页的服务器投影）| api（已交付 ✓） |
| **M10 Server** | `CommandGateFacade`（危险命令判定——⚠️ 实现期修正：经 api 门面而非直接注入 `CommandPolicy` bean，见 `01` D102 修正；门面实现委托**同一个单例**） | api（M10 一处纯加法） |
| **M10 Server** | `nexoraSecretCipher` bean（§57 统一 Secret Service——M10 声明）| 平台 bean |
| **M04 System** | 配置键读取（保留期 / 单步超时上限等）| api（照 M13/M17） |
| **M03 IAM** | 权限判定注解 + `IamQueryFacade`（操作者快照）| api（照 M17） |
| **M20 Notification** | 构建通知（**待 D10 重估**）| 若成立 = api 同步调用（照 M12/M13 先例），不预设 |

### 5.2 谁依赖本模块（未来）

- **M15 Deployment**：pipeline 的 `deploy` 步与平台级部署的衔接（**M15 交付时评估**——本模块不预设接口）；
- **M16 Artifact**：publish 步的产物去向（同上）；
- **M18/M22**：无（§43 的 AI 输入清单**逐字没有 CI/CD**——已核）。

### 5.3 ⚠️ 四处辨析（别混）

1. **M14 的「Log」 ≠ M13 Log**：§34 的辨析逐字（pipeline 运行日志归 M14，是「一次运行的步骤输出」；
   M13 是「服务器上的日志正文」）——两套存储、两个模块，**不互相接线**（v1）；
2. **M14 的「Deploy」 ≠ M15 Deployment**：M14 的 deploy 步 = 一段脚本；
   M15 的部署 = 平台级编排（PreCheck/Backup/HealthCheck/Rollback）——**M15 交付前，deploy 步就是脚本**；
3. **M14 的「Test」 ≠ M19/09 的测试管理**：CI 的 test 步 = 跑测试命令；
   测试用例/结果管理是各自模块的领域（PROGRESS 已登记该辨析）；
4. **M14 的 Repository ≠ 平台托管 Git**：v1 只存「外部仓库的引用 + webhook 接收」——
   平台上**没有代码托管**，checkout 在目标机上由脚本完成（git clone）。

## 六、⚠️ 跨模块改动登记（技能 §四 的逐条）

| # | 对象 | 改动 | 时机 |
|---|---|---|---|
| 1 | **M03 `IamPermissionCatalog`** | 权限点**四处注册**（第 6 次——照 M13/M17 清单）| **开工前置** |
| 2 | **M10** | **零代码改动**（门面/策略/加密 bean 全部复用）；⚠️ 唯一「评估项」= D1 的结论（**不加异步**），回写 `Nexora_Resource/00-scope.md` §八 第 2 项为「已评估」 | 设计期回写 |
| 3 | **M20** | 构建通知的**重估结论**（D10）回写 `Nexora_Notification/00-scope.md` 的两处「未核实」 | 设计期回写 |
| 4 | **M05** | 预测表（若 D10 成立 = B→A；若不成立写明）| 设计期回写 |

## 七、判定实验（开工实现前**必做**——照 M13/M17 纪律）

| # | 实验 | 为什么（不是「可以不做」） |
|---|---|---|
| **E1** | **M10 命令通道的长命令与脚本形状**：多行脚本 / 引号转义 / `export` 前缀 / 超 600s 的行为 | D4/D12 的承重墙：一条 run 的每一步都要过它；⚠️ 纯推理会踩 M13 的「复合命令 rc 坑」同族 |
| **E2** | **YAML 解析器实测**：Jackson 3 的 yaml 模块——解析锚点（`&`/`*`）的行为、重复键、`!!` 标签的拒绝面、错误信息的行号 | D3 的安全面：**锚点展开攻击**（billion laughs）与类型标签是 YAML 的公开课题——必须实测而不是照文档设想 |
| **E3** | **webhook 事件体形状**：⚠️ **已核**——本机 bigdata-major **没有 Gitea**（2026-10-13  为空）→ 靶子改为：Gitea 官方文档的**一手载荷**（做解析 fixture）+「不依赖真实 Gitea」的解析用例 | D5 的命运：没有真实载荷形状就写不了「事件名 + 分支匹配」的最小解析；如实登记「无真靶子」 |
| **E4** | **日志脱敏**：secret 值在输出中的替换（含 base64 形态？——**不做**，只做原值；理由写进 `01`）| D6 的承重墙：脱敏晚了=秘密已在库里 |
| **E5** | **取消语义**：同步调用进行中，M14 标记 CANCELLED 后实际行为（步骤跑完才停） | D7 的「不假装能杀掉」要靠实测钉住文案 |

## 八、⚠️ 待拍板清单（写 `01` 前需要定）

1. **webhook/schedule 的 `CommandOrigin`**：复用 `SCHEDULER` vs 新增枚举值（D5 的双向理由已列）；
2. **Push/Tag/PR 匹配的 v1 范围**：最小解析（event + 分支）vs 只留「任意事件触发」（D5）；
3. **重试语义**：v1 从头重试（建议）vs 从失败点（D7）；
4. **`ci:runner:view` 是否独立权限点**（D9——倾向合并进 view）；
5. **TENANT_MEMBER 的默认面**（D9——倾向「看 pipeline/run 只读」需先论证日志泄露面）；
6. **运行日志保留期键的默认值**（30 天建议——照 M17）。

## 九、下一步

`01-module-design.md`：包布局 / 执行链（触发 → 闸门 → 调度 → 步进 → 落日志）/ `ci_` 表的领域职责 /
D 号独立编号（D101+）——**待拍板 1–6 拍板后进行**（或按建议默认先行、文档标注）。
