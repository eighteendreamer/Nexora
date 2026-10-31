# Nexora_Deployment（M15）　07　前端页面

> 承接 `00` §三（§34 缺口）、`04`（18 端点）、`05`（5 个权限点）。
> ⚠️ **本模块的页面全部是新增的** —— §34 的页面清单里**没有「部署」段**（`00` §三）。

---

## 一、⚠️⚠️ §34 里没有「部署」段（本模块 4 页全部是新增）

**事实**（2026-10-17 逐行核实）：§34 的段是
`工作台 / 企业 / 项目 / 测试 / 运维 / CI/CD / 监控 / …`；
「Deployment」只作为**工作台的一个卡片**出现。

**缺口演示**：

```text
新租户打开侧栏 → 有「流水线 / 运行 / 仓库 …」（M14）→ **没有「部署」**
→ 部署目标建不出来 → 发布单无从发起 → §25 的 8 项业务在界面上不存在
```

**处置**：新增 **4 页**（§二）；**回写 §34**（新增 `## 部署` 段）。

---

## 二、页面清单（**4 页**）与侧栏注册（**3 项**）

| # | 路由 | 页面 | 路由权限 | 端点（`04`） |
|---|---|---|---|---|
| 1 | `/deploy` | **发布**（列表 + 发起 + 审批入口） | `deployment:view` | 9 / 10 / 18 |
| 2 | `/deploy/releases/:id` | **发布详情**（阶段时间线 + 审批 / 执行 / 取消 / 回滚） | `deployment:view` | 11 / 12 / 13 / 14 / 15 / 16 / 17 |
| 3 | `/deploy/targets` | **部署目标**（含四段命令与健康检查） | `deployment:view` | 4 / 5 / 6 / 7 / 8 |
| 4 | `/deploy/environments` | **环境**（含 `PROTECTED` 审批策略） | `deployment:view` | 1 / 2 / 3 |

⚠️ **4 页全挂 `deployment:view`**（读权限点单一 —— 与 M13/M14/M17 同形）；
写能力在**按钮级**用 `Can` 逐点判（§七）。**没有一页挂 `config:manage`**
（路由级挂 manage 会制造「能读不能写的人连页面都打不开」的死角）。

### 2.1 侧栏注册 **3** 项（一次注册齐）

| `to` | `label` | `icon`（lucide-react —— **已逐个核实存在**，2026-10-17） |
|---|---|---|
| `/deploy` | 发布 | `Rocket` |
| `/deploy/targets` | 部署目标 | `Target` |
| `/deploy/environments` | 环境 | `Layers` |

⚠️ 为什么是 3 项而不是 4：**发布详情是下钻**（从列表点进去；发起成功后自动跳转）。

### 2.2 菜单归属与 order

- 侧栏是扁平列表（`resolveNavItems` 按模块 `order` 排序后摊平）；
- `order: 160`（**读自** `application.yml` 的 `nexora.modules.deployment.order: 160` —— 实测）；
  渲染在 M14（150）与 M16（170）之间；
- `name: "deployment"` / `artifact: "Nexora_Deployment"` / `displayName: "部署"` —— 与后端逐字一致。

⚠️ **菜单不按权限过滤**（平台现状 —— `O-52`）：本模块**按现状设计**，
**不复制** M13/M17 文档里「无权限 → 菜单不显示」那句误述。

---

## 三、发布列表 `/deploy`

### 3.1 布局

```text
[标题行]  发布                        [＋新建发布]   ← Can deployment:release:create
[筛选行]  环境▾ 目标▾ 状态▾
[表格]    版本 | 环境 | 目标 | 状态 | 发起人 | 发起时间 | 操作（查看）
[底部]    分页
```

### 3.2 表格列

| 列 | 内容 |
|---|---|
| 版本 | `versionLabel`（链接 → 详情）；⚠️ `kind=ROLLBACK` 的加一个 `回滚` 小 badge |
| 环境 | `environmentNameSnapshot` |
| 目标 | `targetNameSnapshot` |
| 状态 | **badge**（八态中文 + 色调，§八 的 `deploy-display`） |
| 发起人 | `requestedBy` |
| 发起时间 | **相对时间** + `title` 绝对时间 |
| 操作 | 「查看」 |

