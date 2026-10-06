# Nexora_Server　M10　UI 页面

> 承接前六份。依据：§34（前端页面规划）/ §35（页面组件统一规则）/ §44（URL）/ §45（响应）。
> **页面清单的权威来源是 §34**，不是本稿的推断。

---

## 一、页面清单（**4 个**，来自 §34）

§34 的「运维」段列了 9 个页面：

```
Servers / Server Detail / Terminal / Files / Docker / Nginx / Processes / Applications / Resources
```

**逐项归位**（**不是概括，是逐条**）：

| §34 的页面 | 归属 | 理由 |
|---|---|---|
| **Servers** | ✅ **M10** | §20 的服务器管理 |
| **Server Detail** | ✅ **M10** | 同上 |
| **Terminal** | ✅ **M10** | §20 的「在线终端」 |
| **Files** | ✅ **M10** | §20 的「文件管理」 |
| Docker | ❌ **M11** | §21「Docker/Nginx/进程/项目发现」 |
| Nginx | ❌ **M11** | 同上 |
| Processes | ❌ **M11** | 同上 |
| Applications | ❌ **M11** | 同上 |
| Resources | ❌ **M11** | 同上（§21 的标题就是「M11 Resource」） |

> ⚠️ **后 5 个页面在 §34 里与 M10 的 4 个同属「运维」段**，
> 而**归属要按 §20/§21 判**，不能按 §34 的分段判。
> **§34 是「页面在导航里的位置」，不是「页面属于哪个模块」。**
> 这个区分很重要：它决定了「M10 交付时是否要建那 5 个页面的骨架」——
> **不建**（M11 建），否则 M10 会留下 5 个永远空白的页面。

---

## 二、M10 的 4 个页面

### 2.1 服务器列表（`/servers`）

| 区块 | 内容 |
|---|---|
| 头部 | 标题 + 「新建服务器」按钮（`server:create`） |
| 筛选条 | `keyword` / `groupId` / `environment`（**单值**）/ `onlineStatus`（**单值**）/ `tagIds`（多值） |
| 表格 | 名称 / 地址:端口 / 用户 / 环境 / **在线状态** / 分组 / 标签 / 凭据 / 更新时间 |
| 分页 | `pageNumber` / `pageSize` |

**⚠️ 三处必须写清的交互约束**：

| # | 约束 | 理由 |
|---|---|---|
| 1 | **`environment` / `onlineStatus` 是单值下拉，不是多选** | 后端按单值解析，多值 400（`04-api-contract` §2.1） |
| 2 | **在线状态徽章的三种颜色 + 「未知」是灰色** | 「未知」不是「离线」—— 灰色 + `title="尚未探测"` |
| 3 | **凭据列显示「名称」，不显示任何密钥信息** | `04-api-contract` §2.4 |

**三态**：

| 态 | 表现 |
|---|---|
| Loading | 骨架表格（5 行） |
| Error | 错误条 + 「重试」按钮（**不自动重试** —— 服务器列表失败通常是权限或网络问题，自动重试会刷屏） |
| Empty | 「还没有服务器」+ 「新建服务器」引导按钮（**有 `server:create` 时才显示按钮**） |

### 2.2 服务器详情（`/servers/:serverId`）

**这是 M10 最复杂的页面**。分区：

| # | 区块 | 数据 | 交互 |
|---|---|---|---|
| 1 | 头部 | 名称 / 地址 / 环境 / 在线状态 / 指纹 | 「连接测试」「重启」「删除」 |
| 2 | **指标卡片** | `latestMetrics` | **ECharts 曲线**（最近 24h） |
| 3 | **主机密钥** | `hostKey` | ⚠️ **指纹显示 + 「确认变更」**（仅 `changed = true` 时） |
| 4 | 端口列表 | `ports` | 只读 |
| 5 | OS 信息 | `osInfo` | 只读 |
| 6 | 标签 | `tagIds` | 「编辑标签」 |
| 7 | 凭据 | `credentialId` | 「更换凭据」（**只选不填**） |
| 8 | 命令历史 | `GET /commands` | 只读列表 + 「执行命令」 |
| 9 | 入口 | — | 「打开终端」「文件管理」 |

