# Nexora_CICD（M14）　07　前端页面

> 承接 `00-scope.md` §1.3 / §3.11 D11、`04-api-contract.md`、`05-permission-matrix.md`。
> ⚠️ **本稿把「7 页」改为「8 页」**——发现与论证见 §一（§34 有段落，但**没有「仓库」项**）。
> ⚠️ **端点总数不变（25 条）**——本稿的 UI 需求全部落在**既有端点的字段**上
> （差异逐条登记在 §十三；⚠️ 其中还校正了 `04` 内部一处自相矛盾——见 §十三 第 3 条）。

---

## 一、⚠️⚠️ 本稿的发现：§34 的 CI/CD 段没有「仓库」——端点 1–5 无页面落点

**事实**（2026-10-13 逐行核实 §34 的 CI/CD 段，原文 8 项逐字）：

```text
Pipelines / Pipeline Detail / Workflow Editor / Runs / Logs / Runners / Variables / Secrets
```

**缺口**：本模块端点 1–5（`/ci/repositories` 的列表 / 建 / 改 / 删 / 轮换 token）与权限点
`ci:repository:manage`（`05` §一）**没有任何页面落点**。

**后果演示**（比 M13 那次的「子页面没入口」更靠前——那次是入口问题，这次是**链路起点**问题）：

```text
新租户打开 /ci → 空态 → 点「新建流水线」→ 表单要求先选【仓库】→ 仓库从哪来？
→ 没有任何界面能建出第一个仓库 → pipeline 建不出来 → 整条链没有起点
```

（`MEMORY.md` 2.19「交付了但不可用」的一族；M12 是「入口没注册」，这次是
「**主链路的第一个对象建不出来**」。）

**处置**：**8 号页 `/ci/repositories`（仓库）**——与「Detail + Editor 并页」的方向**相反**
（那里 8 项并成 7 页省一个页面；这里 7 页 + 1 新页 = 8 页）。

⚠️ **为什么不并进流水线页**（并页是最省事的解法，必须论证它为什么不行）：

| # | 判据 | 说明 |
|---|---|---|
| 1 | **权限点是刻意拆开的** | `05` §1.1 拆开 `ci:repository:manage` 与 `ci:pipeline:manage` 的唯一理由，就是「只让平台团队写脚本、应用团队配仓库」——并页会把拆开的旋钮又粘回去（出现「能管仓库却看不到那半页」的错位） |
| 2 | **有行级动作的列表是页面，不是对话框** | 仓库有 4 种行级动作（编辑 / **轮换 token** / 停用 / 删除）；轮换是**一次性回显**的承重交互（§7.2），塞进别的页面会让「token 只出现一次」的仪式感消失 |
| 3 | **两端到库都是分开的** | 表（`ci_repository` vs `ci_pipeline`）、端点（1–5 vs 6–10）、服务全部独立——并页只省一次导航，多三份耦合 |

**回写**：§34 补 `Repositories` 一项（**已执行**，见 §十三 第 1 条）；`00-scope` 的「7 页」改「8 页」
（**已执行**）。

---

## 二、页面清单（**8 页**）与侧栏注册（**6 项**）

| # | 路由 | 页面 | 路由权限 | 端点（`04`） | 说明 |
|---|---|---|---|---|---|
| 1 | `/ci` | **流水线**（列表） | `ci:pipeline:view` | 6 / 7 / 9 / 10 / **11** | 列 + 新建 + 启停 + 删除 + **触发** |
| 2 | `/ci/pipelines/:id` | **流水线详情**（YAML 编辑 + 运行历史） | `ci:pipeline:view` | 8 / 9 / 10 / 11 / 12 | ⭐ 主页面；「Workflow Editor」并进来（编辑态） |
| 3 | `/ci/runs` | **运行**（列表） | `ci:pipeline:view` | 12 | 跨 pipeline；筛选（pipeline / 状态 / 触发） |
| 4 | `/ci/runs/:id` | **运行详情**（分段日志） | `ci:pipeline:view` | 13 / 14 / 15 / 16 | 「Logs」页；轮询 + 取消 / 重试 |
| 5 | `/ci/repositories` | **仓库**（⚠️ 本稿新增的 8 号页） | `ci:pipeline:view` | 1 / 2 / 3 / 4 / 5 | 含 **token 一次性回显**（§七） |
| 6 | `/ci/runners` | **执行器** | `ci:pipeline:view` | 24 | M10 服务器投影（全只读） |
| 7 | `/ci/variables` | **变量** | `ci:pipeline:view` | 18 / 19 / 20 | 明文（列表含值） |
| 8 | `/ci/secrets` | **秘密** | `ci:pipeline:view` | 21 / 22 / 23 | write-only（**列表无值**） |

⚠️ **8 页全部挂 `ci:pipeline:view`**（读权限点单一——与 M13/M17 同形；写能力在**按钮级**用 `Can`
逐点判，§十一）。⚠️ **没有一页挂 manage 点**（路由级挂 manage 会制造「能读不能写的人连页面都打不开」
的死角——`05` 的矩阵里 view 是 manage 的**必然前件**）。

### 2.1 侧栏注册 **6** 项（**一次注册齐**——M12 老路的第三轮应用）

