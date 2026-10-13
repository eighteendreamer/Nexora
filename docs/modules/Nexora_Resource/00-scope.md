# Nexora_Resource　M11　范围与边界

> 承接实施文档。依据：§21（M11 Resource，本模块的**权威来源**）/ §40（Agent API）/
> §20（M10 Server）/ §47（开发顺序）/ §54（参考项目）/ §56（租户隔离）/ §57 / §58。
> 参考项目：**1Panel + Coolify**（§21 明列）。
>
> ⚠️ **本稿的页面/功能清单以 §21 的原文为准，不做推断**（M10 的教训）。

---

## 一、§21 的原文逐条归位

§21 分三段：**目标**（要发现什么）、**Discovery**（怎么发现）、**操作**（能做什么）。

### 1.1 目标：10 类资源（**逐条，不是概括**）

| # | §21 原文 | 归位 | 说明 |
|---|---|---|---|
| 1 | Docker Container | ✅ M11 | `docker ps` |
| 2 | Docker Compose | ✅ M11 | `docker compose ls` |
| 3 | Image | ✅ M11 | `docker images` |
| 4 | Volume | ✅ M11 | `docker volume ls` |
| 5 | Network | ✅ M11 | `docker network ls` |
| 6 | Nginx Site | ✅ M11 | `nginx -T` |
| 7 | Process | ✅ M11 | `ps aux` |
| 8 | Port | ✅ M11 | `ss -lntp` |
| 9 | Database | ✅ M11 | ⚠️ **见 D7** —— 与 M17 的边界 |
| 10 | Application | ✅ M11 | **推导出来的**（见 §二 Resolver） |

### 1.2 Discovery：§21 给了 9 条命令（**逐条**）

| §21 的命令 | 归属 | 备注 |
|---|---|---|
| `docker ps` | 容器 | 用 `--format` 而非默认表格（见 D5） |
| `docker compose ls` | Compose 项目 | ⚠️ 需要 Docker Compose v2 |
| `docker images` | 镜像 | 需要 `--format` |
| `docker volume ls` | 卷 | 需要 `--format` |
| `docker network ls` | 网络 | 需要 `--format` |
| `nginx -T` | Nginx 站点 | **`-T` 会输出全部配置**，含 `server_name` / `listen` / `root` |
| `systemctl list-units` | 服务单元 | 需要 `--type=service --all --no-pager` |
| `ss -lntp` | 监听端口 | ⚠️ `-p` 需要 root（见 D5） |
| `ps aux` | 进程 | ⚠️ 输出巨大（见 D5） |

> ⚠️ **§21 给的是「命令名」，不是「命令」**。9 条里有 **7 条需要加参数**才有稳定的解析格式
> （`docker ps` 的默认表格列宽会随终端变化、`ss -lntp` 无 `-H` 会带表头）。
> **M10 的 D7（指标采集）已经踩过这条**：`df -kP` 与 `ss -H -ltn` 是显式加了稳定选项的。
> **本模块沿用同一纪律**：每条命令都写明「用哪些选项、为什么」。

### 1.3 操作：10 个（**逐条**）

| # | §21 原文 | 归位 | 权限点（见 §六） |
|---|---|---|---|
| 1 | Start | ✅ | `resource:container:start` |
| 2 | Stop | ✅ | `resource:container:stop` |
| 3 | Restart | ✅ | `resource:container:restart` |
| 4 | Remove | ✅ | `resource:container:remove`（**高危**） |
| 5 | Clean | ✅ | `resource:clean`（**高危，不可逆**） |
| 6 | Logs | ✅ | `resource:container:logs` |
| 7 | Terminal | ✅ | `resource:container:terminal`（**高危**） |
| 8 | Inspect | ✅ | `resource:container:inspect` |
| 9 | Rebuild | ✅ | `resource:container:rebuild`（**高危**） |
| 10 | Deploy | ⚠️ **M15** | 见 D8 |

