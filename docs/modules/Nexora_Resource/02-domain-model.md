# Nexora_Resource　M11　领域模型

> 承接前两份。本稿定**聚合、值对象、不变式、Resolver 规则、差异判定**。
> 依据：§21 / §4（模块化原则）/ §49（测试策略）/ `00-scope.md` / `01-module-design.md`。

---

## 一、⚠️ 先定一件最要紧的事：**「发现出来的资源」不是聚合**

M09 / M10 的领域模型是「聚合 + 不变式」的形态（用例有状态机、服务器有 TOFU）。
**M11 不一样**，必须先把这条说清，否则后面每个类都会放错位置。

| 概念 | 是不是聚合 | 理由 |
|---|---|---|
| **`ResourceApplication`**（应用） | ✅ **是** | 它承载**用户的决定**（「这个应用属于哪个项目」）—— 有不变式可守 |
| **`DiscoveryRun`**（发现轮次） | ✅ **是** | 它有**状态机**（`RUNNING → SUCCEEDED / PARTIAL / FAILED`） |
| `DiscoveredContainer` / `Image` / `Volume` / `Network` / `ComposeProject` / `NginxSite` | ❌ **不是** | 它们是**观测事实** —— 平台对「这台机器上跑着什么」**没有决定权** |
| `Process` | ❌ 不是，且**不落库** | 同上（`00-scope` D6） |

### 1.1 ⚠️ 为什么「观测事实」不该做成聚合

聚合的职责是**守卫不变式**。而「这台机器上有一个叫 X 的容器」：

- 平台**不能拒绝**它（机器上确实有）；
- 平台**不能修改**它（改了就与机器不一致）；
- 平台唯一能做的是**如实记录 + 报差异**。

**给它做一个聚合，会得到一个「所有方法都是 setter、没有任何校验」的类** ——
而那样的类**看起来像领域模型，实际是 DTO**。

> **判据**：**「我能不能拒绝这个输入」是区分「聚合」与「观测记录」的唯一问题。**
> 能拒绝 → 聚合（要守卫不变式）；不能拒绝 → 观测记录（只需如实落库）。
> ⚠️ 这与 M10 的 `Server` 不同 —— M10 的服务器**是用户登记进来的**，
> 因此「名字重复」「端口非法」都能拒绝；而 M11 的资源**是从机器上读到的**。

### 1.2 但**值的形状**仍要校验

「不拒绝**存在性**」不等于「不校验**形状**」：

| 校验 | 拒绝的时机 |
|---|---|
| 容器 id 必须是 64 位十六进制 | **解析时**（`ContainerId` 的构造器） |
| 容器名必须匹配白名单 | **拼命令时**（`ContainerName` 的构造器，见 `01-module-design` D7） |
| 端口必须在 1–65535 | 解析时 |

**这两件事的区别**：
「机器上有一个名字奇怪的容器」→ **记录它**（不拒绝）；
「我要对一个名字奇怪的容器**执行命令**」→ **拒绝**（有注入风险）。

---

## 二、值对象