**⚠️ 四处必须写清的**：

| # | 约束 | 理由 |
|---|---|---|
| 1 | **指标为 `null` 时显示「—」，不显示 `0%`** | `03-database-design` §3.6：「采集不到」与「CPU 0%」是两件事 |
| 2 | **`hostKey.changed = true` 时页面顶部弹红色告警条** | 这是**安全事件**，不能只在一个小卡片里 |
| 3 | **「确认变更」按钮要求用户**粘贴**当前指纹** | `04-api-contract` §五：防「无脑点确认」 |
| 4 | **命令历史里显示 `commandDigest`，不显示全文** | 后端本来就不下发全文（`06-event-contract` §3.2） |

**⚠️ 第 3 条是本页唯一「需要用户输入才能确认」的交互**，因此它的确认对话框
与其他二次确认**形状不同**（其他是「确认 / 取消」，这个是「粘贴指纹 + 确认」）。
**这处差异是刻意的**：它是本模块唯一一个「确认的是一个**安全判断**」的操作。

### 2.3 在线终端（`/servers/:serverId/terminal`）

**本模块技术上最特殊的一页**（本项目第一个 WebSocket 页面）。

#### 2.3.1 依赖

| 包 | 用途 |
|---|---|
| `@xterm/xterm` | 终端渲染 |
| `@xterm/addon-fit` | **把终端尺寸适配容器，并算出 `cols` / `rows`** —— 它是 `resize` 消息的来源 |

> ⚠️ **不用 `@xterm/addon-attach`** —— `04-api-contract` §4.1 逐条说明了原因
> （它把控制消息当终端输出写、不支持 resize、是纯字节管道）。

#### 2.3.2 连接流程

```
① 点击「打开终端」
   → POST /servers/{id}/terminal-ticket       （普通 HTTP，带 nexora-token）
   → { ticket, expiresAt }
② new WebSocket(`/ws/servers/{id}/terminal?ticket=${ticket}`)
③ 服务端发 text 帧 {type:"ready", cols, rows, shell}
④ terminal.onData(d => ws.send(new TextEncoder().encode(d)))    // binary 帧
⑤ ws.onmessage:  binary → terminal.write(bytes)
                 text   → 按 type 分派（resize 不适用 / exit / error / pong）
⑥ window.resize → fitAddon.fit() → 触发 terminal.onResize → ws.send(resize)  // text 帧
```

> ⚠️ **第 ④ 步必须用 `TextEncoder().encode()` 发 binary 帧**，
> 而不是 `ws.send(str)`（那会发 text 帧，与协议约定冲突）。
> **`04-api-contract` §4.2 的约定是「binary = 终端数据，text = 控制消息」**，
> 发错方向的后果是**服务端把用户的按键当成 JSON 解析并报错**。

> ⚠️ **`resize` 必须在 `ready` 之后才发**：
> 服务端会**缓存** ready 前到达的 resize（`04-api-contract` §4.4），
> 但前端也应当**在收到 ready 后再发一次**，避免「缓存的那次是旧尺寸」。

> ⚠️⚠️ **第 ⑥ 步原先写成「`fitAddon.onResize` → …」，那是错的**（2026-10-03 更正）。
> **`FitAddon` 根本没有 `onResize` 这个方法** ——
> 实测 `@xterm/addon-fit@0.11.0` 的 typings，它只有
> `activate` / `dispose` / `fit` / `proposeDimensions` 四个成员。
>
> `onResize` 在 **`Terminal`** 上（`@xterm/xterm` 的 `IEvent<{cols, rows}>`）。
> 正确链路是：
>
> ```
> window.resize → fitAddon.fit() → terminal.onResize → ws.send({type:"resize"})
> ```
>
> **`fit()` 是「算尺寸」的动作，`onResize` 是「尺寸变了」的通知** ——
> 两者在同一个库里，但**不在同一个对象上**。
> 照原稿写会得到一个**编译期就报错**的 `Property 'onResize' does not exist on type 'FitAddon'`
> —— 这类错误至少是响的，比静默的错误好。