---

## 二、Resource Resolver（**本模块的技术核心**）

§21 给了这条链：

```
Project → Application → Container → Port → Nginx → Domain
```

**它不是「查出来的」，是「推出来的」** —— 服务器上没有任何一处写着
「这个容器属于哪个项目」。因此 Resolver 是**一组匹配规则**，
而**规则的每一条都可能是错的**（见 D3）。

| 边 | 从 | 到 | 靠什么匹配 |
|---|---|---|---|
| ① | Project | Application | **人工确认**（机器推不出来）—— 见 D3 |
| ② | Application | Container | Compose 项目的 `com.docker.compose.project` label |
| ③ | Container | Port | `docker ps` 的 `Ports` 列（宿主机端口） |
| ④ | Port | Nginx | `nginx -T` 的 `listen` / `proxy_pass` 里的端口 |
| ⑤ | Nginx | Domain | `nginx -T` 的 `server_name` |

> ⚠️ **只有 ②③④⑤ 是可自动推导的，① 必须人工确认。**
> 「这个容器属于哪个**项目**」是一个**业务判断** ——
> 平台无法从 `docker ps` 的输出了解「这是哪个团队在做的哪个项目」。
> 试图自动推（比如按名字前缀匹配）会得到**看起来对但偶尔错**的结果，
> 而「偶尔错」比「不推」更坏：用户会**信任它**。

---

## 三、关键决策

### 3.1 D1　⭐ **发现通道：SSH 直连（基线）；Agent 顺延**（**2026-10-03 拍板**）

**背景**：§21 原文写「**Agent 执行**」那 9 条命令；
而 M10 的 `00-scope.md` D9 写「**`AgentTransport` + `AgentGateway` 实现与 M11 同期**、
**Go Agent 二进制随 M11 交付**」。

**本稿改为：M11 用 SSH 直连做发现，Agent 顺延。**

#### 依据（三条，前两条是**新事实**）

| # | 事实 | 怎么核实的 |
|---|---|---|
| 1 | **本机没有 Go 工具链** | `go version` → `command not found`；`which go` 空 |
| 2 | **仓库里没有任何 Go 代码 / 构建配置**，`.github/workflows/ci.yml` 也没有 `setup-go` | `find . -name 'go.mod' -o -name '*.go'` → 空；`grep setup-go .github/` → 空 |
| 3 | **三个参考项目里有两个的基线就是 SSH 直连** | Spug：「轻量级、**无 Agent**…**无需在被管主机上安装任何客户端**」；Coolify：「**无需在远端安装额外常驻 agent**」 |

#### 为什么这不是「降低标准」

M10 的 D9 **自己就写了** Agent 的定位：

> Agent **只负责采集与执行**（§20 原文），**不含业务规则**；
> Agent 的**真正价值在「Docker / Nginx / 进程 探测」**（§21，M11），
> 而 M10 只需要主机级指标 —— **SSH 直连够用**。

也就是说：**§21 的 9 条命令，SSH 直连完全能做**。
Agent 带来的是**开销与延迟的改善**（常驻连接 vs 每次建连），
而不是**能力的差异** —— 这正是 Coolify 把 Sentinel 定位成「指标/流量」而非「发现」的原因。

> **判据**：**Agent 是「同一个能力的更快通道」，不是「另一个能力」。**
> 因此「先做 SSH、Agent 顺延」**不减少任何 §21 的功能**。

#### 代价（**如实写明**）

| 代价 | 影响 | 何时需要重新评估 |
|---|---|---|
| 每次发现都要建 SSH 连接（毫秒级握手 + 认证） | 发现是**低频**的（人工触发 / 定时几十分钟一次），可接受 | — |
| **高频指标轮询**（M12 监控）会放大这个开销 | ⚠️ **M12 会受影响** | **M12 开工前必须重新评估**（登记在 §八） |
| §40 的 Agent API 在本阶段**没有实现** | 平台侧 `AgentGateway` 也是空的 | 同 M12 |