| 值对象 | 形状 | 校验 | 为什么 |
|---|---|---|---|
| `ContainerId` | 64 位小写十六进制 | 必须 64 位 | ⚠️ `docker ps` **不加 `--no-trunc` 时是 12 位**，而 12 位**不保证唯一**（`01-module-design` D3）。**构造器拒绝 12 位**，让「忘了加 `--no-trunc`」在解析层就暴露 |
| `ContainerName` | `^[a-zA-Z0-9][a-zA-Z0-9_.-]{0,254}$` | 白名单 | **拼进命令**（`docker stop <name>`）→ 含空格的 `a b` 会变成「停两个容器」（`01-module-design` D7） |
| `ImageRef` | `<repository>:<tag>` 或 `<repository>@<digest>` | 非空、≤ 512 | 用于展示与去重 |
| `ImageId` | `sha256:` + 64 位十六进制 | 必须带 `sha256:` 前缀 | ⚠️ 实测 `docker images` 的 `ID` 是 `sha256:ac461f…` —— **带前缀**，而 `docker ps` 的 `Image` 是 `grafana/grafana:latest`（**引用**，不是 id）。两者**不能混用** |
| `VolumeName` / `NetworkName` | 非空、≤ 255 | 同 `ContainerName` 的白名单 | 它们同样会进命令 |
| `ComposeProjectName` | 同 `ContainerName` | 同上 | 同上 |
| `DomainName` | 非空、≤ 253 | **不做 DNS 解析**（与 M10 的 `HostAddress` 同源） | ⚠️ 解析会在发现过程中产生**外部网络调用**，而发现是「读这台机器」——不该顺带查 DNS |
| `ServiceName` | 非空、≤ 255 | 同白名单 | Compose 的 service 名 |
| `NginxServerName` | **任意非空字符串**（≤ 512） | ⚠️ **不做白名单** | `server_name` 可以是 `*.example.com`、`~^www\d+\.`（正则）、`_`（catch-all）——**它的语法比容器名宽得多**，用白名单会误拒。**而它不会进命令**（只用于展示与匹配） |
| `PortNumber` | 1–65535 | 范围 | — |
| `Protocol` | `tcp` / `udp` / `sctp` | 枚举 | — |

### 2.1 ⚠️ `ContainerName` 白名单与 `NginxServerName` 的**不对称**是刻意的

| 值对象 | 校验 | 判据 |
|---|---|---|
| `ContainerName` | **白名单** | 它**会进命令**（`docker stop X`） |
| `NginxServerName` | **只校验非空与长度** | 它**不进命令**，只用于展示与匹配 |

> **判据**：**「这个值会不会进命令」决定校验的强度。**
> 会进命令 → 白名单（严）；只用于展示 → 长度 + 非空（宽）。
> ⚠️ 若对 `NginxServerName` 也用白名单，`*.example.com` 会被**误拒** ——
> 而它是**最常见**的写法之一。

---

## 三、聚合 1：`ResourceApplication`（应用）

**它是什么**：机器上的一组容器（通常是同一个 Compose 项目），
**加上用户的决定**（「它属于哪个项目」）。

```java
public class ResourceApplication {
    private Long id;
    private final long tenantId;
    private final long serverId;          // 它在哪台机器上
    private ApplicationKey key;           // 见下
    private String displayName;
    private Long projectId;               // ⚠️ **用户的决定**，非 null ⟺ 用户确认过
    private String confirmedBy;           // 谁确认的（审计用）
    private Instant confirmedAt;          // 什么时候确认的
    private long version;
    // …
}
```

### 3.1 ⚠️⚠️ **「建议」<u>不落库</u>，读时现算**（**2026-10-03 推翻原设计**）

#### 原设计（错的）

初稿把「建议」也落库了，用 `linkSource ∈ {AUTO_SUGGESTED, USER_CONFIRMED}` 区分
「平台推的」与「用户选的」。

**它在实现时暴露了两个问题**（**实测 M06 的对外契约后发现的**）：

| # | 问题 | 证据 |
|---|---|---|
| 1 | **建议必须在发现时算出来，而发现是异步的 —— 那时没有用户上下文** | `04-api-contract` §1.3：发现是 202 + 后台线程 |
| 2 | **而「建议」需要「用户可见的项目」** —— 否则会建议一个用户打不开的项目（点进去 403） | `ProjectVisibilityFacade.visibleProjects(tenantId, **userId**, limit)` 需要 `userId` |
| 3 | ⚠️ **M06 <u>没有</u>「列出本租户全部项目」的方法** | 实测 `ProjectQueryFacade` 只有 `findById` / `findAllByIds` / `projectRoleOf` / `isProjectWritable` / `membersOf` / `labelsOf` / `cyclesOf` / `countByOrganization` |

→ 若坚持原设计，M11 **必须要求 M06 新增一个门面方法**（本模块的**第二处**跨模块改动）。

#### 采用：**建议是纯函数，读时算**