| `to` | `label` | `icon`（lucide-react——**已逐个核实存在**） |
|---|---|---|
| `/ci` | 流水线 | `Workflow` |
| `/ci/runs` | 运行 | `CirclePlay` |
| `/ci/repositories` | 仓库 | `GitBranch` |
| `/ci/runners` | 执行器 | `ServerCog` |
| `/ci/variables` | 变量 | `Variable` |
| `/ci/secrets` | 秘密 | `LockKeyhole` |

⚠️ **图标的核实方式**（不凭记忆）：
`grep "^declare const <Name>: LucideIcon;" node_modules/lucide-react/dist/lucide-react.d.ts`
→ 六个全部命中（实测 2026-10-13）。

### 2.2 为什么是 **6** 项而不是 8：两个详情页是**下钻**

`/ci/pipelines/:id` 与 `/ci/runs/:id` 没有独立入口——它们是「从列表点进去」的页
（运行详情还有第二条入口：**触发成功后的自动跳转**，§3.5 / §6.2）。
**列表页 = 6 个 `navItems`**；`module.test.ts` 用「**恰好 6 项**」钉住
（加页面必须回来改这里——M12 教训的守卫化，照 M13/M17 同款）。

### 2.3 菜单归属与 order

- 侧栏是**扁平列表**（`resolveNavItems`：按模块 `order` 排序后摊平、`AppLayout` 直接 map）——
  本模块的 6 项渲染在 M13（`order: 140`）与 M16（`order: 160`）之间；
- `order: 150`（**读自** `backend/Nexora_App/src/main/resources/application.yml` 的
  `nexora.modules.cicd.order: 150`——实测读出，不是推断）；
- `name: "cicd"` / `artifact: "Nexora_CICD"` / `displayName: "持续集成与交付"`——三处与后端逐字一致
  （`module.ts` 头注释照 M17 的「三处必须与后端一致」表写）。

---

## 三、流水线列表 `/ci`

### 3.1 布局

```text
[标题行]  流水线                             [＋新建流水线]   ← Can ci:pipeline:manage
[表格]    名称 | 仓库 | 触发 | 执行器 | 最近运行 | 启用 | 操作
[底部]    分页（PageResult）
```

### 3.2 表格列（数据全部来自端点 6；⚠️ 行字段的回写见 §十三 第 4 条）

| 列 | 内容 |
|---|---|
| 名称 | `name`（链接 → 详情页） |
| 仓库 | `repositoryName`（服务端补齐——本模块自己的表，与 M10 无关） |
| 触发 | **badge 组**（由 `triggers` 派生）：手动 / Webhook（n 种事件）/ 定时——⚠️ 至少一种由 `02` §3.3 不变式 4 保证，不会出现空组 |
| 执行器 | `runnerServerName`（⚠️ `null` 时回落显示 `#<runnerServerId>` + 「名称不可用」——M10 降级态） |
| 最近运行 | `lastRun` 子对象：状态 badge + **相对时间**；`lastRun: null` → 「从未运行」（灰） |
| 启用 | `Switch`（点击 → 确认弹窗 → PATCH，§3.4） |
| 操作 | 「详情」「触发」（Can `ci:run:trigger`）「删除」（Can manage） |

### 3.3 ⚠️ 三种「空」要分得开（照 M13 §3.5 的纪律）

| 状态 | 页面必须 |
|---|---|
| 列表空 + **仓库也空**（先查端点 1） | 「**还没有仓库**——流水线要挂在仓库下」+ 按钮「去添加仓库」（→ `/ci/repositories`）——**onboarding 的第一跳** |
| 列表空 + 有仓库 | 「还没有流水线」+「新建流水线」 |
| 有数据 | 正常渲染 |

⚠️ 第一种空态**必须**能一键到仓库页——否则用户卡在同一条死链上（§一 的缺口演示）。

### 3.3.1 ⚠️ 第四种状态：**M10 不可用**（不是空，是「名称读不到」）

M10 挂掉时端点 6 **照常返回 200**，只是每行的 `runnerServerName` 变成 `null`，
同时信封顶层带 `degradations: [{impact: "CI_RUNNER_NAME_UNAVAILABLE"}]`。

| 位置 | 必须 |
|---|---|
| 行内「执行器」列 | `#id（名称不可用）`——只说**结果** |
| 表格**上方** | 一条原因提示（文案取 `hint`，缺省兜底「服务器模块当前不可用——执行器名称未取得（不影响流水线本身）」） |

⚠️ **只有行内后缀是不够的**：用户会以为「这台机器本来就没配名字」，而真相是
**服务器模块挂了**。这正是「短列表变成一句假话」的另一种成因。

⚠️ 2026-10-31 之前这里**两个都没做对**：`cicdApi.pipelines` 用的 `api.get`
（信封在客户端第一层就被丢掉），前端也没有 `CI_RUNNER_NAME_UNAVAILABLE` 常量。
现在由 `PipelinesPage.test.tsx` 的四条用例钉住（含「列表数据从信封 `data` 解包」——
退回 `api.get` 时行数会变 0）。

### 3.4 行级动作的确认面（全部走 `ConfirmDialog`——前端 UX；后端 428 兜底）