#### ⚠️ 这条决策**推翻了 M10 的 D9 的一句话**，必须回写

M10 的 `00-scope.md` D9 的「第一阶段的取舍」表里写着：

> `AgentTransport` + `AgentGateway` | ⬜ **接口先定，实现与 M11 同期**
> Go Agent 二进制 | ⬜ **随 M11 交付**

**已回写**（见该文件的「2026-10-03 更正」段）。
**不回写的后果**：下一个人读到 M10 的 D9 会以为 Agent 已经交付了。

### 3.2 D2　⚠️⚠️ **M11 需要 M10 新增一个「执行门面」**（**跨模块缺口**）

**问题**：M11 要在被管服务器上执行那 9 条发现命令，
而 M10 对外的**唯一读契约** `ServerQueryFacade` **不提供执行能力**。

**实测**（2026-10-03，读 `Nexora_Server/api/`）：

| M10 的对外能力 | 有吗 | 说明 |
|---|---|---|
| `findById` / `findByIds` / `countByTenant` / `isOnline` | ✅ | 服务器**元数据** |
| **在服务器上执行命令** | ❌ | **没有这个方法** |
| **取凭据** | ❌ **刻意没有** | `ServerSnapshot` 只有 `credentialId` 与 `hasCredential` |

**M11 有三条路，只有一条是对的**：

| 路 | 判断 |
|---|---|
| ① 让 M11 读 `ServerSnapshot` 的 `host`/`sshUser`，自己去连 | ❌ **做不到** —— `ServerSnapshot` **没有凭据**（刻意的） |
| ② 让 M11 直接 import M10 的 `adapter/output/transport` | ❌ **违反硬约束** —— 跨模块只能用 `Public API / Facade`、`Domain Event`、`Infrastructure Adapter`。`transport` 是 M10 的**输出适配器**，不是给别的模块用的接口 |
| ③ **M10 新增一个执行门面**，M11 调它 | ✅ **采用** |

#### 采用的门面形状（**「给能力，不给原料」**）

```java
// com.nexora.server.api.ServerExecutionFacade
Optional<CommandOutcome> execute(long tenantId, long serverId, String command, Duration timeout);
```

**三条设计约束**：

| # | 约束 | 理由 |
|---|---|---|
| 1 | **不返回凭据、不接受 host/port/user** —— 只接受 `serverId` | 与 `ServerQueryFacade` 同源：**跨模块给「能做某件事的能力」，而不是给「做那件事的原料」** |
| 2 | **必须过 M10 的 `CommandPolicy`** | 否则 M11 就成了「绕过危险命令拦截的第二条路径」—— 而 §40 要求**所有**命令都过策略 |
| 3 | **写命令日志（脱敏）+ 审计** | 同上：M11 的执行与用户在 M10 界面里敲命令**是同一件事**，必须同样留痕 |

> ⚠️ **约束 2 与 3 是「同一规则只能有一个实现」的落点**：
> 若 M11 自己判危险命令，策略就有两份，且**必然分叉**。
> **判据：M11 执行的是「平台生成的命令」（不是用户输入），但这不构成绕过策略的理由** ——
> 因为「平台生成的命令」这句话本身无法被机器验证。

#### 登记为**跨模块改动**

这是 M11 对 M10 的**唯一新增依赖**，且是**加法**（不改 M10 任何现有代码的语义）。
登记位置：本文件 §七 + `PROGRESS.md`。

### 3.3 D3　⭐ Resolver 的「人工确认」模型：**建议 + 确认**，不是「自动关联」

**问题**：§21 的链条里，`Project → Application` 这一条**机器推不出来**（§二）。

**采用**：

| 阶段 | 行为 |
|---|---|
| 发现 | Resolver 按 ②③④⑤ 自动建立 `Application → Container → Port → Nginx → Domain` |
| **关联** | `Application → Project` **留空**，并给出**建议**（见下） |
| 确认 | 用户在界面上**确认或修改**；确认后**不再自动改**（除非用户显式重置） |