#### 2.3.3 三个状态与它们的文案

| 状态 | 表现 |
|---|---|
| 连接中 | 全屏 loading + 「正在连接 prod-web-01…」 |
| 已连接 | 终端可用；右上角显示 `serverName` + shell + 「断开」 |
| 已断开 | 终端**保留内容**（不清屏）+ 覆盖一层提示：「连接已断开（退出码 0）」+ 「重新连接」 |

> ⚠️ **断线时不清屏**是刻意的：用户需要看到**断开前的输出**
> （比如「为什么断了」的报错就在最后几行）。
> 清屏会让用户**丢掉唯一的线索**。

#### 2.3.4 ⚠️ 三处必须写清的

| # | 约束 | 理由 |
|---|---|---|
| 1 | **不自动重连** | 自动重连会在「服务器真的挂了」时变成一个**无限重试循环**，而每次重试都是一次 SSH 认证 —— 可能触发服务器的 `fail2ban` |
| 2 | **关闭页面时先发 close 帧再关闭** | `04-api-contract` §4.4：**先关 shell 再关 WS**，否则远端留孤儿进程 |
| 3 | **30 分钟空闲后服务端主动断** | `00-scope` §2.4 的硬上限。前端在剩 5 分钟时提示「即将因空闲断开」 |

#### 2.3.5 安全提示（**必须在页面上写出来**）

终端页顶部常驻一条：

> ⚠️ 你正在以 `deploy` 用户的身份直接操作 **prod-web-01**。
> 这里的每一步操作都会被记录。

**为什么必须写**：这是 M10 里**唯一一个「用户可以直接敲任何命令」的界面**。
写出来让用户意识到「这不是沙箱」。

### 2.4 文件管理（`/servers/:serverId/files`）

| 区块 | 内容 |
|---|---|
| 路径面包屑 | 可点击回溯 |
| 文件列表 | 名称 / 大小 / 权限 / 修改时间 / 类型 |
| 操作 | **读文件**（预览，限文本）/ **上传**（`server:file:write`） |
| **没有的操作** | ❌ 删除 / 移动 / 重命名 / 改权限 |

> ⚠️ **最后一行是刻意的**（`00-scope` D8）：
> 那些操作**绕过命令审计**。页面上**不显示**这些按钮 ——
> 而不是「显示了但点击报错」（那会让用户以为功能坏了）。
> 页面上附一句说明：「要删除或移动文件，请在终端里执行命令（那样会被记录）」。

### 2.5 ⚠️ 凭据管理：**对话框**，不是第 5 个页面（**编码阶段补充**）

**问题**：§一 的页面清单只有 4 个，而 §2.2 的区块 7 只写了
「更换凭据（**只选不填**）」—— 于是「**谁来建凭据**」在 4 个页面里**没有落点**。
而「没有凭据 → 服务器连不上 → 整个 M10 不可用」。

**两种解法**：

| 解法 | 判断 |
|---|---|
| 加第 5 个页面 `/server-credentials` | ❌ 会让「页面清单的权威来源是 §34」这句话失效 —— 而那正是本节用来防止「顺手多做一个页面」的机制 |
| **对话框**（采用） | ✅ 页面数仍是 4，功能闭环 |

**落点**：`ServerCredentialDialog`，入口两处：