| 概念 | 存储 | 说明 |
|---|---|---|
| **「用户确认的关联」** | ✅ **落库**（`resource_application.project_id` 非空） | 这是**用户的决定**，必须持久化 |
| **「平台的建议」** | ❌ **不落库**，**读接口现算** | 它是 `ResourceResolvePolicy` 的**纯函数结果** |

**于是「用户的决定 vs 平台的推断」变成了<u>结构性的</u>区分**：
**存下来的 = 用户的决定；算出来的 = 平台的推断。**
> ⚠️ 这比一个标志位**更强** —— 标志位可能被写错（忘记设、设反），
> 而「存 vs 算」**不可能写错**。
> 与 `00-scope` §一 的「用接口的形状强制不可变」同源。

#### 读时现算的**三个额外好处**

| # | 好处 |
|---|---|
| 1 | **不需要 M06 的新方法** —— 用 `visibleProjects(tenantId, currentUserId, limit)` + `findAllByIds` 即可（**读时用户上下文是有的**） |
| 2 | **建议天然只含用户可见的项目** —— 不会建议一个点进去 403 的项目 |
| 3 | **建议更新鲜** —— 发现之后**新建的项目**也能被匹配上；而落库的建议会停在「发现那一刻」的项目列表 |

> ⚠️ **判据（本稿新增）：一个「可以随时重算的纯函数结果」不该落库 ——
> 落库会让它与源数据不一致**（M06 新建项目后，落库的建议不会更新，而它**不报错**）。

#### ⚠️ 代价（如实写明）

| 代价 | 说明 |
|---|---|
| 每次读 Applications 页都要算一次 | 项目数是**几十个**量级，纯字符串匹配，成本可忽略 |
| **「忽略这个建议」在 v1 <u>做不到</u>** | 因为不落库，用户无法持久地拒绝一个建议。<br>⚠️ **登记为待办**：若用户觉得烦，需要加一列 `suggestion_dismissed_at`（**那是用户的决定，该落库**） |

### 3.1.1 因此 `resource_application` 的字段简化了

| 原设计 | 现设计 |
|---|---|
| `project_id` + `link_source` + `link_reason` | **只有 `project_id`**（非空 ⟺ 用户确认过）+ `confirmed_by` / `confirmed_at` |
| `ck_..._link_shape` 约束（`null` + `USER_CONFIRMED` 非法） | ⚠️ **不再需要** —— 「非空 ⟺ 已确认」本身就是形状 |

### 3.2 `ApplicationKey`：应用的身份

**问题**：一次发现怎么知道「这个应用还是上次那个」？

**采用**：`(serverId, key)` 唯一，`key` 的取值按来源分两种：

| 来源 | `key` | 例子 |
|---|---|---|
| Compose 项目 | `compose:<projectName>` | `compose:dify` |
| 非 Compose 的独立容器 | `container:<containerName>` | `container:redis-cache` |

> ⚠️ **为什么不用「容器 id 集合」做 key**：容器会被重建（**新 id**），
> 而应用**还是那个应用**（`00-scope` D4 已经记录了这条）。
> 用 `compose:<name>` 作为 key，重建前后**是同一个应用** —— 这才是对的。

> ⚠️⚠️ **判别条件是 `if/else`，<u>不是</u> `OR`**（2026-10-06 补，原为 TD-8）
>
> 一个 Compose 管理的容器，`name` 与 `compose_project` **都非空** ——
> 因此「`compose:<项目>` **或** `container:<名>`」这种写法会让它**同时**匹配两个键。
>
> **实测**（`ResourcePersistenceIntegrationTest.Compose容器不会被误挂到同名普通容器应用上`）：
> 容器 `name = beta` 属于项目 `beta`，而库里**只有** `container:beta` 这个应用时，
> 缺判别条件的 SQL 会把它**挂到那个普通容器应用上** ——
> 而读路径（Java）算出来的是「**不归属任何应用**」。
> **两条路径给出两个答案，且都不报错。**
>
> **判据：`compose_project IS NOT NULL` → 键取 `compose:<compose_project>`；
> 否则 → 键取 `container:<name>`。** 实现处见
> `DiscoveredContainer.isComposeManaged()`（Java）与
> `ResourceInventoryRepositoryImpl.relinkContainersToApplications`（SQL）—— 两者必须逐字一致。
>
> ⚠️ **为什么原来的测试没抓到**：它用的是**不相交**的名字
> （`dify-api-1` 在项目 `dify` 下、`redis-cache`），歧义从未被触发 ——
> **「两种形态都测了」不等于「歧义情形测了」。**