⚠️ **状态是这一页最重要的信息**：`PENDING_APPROVAL`（待审批）用**醒目色**
（它是「有人在等」——列表里最该被看见的状态）。

### 3.3 ⚠️ 三种「空」要分得开

| 状态 | 页面必须 |
|---|---|
| 列表空 + **环境也空** | 「还没有环境 —— 部署要先有环境（生产环境建议设为受保护）」+ 按钮「去建环境」→ `/deploy/environments` |
| 列表空 + 有环境但**目标也空** | 「还没有部署目标 —— 发布要知道往哪台机器、哪个目录发」+ 按钮「去建目标」→ `/deploy/targets` |
| 列表空 + 有目标 | 「还没有发布记录」+「新建发布」 |
| 有数据 | 正常渲染 |

⚠️ **第三种空**是 v1 才有的：`00` §三 的缺口演示就是「第一个目标建不出来」——
所以前两种空**必须**一键到对应页面（否则用户卡在死链上）。

### 3.4 新建发布（弹窗）

- 字段：**目标**（下拉，显示「环境 / 目标名」，**必填**）/ **版本号**（`versionLabel`，必填）/
  **制品引用**（可空；占位符给 `harbor.example.com/app:1.2.3`）；
- ⚠️ 常驻小字：「制品引用只是**记录**（M16 交付前平台不下载它）—— 它会被作为
  `NX_RELEASE_ARTIFACT` 传给部署脚本」；
- ⚠️ 目标停用 → 下拉里**禁用**该项并标注「已停用」（而不是让它选完再 409）；
- 提交（428 由弹窗内的确认承担）→ **201** → `navigate("/deploy/releases/" + id)`
  （发起完一定要看结果 —— 尤其是 `PENDING_APPROVAL` 的「等谁批」）；
- 409 `DEPLOY_RELEASE_ALREADY_ACTIVE` → 文案映射（§八）：
  「这个目标已有一条未结束的发布（编号见后端消息）—— 先处理它」。

### 3.5 筛选

- 三个筛选 = **服务端参数**（`04` 端点 9：`environmentId` / `targetId` / `status`）；
- 环境与目标的下拉数据源 = 端点 1 / 4（取大页 —— 数量级小）。

---

## 四、发布详情 `/deploy/releases/:id`（⭐ 主页面）

### 4.1 布局（三段）

```text
[头部]   版本 · 状态 badge · 环境/目标 · 发起人 + 时间 · 审批人 + 时间
[动作]   按状态渲染（§4.3）                    ← 逐按钮 Can 判
[历史]   阶段时间线（PRE_CHECK → BACKUP → DEPLOY → HEALTH_CHECK → ROLLBACK）
```

### 4.2 ⚠️ 头部必须显示的事实

| 字段 | 为什么 |
|---|---|
| `protectionSnapshot` | 「这次发布**当时**是不是受保护的」——之后环境改级别**不影响**它（`02` §4.1 的快照） |
| `requestedBy` / `approvedBy` | **四眼的证据**：两个不同的名字（或同一个名字 + `NORMAL` 快照） |
| `rejectReason` | `REJECTED` 时显示（它是「为什么没发」的全部答案） |
| `failedStage` | `FAILED` / `ROLLED_BACK` 时显示（**哪一段炸了**） |

### 4.3 ⚠️ 动作区按状态渲染（**这是本页最容易做错的地方**）

| 状态 | 渲染的动作 |
|---|---|
| `PENDING_APPROVAL` | **通过** / **拒绝**（`Can deployment:release:approve`） |
| `APPROVED` | **开始执行** / **取消**（`Can deployment:release:operate`） |
| `RUNNING` | ❌ 无动作 + 说明：「执行中不能取消 —— 中途打断会留下不知道是哪个版本的状态；结束后可发起回滚」 |
| `SUCCEEDED` | **回滚**（`Can deployment:release:create`） |
| `FAILED` / `ROLLED_BACK` | ❌ 无动作 + 说明：「这次发布已结束 —— 要再发一次请到列表新建」 |
| `REJECTED` / `CANCELLED` | ❌ 无动作 |