**「建议」的来源（按可信度排序，**逐条写明**）：
1. 容器 label 里的 `com.docker.compose.project`（若与某个项目的编码同名）；
2. 域名与项目编码的匹配；
3. **都没有 → 不给建议**（空着，让用户选）。

> ⚠️ **为什么不做「自动关联」**：自动关联错的后果是
> **「项目 A 的部署页里出现了项目 B 的容器」**，
> 而用户**会相信它**（因为它出现在正确的位置）。
> 「建议 + 确认」把判断权交回给人，且**用户确认过的关联不会被自动覆盖** ——
> 这是本模块最要紧的一条：**Resolved 关系是「用户的决定」，不是「平台的推断」。**

### 3.4 D4　发现的**快照 + 差异**模型（不是「每次全量替换」）

**问题**：每次发现都得到一份完整清单。**直接全量替换**会：
① 丢掉「用户确认过的关联」；② 让「新出现的容器」无法被识别出来（每次都当成新的）。

**采用**：

| 概念 | 语义 |
|---|---|
| **发现轮次（Discovery Run）** | 一次发现的记录：时间 / 服务器 / 状态 / 各类资源的数量 |
| **资源快照** | 本轮发现的资源清单，**按「自然键」去重** |
| **差异** | 与上一轮比：`ADDED` / `REMOVED` / `CHANGED` |

**自然键**（去重的依据，**逐类写明**）：

| 资源 | 自然键 | 为什么 |
|---|---|---|
| Container | `container_id`（完整 64 位） | 容器的 id 是**重建后变化的** —— 因此「同名的旧容器消失、新容器出现」会被正确地识别成 `REMOVED` + `ADDED` |
| Image | `image_id` + `tag` | 同一镜像可以有多个 tag |
| Volume / Network | `name` | Docker 保证唯一 |
| Nginx Site | `server_name` + `listen` 组合 | 一个 `server` 块可以有多个 `server_name` |
| Process | `pid` | ⚠️ pid 会复用 —— 因此进程**只做展示，不落库**（见 D6） |
| Port | `(protocol, port)` | 与 M10 的 `server_port` 同源 |

> ⚠️ **「同名的容器」不等于「同一个容器」**：`docker compose up --force-recreate`
> 会销毁旧容器、建一个新的（**新 id**）。若用**名字**做自然键，
> 平台会把「重建」看成「同一个容器没变」—— 而那是**错的**，
> 且用户最关心的恰恰是「它被重建了」。

### 3.5 D5　**每条发现命令都必须写明「稳定选项」**

**纪律来源**：M10 的 D7（指标采集）已经踩过这条 ——
`df` 与 `ss` 是例外，**必须显式加稳定选项**，否则解析器会绑在「几十个发行版版本」上。

| 命令 | **必须加的选项** | 不加的后果 |
|---|---|---|
| `docker ps` | `--no-trunc --format '{{json .}}'` | 默认表格**列宽随终端变化**；`--no-trunc` 不加则容器 id 被截断成 12 位（**不再是唯一的**） |
| `docker images` | `--no-trunc --format '{{json .}}'` | 同上（`IMAGE ID` 默认截断） |
| `docker volume ls` / `network ls` | `--format '{{json .}}'` | 默认表格有表头与列对齐 |
| `docker compose ls` | `--format json` | ⚠️ 需要 Compose **v2**；v1 没有这个子命令（见降级） |
| `nginx -T` | 无（`-T` 本身就是 dump 全部配置） | ⚠️ **需要 root 或读配置的权限**（见下） |
| `systemctl list-units` | `--type=service --all --no-pager --no-legend` | 不加 `--no-pager` 会**卡在分页器里**（命令永不返回 → 直到超时） |
| `ss -lntp` | `-H`（去表头） | 同 M10 |
| `ps aux` | `--no-headers`（用 `ps -eo` 更稳） | ⚠️ **输出可达数百 KB** —— 必须限量（见下） |