### 3.3 不变式

| # | 不变式 | 违反时 |
|---|---|---|
| 1 | `tenantId > 0` 且 `serverId > 0` | 抛错 |
| 2 | `key` 非空 | 抛错 |
| 3 | **`projectId` 非空 ⟺ `confirmedAt` 非空**（双向） | 抛错 —— 「确认了但没选项目」与「选了项目但没确认」都是自相矛盾的 |

> ⚠️ **第 3 条**在本稿改过两次，值得记它的演化：
>
> | 版本 | 内容 | 为什么改 |
> |---|---|---|
> | 初稿 | 「`AUTO_SUGGESTED` 时 `projectId` 非空」 | ❌ **写错了** —— 「推不出来」时它就是 `null` |
> | 第二版 | 四行「哪些组合非法」的表（基于 `linkSource`） | ✅ 判据对了，但**基于已推翻的设计** |
> | **本版** | **`projectId` 非空 ⟺ `confirmedAt` 非空** | ✅ §3.1 把「建议」移出存储后，`linkSource` 不存在了 |
>
> **判据（保留）：不变式要写成「哪些组合非法」，而不是「某字段必须非空」** ——
> 后者会漏掉「两个字段之间的关系」这一类约束。

---

## 四、聚合 2：`DiscoveryRun`（发现轮次）

### 4.1 状态机（**4 态**）

```
RUNNING ──┬─→ SUCCEEDED   9 条命令全部成功且全部解析成功
          ├─→ PARTIAL     ≥1 条失败，但 ≥1 条成功
          └─→ FAILED      全部失败（或连接失败）
```

| 转换 | 条件 |
|---|---|
| `RUNNING → SUCCEEDED` | 9 条全部 `OK` |
| `RUNNING → PARTIAL` | 至少 1 条 `OK`，且至少 1 条 `FAILED`/`UNPARSEABLE` |
| `RUNNING → FAILED` | **0 条 `OK`** |
| `RUNNING → FAILED`（提前） | 连接失败（第一条命令就失败）→ **不跑剩下 8 条** |

> ⚠️ **`PARTIAL` 是常态**（`01-module-design` D5 / D10）：
> 一台只跑静态站的机器上，`docker ps` 会返回
> `command not found`（退出码 127），而 `nginx -T` 成功。
> **这不是「发现失败」** —— 界面必须把它渲染成**正常状态**。

### 4.2 ⚠️ 每条命令的结果必须**逐条记录**

```java
public record CommandOutcome(
        DiscoveryCommand command,   // 哪条命令
        Status status,              // OK / FAILED / UNPARSEABLE / SKIPPED
        Integer exitCode,           // 可为 null（未执行）
        String failureKind,         // NOT_INSTALLED / PERMISSION_DENIED / …（见下）
        int itemCount);             // 解析出多少条
```

**`failureKind` 的取值（逐条，且**分类而不是原始报错**）**：

| `failureKind` | 判据 | 用户看到 |
|---|---|---|
| `NOT_INSTALLED` | 退出码 **127** | 「这台机器上没有装 Docker」 |
| `PERMISSION_DENIED` | 退出码 **1** 且 stderr 含 `permission denied` | 「权限不足（需要 root 或 docker 组）」 |
| `DAEMON_NOT_RUNNING` | stderr 含 `Cannot connect to the Docker daemon` | 「Docker 服务没在跑」 |
| `TIMEOUT` | 超时 | 「命令超时」 |
| `UNPARSEABLE` | 命令成功（退出码 0）但**解析不出任何条目**，且输出非空 | 「输出格式不认识（可能是版本不兼容）」 |
| `OTHER` | 其余 | 原始退出码 |