| 动作 | 确认文案要点 | 请求 |
|---|---|---|
| **触发**（`Can ci:run:trigger`） | 「将在执行器 `<名>` 上按定义执行」+ 变量覆盖（§3.5） | `POST …/runs` { confirmed: true } → **202** → **跳运行详情** |
| **启停**（`Can ci:pipeline:manage`） | 停用：「三种触发（手动 / Webhook / 定时）都会停止」 | `PATCH` { enabled, version, confirmed: true } |
| **删除**（`Can ci:pipeline:manage`） | destructive：「运行历史与修订保留；定义不再可触发」 | `DELETE ?version=&confirmed=`（**query**——照 M17 的 DELETE 形状） |

### 3.5 触发弹窗（Manual）

- 内容：pipeline 名 + 修订号只读回显 + **变量覆盖**可编辑键值对（可增删行）；
- ⚠️ 常驻小字：「覆盖值**只对本次运行生效**、不落库、不写进审计」（`04` §3.2 逐字）；
- **202** → 失效运行列表 key + `navigate("/ci/runs/" + runId)`（**不看结果就走的触发没有意义**）；
- 409 `CI_RUN_ALREADY_RUNNING` → 文案映射（§十二）：描述性文案「已有运行中的 run #N（编号见后端
  消息）——到『运行』列表找到它，等它结束或先取消」。⚠️ **不解析消息文本取 id 做跳转**（脆弱——
  纪律：不用字符串解析去猜结构化信息）；
- ⚠️ 弹窗从两处打开（列表页 / 详情页）——**同一个模块内组件 `TriggerRunDialog`**（§十二）。

---

## 四、流水线详情 `/ci/pipelines/:id`（⭐ 主页面）

### 4.1 布局（四段）

```text
[头部]   名称 · 仓库 · 执行器 · 修订 #N · 启用 badge        [立即运行] [删除]
[编辑区] YAML 编辑器（等宽 + 行号）+ [保存]        ← Can ci:pipeline:manage；只读档见 §4.3
[触发区] 触发配置的结构化表单（§4.4）              ← 同上
[历史区] 运行历史（端点 12 按 pipelineId 过滤——复用 RunsTable，§十二）
```

### 4.2 YAML 编辑器（⚠️ TD-15 的落点——与 M17 的 SQL 编辑器**同一形状**）

- **等宽 `textarea` + 静态行号栏**——与 M17 `QueryPage` 的写法**逐字同形** → **上提共享层**
  （TD-15 已登记进 `ROADMAP`；本模块实现期结清，见 §十二）；
- `spellCheck={false}`、`resize-y`、最小高度 **480px**（YAML 比 SQL 长——M17 是 160）；
- ⚠️ **客户端预检只做「非空」**：**不做** YAML 语法 / 危险语法的客户端复刻（那是**第二份实现**——
  后端 400 带**行 / 列**直出；前端复刻必然与后端漂移）；
- 编辑器下方**常驻静态提示条**（是提示，不是校验）：「平台不支持 YAML 锚点（`&`）/ 别名（`*`）与
  类型标签（`!!`）——需要复用时请展开写法」（`01` D103 三层防护的①在 UI 上的可见面）；
- 保存失败（400 `CI_YAML_INVALID` / `CI_YAML_FORBIDDEN_SYNTAX` / `CI_DEFINITION_INVALID`）：
  显示后端 message（含「第 N 行第 M 列」）——⚠️ **保留编辑区内容不清空**
  （M13 §3.7 同款「最让人恼火的错误处理」纪律）；
- 409 `CI_VERSION_CONFLICT`：「定义已被他人保存」+ **「重新载入」按钮**——点击 → 二次确认
  「未保存的改动将丢失」→ 重取端点 8 覆盖编辑器；⚠️ **不自动覆盖、不自动重试**。

### 4.3 ⚠️ 只读档（本模块**唯一**的「禁用 + 说明」）

- 判据（M12 §4.2）：**「用户看得见结果、但不该动它」→ 禁用 + 说明**——YAML 内容对「只有 view」
  的人是**必要的可见事实**（`04` 端点 8 就是 view 权限），只是不能改；
- 处置：`disabled` textarea + 顶部说明「你没有编辑权限（`ci:pipeline:manage`）——以下为当前定义」；
- ⚠️ 与「不渲染」的界限：**内容本身要看得见**（它是运行的可解释性）——不能整块隐藏；
- 前端守卫只是体验——后端 PATCH 的真拦截在服务端。

### 4.4 触发表单（**结构化——不暴露 JSON**）

| 触发 | 控件 | 提交形状（`triggers`） |
|---|---|---|
| 手动 | `Switch` | `manual: boolean` |
| Webhook | 事件**复选组**（push / tag / pull_request——按 provider 原样字符串）+ 分支文本框（逗号分隔；**空 = 全部分支**） | `webhook: { events: [...], branches: [...] }` |
| 定时 | cron 文本框（5 段式）+ 如实提示「平台停机错过的档期**不补跑**」（D108） | `schedule: { cron: "..." }` |

- ⚠️ 不变式 4（`02` §3.3「至少一种触发」）**前端提前告知**：全关时保存按钮禁用 + 说明
  （后端仍会拒 `CI_DEFINITION_INVALID`——前端只是提前告知，不是边界）；
- ⚠️ cron 语法**前端不校验**（第二实现——保存后由后端失败直出 message）。