⚠️⚠️ **本模块唯一的「禁用 + 说明」**（`01` D215）：
**审批按钮在「自己发起的发布」上禁用**，并显示「不能审批自己发起的发布（四眼原则）」。
- 为什么不是「不渲染」：不渲染会让人以为**没有审批功能**（而实际上有，只是不该由他批）；
- 后端仍会拒（409 `DEPLOY_SELF_APPROVAL`）—— 前端只是提前告知。

⚠️ **「回滚」的确认文案**（§64 的严肃性）：
「将对「环境 / 目标」发起一次**回滚发布**（回到上一个成功版本）——
它会**再走一遍审批与五段流程**，不是瞬时撤销。」

### 4.4 阶段时间线

- 每段一条：`stage` 中文 + 状态 badge + `exitCode` + `output`（`<pre>` 原样，`whitespace-pre-wrap break-all`）
  + 耗时；
- ⚠️ **同 stage 多条是正常的**（健康检查重试）—— 时间线按 `id` 顺序**平铺**，
  **不要**按 stage 分组（分组会让「第 2 次健康检查才过」这件事看不出来）；
- ⚠️ `SKIPPED` 的段显示「未配置 / 跳过」灰字，**不显示退出码**（`null` 不是 0）；
- ⚠️ `truncated: true` → 段尾灰提示「本段输出被截断（上限见限额）」—— **截断是状态位不是错误**；
- ⚠️ **失败阶段**（= `failedStage`）的标题行加**破坏性色**（唯一的样式强调）；
- ⚠️ 页面底部常驻一行（`01` D210 的如实告知）：
  「部署输出**未脱敏** —— 请不要在部署脚本里打印凭据」。

### 4.5 执行中的刷新

- `RUNNING` 时**轮询**（`refetchInterval: 5000` —— 部署阶段比 CI 慢，5 秒足够）；
- 变终态 → 停轮询（与 M14 的运行列表同款 `refetchInterval` **函数形式**）。

---

## 五、部署目标 `/deploy/targets`

### 5.1 列表

| 列 | 内容 |
|---|---|
| 名称 | `name`（点开编辑） |
| 环境 | `environmentName`（⚠️ 目标的**归属**，不是可随意换的属性） |
| 服务器 | `serverName`（M10 补齐；`null` → `#<serverId>（名称不可用）`） |
| 部署目录 | `deployPath`（等宽、截断、`title` 全量） |
| 健康检查 | 「3 次 / 5s」或「未配置」 |
| 启用 | 启用 / 停用 badge |
| 更新于 | 相对时间 |
| 操作 | 编辑 / 删除（`Can deployment:config:manage`） |

#### 5.1.1 「列表空」有三种，不能混

| 状态 | 界面 | 判据 |
|---|---|---|
| 真的没有部署目标 | 列表空（0 行） | 信封 `degradations` 为空 |
| **有目标、M10 不可用** | 列表**照常返回**（200，行数真实），每行服务器列 `#<serverId>（名称不可用）`，**顶部一条原因提示** | 信封带 `DEPLOY_SERVER_NAME_UNAVAILABLE` |
| 有目标、M10 正常 | 正常渲染 `serverName` | 信封 `degradations` 为空 |

第二行如果只靠行内后缀，用户会以为「这台机器本来就没名字」，进而**去删目标或重建服务器** ——
顶部提示存在的全部意义就是拦住这个动作。兜底句必须含「**这不代表服务器不存在**」，
这条措辞由 `lib/deploy-error-messages.test.ts` 钉住（不是文案偏好，是判据）。

⚠️ M15 全部后端源码里**只有 `DeployTargetController:83` 一处**发降级；
其余 6 个读端点一个都不带，`api.ts` 里它们必须保持 `api.get`（`api.test.ts` 双向守着）。

### 5.2 新建 / 编辑（弹窗，**较宽**）

| 字段 | 规则 |
|---|---|
| 名称 | 同环境内唯一 |
| 环境 | **新建时可选；编辑时禁用 + 说明**「换环境 = 新建一个目标」 |
| 服务器 | 下拉（M10 投影）；⚠️ M10 不可用 → 空下拉 + 明确提示（不是静默空） |
| 部署目录 | 绝对路径提示（`/opt/app`）；⚠️ **前端只提示，不校验**（后端 400 直出） |
| 四段命令 | **`CodeEditor`**（共享层，TD-15）—— 多行 shell，`minHeight` 96 |
| 健康检查重试 / 间隔 | 数字输入（1–10 / 1–60） |
| 启用 | Switch |