> ⚠️ **`UNPARSEABLE` 与「真的没有资源」必须分开**：
> 一台**没有任何容器**的机器，`docker ps` 输出**只有表头**（或空）。
> 而**格式变了**时输出有内容但解析不出。
> 两者都是「0 条」，但**用户要做的事完全不同**（一个是正常，一个是升级 Docker 后要改解析器）。
> **因此 `itemCount == 0` 时，要看输出是否为空来决定是 `OK` 还是 `UNPARSEABLE`。**

### 4.3 ⚠️ `SKIPPED` 的存在理由

连接失败时，**不跑剩下 8 条**（省 8 次注定失败的往返），
但它们的状态是 **`SKIPPED` 而不是 `FAILED`** ——
因为**它们没被执行过**，「失败」是一个未经验证的断言。

> **判据**：**「没做」与「做了但失败」是两个不同的答案**（与 M10 的「未知 ≠ 离线」同源）。

---

## 五、发现的资源（观测记录，不是聚合）

### 5.1 容器

| 字段 | 来源 | 备注 |
|---|---|---|
| `containerId` | `{{.ID}}`（64 位） | **自然键** |
| `name` | `{{.Names}}` | ⚠️ 实测：`Names` 是**逗号分隔**的（一个容器可以有多个名字，来自 `--link` 与 `--name`）。**取第一个** |
| `imageRef` | `{{.Image}}` | 引用（不是 id） |
| `state` | `{{.State}}` | `running` / `exited` / `created` / `paused` / `restarting` / `dead` |
| `statusText` | `{{.Status}}` | 人读的（`Up 2 days`）—— **只展示** |
| `composeProject` | `{{.Label "com.docker.compose.project"}}` | 可为空 |
| `composeService` | `{{.Label "com.docker.compose.service"}}` | 可为空 |
| `composeWorkingDir` | `{{.Label "com.docker.compose.project.working_dir"}}` | 可为空 |
| `publishedPorts` | `{{.Ports}}` 解析 | 见 §5.5 |

> ⚠️ **`state` 与 `statusText` 都要存**：`state` 是**机器可读的判定依据**，
> `statusText` 是**给人看的**。只存后者会让「容器是不是在跑」变成**解析自然语言**
> （`Up 2 days` / `Exited (0) 3 weeks ago` —— 措辞会随版本变）。

### 5.2 镜像

`imageId`（带 `sha256:`）+ `repository` + `tag` + `sizeBytes`（⚠️ 是**字符串** `"1.92GB"`，需要解析或原样存）。

> ⚠️ 实测 `docker images --format '{{json .}}'` 的 `Size` 是 `"1.92GB"`（**人读串**）。
> **采用**：`sizeText` 原样存（展示用），**不解析成字节数** ——
> 因为它是「虚拟大小」还是「实际大小」在 Docker 里本身就有歧义（`Size` / `SharedSize` / `UniqueSize` 三列）。
> **不解析就不会错**。

### 5.3 卷 / 网络

`name`（自然键）+ `driver` + `scope` + `mountpoint`（卷）。
⚠️ 网络的 `ID` 实测是 **12 位**（不加 `--no-trunc`）→ 命令里要加 `--no-trunc`。

### 5.4 Nginx 站点

从 `nginx -T` 的输出里解析 `server { }` 块：

| 字段 | 来源 |
|---|---|
| `serverNames` | `server_name`（**可以有多个**，空格分隔） |
| `listenPorts` | `listen`（**可以有多个**） |
| `root` / `proxyPass` | 可选 |
| `configFile` | ⚠️ 从 `# configuration file <path>:` 注释行取（`nginx -T` 会在每个文件前打这行） |

> ⚠️ **自然键是 `serverNames + listenPorts` 的组合**（`00-scope` D4）：
> 一个 `server_name` 可以出现在多个 `server` 块里（不同端口）——
> **只用 `server_name` 做键会把它们合并成一条**。

### 5.5 ⚠️ `{{.Ports}}` 串的解析（**本模块最需要逐条测的解析器**）