### 4.5 创建（列表页的「新建流水线」弹窗）

- 字段：名称 / 仓库（下拉——**必填**；⚠️ 空仓库时引到 `/ci/repositories`）/ 执行器（下拉——数据源
  端点 24 的服务器投影；⚠️ M10 不可用时空下拉 + 提示）/ YAML（**预填脚手架模板**）/
  触发（同 §4.4）+ 启用开关；
- 模板 = 前端常量（`ci-display.ts` 的 `PIPELINE_TEMPLATE`——纯字符串，可直测）：
  一个 stage 一个 step 的 `echo` 示例 + 注释行说明「rc 看末条命令——多命令请用 `set -e` 或 `&&`」
  （E1a 实测结论的可见面）；
- 创建成功 → **直接进详情页**（用户接下来一定是要编 YAML）。

---

## 五、运行列表 `/ci/runs`

### 5.1 布局与筛选

```text
[筛选行]  流水线▾ 状态▾ 触发▾                [刷新]
[表格]    流水线 | 状态 | 触发 | 修订 | 耗时 | 创建时间 | 操作（查看）
[底部]    分页
```

- 三个筛选 = **服务端参数**（`04` 端点 12：`pipelineId` / `status` / `triggerKind`）；
  流水线下拉的数据源 = 端点 6（取大 `pageSize` 的一页——pipeline 数量级小；登记即可）；
- 「状态」下拉枚举 = 五态（中文映射来自 `ci-display`，**不散写**）。

### 5.2 ⚠️ 自动刷新（**有条件**——刻意行为，不是漏了）

- 列表中存在 `PENDING` / `RUNNING` 的行 → `refetchInterval: 5000`（**React Query 原生参数**——
  不引入第二套计时器实现；`App.tsx` 全局 `refetchOnWindowFocus: false`，所以必须显式给）；
- 全部终态 → 停止（`refetchInterval: false`）；
- ⚠️ 本页只是「看板」级顺手刷新——**「实时」的主场是运行详情页的日志轮询**（§六）。

### 5.3 行为

- 行点击 → 运行详情；本页**无行级写动作**（取消 / 重试在详情页——它们需要看到日志上下文）；
- ⚠️ 时间列显示**相对时间**，绝对时间进 `title` 属性（两全：密度 + 精确可查）；
- 两种空：筛选无结果（「没有匹配的运行」）vs 从未触发（「还没有运行记录」）。

---

## 六、运行详情 `/ci/runs/:id`（「Logs」页）

### 6.1 布局

```text
[头部]  pipelineNameSnapshot · 状态 badge · 触发（kind + triggeredBy）· 修订 #N ·
        执行器 · 开始 / 结束 / 耗时
[动作]  [取消]（活跃时） [重试]（终态时）                ← Can ci:run:trigger
[日志]  分段日志流（四种 kind 的样式，§6.3）+ 失败步骤的呈现（§6.4）
[尾栏]  「⬇ N 段新日志」（§6.5）／ 段级「输出已截断」提示
```

### 6.2 状态与异步事实的展示（D101 / D106 的如实文案）

| 事实 | 页面文案（**不夸大**） |
|---|---|
| PENDING | 「已排队（等待执行线程接单）」 |
| RUNNING | 「执行中」 |
| `cancelRequested: true`（端点 13 的字段——§十三 回写） | 「**已请求取消**——正在执行的步骤会跑完才停」（D106 逐字） |
| FAILED | 「失败于步骤 `<failedStepName>`」 |
| CANCELLED | 「已取消」 |
| SUCCEEDED | 「成功」 |

- **取消**（端点 15）：无 428（`04` §一 的 11 处不含它）；点击即置位 + 失效详情 key；
  按钮在终态**不渲染**（前端侧预防 `CI_RUN_ALREADY_FINISHED`——后端仍拒）；
- **重试**（端点 16，**428 确认**——query `?confirmed=true`）：202 → `navigate` 到新 run；
  确认文案：「**从头重跑**（不是从失败点）——CI 步骤的幂等性**不由平台保证**」（D7 逐字）；
- ⚠️ 重试在**所有终态**都可用（含 SUCCEEDED——「重跑」是常态需求，`02` §4.2 的「终态重试 = 新 run」
  正是为此）。

### 6.3 日志流（端点 14 的分段增量）

**渲染规则**（`kind` → 样式）：

| kind | 渲染 |
|---|---|
| `RUN_META` | 灰字一行（运行级事件：开始 / 取消请求 / 结束） |
| `STEP_STARTED` | 分隔标题行「▸ 步骤 `<stepName>` 开始」 |
| `STEP_OUTPUT` | 等宽 `<pre>`**原样**（`whitespace-pre-wrap break-all`）——已脱敏（D105）；⚠️ **不做** markdown / 高亮（M13 §3.3 同款渲染纪律；只经 React 文本节点） |
| `STEP_FINISHED` | 状态行：「✓ 结束 · 退出码 0 · 12.3s」/「✗ …」（失败原因见 §6.4） |

**轮询**（打开页面即开始；终态停止）：

