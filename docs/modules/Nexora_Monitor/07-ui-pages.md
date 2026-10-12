# Nexora_Monitor　M12　前端页面

> 承接 `00-scope.md` §1.5（页面归位）、`04-api-contract.md` §五。
> ⚠️ **页面清单的权威来源是 §34**（不是 §22 —— 它只给了 5 条路由，且**不完整**）。

---

## 一、§34 的原文归位（**逐条，不概括**）

§34 的「监控」段列了 **8 项**：

| # | §34 原文 | 归位 | 路由 | 说明 |
|---|---|---|---|---|
| 1 | Overview | ✅ **页面** | `/monitor` | 总览（各服务器当前值 + 未恢复告警）—— ⚠️ 同时是**服务器清单的入口** |
| 2 | Server Metrics | ✅ **页面** | `/monitor/servers/:id` | 单台服务器的指标（§22 已给此路由） |
| 3 | **Network** | ⚠️ **标签**（不是页面） | `/monitor/servers/:id` 的标签 | 见 §三 |
| 4 | **Traffic** | ⚠️ **标签**（不是页面） | 同上（§42 的展示档位挂这里） | 见 §三 |
| 5 | Applications | ✅ **页面**（列表 + 详情） | `/monitor/applications` / `:id` | 探测项与探测记录 |
| 6 | **Containers** | ✅ **页面**（已实现，2026-10-12） | `/monitor/containers` | 容器实时指标（cAdvisor，`00-scope` D5）；接口 `GET /monitor/servers/{id}/containers`（契约 §2.6） |
| 7 | Alerts | ✅ **页面** | `/monitor/alerts` | |
| 8 | Rules | ✅ **页面** | `/monitor/rules` | |

⚠️ **§22 只给了 5 条路由**（`/monitor`、`/monitor/servers/:id`、`/monitor/applications/:id`、
`/monitor/alerts`、`/monitor/rules`）—— 与 §34 的 8 项**不一致**：
- §34 多出 **Network / Traffic / Containers**；
- §22 的 `/monitor/applications/:id` **缺列表页**（列表是 §34 的「Applications」这一项）。

→ **以 §34 为准**，并**回写 §22**（`00-scope` §八 第 4 条已登记）。

---

## 二、页面清单（**6 个**）

| # | 路由 | 页面 | 权限 | 说明 |
|---|---|---|---|---|
| 1 | `/monitor` | Overview | `monitor:view` | 服务器卡片 + 告警计数 |
| 2 | `/monitor/servers/:id` | Server Metrics | `monitor:view` | 三标签：Metrics / Network / Traffic |
| 3 | `/monitor/applications` | 探测项列表 | `monitor:view` | 新建 / 编辑 / **立即探测** 按钮逐个走 `Can` |
| 4 | `/monitor/applications/:id` | 探测详情 | `monitor:view` | 探测记录 + 可用率 |
| 5 | `/monitor/alerts` | Alerts | `monitor:view` | 按状态 / 级别过滤；**确认**与**静默**两个动作 |
| 6 | `/monitor/rules` | Rules | `monitor:view` | 规则增改（高危 → 二次确认） |
| 7 | `/monitor/containers` | Containers | `monitor:view` | ✅ 已实现（2026-10-12）：服务器下拉 + 实时指标表 + 手动刷新 |

⚠️ **菜单归属**：`/monitor` 归**侧栏的「运维」段落**（与 M10 的 `/servers`、M11 的 `/resources` 同段），
`order: 130`（**读自** `application.yml` 的 `nexora.modules.monitor.order`）。

### 2.1 ⚠️⚠️ 侧栏注册 **5** 项（2026-10-12 修掉一个真实缺口）

**发现**：此前 `navItems` 只有 `/monitor` **一项** —— 而
`/monitor/applications`、`/monitor/alerts`、`/monitor/rules`（及后来的 `/monitor/containers`）
**没有任何界面入口**（只能手敲 URL）。⚠️ 这是「**交付了但不可用**」的一族
（`MEMORY.md` 2.19）：页面都在、e2e 也全绿（它用**直接跳转 URL** 掩盖了缺口），
而**真实用户找不到**。

**修法**：按 M05/M04/M11 的既有机制（`navItems` 可以有多项）逐页注册：
`监控 / 容器监控 / 应用探测 / 监控告警 / 告警规则`（`module.test.ts` 用「恰好 5 项」钉住）。

⚠️ **判据（写进 `routes.tsx` 的注释）：加页面必须同时加一条 `navItems`** ——
否则「这个页面**怎么被进入**」在评审里**没有落点**。

### 2.2 ⚠️ 容器页的两条硬要求（实现时逐条落地）