**实测样本**（本机 Docker 29.3.1，真实数据）：

```
0.0.0.0:2181-2182->2181-2182/tcp, [::]:2181-2182->2181-2182/tcp, 0.0.0.0:3306->3306/tcp, [::]:3306->3306/tcp, …, 0.0.0.0:2222->22/tcp
```

**文法**（三条形式，**每条都有依据**）：

```
ports      := binding ("," SP? binding)*
binding    := hostPart "->" containerPart     ← ① 已发布
            | containerPart                   ← ② 仅暴露（未发布）
hostPart   := ip ":" portRange
containerPart := portRange "/" protocol
portRange  := port | port "-" port            ← ③ 端口范围
ip         := IPv4 | "[" IPv6 "]"
```

| 形式 | 依据 | 核实程度 |
|---|---|---|
| ① `0.0.0.0:2222->22/tcp`（**宿主端口 ≠ 容器端口**） | 本机实测 | ✅ **已复现** |
| ③ `0.0.0.0:2181-2182->2181-2182/tcp`（**范围**） | 本机实测 | ✅ **已复现** |
| IPv6 `[::]:3306->3306/tcp` | 本机实测 | ✅ **已复现** |
| ② `443/tcp`（**仅暴露、未发布**） | 搜索结果原文：「再如：`443/tcp, 5432/tcp`」 | ⚠️ **文档确认，本机未复现**（用户的容器都是 exited，`Ports` 列为空） |

> ⚠️ **② 这条必须单独测**：它**没有 `->`**。
> 若解析器假设「每个条目都有 `->`」，遇到 `443/tcp` 会**抛异常或产出错误结果** ——
> 而它是最常见的形态之一（Dockerfile 里 `EXPOSE 443` 但没 `-p`）。

**采用**：
- 解析失败的单条 → **跳过它**，但**记一条 WARN**（不让整个解析失败）；
- **`protocol` 缺失时默认 `tcp`**（实测中 `443/tcp` 是显式的，但 `ss` 的输出里有 `tcp`/`udp`）；
- ⚠️ **`hostPort` 与 `containerPort` 都存** —— 它们**不相等**（实测 `2222->22`）。
  只存一个是错的：**用户关心的是「我从外面连哪个端口」（`hostPort`）**，
  而 M11 与 Nginx 匹配时用的是**容器端口**（`proxy_pass` 里写的是容器端口）。

---

## 六、`ResourceResolvePolicy`（Resolver 的规则细节）

### 6.1 输入与输出

```java
public record ResolveInput(
        List<ResourceApplication> applications,
        List<ProjectBrief> projects);   // 来自 M06 的门面（id + code + name）

public record ResolveSuggestion(
        ApplicationKey applicationKey,
        Long suggestedProjectId,
        String reason,          // **必须可读**
        Confidence confidence); // HIGH / MEDIUM / NONE
```

### 6.2 规则（**按顺序，先匹配先返回**）

| # | 规则 | `confidence` | `reason` 的文案 |
|---|---|---|---|
| 1 | Compose 项目名 **等于**某个项目的 `code` | `HIGH` | 「Compose 项目名与项目编码 `X` 完全相同」 |
| 2 | Compose 项目名 **等于**某个项目的 `name` | `HIGH` | 「Compose 项目名与项目名称 `X` 完全相同」 |
| 3 | Compose 项目名与项目 `code` **规范化后相同**（转小写、去 `-`/`_`） | `MEDIUM` | 「Compose 项目名 `a-b` 与项目编码 `ab` 规范化后相同」 |
| 4 | 该应用下有 Nginx 站点，其 `server_name` 的**一级域名**与项目 `code` 相同 | `MEDIUM` | 「域名 `app.example.com` 的二级标签与项目编码相同」 |
| 5 | 都没有 | `NONE` | **不产出建议**（`00-scope` D3 硬规则 2） |