- 首次：端点 14（**无 `afterSeq`**）→ 取全部段 + `nextAfterSeq` + `runStatus`；
- 之后每 **3 秒** `14?afterSeq=<nextAfterSeq>` 追加（间隔常量 `LOG_POLL_INTERVAL_MS = 3000` 进
  `ci-display`——与 M13 的跟随同值）；`runStatus` 让轮询**一次拿到「状态 + 新日志」**（少一半请求）；
- **`runStatus` 变终态** → 停轮询 + 失效端点 13 的 key（把 `finishedAt` 等终态字段补齐一次）；
- **组件卸载清理**（`AbortController` + `clearInterval`——M13 §3.4 的三条停止条件同款：
  否则返回上一页还在后台打接口）；
- ⚠️ 轮询期间的失败**静默**（下一轮自动重试——首屏的错误态负责可见性；M13 §3.7 同款）。

### 6.4 ⚠️ 失败原因与「危险命令被拒」的呈现（本模块的大事）

三种失败在 `STEP_FINISHED` 的 payload 里是**后端写好的中文人话**（措辞归写侧）：

| 场景 | meta 文案（后端组装；⚠️ 含错误码字样，便于检索与对照文档） |
|---|---|
| 非零退出 | 「失败：退出码 1」 |
| **命中危险命令策略（fail-closed）** | 「**步骤被平台拒绝**：命中危险命令规则 `<ruleId>`（`CI_STEP_DANGEROUS_COMMAND`）——请改写或拆掉该步骤」（⚠️ **不写「找管理员确认」**——M14 无确认面，`02` §七 的防误导判据） |
| 执行通道异常（502 / 504） | 「失败：无法连接执行器 / 执行超时」 |

- 前端**不做「错误码 → 原因」的再解释**（它是**日志文本**不是 API 错误码——「这是世界的记录，
  不是请求的失败」的同族判据）；
- `failedStepName` 的步骤标题行**加破坏性色**（唯一的样式强调——让「哪一步炸了」一眼可见）；
- ⚠️ `failedStepName` 之后若仍有步骤段（理论上不该有），**原样渲染**（前端不裁剪事实）。

### 6.5 ⚠️ 跟随行为（**刻意**，写下来防「看起来像没做」）

- 追加新段后：**若视口已在底部附近（≤ 80px）→ 自动滚到底**；否则**不动视口** + 显示
  「⬇ N 段新日志」按钮（点击才滚）——M13「不把视口拽走」纪律 + 实时尾随的常识例外；
- **输出已截断**（`truncated: true`）：段尾一条灰提示「本段输出被截断（上限见 `/ci/limits`）」
  ——⚠️ 截断是**状态位不是错误**（`04` §四）。

---

## 七、仓库 `/ci/repositories`（8 号页）

### 7.1 列表

| 列 | 内容 |
|---|---|
| 名称 | `name` |
| 提供商 | `providerKind` badge（GITEA / GITLAB / GITHUB） |
| 仓库地址 | `repoUrl`（等宽、截断、`title` 全量） |
| 默认分支 | `defaultBranch` |
| 状态 | 启用 / 停用 badge |
| 更新于 | 相对时间 |
| 操作 | 编辑 / **轮换 token** / 删除（全部 `Can ci:repository:manage`） |

⚠️ **列表没有 token 列**（DTO 里没有——形状即防线，`04` §3.1 逐字）。

### 7.2 ⚠️⚠️ Token 的一次性回显（创建 / 轮换的**承重交互**）

端点 2（建）与端点 5（轮换）的响应**全生命周期只出现这一次** `webhookToken`：

```text
确认（428）→ 201 / 200
   ↓ 响应 { webhookToken: "whk_7f3a…", webhookUrl: "/api/v1/ci/webhooks/gitea/whk_7f3a…" }
TokenRevealDialog（关掉就不再显示——仪式感是设计的一部分）
   ├ webhookToken：等宽 + 复制按钮
   ├ webhookUrl：= window.location.origin + 相对路径
   │   （⚠️ 后端只回相对路径——**不猜部署域名**，`04` §3.1）
   ├ 配置指引：「到 <provider> 的仓库设置 → Webhooks：Payload URL 填上面；
   │   事件勾选与 pipeline 的 triggers.webhook.events 一致（push / tag / pull request）」
   └ 警示：「⚠️ 关闭后**不再显示**——现在复制并保存到安全的地方」
```

- 复制用 `navigator.clipboard.writeText` + **失败回落**（非安全上下文 / 权限被拒时——提示手工复制；
  e2e 只断言按钮存在与文本可见，不依赖剪贴板权限）；
- ⚠️ **不做**「重新显示 token」的按钮（不存在的东西不要画入口——形状纪律）；
- 轮换确认文案：「**旧 token 立即失效**——已配置的 webhook 需要更新为新值」（`02` §2.3 逐字）。

### 7.3 新建 / 编辑 / 删除

| 项 | 规则 |
|---|---|
| `providerKind` | 新建：三选一；⚠️ **编辑时不显示**（`02` §2.3 的行为表里没有改 provider——换 provider = 新建） |
| `repoUrl` | 新建：必填；⚠️ **只接受 `https://`**（前端提示 + 后端值对象拒）；⚠️ 编辑时不显示（`04` 端点 3 = 改名 / 分支 / 启停，**无 URL**） |
| `defaultBranch` | 默认 `main` |
| `checkoutSecretKey` | 可空；提示「引用『秘密』里的**键名**——脚本用 `$NX_SECRET_<键>` 读」（⚠️ 它是键名不是值）。⚠️ **v1 只在新建时设置**——编辑态**不显示**（改它 = 删建；`02` §2.3 的行为表没有改它，实现期定案；登记为可增强项） |
| `enabled` | 开关；文案「停用后来自该仓库的 webhook 不再触发」（⚠️ 外部侧是 **202 `triggered:false` 静默**——外部不告知，这是设计） |
| 删除 | destructive + `?version=&confirmed=`：「流水线与运行历史保留；webhook 不再触发」 |