#### 三个「不做就会出事」的细节

| # | 细节 | 处理 |
|---|---|---|
| 1 | **`--no-pager`** | `systemctl` / `journalctl` 在**非 TTY 环境下**通常自动不分页，但**不保证** —— 加了才确定。⚠️ **不加的后果是命令挂死直到超时**，而超时看起来像「服务器慢」 |
| 2 | **`ss -lntp` 的 `-p` 需要 root** | 非 root 时**不报错**，只是**进程列全空**（表现为「端口都对，但没有进程名」）。因此**不能把「没有进程名」当成「没有进程」** |
| 3 | **`ps aux` 的输出量** | 一台跑了几百个进程的机器可以输出几百 KB。**必须限量**：`ps -eo pid,comm,args --sort=-%cpu --no-headers \| head -500`，并在解析层标记「已截断」 |

> ⚠️ **`ps aux` 与「进程只做展示不落库」的关系**（D6）：
> 正因为输出巨大且 pid 会复用，**进程不进资源表** —— 它只在「服务器详情」页按需拉取。

### 3.6 D6　**哪些资源落库，哪些只在界面按需拉取**

| 资源 | 落库 | 理由 |
|---|---|---|
| Container / Image / Volume / Network / Compose 项目 | ✅ | 它们是**长生命周期**的，且是 Resolver 的节点 |
| Nginx Site | ✅ | 同上（它是 `Domain` 的来源） |
| **Port** | ✅ | 与 M10 的 `server_port` **同源**（见下） |
| **Process** | ❌ **只在界面按需拉取** | ① pid 会复用（D4）；② 数量大、变化快；③ 它**不参与 Resolver** |
| Database | ⚠️ 见 D7 | — |

> ⚠️ **Port 与 M10 的 `server_port` 的关系**（**必须写清，否则会有两份真相**）：
> M10 的 `server_port` 由**心跳**采集（`ss -H -ltn`），是**主机级**的事实；
> M11 的发现会得到**带进程信息**的端口。
> **两者不是同一件事**：M10 的是「这台机器监听了哪些端口」，
> M11 的是「哪个容器/进程在监听」。
> **采用**：M11 **不建自己的端口表**，而是**复用 M10 的**（通过 D2 的门面读），
> 并在发现时**补上进程归属**。⚠️ 若 M11 自建一张 `resource_port`，
> 「同一个端口在两处显示不同的进程名」是迟早的事。

### 3.7 D7　⚠️ **Database 的边界：M11 只「发现」，不「连接」**

§21 的「Database」在 M11，而 §23 的「数据库连接与只读查询」在 **M17**。

**分界线**：

| 职责 | 归属 |
|---|---|
| 发现「这台机器上跑着 PostgreSQL / MySQL 容器或进程」 | **M11** |
| 判断「它监听哪个端口、版本是什么」 | **M11**（从 `docker ps` 的 image 名与 `ps` 的命令行推） |
| **连接它、执行只读 SQL、展示表结构** | **M17** |
| **保存连接凭据** | **M17**（M11 **不碰任何数据库凭据**） |

> ⚠️ **判据**：**M11 产出的是「这台机器上有什么」，M17 产出的是「怎么连上它并读数据」。**
> 让 M11 保存数据库凭据会让「发现」这个纯读操作**持有秘密**，
> 而它没有任何理由需要秘密。

### 3.8 D8　**「Deploy」归 M15，不归 M11**

§21 的操作清单里有 `Deploy`，而 §22（M15 Deployment）的标题就是「发布与回滚」。