> ⚠️⚠️ **规则 2 的适用面很窄**（**实现时被测试逼出来的**，2026-10-03）：
> 应用名来自 Docker（容器名 / Compose 项目名），因此它**必须是合法的 Docker 名**
> （不含空格、不含中文，见 `DockerName` 的白名单）。
> 而项目的 **`name`** 是给人看的（「Dify 平台」含空格）——
> 因此**规则 2 只在「项目名本身恰好是一个合法 Docker 名」时才可能命中**。
>
> **实测**：把 `Dify 平台` 当容器名传进来会在 `ApplicationKey` 的**构造器就被拒**，
> 根本走不到规则 2。
>
> ⚠️ **保留规则 2 的理由**：它覆盖「项目 `code` 是 `proj-001` 而 `name` 是 `myapp`」这类情况
> （确实存在，且那时规则 1 不命中）。**但它不是一个强信号** ——
> 不要因为它不命中就认为「平台没找到」。
> **`reason` 的文案（「与项目名称完全相同」）让用户能看出是哪条规则命中的。**

> ⚠️ **规则 3 的「规范化」必须写明算法**（否则两个人会实现出两种）：
> `name.toLowerCase().replaceAll("[-_]", "")`。
> 且**只用于规则 3**，不用于规则 1 / 2（那两条是**精确匹配**）。

> ⚠️ **规则 4 的「一级域名」措辞不准确** —— 应为「**第一个标签**」：
> `app.example.com` 的第一个标签是 `app`（不是 `example`）。
> **本稿按「第一个标签」实现**，并把文案改为「域名的第一个标签」。
> （这类「用词不准导致实现不同」的坑，与 M09 的「15 个权限点」同源。）

### 6.3 ⚠️ 规则的**顺序**有意义，且**必须逐条测**

「先匹配先返回」意味着：一个 Compose 项目名同时等于项目 A 的 `code` 与项目 B 的 `name` 时，
**返回规则 1 的结果**（A）。这与 M10 的 `CommandPolicy` 同形（`rules` 是 `List` 不是 `Set`）。

---

## 七、`DiscoveryDiffPolicy`（差异的「关键字段」逐类定义）

**问题**：`CHANGED` 要比较「关键字段」。**哪些字段算关键**？

| 资源 | 关键字段（**变了就是 `CHANGED`**） | **不算**关键（变了不算差异） |
|---|---|---|
| 容器 | `imageRef` / `state` / `composeService` | `statusText`（`Up 2 days` → `Up 3 days` 每天都会变！） |
| 镜像 | `imageId`（`sha256:` 那部分） | `sizeText` / `createdSince`（`2 weeks ago` 每天都在变） |
| 卷 | `driver` / `mountpoint` | — |
| 网络 | `driver` / `scope` | — |
| Nginx 站点 | `serverNames` / `listenPorts` / `proxyPass` | `configFile` |
| Compose 项目 | `status` | `configFiles`（路径不会变） |

> ⚠️ **`statusText` / `createdSince` 这类「人读的相对时间」绝不能进差异判定** ——
> 它们**每天都会变**，于是每次发现都会产出**满屏的假 `CHANGED`**。
> 而用户看到「所有容器都变了」时的第一反应是**不信任这个功能**。
>
> **判据：进差异判定的字段必须是「绝对量」，不能是「相对时间」或「人读措辞」。**

---

## 八、不变式清单（**汇总**）

| # | 聚合 | 不变式 |
|---|---|---|
| 1 | `ResourceApplication` | `tenantId > 0` |
| 2 | `ResourceApplication` | `key` 非空 |
| 3 | `ResourceApplication` | **`projectId` 非空 ⟺ `confirmedAt` 非空**（双向） |
| 4 | `ResourceApplication` | `projectId` **只能由用户操作改变**（`confirmLink` / `unlink`），**发现流程绝不碰它** ——<br>⚠️ 因为「建议」不落库（§3.1），发现**根本没有机会**改它。**这是结构性保障，不是纪律。** |
| 5 | `DiscoveryRun` | 状态只能沿 §4.1 的边流转 |
| 6 | `DiscoveryRun` | `RUNNING` 时**同一 `(tenantId, serverId)` 不得有第二条 `RUNNING`**（DB 部分唯一索引，`01-module-design` D8） |
| 7 | `DiscoveryRun` | 终态（`SUCCEEDED`/`PARTIAL`/`FAILED`）**不可回退** |
| 8 | 值对象 | `ContainerId` 必须 64 位；`ContainerName` 必须过白名单 |