| 入口 | 权限点 | 为什么放这里 |
|---|---|---|
| 服务器列表页头部的「凭据管理」 | `server:credential:view` | 凭据是**跨服务器**的配置，不隶属于某一台 |
| 服务器详情页「凭据」区块的「更换凭据」 | `server:credential:assign` | 就地换凭据时顺手能建一个新的 |

对话框内含：列表（含 `referencedByCount` / `keyVersion` / `rotationNo`）、
新建、轮换、退役。

> ⚠️ **退役按钮在 `referencedByCount > 0` 时提前禁用** ——
> 前置条件是「无 `ACTIVE` 引用」，提前禁用比让用户点了才收到 409 好。
>
> ⚠️ **对话框里没有任何密钥内容**：能渲染的数据只有
> `ServerCredential`（元数据），而那个类型**根本没有承载密钥的字段** ——
> 因此「不小心把密钥渲染出来」在**类型层面不可能**。
> 明文只出现在**请求**里，且提交后立刻从组件状态清空。

---

## 三、跨页面的三条统一约束

### 3.1 ⚠️ 按钮显隐由**权限点**驱动，不是由「有没有数据」驱动

| 判据 | 用途 |
|---|---|
| **权限点**（`can()`） | 决定**显示哪些按钮** |
| `allowedActions` | **M10 没有这个概念**（与 M09 不同） |

> ⚠️ **M09 有 `allowedActions`（因为用例有状态机），M10 没有** ——
> `Server` **不做状态机**（`00-scope` §1.4：「在线状态」是观测结果，不是流程）。
> **因此 M10 的按钮显隐只看权限点**，不需要第二套判据。
> 这与 M09 的「两个判据都不能省」**不矛盾**：那条的前提是「存在状态机」。

### 3.2 降级提示

**M10 的读接口都不带 `degradations`**（与 M09 一致，`04-api-contract` 未设计该字段）。

| 依赖挂掉时 | 界面表现 |
|---|---|
| M02 Organization（姓名解析） | 显示 `#88`，**不弹提示**（与 M09 同） |
| **服务器不可达** | **不是降级** —— 它是业务事实，如实显示「不可达」+ 失败分类 |
| Redis（票据） | 终端按钮**置灰** + `title="终端服务暂时不可用"` |

> ⚠️ **「服务器不可达」不叫降级**：降级是「**我们**的功能少了一块」，
> 而「服务器不可达」是「**被管对象**的状态」。把后者做成降级提示会让用户
> 以为「平台出问题了」，而真实情况是「那台机器挂了」。

### 3.3 三态的统一实现

复用 M06–M09 的 `DataState` 组件（28 个文件在用），**不新造**。

| 态 | 判据 |
|---|---|
| Loading | `isPending` |
| Error | `isError` |
| Empty | `data` 存在但列表为空 |

---

## 四、组件清单

### 4.1 复用既有（**不重写**）

| 组件 | 来源 |
|---|---|
| `Button` / `Input` / `Select` / `Dialog` / `AlertDialog` / `Table` / `Badge` / `Tooltip` / `Card` / `Tabs` / `Label` / `Separator` / `Skeleton` | `@/components/ui/*` |
| `DataState` | M06 引入的三态组件 |
| `RequirePermission` | `@/app/permissions/RequirePermission` |
| `PermissionProvider` / `usePermission` | `@/app/permissions/permission-context` |
| `useLabelList`（**不用**） | ⚠️ M06 的标签是**项目标签**，与 M10 的 `server_tag` 是**两套**（`00-scope` D6）。**不能复用** |

### 4.2 本模块新增（**11 个**）