---

## 八、执行器 `/ci/runners`

- **纯只读**（`ci:runner:view` 已并入 view——`05` §1.1）：页面没有任何写动作；
- 列：服务器名 / 在线 badge / **被 N 条流水线引用**（badge 组或「N 条」+ 展开——数据源端点 24 的
  `usedByPipelines`）；
- ⚠️ **两种空分得开**（照 M13 §3.5）：

| 状态 | 页面 |
|---|---|
| `degradations` 含 M10 不可用 | **降级提示条**（文案来自后端 `hint`）+ 表格空态「**未取得执行器（见上方说明）**」 |
| `degradations` 空 + 列表空 | 「M10 里还没有服务器——先到『服务器』模块添加，流水线才有地方跑」 |

- ⚠️ **不做**「在这里加服务器」（不接线 M10 的写面——职责边界：服务器归 M10）；
- 「被引用」为空 → 「未被任何流水线使用」（灰）——这是**可行动的信息**（该用它或该清理它）。

---

## 九、变量 `/ci/variables`

### 9.1 列表

| 列 | 内容 |
|---|---|
| 键名 | `key`（等宽） |
| 作用域 | `pipelineId: null` → 「租户级」；否则 → pipeline 名（服务端补齐） |
| 值 | ⚠️ **明文显示**（v1 列表含 value——`04` 端点 18；变量非秘密）——等宽 + 截断 + `title` 全量 |
| 更新于 | 相对时间 |
| 操作 | 删除（`Can ci:secret:manage`；前端 `ConfirmDialog`——**无 428**，`04` 的 11 处不含它） |

### 9.2 新建 / 编辑（端点 19 = **upsert**）

- 字段：键名 / 作用域（租户级 或 pipeline 下拉）/ 值；
- ⚠️ 键名形状（`[A-Z][A-Z0-9_]{0,63}`）**只做输入提示**（不是复刻校验器——后端拒直出
  `CI_VARIABLE_INVALID`）；
- ⚠️ 提交按钮旁小字「同名同作用域将**覆盖旧值**」（端点是「新建 / 更新」——**如实告知**）；
- 409 `CI_SECRET_KEY_CONFLICT` → 「这个名字已被**秘密**占用——两者不能同名（防写错名字的静默陷阱）」；
- ⚠️ 编辑态键名与作用域**禁用**（改键名 = 删旧建新——避免 upsert 语义下「旧的悄悄没删」）。

---

## 十、秘密 `/ci/secrets`

### 10.1 列表（⚠️ **没有任何值**）

| 列 | 内容 |
|---|---|
| 键名 | `key`（等宽） |
| 作用域 | 同 §9.1 |
| 轮换号 | `rotationNo`（写入新值 +1） |
| 更新于 | 相对时间 |
| 操作 | 删除（**428 确认**） |

⚠️ **行上没有「查看」「编辑」**——值 write-only（`04` 端点 21 的形状即防线；
页面**不存在**任何显示值的组件——**这是设计，不是遗漏**）。

### 10.2 新建（端点 22——**428**）

- 字段：键名 / 作用域 / 值（`type=password` + 显隐开关——**只影响输入回显，不影响 write-only**）；
- 提交成功后：**清空表单 + 关闭** + 提示「已保存——值无法再取回；要换值请再建一次（轮换号 +1）」；
- ⚠️ 常驻小字：「保存后**无法取回**；脚本用 `$NX_SECRET_<键>` 读取；**不要**把值打印进构建日志
  ——平台只脱敏**自己注入的原始值**，脚本自己打印的变体不受控」（`05` §2.1 的残余风险逐字）；
- 与变量同名 → 409（§9.2 的反向）。

### 10.3 删除（端点 23——**428**）

- destructive：「使用该键的脚本步骤会拿不到值（**运行会失败**）——先改 pipeline 再删」。

---

## 十一、权限与页面可见性

| 层级 | 机制 | 说明 |
|---|---|---|
| **菜单** | 模块启用过滤（`resolveNavItems`） | ⚠️ **实测（2026-10-13）：菜单<u>不</u>按权限过滤**——只按模块启用；M13/M17 文档里「按权限隐藏菜单」的说法与代码不符，已登记 **O-52**（`docs/OPEN-DECISIONS.md`）。**本模块按现状设计**（不依赖菜单隐藏），且**不复制那句误述** |
| **页面** | 路由级 `RequirePermission("ci:pipeline:view")` | 8 页全挂 view（§二）；⚠️ **无 ci 权限者会看到菜单、点进来吃 403**——这是现状平台行为（O-52 的选项 ① 若拍板实现，本模块无需改动） |
| **按钮** | `Can` 逐点判 | 下表 |