| 判据 | 结论 |
|---|---|
| §21 的 `Deploy` 与 §22 的「发布」**是同一件事吗** | 是 —— 都指「把新版本部署上去」 |
| 谁更需要它 | **M15** —— 它需要「发布记录 / 回滚 / 审批」一整套，而 M11 只有「执行一个命令」 |
| M11 提供什么 | **`resource:container:rebuild`**（重建容器）—— 它是**部署的一个动作**，但**不是部署**（没有版本、没有回滚、没有记录） |

> ⚠️ **这处归属冲突与 M10 的 `07-ui-pages.md` §一 是同一形态**：
> **「清单里出现的东西」与「它属于哪个模块」要按 `§2x` 的标题判，不能按清单所在的那一节判。**
> M10 已经踩过一次（Docker/Nginx/Processes 被误以为属于 M10），本稿**逐条归位**避免重演。

### 3.9 D9　**schema = `infra`**（**不改 `V1__init_schemas.sql`**）

**实测**（2026-10-03，读 `V1__init_schemas.sql` 第 18 行）：

```sql
COMMENT ON SCHEMA infra IS '服务器、资源发现、数据库连接（M10、M11、M17）';
```

**注释本就写明 `infra` 覆盖 M10/M11/M17** → M11 的表落在 `infra`，
**不新建 schema、不改 V1**。

> ⚠️ **M10 的 D2 在这一处**先写错过**（写成「新建 `server` schema」），
> 是在读了 `V1__init_schemas.sql` 之后才改对的。
> **本稿先读了它** —— 这是 MEMORY §1.9「写设计文档的第一步是查仓库里已有什么」的直接应用。

### 3.10 D10　**发现是「服务器级」的，不是「租户级」的**

| 判据 | 结论 |
|---|---|
| 发现的输入 | **一台服务器**（M10 的 `serverId`） |
| 发现的输出 | 这台服务器上的资源 |
| 跨服务器的「资源聚合视图」 | ✅ 有 —— 但它是**查询时聚合**（按租户 + 项目筛），不是「发现时聚合」 |

> ⚠️ **理由**：发现是**对某台机器的一次操作**，它天然是服务器级的。
> 若做成租户级（一次发现所有服务器），一台机器不可达会拖慢整轮 ——
> 而**部分失败**是常态（100 台里总有几台连不上）。

---

## 四、与其它模块的边界

### 4.1 M11 依赖谁

| 模块 | 依赖什么 | 形态 |
|---|---|---|
| **M10 Server** | **新增** `ServerExecutionFacade`（D2）+ 现有 `ServerQueryFacade` | Public API |
| M03 IAM | 权限点判定 | Core 的 `@RequiresPermission` |
| M05 Audit | 审计 | Core 的端口（**不依赖 M05 模块**，与 M10 同源） |
| M06 Project | 「这个项目存在吗 / 叫什么」 | Public API |

### 4.2 谁依赖 M11

| 模块 | 读什么 |
|---|---|
| **M12 Monitor** | 「这台服务器上有哪些容器/应用」（监控对象） |
| **M13 Log** | 「哪些容器有日志可采」 |
| **M15 Deployment** | 「这个应用对应的容器是哪个」（部署目标） |
| M17 Database | 「哪些是数据库容器」 |

### 4.3 模块边界规则（本模块必须遵守）

| 规则 | 落点 |
|---|---|
| 只通过 Facade / Event / Infrastructure Adapter 通信 | 对 M10 用**新增的** Facade；对 M06 用现有 Facade |
| **同一规则一个实现** | `ResourceResolvePolicy`（匹配规则）**1 处**；命令拦截复用 **M10 的** `CommandPolicy`（**不复制**） |
| 不改上游文件 | 对 M10 是**加法**（新增 Facade），对 M06 无改动 |

---

## 五、⚠️ 明确**不做**的事

