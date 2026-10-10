# Nexora_Notification　M20　前端页面

> ⚠️ **§34（前端页面规划）是页面清单的<u>唯一权威来源**。本稿不擅自加页面。
> 组件规则见 §35（优先 shadcn/ui）。

---

## 一、§34 的原文归位（**逐条，不概括**）

⚠️ **初查时我在「工作台」段落下看到了 `Alerts`，一度以为通知页归那里** ——
**那是错的**。逐段读完后，**真正的位置在「系统」段落**：

| §34 的段落 | 与本模块相关的项 | 归位 |
|---|---|---|
| 工作台 | Dashboard / Project Overview / Server Overview / Deployment / **Alerts** / Todo / Recent Activity | ⚠️ **`Alerts` 不是本模块的** —— 它与「监控」段落的 `Alerts` 同名，那两处是 **M12 Monitor** 的告警 |
| 监控 | Overview / Server Metrics / Network / Traffic / Applications / Containers / **Alerts** / Rules | 同上，M12 |
| **系统** | Users / Roles / Permissions / Modules / Menus / Settings / Custom Fields / Audit / **`Notifications`** / Plugins | ✅ **本模块的页面在这里** |

> ⚠️ **「同名但不同归属」这件事必须写清** —— 否则下一个人会把
> 「工作台 → Alerts」当成通知中心去实现（`MEMORY.md` 1.1：`grep` 命中后要回原文确认**出现在什么位置**）。

---

## 二、页面清单（**1 个**）

| # | 菜单路径 | 页面 | 权限点 | 内容 |
|---|---|---|---|---|
| 1 | **系统 → 通知** | `NotificationsPage` | `notification:view` | 三个 Tab：**模板** / **Provider** / **工作流** |

⚠️ **§34 只给了「Notifications」一个词** —— 因此这**一个页面**要承载 §30 的
「Template / Workflow / Provider」三项配置。**用 Tab 而不是拆成三个页面**：
§34 没给三个页面，而拆页面会**擅自扩清单**。

⚠️ **为什么这一页在「系统」而不是「项目」**：模板与 Provider 是**租户级配置**
（不属于某个项目），与 `Settings` / `Audit` 同类。

---

## 三、⚠️ 收件箱：**不是页面**，是顶栏组件

**决策**：`系统 → 通知` 是**管理页**；**收件箱**（自己的通知）做成**顶栏的铃铛 + 下拉**，
**不占页面**。

### 3.1 为什么不做成页面

| 若做成页面 | 问题 |
|---|---|
| §34 **没有**给「收件箱」这个页面 | 擅自加页面 = 破坏「§34 是权威来源」这条机制 |
| 「通知」菜单项会有**两个含义** | 点「系统 → 通知」到底是「管理配置」还是「我的消息」？**同一名字两件事** |

> ⚠️ **判据（`MEMORY.md` 5.4）：文档某个数字挡住功能闭环时，先问「这条约束在防什么」。**
> 这里 §34 防的是「页面清单失控」；而收件箱**不需要**是页面 ——
> 它是**每个页面都要有的顶栏组件**（否则用户在别的页面收不到消息）。

### 3.2 铃铛的落点

| 项 | 落点 |
|---|---|
| 未读数 | `GET /notifications/unread-count`（`04` 端点 5） |
| 下拉列表 | `GET /notifications?unreadOnly=false&pageSize=10`（端点 1） |
| 「全部已读」 | 端点 4 |
| 点某一条 | 端点 2（详情）+ 端点 3（标记已读） |

⚠️ **它挂在全局布局（AppShell）上，不是挂在某个模块里** ——
⚠️ 但它属于**本模块的前端目录**（`frontend/src/modules/notification/`），
由 AppShell **import** 它。**不把通知的代码写进 AppShell**（否则模块边界在 frontend 侧就断了）。

---

## 四、⚠️ 偏好设置：用**对话框**补落点（页面数不变）

§34 **没有**给「通知偏好」页面。而它必须有 UI（`04` 端点 15/16）。

**决策**：偏好设置是**铃铛下拉里的「通知设置」** → 打开一个**对话框**。