⚠️ **「不渲染」vs「禁用 + 说明」的判据**（照 M12 §4.2）：「不渲染」= 用户不知道有这个功能；
「禁用 + 说明」= 用户**看得见结果**、但不该动它。**本模块的落点**：

| 位置 | 权限 | 处置 |
|---|---|---|
| 新建流水线 / 触发 / 取消 / 重试 / 保存 YAML / 启停 / 删除 | manage / trigger | **不渲染** |
| 仓库的三个按钮 | `ci:repository:manage` | **不渲染** |
| 变量 / 秘密的写按钮 | `ci:secret:manage` | **不渲染** |
| **YAML 编辑器（详情页只读档——§4.3）** | `ci:pipeline:manage` | **禁用 + 说明**——⚠️ **本模块唯一一处**（内容对解释运行是必要的可见事实） |

- ⚠️ `TENANT_MEMBER`（只有 view）看到的：6 个菜单项 + 所有列表 + 运行详情与日志（已脱敏）+
  YAML 只读档——**每一个写按钮都不渲染**（`05` §2.1「成员只能看，不能放」在界面上的落点）；
- ⚠️ 前端守卫只是体验优化——**真正的拦截在后端**（绕过前端直接调接口同样被拒）。

---

## 十二、组件复用、模块内组件与 lib

### 12.1 复用（§35 的落点）

| 组件 | 来源 | 复用方式 |
|---|---|---|
| `Can` / `RequirePermission` | `@/app/permissions` | 直接复用 |
| `DataTable` / `DataState` | `@/components/` | 直接复用（列表 / 四态） |
| `ConfirmDialog` / `FormDialog` | `@/components/dialog`、`@/components/form` | 直接复用（确认 / 表单弹窗）；⚠️ YAML 编辑器页与 TokenRevealDialog 是**自持状态** → 用**原生 `Dialog`**（照 M12 `ProbesPage` 的既有手法） |
| `Table` / `Dialog` / `Badge` / `Switch` / `Select` / `Alert` / `Input` / `Label` / `Button` | `components/ui/` | 直接复用 |
| ⚠️ `roleAtLeast` / `ProjectLayout` | —— | ❌ **不需要 / 不复用**（CI 是**租户级**能力，不在项目下——与 M13 同款判据） |

⚠️ **`components/ui/` 里没有的组件不新增**（与 M12/M13 同一条纪律）。

### 12.2 模块内组件（`modules/cicd/components/`——**不跨模块**）

| 组件 | 用在哪 | 说明 |
|---|---|---|
| `RunsTable` | 运行列表页 / 流水线详情的历史区 | 同一个 run 表格两处出现 → 模块内抽一次（不涉上提） |
| `TriggerRunDialog` | 流水线列表 / 详情 | 触发 + 变量覆盖 + 428（§3.5） |
| `TokenRevealDialog` | 仓库页 | 一次性回显（§7.2） |
| `TriggersForm` | 流水线详情 / 新建流水线弹窗 | ⚠️ **实现期补充（2026-10-14）**：§4.5 写着「触发（**同 §4.4**）」—— 同一份表单两处出现，按「同一形状多处 → 抽形状的家」抽出（`MEMORY.md` 1.8）。⚠️ 本表的三个组件是**写作时想到的**，不是穷举；第 4 个是写代码时按纪律补的，如实登记于此 |

### 12.3 lib 三件（照 M13/M17 的既有布置，各带测试）

| 文件 | 内容 |
|---|---|
| `lib/ci-keys.ts` | 查询 key 集中一处（⚠️ 参数进 key——否则翻页拿到上一份） |
| `lib/ci-display.ts` | `formatRunStatus`（五态中文）/ `formatTriggerKind` / `describePipelineTriggers`（badge 派生）/ `formatDuration`（`startedAt→finishedAt`，活跃时算到「现在」）/ `formatRelativeTime` / `formatCiTime`（`zh-CN`，`hour12: false`）/ `PIPELINE_TEMPLATE` / `LOG_POLL_INTERVAL_MS = 3000` / `RUNS_REFETCH_MS = 5000` |
| `lib/ci-error-messages.ts` | `describeCiError()`（**没有映射时回落后端 `message`**——设计内行为）+ 至少覆盖：`CI_PIPELINE_DISABLED`（「先启用再触发」）/ `CI_REPOSITORY_DISABLED` / `CI_YAML_INVALID` / `CI_YAML_FORBIDDEN_SYNTAX`（「不支持锚点 / 别名 / 类型标签」）/ `CI_DEFINITION_INVALID` / `CI_RUN_ALREADY_RUNNING`（§3.5）/ `CI_RUN_ALREADY_FINISHED` / `CI_VERSION_CONFLICT`（「重新载入」）/ `CI_SECRET_KEY_CONFLICT` / `CI_SECRET_INVALID` / `CI_VARIABLE_INVALID` / `CI_RUNNER_SERVER_NOT_FOUND`（「到执行器页确认服务器还在」） |

⚠️ **O-33 守卫纳入**：`frontend/src/guard/error-message-parity.test.ts` 的 `MODULE_PREFIXES` 加
**`"CI_"`**（第 8 个模块前缀）、`BACKEND_ENUMS` 加 `CiErrorCode.java`；每条有意差异逐条登记进
`KNOWN_DIFFERENCES`（同时钉住两侧快照）。