⚠️ **`deployCommand` 必填**；其余三段可空（空 = 跳过）。
⚠️ **`PROTECTED` 环境的目标缺 `backupCommand`** → 弹窗里给**警示条**
（不阻止保存 —— 校验在**发起时**，`01` D204），文案：
「这个环境是受保护的：没有备份命令时，发布会被拒绝」。

### 5.3 删除

- destructive 确认：「发布历史会保留；这个目标不再能发起新发布（软删）」。

---

## 六、环境 `/deploy/environments`

### 6.1 列表

| 列 | 内容 |
|---|---|
| **保护级别** | ⚠️ **第一列**：`PROTECTED` → 醒目 badge「受保护 · 发布需审批」；`NORMAL` → 灰「普通」 |
| 名称 | `name` |
| 目标数 | `targetCount` |
| 描述 | `description`（可空） |
| 更新于 | 相对时间 |
| 操作 | 编辑（`Can deployment:config:manage`） |

⚠️ **为什么保护级别是第一列**：它是本模块**最危险的一个开关**（`05` §1.2）——
把它藏在编辑框里，等于让「谁关掉了审批」这件事最难被发现。

⚠️ **没有删除**（环境不可删 —— `02` §2.3）；列表页也就没有删除按钮。

### 6.2 新建 / 编辑

| 字段 | 规则 |
|---|---|
| 名称 | 租户内唯一 |
| 保护级别 | Switch「受保护（发布必须经他人审批）」 |
| 描述 | 可空 |

⚠️⚠️ **把 `PROTECTED` 改成 `NORMAL` 时，确认文案必须写明后果**：
「**将关闭审批** —— 之后这个环境的发布不再需要第二个人同意，且**不产生发布记录**。
（改动本身会进审计）」
—— 这是本模块**唯一**需要「二次确认里再强调一次」的地方。

---

## 七、权限与页面可见性

| 层级 | 机制 | 说明 |
|---|---|---|
| **菜单** | 模块启用过滤（`resolveNavItems`） | ⚠️ **不按权限过滤**（平台现状 `O-52`）；本模块按现状设计 |
| **页面** | 路由级 `RequirePermission("deployment:view")` | 4 页全挂 view；无权限者会看到菜单、点进来吃 403（现状行为） |
| **按钮** | `Can` 逐点判 | 见下表 |

| 位置 | 权限 | 处置 |
|---|---|---|
| 新建发布 / 回滚 | `release:create` | **不渲染** |
| 通过 / 拒绝 | `release:approve` | **不渲染**；⚠️ **自己发起的 → 禁用 + 说明**（§4.3） |
| 开始执行 / 取消 | `release:operate` | **不渲染** |
| 环境与目标的写 | `config:manage` | **不渲染** |

⚠️ `TENANT_MEMBER`（只有 view）看到的：3 个菜单项 + 全部列表 + 发布详情与阶段时间线
（含命令原文与输出）+ **每一个写按钮都不渲染**。

---

## 八、组件复用、模块内组件与 lib

### 8.1 复用（§35 的落点）

| 组件 | 来源 | 复用方式 |
|---|---|---|
| `Can` / `RequirePermission` | `@/app/permissions` | 直接复用 |
| `DataTable` / `DataState` | `@/components/` | 直接复用（列表 / 四态） |
| **`CodeEditor`** | `@/components/code-editor/` | ⚠️ **TD-15 已上提**（M14 结清）—— 本模块直接用（命令编辑） |
| `ConfirmDialog` / `Dialog` / `Badge` / `Switch` / `Select` / `Input` / `Label` / `Button` / `Alert` | `@/components/` | 直接复用 |
| `roleAtLeast` / `ProjectLayout` | —— | ❌ **不需要**（部署是**租户级**能力，不在项目下） |

⚠️ **`components/ui/` 里没有的组件不新增**。

### 8.2 模块内组件（`modules/deployment/components/`）

| 组件 | 用在哪 | 说明 |
|---|---|---|
| `ReleaseStatusBadge` | 发布列表 / 详情 / 目标页（最近发布） | 八态 → badge 文案 + 色调；**两处以上**出现才抽 |