---

## 九、与 M10 的关系：**端口不重复建表**

（`00-scope` D6 的领域层落点）

| 事实 | 归属 |
|---|---|
| 「这台机器监听了哪些端口」 | **M10 的 `server_port`**（心跳采集，`ss -H -ltn`） |
| 「哪个容器在监听这个端口」 | **M11 的发现结果**（从 `{{.Ports}}` 解析） |

**采用**：M11 **不建 `resource_port` 表**，也**不与 M10 的 `server_port` 做 SQL 关联** ——
两者**各自展示**：

| 界面 | 展示什么 | 数据来源 |
|---|---|---|
| 容器详情 | 容器的 `published_ports`（`2222->22`） | **M11 自己的解析结果** |
| 服务器详情 | 主机监听的端口（`ss -H -lntn`） | **M10 的 `server_port`** |

> ⚠️⚠️ **本稿初稿在这里写错了一句**（**实现时发现的**，2026-10-03）：
> 原文写「在**查询时**把两者按 `(protocol, port)` **关联**」——
> 而那个关联**必然要么跨模块读表、要么要求 M10 再加一个门面方法**：
>
> | 做法 | 判断 |
> |---|---|
> | SQL 里 JOIN `infra.server_port` | ❌ **违反硬约束** —— M10 的迁移头注释**逐字写着**「同 schema 不构成跨模块读表的许可：本模块的 SQL 不得 JOIN infra.resource（M11）」<br>（M11 对 M10 同理） |
> | 要求 M10 加一个「读端口」的门面方法 | ⚠️ 可行，但**它带来的是「v1 不需要的合并视图」** |
> | **两者各自展示**（采用） | ✅ 零成本，且**没有两份真相** |
>
> **判据：一个「两个模块的数据合起来看」的需求，要先问「界面真的需要合并吗」** ——
> 本模块的两个端口视图在**两个不同的页面**上（容器详情 / 服务器详情），
> **用户不会同时看它们**，因此合并是**多余的**。

> ⚠️ **若 M11 自建一张端口表**，「同一个端口在两处显示不同的进程名」是迟早的事 ——
> 而它是**两份真相**（AGENTS.md 硬约束 ②）。

---

## 十、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1 | `00-scope.md` | ✅ |
| 2 | `01-module-design.md` | ✅ |
| 3 | `02-domain-model.md` | ✅ **本稿** |
| 4 | `03-database-design.md` | ⬜ |
| 5 | `04-api-contract.md` | ⬜ |
| 6 | `05-permission-matrix.md` | ⬜ |
| 7 | `06-event-contract.md` | ⬜ |
| 8 | `07-ui-pages.md` | ⬜ |
| 9 | `08-reference-projects.md` | ⬜ |
| 10 | `09-test-plan.md` | ⬜ |

### 10.1 本稿新增的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **发现的资源不是聚合**（§一） | 采用（「能不能拒绝」是判据） |
| 2 | ⚠️ **「建议」不落库、读时现算**（§3.1，**已推翻初稿的 `linkSource` 设计**） | 采用 |
| 3 | **`SKIPPED` 与 `FAILED` 分开**（§4.3） | 采用 |
| 4 | **`UNPARSEABLE` 与「真的没有资源」分开**（§4.2） | 采用 |
| 5 | **`{{.Ports}}` 的三条文法**（§5.5），其中「仅暴露」那条**本机未复现** | 采用（按文档 + 必测） |
| 6 | **镜像 `Size` 不解析成字节**（§5.2） | 采用 |
| 7 | **差异判定排除「相对时间」字段**（§七） | 采用 |
| 8 | **Resolver 规则 4 的「第一个标签」措辞更正**（§6.2） | 采用 |