1. ⚠️⚠️ **「两种空」必须分得开**：`degradations` 含 `MONITOR_CADVISOR_UNAVAILABLE` →
   **降级提示**（文案来自后端 `hint`）+ 列表区「未取得容器列表（见上方说明）」；
   `degradations` 为空且列表空 → 「这台服务器上没有容器」。**两句不同的话** ——
   合成一句会让「**没部署 cAdvisor**」被读成「这台机器很干净」；
2. ⚠️ **速率 `null` → 「—」不许补 0**；**CPU% 是单核百分比**（列头标明口径，可超 100）。

---

## 三、⚠️ Network / Traffic 是**标签**，不是页面

### 3.1 判据（`MEMORY.md` 5.4）

> **文档某个数字挡住功能闭环时，先问「这条约束在防什么」。**

§34 在防的是「**页面清单被随意扩张**」。而 **Network / Traffic 是<u>同一实体</u>（一台服务器）
的<u>不同视图</u>** —— 它们与 Server Metrics 共用 `serverId`、共用时间范围选择器、
共用 `GET /monitor/servers/{id}/metrics` 这**一个端点**（只换 `kind`）。

⚠️ **若做成独立页面**，会出现三个路由都接受 `:id`、都有一份时间范围状态 ——
**三份重复**，而「在 Metrics 页选了 24h、切到 Network 页又变回默认」是必然的体验问题。

### 3.2 与 M20 的**同一手法**

M20 把「偏好设置」做成**对话框**（而不是页面），也是「**保住页面清单的约束机制**」
（`Nexora_Notification/07-ui-pages.md` §四）。
⚠️ **两者是同一判据的两次应用**：**页面的<u>数量</u>是约束，视图的<u>组织</u>不是。**

### 3.3 ⚠️ 一处如实登记

`00-scope` §1.5 已把这条归位**列为待你确认**（§九 第 4 条）——
因为它**改的是权威文档（§34）的读法**。⚠️ **本稿按「标签」写**，若你判为「页面」，
则 §二 的清单要加 2 项（`/monitor/servers/:id/network` / `/traffic`），其余不变。

---

## 四、权限与页面可见性

| 层级 | 机制 | 说明 |
|---|---|---|
| **菜单** | `monitor:view` | 无权限则**菜单不显示**（`navItems` + `Can`） |
| **页面** | 路由级 `RequirePermission("monitor:view")` | |
| **按钮** | `Can` **逐个判** | ⚠️ 见 §4.1 |

### 4.1 ⚠️⚠️ 「页面可见 ≠ 按钮可见」

| 按钮 | 权限点 | 权限不足时的表现 |
|---|---|---|
| 新建 / 编辑探测项 | `monitor:probe:manage` | **不渲染**（不是禁用） |
| 立即探测 | `monitor:probe:manage` | **不渲染** |
| 新建 / 编辑规则 | `monitor:rule:manage` | **不渲染** |
| 确认 / 静默告警 | `monitor:alert:handle` | ⚠️ **渲染为禁用 + Tooltip**（见 §4.2） |

### 4.2 ⚠️ 为什么「确认 / 静默」是**禁用**而不是**不渲染**

「新建」类按钮**不渲染**是对的（用户看不到就不会去点）。
而「确认 / 静默」不同：**告警列表是可见的**，用户看到一条 `FIRING` 却**没有任何按钮**，
会以为「界面坏了」。

→ **渲染为禁用 + Tooltip「需要告警处理权限」**（与 M07 的 `RequirementRoleGuard` 同一手法）。

⚠️ **判据：「不渲染」适用于「用户不知道有这个功能」的场景；
「禁用 + 说明」适用于「用户看得见结果、但不该动它」的场景。**

> ⚠️ **实现登记（2026-10-12）**：`components/ui/` 里**没有 Tooltip 组件**，且按纪律
> **不新增**组件 —— 前端用**原生 `title` 属性**达到「悬停说明」的同等效果
> （告警页的「确认 / 静默」按钮：`disabled` + `title="需要告警处理权限（monitor:alert:handle）"`）。
> 若后续共享层提供 Tooltip，替换点只有一处。

### 4.3 ⚠️ 两个高危按钮的**二次确认**

`probe:manage` / `rule:manage` 的操作走**二次确认对话框**
（前端 `confirmed: true`，后端 `CommandSupport.requireConfirmed` 兜底）。

⚠️ **前端确认不是安全边界** —— 后端**必须**也校验（否则绕过界面直接调接口就跳过了）。
⚠️ 后端的错误码是平台的 **428 `CONFIRMATION_REQUIRED`**（不新造）。

### 4.4 ⚠️ 探测项的**类型在编辑时禁用**（2026-10-12 联调补）