⚠️ **阶段时间线不抽**：只有详情页一处用（`MEMORY.md` 1.8：只有一个调用点的抽象是负债）。
⚠️ **新建发布弹窗不抽**：只有列表页一处。

### 8.3 lib 三件（照 M13/M14 的既有布置，各带测试）

| 文件 | 内容 |
|---|---|
| `lib/deploy-keys.ts` | 查询 key 集中一处（⚠️ 参数进 key） |
| `lib/deploy-display.ts` | `formatReleaseStatus`（八态中文）/ `releaseStatusTone` / `formatStage`（五段中文）/ `isActiveStatus` / `isTerminalStatus` / `formatDuration` / `formatRelativeTime` / `formatDeployTime` / `describeProtection` / `DEPLOY_RELEASE_REFETCH_MS = 5000` |
| `lib/deploy-error-messages.ts` | `describeDeployError()`（**没有映射时回落后端 `message`**）+ 覆盖 **19 个**：`DEPLOY_RELEASE_ALREADY_ACTIVE` / `DEPLOY_SELF_APPROVAL` / `DEPLOY_RELEASE_STATE_INVALID` / `DEPLOY_BACKUP_REQUIRED` / `DEPLOY_TARGET_DISABLED` / `DEPLOY_TARGET_PATH_INVALID` / `DEPLOY_TARGET_COMMAND_INVALID` / `DEPLOY_TARGET_HEALTH_INVALID` / `DEPLOY_VERSION_CONFLICT` / `DEPLOY_SERVER_NOT_FOUND` / `DEPLOY_EXECUTOR_UNAVAILABLE` / `DEPLOY_NAME_INVALID` / `DEPLOY_VERSION_LABEL_INVALID` / `DEPLOY_ARTIFACT_REF_INVALID` / `DEPLOY_ENVIRONMENT_NAME_DUPLICATE` / `DEPLOY_TARGET_NAME_DUPLICATE` / `DEPLOY_ENVIRONMENT_NOT_FOUND` / `DEPLOY_TARGET_NOT_FOUND` / `DEPLOY_RELEASE_NOT_FOUND` |

⚠️ **20 个码里只映射 19 个**：**`DEPLOY_STEP_DANGEROUS_COMMAND` 不映射** ——
它发生在**执行期**，那时 HTTP 响应早已是 202；页面上它是**阶段时间线里的一行文本**
（由后端写好的中文人话），**不是 API 错误码**。
→ 前端**不做**「错误码 → 原因」的再解释（与 M14 `07` §6.4 同一判据）。
⚠️ O-33 的守卫**允许**前端只覆盖子集（未覆盖的码回落后端 `message`，是**设计内行为**）。

⚠️ **O-33 守卫纳入**：`frontend/src/guard/error-message-parity.test.ts` 的
`MODULE_PREFIXES` 加 **`"DEPLOY_"`**（第 9 个模块前缀）、`BACKEND_ENUMS` 加
`DeploymentErrorCode.java`；每条有意差异逐条登记进 `KNOWN_DIFFERENCES`。

---

## 九、⚠️ 本稿对上游文档的回写清单

| # | 对象 | 回写内容 | 状态 |
|---|---|---|---|
| 1 | §34（权威文档） | 新增 **`## 部署`** 段（发布 / 部署目标 / 环境 3 项 + 发布详情为下钻） | ⏳ **实现期前执行** |
| 2 | `00-scope.md` §三 | 「§34 无段落」的发现与 4 页的由来 | ✅（`00` 已写） |
| 3 | `ROADMAP.md` | M15 块（设计完成）+ `TD-16`（命令组装上提） | ✅（实现期又补：M15 实现块 + `TD-16`/`TD-17` 结清 + `TD-18` 登记） |

---

## 十、下一步

`08-reference-projects.md`：Coolify（**Apache-2.0，一手 LICENSE 已核**）——
逐条写「参考了什么 / 不采用什么」，并核销 §53 的 License 要求；
`09-test-plan.md`：用例编号（从 **1501** 起，避免与 M14 的 1051–1350 冲突）+ 12 条坑
（含 D207/D208/D209 三条**已固化**的教训与 `03` 抓到的 CHECK-NULL 缺陷）。