⚠️ **为什么不加第 2 个页面**：`MEMORY.md` 5.4 ——
**「文档说 N 个页面」与「功能需要第 N+1 个落点」冲突时，优先保住文档的约束机制**。
直接加页面会让「§34 是页面清单的权威来源」这条机制失效，
**而机制比这一处功能更值钱**。

⚠️ **对话框的内容**：渠道 × 分类的勾选矩阵（`04` §3.4 的「整体替换」）。
⚠️ **必须显示「默认值来自哪里」** —— 不在列表里的组合默认**开启**（`04` §3.4），
界面上要说清这一点，否则用户以为「没勾 = 关闭」。

---

## 五、权限与页面可见性

| 界面元素 | 可见条件 |
|---|---|
| 菜单「系统 → 通知」 | `notification:view` |
| 页面内的**写**按钮（模板 / Provider / 工作流） | `notification:template:manage` / `notification:provider:manage` |
| 铃铛（收件箱） | ⚠️ **始终可见**（无权限点，`05` §一） |
| 铃铛里的「通知设置」 | `notification:preference` |
| 「手动发一条」入口 | `notification:send` —— ⚠️ **第一阶段不放界面**（它是运维/调试用途，`04` §六 第 5 条） |

⚠️ **页面可见 ≠ 按钮可见**：菜单按 `notification:view` 控制，
而页面内的写按钮**逐个**按各自的权限点控制（与 M07–M11 同形）。

---

## 六、组件复用（§35 的落点）

| 需求 | 用什么 | ⚠️ 不要用 |
|---|---|---|
| 页面骨架 / 表格 / 分页 | shadcn 的 `Card` / `Table` / `Pagination` | ❌ 自己写 |
| 三 Tab | shadcn 的 `Tabs` | ❌ 自己写 |
| 确认删除/停用 | 项目既有的 `ConfirmDialog` | ❌ `window.confirm` |
| 状态徽标 | shadcn 的 `Badge` | ❌ 自己写 span |
| 变量编辑（模板正文） | shadcn 的 `Textarea` | ❌ **不引 Monaco** —— 模板正文是**纯文本 + 变量替换**（`01` D104），引 Monaco 是杀鸡用牛刀 |

⚠️ **不新增 `components/ui/` 下的组件** —— 与 M19 同一条纪律
（为一个界面引入新的 shadcn 组件会让本模块成为「ui 目录的第二个来源」）。

---

## 七、⚠️ 实现落点（**2026-10-10 补，本稿已实现**）

| 本稿的决策 | 落点 |
|---|---|
| §二 一个页面 + 三个 Tab | `pages/NotificationsPage.tsx` + `components/{Template,Workflow,Provider}Tab.tsx` |
| §三 收件箱是**顶栏组件** | `components/InboxBell.tsx`，由 `layouts/AppLayout.tsx` import |
| §四 偏好用**对话框**（页面数不变） | `components/PreferencesDialog.tsx` |
| §五 页面可见 ≠ 按钮可见 | 菜单走 `notification:view`；写按钮逐个走 `Can` |
| §六 用 shadcn 的 `Tabs`/`Table`/`Dialog`/`Badge`/`Switch` | 已用 |
| §六 **不新增 `components/ui/` 组件** | ⚠️ `ui/` 里**没有 `textarea`** → 建了**模块内**的 `NotificationTextarea`（与 M07 的 `RequirementTextarea` 同一处理） |
| §六 **不引 Monaco** | 正文用 `NotificationTextarea`（纯文本 + `${变量}`） |
| §一 菜单归「系统」段落 | 路径 `/system/notifications`，`order: 210`（**读自** `application.yml`） |

⚠️ **一处如实登记**：`formatDateTime` 在每个模块各有一份（M06/M07/M11/M20）——
它确实是重复，但本模块**不顺手提到共享层**（那会变成一次跨模块重构，
`AGENTS.md`：不做无关重构、不污染 diff）。将来若要统一，应作为**独立任务**。

---

## 八、下一步（**历史记录**）

1. ~~本稿待确认~~ → 已确认并实现（见 §七）；
2. ~~写 `08-reference-projects.md`~~ → 已完成；
3. ~~写 `09-test-plan.md`~~ → 已完成。