| # | 不做 | 理由 |
|---|---|---|
| 1 | **Go Agent**（D1） | 本机无工具链、CI 无配置、三个参考项目里两个的基线就是 SSH |
| 2 | **自动把 Application 关联到 Project**（D3） | 错关联的后果比不关联更坏 |
| 3 | **进程落库**（D6） | pid 会复用 + 数量大 + 不参与 Resolver |
| 4 | **自建端口表**（D6） | 会与 M10 的 `server_port` 变成两份真相 |
| 5 | **保存数据库凭据**（D7） | 那是 M17 的事；「发现」是纯读操作 |
| 6 | **Deploy**（D8） | 归 M15 |
| 7 | **Kubernetes / Swarm** | §21 只列了 Docker 与 Compose |
| 8 | **容器的实时资源占用**（`docker stats`） | 那是**指标**，归 M12；且 `docker stats` 是**流式**的，与「一次发现」模型不同 |
| 9 | **`docker exec` 进容器** | ⚠️ 见下 |

> ⚠️ **第 9 条要单独说**：§21 的 `Terminal` 操作，**M11 提供的是「连到宿主机」**
> （复用 M10 的终端），**不是「docker exec 进容器」**。
> 理由：`docker exec` 会让**容器的隔离**变成「平台上的一次点击」，
> 而它**绕过 M10 的命令审计**（审计记的是「在宿主机上执行了 `docker exec ...`」，
> 而容器里做了什么完全没有记录）。
> **要进容器，请在宿主机终端里敲 `docker exec`** —— 那样至少宿主机那一层有记录。
> （与 M10 的 D8「文件管理不做删除」是同一判据：**不让操作绕过审计**。）

---

## 六、权限点（**已定稿，见 `05-permission-matrix.md`**）

**硬约束（M09/M10 已记录）**：权限点编码 **2–3 段**（`PermissionCode` 的正则与
`ck_iam_permission_code_format` 同源）。四段**会在应用启动注册时抛错**。

⚠️ **本节初稿列了 12 个（含 `resource:container:terminal`），已删掉那一个** ——
理由：M11 的「终端」是**宿主机终端**（§五 第 9 条），它**复用 M10 的终端页**，
因此需要的是 **M10 的 `server:terminal`**，**不是** M11 新造一个。
**新造会让「打开同一个终端」有两个权限点**，而用户配了一个、另一个没配时
表现为「M10 的终端页能开、从容器页跳过去却是 403」，**且不报错**。
→ **定稿 11 个**（详见 `05-permission-matrix.md` §三）。

| # | 权限点 | 高危 | 说明 |
|---|---|---|---|
| 1 | `resource:view` | | 查看资源列表与详情（**唯一读权限点**） |
| 2 | `resource:discover` | | **触发一次发现**（写操作，但只读被管机器） |
| 3 | `resource:link` | | 确认 / 修改「应用 → 项目」的关联（D3） |
| 4 | `resource:container:start` | | 启动容器 |
| 5 | `resource:container:stop` | ⚠️ | 停止容器 |
| 6 | `resource:container:restart` | ⚠️ | 重启容器 |
| 7 | `resource:container:remove` | ⚠️ | **删除容器**（不可逆） |
| 8 | `resource:container:rebuild` | ⚠️ | **重建容器**（销毁并新建） |
| 9 | `resource:container:logs` | | 查看容器日志（**独立权限点**：日志可能含敏感信息） |
| 10 | `resource:container:inspect` | | 查看 `docker inspect`（**含 `Config.Env`**） |
| 11 | `resource:clean` | ⚠️ | **清理**（`docker system prune` 一类，不可逆） |

> ⚠️ **高危恰好 5 个**（`stop` / `restart` / `remove` / `rebuild` / `clean`）——
> ⚠️ **`start` 不是高危**：它让服务**起来**，不中断任何东西。
> **判据：「高危」与「写操作」不是一回事**（`05-permission-matrix.md` §3.3）。

> ⚠️ **本模块的操作的是「跑在机器上的东西」** ——
> 「删错一个容器」可能意味着一次生产事故。
> **每个动作一个独立权限点**（而不是一个 `resource:manage`）——
> 让「谁能重启但不能删除」可以独立授权。