`Probe` 的 `kind` **不可变**（`02-domain-model` §3.1 逐字：换类型 = **新建探测 + 停用旧的**）。
→ 编辑既有探测项时，**类型选择器渲染为禁用**，并在下方写明
「类型不可修改，请新建一条并停用旧的」。

- ⚠️ **是「禁用 + 说明」而不是「不渲染」**：用户看得见它现在是什么类型；
  藏起来会让「为什么改不了」变成另一个谜（与 §4.2 同一判据）。
- ⚠️ 后端**也**显式拒绝（400 `MONITOR_PROBE_KIND_IMMUTABLE`）——
  前端只是提前告知，不是边界。
- ⚠️ **为什么不是「允许改」**：2026-10-12 真实浏览器联调暴露过它的前身 ——
  接线层**收下 `kind` 却用旧 kind 校验新 target**，得到「探测 URL 语法非法：8.8.8.8:53」
  这种**指向错误方向**的消息（`00-scope` §9.3 第 2 条）。

---

## 五、⚠️ 前端的两个「不硬编码」纪律

### 5.1 ⚠️ 指标清单来自 `GET /monitor/metric-kinds`（不硬编码）

`MetricKind` 的**取值、单位、聚合方式**是本模块的**领域知识**（`04` §二 端点 4）。
⚠️ 若前端硬编码一份，则**加一个指标要改两处**，而两处会漂移（`MEMORY.md` 1.8）。

⚠️ **图表配置也来自它**：`aggregation == COUNTER` 时 y 轴是**速率**（单位如 `B/s`），
前端**不能**再对数值做「累计」类处理。

### 5.2 ⚠️ 后端错误消息不硬编码（`ROADMAP` §5.2 自检第 4 条）

走 M06/M07/M08/M20 的**同一机制**：
`MonitorErrorMessages`（**只补「然后我该做什么」**，不照抄后端 message）+
`describeMonitorError()`（**没有映射时回落后端 `message`**）。
⚠️ 并**纳入 O-33 守卫**（`frontend/src/guard/error-message-parity.test.ts` 加 `MONITOR_` 前缀）。

### 5.3 ⚠️ 空数据的渲染（**本模块最容易做错的一处**）

| 后端返回 | 前端必须 |
|---|---|
| `avg: null`（窗口内没有样本） | 画**断点**（ECharts 的 `null` 天然断开）—— ⚠️ **不是 0** |
| `points: []` | 显示「该时间范围内没有数据」，**不是空图表** |
| `sampleCount: 0` | 同上 |

⚠️⚠️ **把 `null` 渲染成 `0` 会让「一台死掉的机器看起来 CPU 空闲」** ——
这是本模块**唯一**会误导运维判断的错误（`02-domain-model` §6.1）。

---

## 六、组件复用（§35 的落点）

| 组件 | 来源 | 复用方式 |
|---|---|---|
| `Can` / `RequirePermission` | `@/app/permissions` | 直接复用 |
| `Table` / `Dialog` / `Badge` / `Switch` / `Select` / `Tabs` | `components/ui/` | 直接复用 |
| ⚠️ **`roleAtLeast` / `roleAtLeastOrGovernor`** | **`@/app/permissions/role-levels`** | ⚠️ **本模块不需要** —— 监控是**租户级**能力，不按项目角色判定（`05` §2.3） |
| ⚠️ **`ProjectLayout`** | M06 | ❌ **不复用** —— 监控页**不在项目下**（路由是 `/monitor/*`，与 `/projects/:id/*` 无关） |
| ⚠️ **`NotificationTextarea`** | M20 | ❌ 不复用（那是模块内的）—— 本模块的备注类输入若需要，按 M07/M20 的做法**模块内自建** |
| 时间范围选择器 | — | ⚠️ **本模块自建**（§42 的 8 档）—— ⚠️ 但**登记**：若 M13 也需要，应上提（`ROADMAP` §5.5 的同族） |

⚠️ **`components/ui/` 里没有的组件不新增** —— 与 M20 的 `07` §六 同一条纪律。

---

## 七、下一步

1. ✅ **`/monitor/containers` 页面已交付**（2026-10-12；两条硬要求见 §2.2，
   浏览器级证据：e2e 的 `containers` 阶段 6/6 —— 真实桩数据 + 降级两种空）；
2. ⚠️ **页面级测试的其余落点**（`09-test-plan` §七 的 496–515 大多由 e2e 覆盖，
   未全部落成 vitest —— 已如实登记进 `PROGRESS`）；
3. **§三（Network / Traffic 定为标签）待你确认**；
4. 写 `08-reference-projects.md`。