### 12.4 ⚠️ TD-15：代码编辑器上提（**已结清** —— 2026-10-14）

- **现状（上提前）**：M17 `QueryPage` 的 SQL 编辑器（等宽 `textarea` + 静态行号栏 +
  `spellCheck={false}` + `resize-y`）与本模块的 YAML 编辑器是**同一形状**；
- ✅ **已执行**：上提到 **`frontend/src/components/code-editor/`**（`CodeEditor` +
  7 例测试）—— ① M17 `QueryPage` 改引用（**行为一字不变**；M17 前端门禁全绿）；
  ② **顺手修掉既有小缺陷**：行号栏随滚动同步（`transform: translateY(-scrollTop)`，
  原写法不监听滚动 → 长文滚动后行号错位）；③ 本模块的 YAML 编辑器用同一个组件
  （`minHeight={480}`、只读档走 `disabled`）；
- **守卫**（`frontend/src/guard/code-editor-single-home.test.ts`，3 例）：源码扫描两个惯用写法
  只允许共享层 —— ① `select-none` 与 `font-mono` **同一行**；② `spellCheck`（**先滤注释行**）；
  ③ 共享层必须真的含这两个形状（防「两边都空」假绿）；
  ⚠️ 盲区如实登记：换一种类组合自造行号栏扫不到（「守卫覆盖的是它扫的那些文件，不是它针对的那类缺陷」）；
- **红验证（已做）**：临时加一份 `Probe.tsx` → 守卫精确报出两条 offenders → 复原。

---

## 十三、⚠️ 本稿对上游文档的回写清单

> ✅ = **已执行**（2026-10-13，本稿写作时）；⏳ = **实现期执行**（写代码前逐条做——照 M13 的节奏）。

| # | 对象 | 回写内容 | 状态 |
|---|---|---|---|
| 1 | §34（权威文档） | CI/CD 段补 **`Repositories`** 第 9 项 + 日期注记（8 页清单） | ✅ |
| 2 | `00-scope.md` §1.3 / §3.11 | 「7 页」→「**8 页**」+ 第 8 页的由来指向 `07` §一 | ✅ |
| 3 | `04-api-contract.md` §一 | ⚠️ **校正内部矛盾**：二次确认「共 7 处」→ **11 处**（补 #5 轮换 / #16 重试 / #22 建秘密 / #23 删秘密——与端点表对账）+ **位置规则**（有正文走 body、无正文动作/删除走 query） | ✅ |
| 4 | `04` 端点 6/8/13 | 响应加 **`runnerServerName`**（服务端经 M10 `ServerQueryFacade` 批量补齐；M10 不可用 → `null` + `degradations`）；端点 6 行另含 **`repositoryId` + `repositoryName`** + **`version`**（行级动作的乐观锁——照 M17 视图形状）；端点 6 的 `lastRun` 子对象定稿 **`{runId, status, createdAt, finishedAt}`** | ✅ |
| 5 | `04` 端点 13 | 响应加 **`cancelRequested`**（UI 展示「已请求取消」——§6.2） | ✅ |
| 6 | `04` §2.1/§2.2 | DELETE 的 **`version` + `confirmed` 走 query**（照 M17 形状——§3.4/§7.3 的实现依据） | ✅ |
| 7 | `04` §3.3 | 日志响应示例补 **`STEP_FINISHED` 的失败文案样例**（三种——§6.4 的确定性文案） | ✅ |
| 8 | `ROADMAP.md` | 技术债表加 **`TD-15`**（代码编辑器上提——M14 实现期结清） | ✅ |
| 9 | `01-module-design.md` §3.1 依赖表 | M10 行 `ServerQueryFacade` 用途加「pipelines / run 补 `runnerServerName`」 | ✅ |
| 10 | `docs/OPEN-DECISIONS.md` | 新增 **O-52**（「无权限 → 菜单不显示」在代码里不存在——M13/M17 的误述 + 两条路待定） | ✅ |

⚠️ **如实登记**：第 3 条不是「本稿发明的新决定」——是修一处**已存在的自相矛盾**（`04` §一 的散文
与其自己的端点列；**逐端点思考过的表是对的**一侧——变量与秘密在同一权限点上被刻意区分成
「不确认 / 确认」，散文只是旧了）。
⚠️ **端点总数不变（25）**——其余全是**字段级**补充（「UI 要显示的值没有出口」的一族，
与 M13 端点 9 那次「加端点」性质相同，只是这次不需要新端点）。

---

## 十四、下一步

`08-reference-projects.md`（§53 格式：**Woodpecker** —— ⚠️ §54 该段无 License 字段 →
**一手核验 LICENSE 正文**并给结论（预判 AGPL-3.0 → 只可思路参照，照 Loki 的同族处置）；
另引用 snakeyaml 的已知课题作为 `01` D103 的外部依据）→ `09-test-plan.md`
（页面用例的编号在 `09` 定稿分配；⚠️ 页面用例**必须**包含「**从侧栏进入**」而不是直接跳 URL；
e2e 的候选断言面：YAML 保存往返（revisionNo+1）/ 触发 → 202 → 自动跳运行详情 /
日志轮询出现新段 / 仓库创建的 **token 一次性回显**）。