| # | 组件 | 说明 |
|---|---|---|
| 1 | `ServerStatusBadge` | 在线状态徽章（3 值 + 未知灰） |
| 2 | `ServerEnvironmentBadge` | 环境徽章（`PROD` 用醒目色） |
| 3 | `ServerFormDialog` | 新建 / 编辑（react-hook-form + zod，同 M09） |
| 4 | `ServerDeleteDialog` | 删除确认（`PROD` 环境需输入服务器名） |
| 5 | `ServerCredentialSelect` | 凭据下拉（**只选，不显示内容**） |
| 6 | `ServerGroupSelect` | 分组下拉 |
| 7 | `ServerTagSelect` | 标签多选（**M10 自己的标签**） |
| 8 | `ServerMetricChart` | **ECharts** 指标曲线 |
| 9 | `ServerTerminal` | **xterm.js** 封装（含 fit / resize / 断线） |
| 10 | `ServerCredentialDialog` | **凭据管理对话框**（§2.5：补上「凭据无处可建」的缺口） |
| 11 | `ServerCommandPanel` | **命令执行 + 历史**（详情页区块 8；含 428 的「确认后继续」） |

> ⚠️ **第 4 个（`ServerDeleteDialog`）的确认强度高于 M09**：
> M09 的删除是「归档用例」，M10 的 `PROD` 服务器删除是**从平台移除一台生产机**。
> 因此要求**输入服务器名**才能确认（与 GitHub 删仓库同形），而不是点一下「确认」。
> ⚠️ 且**只在 `PROD` 这一档加摩擦** —— 所有删除都要输名字会让用户开始
> **无脑复制粘贴**，于是 `PROD` 的那一层也就失效了。
>
> ⚠️ **第 10、11 个是编码阶段补的**（§2.5 与 §2.2 区块 8）——
> 它们在第 1 版组件清单里没有，因为「凭据怎么建」与「428 之后怎么继续」
> 在页面清单里都没有明确落点。

---

## 五、⚠️ 前端模块描述符（三处必须与后端一致）

| 字段 | 值 | 不一致的后果 |
|---|---|---|
| `name` | `"server"` | 后端禁用本模块时**菜单不消失** |
| `artifact` | `"Nexora_Server"` | 模块管理页展示名对不上 |
| `order` | **`110`** | 侧栏顺序与模块管理页不同 |

**`order: 110` 的取值来源**：**实测** `application.yml` 的
`nexora.modules.server.order: 110` —— **不是推断**。

> ⚠️ **M09 交付时我在这一处推错过**（按「M08 是 80，那 +10 就是 90」推的，
> 而后端实际是 100）。**这次先读了 `application.yml`**，得到 110。
> **`module.test.ts` 会断言它**（M09 已建立该模式）。

**`navItems`**：

```ts
navItems: [{ to: "/servers", label: "服务器", icon: Server }]
```

**`projectTabs` / `projectRoutes`**：❌ **都没有**。

> ⚠️ **为什么没有项目 Tab**：服务器**不属于任何项目**（§20 无此关联，
> `00-scope` §1.2 明确「不纳入」）。
> 给项目详情页挂一个「服务器」Tab 会暗示「这个项目有服务器」，而那是**错的**。

---

## 六、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1–7 | `00`–`06` | ✅ |
| 8 | `07-ui-pages.md` | ✅ **本稿** |
| 9 | `08-reference-projects.md` | ⬜（**含 Coolify / Sentinel 的 License 待补**） |
| 10 | `09-test-plan.md` | ⬜ |

### 6.1 本稿的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **4 个页面**（Docker/Nginx/Processes/Applications/Resources 归 M11） | 采用（§一逐条归位） |
| 2 | **不用 `addon-attach`**，用 `@xterm/xterm` + `@xterm/addon-fit` | 采用 |
| 3 | **终端断线不清屏 + 不自动重连** | 采用（§2.3.4） |
| 4 | **删除 `PROD` 服务器要求输入服务器名** | 采用（比 M09 更严） |
| 5 | **M10 没有 `allowedActions`**（无状态机） | 采用（§3.1） |
| 6 | **前端新增两个依赖**（`@xterm/xterm` / `@xterm/addon-fit`） | 采用；ECharts 已在 §35 的清单里 |