---

## 七、需同步修改的其它模块（**M11 自己不改，先登记**）

| # | 文件 | 改什么 | 风险 |
|---|---|---|---|
| 1 | `Nexora_Server/api/ServerExecutionFacade.java` | **新增**（D2） | **中** —— 它是 M10 的**第一个「写/执行」类对外契约**，形状要定对 |
| 2 | `Nexora_Server/infrastructure/ServerExecutionFacadeImpl.java` | **新增** | 低（加法） |
| 3 | `IamPermissionCatalog` | 三处（同 M06–M10） | **低但必须做** —— 漏了 `TENANT_COMMON_CROSS` 只表现为「菜单不显示」，**不报错** |
| 4 | `Nexora_Server/00-scope.md` D9 | **回写**（D1 推翻了它的一句话） | 低 |

---

## 八、⚠️ 需在**其它模块**开工前重新评估的事（**登记，不是待办**）

| # | 事项 | 何时评估 | 为什么 |
|---|---|---|---|
| 1 | **Agent 是否值得做**（D1 的代价表） | **M12 开工前** | 高频指标轮询会放大「每次建连」的开销。**M12 是第一个真正需要它的模块** —— 到那时才有数据判断 |
| 2 | **`ServerExecutionFacade` 是否该有同步/异步两种** | M14（CI/CD）开工前 | 发现命令是**短命令**（秒级）；CI/CD 的构建命令是**长命令**（分钟级），同步门面会占住线程<br>✅ **已评估（2026-10-13，M14 设计期）——结论：<u>不加异步</u>**。理由（`Nexora_CICD/00-scope.md` D1 逐字）：① 异步的「任务 id + 轮询 + 状态存储」**正是 M14 自己要建的 `ci_run` + 专用执行线程**——给门面再加一层是同一个东西的两份实现；② 门面保持同步、由 M14 的**专用执行线程池**调用（**不占 HTTP 线程**——这正是 M10 javadoc 担心的那件事的解法）；③ `ci_run` 就是「异步外壳」（触发端点 202 + 前端轮询）；④ ⚠️ **如实登记的硬约束**：门面 `timeout` 硬上限 **600s**（`CommandRequest` 夹紧）——单步构建超 10 分钟需要拆步（「长步骤」的解除是 M10 的未来改动，M14 登记为**不阻塞**）。M10 侧**零代码改动** |
| 3 | **资源图是否需要独立的图存储** | M15（部署）开工前 | 当前的 `Application → Container` 是**外键关系**；若将来需要「任意深度的依赖链」，外键表达不了 |

---

## 九、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1 | `00-scope.md` | ✅ **本稿** |
| 2 | `01-module-design.md` | ⬜ |
| 3 | `02-domain-model.md` | ⬜ |
| 4 | `03-database-design.md` | ⬜ |
| 5 | `04-api-contract.md` | ⬜ |
| 6 | `05-permission-matrix.md` | ⬜ |
| 7 | `06-event-contract.md` | ⬜ |
| 8 | `07-ui-pages.md` | ⬜ |
| 9 | `08-reference-projects.md` | ⬜ |
| 10 | `09-test-plan.md` | ⬜ |

### 9.1 本稿的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **发现通道用 SSH 直连，Agent 顺延** | ✅ **已拍板（2026-10-03）** |
| 2 | **M10 新增 `ServerExecutionFacade`**（D2） | 采用（唯一不违反硬约束的路） |
| 3 | **`Application → Project` 人工确认**（D3） | 采用 |
| 4 | **进程不落库、端口复用 M10 的**（D6） | 采用 |
| 5 | **`Database` 只发现不连接**（D7） | 采用 |
| 6 | **`Deploy` 归 M15**（D8） | 采用 |
| 7 | **`Terminal` 是宿主机终端，不是 `docker exec`**（§五） | 采用 |
