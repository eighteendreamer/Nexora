# Nexora_Resource　M11　模块设计

> 承接 `00-scope.md`。本稿定**分层、包结构、关键决策、边界与降级、审计清单**。
> 依据：§21（本模块的权威来源）/ §40 / §20（M10）/ §4 / §49 / §52 / §53 / §57 / §58。

---

## 一、分层与包结构

```
com.nexora.resource
├── api/                     对外契约（其它模块只能 import 这里）
│   ├── ResourceQueryFacade.java      被 M12/M13/M15/M17 读「这台机器上有什么」
│   ├── ResourceSnapshot.java
│   ├── ApplicationSnapshot.java
│   └── package-info.java
│
├── domain/                  领域层（不依赖 application / adapter / infrastructure）
│   ├── model/               DiscoveredContainer / DiscoveredImage / DiscoveredVolume
│   │                        DiscoveredNetwork / DiscoveredComposeProject / NginxSite
│   │                        ResourceApplication / DiscoveryRun / DiscoveryDiff
│   │                        + 值对象（ContainerId / ImageRef / NginxServerName …）
│   ├── service/             ResourceResolvePolicy / DiscoveryDiffPolicy
│   ├── repository/          ⚠️ **只有 3 个仓储**（见 §1.3）
│   ├── event/               N 个事件（见 06-event-contract.md）
│   └── ResourceErrorCode.java
│
├── application/             应用层（编排 + 跨模块判定）
│   ├── ResourceAccessGuard.java     可见性（同 M08/M09/M10 的形状）
│   ├── ResourceWriteSupport.java    乐观锁 + 二次确认（同 M10 的形状）
│   ├── DiscoveryService.java        **发现的编排入口**（唯一入口）
│   ├── ResourceOperationService.java **操作（start/stop/…）的编排入口**
│   ├── command/             命令对象
│   ├── query/               读模型
│   └── （命令服务与查询服务）
│
├── infrastructure/          防腐层（**跨模块「执行类」调用的唯一落点** —— 见下）
│   ├── ServerExecutionAdapter.java  调 M10 的 ServerExecutionFacade
│   ├── ProjectFacadeAdapter.java    调 M06
│   └── ResourceQueryFacadeImpl.java
│
└── adapter/
    ├── input/web/           控制器 + DTO
    └── output/
        ├── persistence/     实体 / Mapper / 仓储实现
        └── discovery/       ⚠️ **本模块与 M01–M10 的第二个结构差异**
            ├── DiscoveryCommandCatalog.java **9 条命令的唯一定义处**
            ├── DiscoveryOutputParser.java   分节 + 逐条退出码（纯函数）
            ├── JsonSectionSupport.java      `{{json .}}` 行的公共解析（纯函数）
            ├── ContainerSectionParser.java  纯函数
            ├── ImageSectionParser.java      纯函数
            ├── VolumeSectionParser.java     纯函数
            ├── NetworkSectionParser.java    纯函数
            ├── ComposeProjectParser.java    纯函数
            ├── NginxConfigParser.java       纯函数
            ├── ProcessParser.java           纯函数
            └── PortParser.java              纯函数
```

> ⚠️ **类名以<u>实现</u>为准（2026-10-04 回写）**：本稿原写
> `ContainerParser` / `ImageParser` / `VolumeParser` / `NetworkParser`，
> 而实际交付的是 `*SectionParser`（因为它们解析的是**复合脚本里的一个分节**，
> 而不是整段输出）。同时补上了实现里真实存在的
> `DiscoveryOutputParser`（分节与逐条退出码）与 `JsonSectionSupport`。
>
> ⚠️ 这不是措辞差异：**类名对不上会让「按名字找文件」失败**，
> 而这类不一致**不在编译期暴露**（文档里的类名不参与编译）。
>
> ⚠️ **`ProcessParser` 的落点说明**：进程**不落库**（`00-scope` D6），
> 因此它服务的是 `GET /servers/{id}/processes`（按需拉取）而不是发现写入路径。
> 它的产物直接进接口响应（`04-api-contract` §3.7）。

### 1.1 ⚠️ `adapter/output/discovery` 是**第二个结构差异**

M10 引入了「`transport` 与 `persistence` 平级」（两个外部系统：数据库 + 被管的服务器）。
M11 引入的是**第三个概念**：**「在被管机器上执行一条命令并把输出解析成结构化数据」**。

**为什么不复用 M10 的 `transport` 包**：

| 判据 | 结论 |
|---|---|
| M10 的 `transport` 是「**怎么连上**」 | M11 不需要知道 —— 它调 M10 的门面 |
| M11 需要的是「**跑什么、怎么解析**」 | 这是 M11 **自己的**领域知识 |
| 若把解析器放进 M10 | M10 会获得「Docker / Nginx 的领域知识」—— 而 §20 里没有这些 |

> **判据**：**「连接」是 M10 的领域，「Docker/Nginx 的语义」是 M11 的领域。**
> 两者混在一个包里，会让「谁负责什么」变得看不出来。

### 1.3 ⚠️ **只有 3 个仓储**（不是「一张表一个」）

| # | 仓储 | 覆盖的表 | 为什么合成一个 |
|---|---|---|---|
| 1 | `ResourceApplicationRepository` | `resource_application` | 它是**真聚合**，独立读写 |
| 2 | `ResourceInventoryRepository` | `resource_container` / `image` / `volume` / `network` / `compose_project` / `nginx_site` | ⚠️ **6 类资源永远是「一起写、一起读」的** —— 一次发现写全量，一个接口读全量 |
| 3 | `DiscoveryRunRepository` | `discovery_run` / `discovery_run_command` / `discovery_change` | ⚠️ 三者是**一个概念单元**（「一轮发现的完整记录」） |

> ⚠️ **为什么不是「一张表一个仓储」**：
> 6 类资源**没有任何一次单独写其中一类**的场景 ——
> 发现是**全量替换**（`03-database-design` §3.2 的 `replaceForServer`）。
> 做成 6 个仓储会让「写一次发现」变成**6 次调用 + 6 个事务边界**，
> 而它们**必须在一个事务里**（否则中途失败会留下「容器更新了、镜像没更新」的半截状态）。
>
> **判据：仓储的边界应当对齐「事务边界」，而不是「表边界」。**
> 与 D5（`ResourceApplication` 是唯一真聚合）同源 ——
> **「发现出来的资源不是聚合」⇒ 它们也不该各占一个仓储。**

> ⚠️ **代价如实写明**：`ResourceInventoryRepository` 有 6 组方法，
> 是 M01–M11 里**最大的一个仓储接口**。
> 若将来某一类资源有了**独立的写路径**（例如「手工登记一个卷」），
> 那时应当把它拆出来 —— **但那是加法**。

### 1.2 ⚠️ 解析器是**纯函数**，且**各自独立**

每个 `*Parser` 的签名都是 `static List<X> parse(String output)`：
不碰数据库、不碰网络、不读线程上下文。
因此它们可以被**固定样本逐条断言**（与 M10 的 `HostMetricsParser` 同形）。

---

## 二、十个关键设计决策

### 2.1 D1　**发现通道：走 M10 的 `ServerExecutionFacade`**（`00-scope` D2 的实现层落点）

```
M11 DiscoveryService
   └─ infrastructure/ServerExecutionAdapter   ← 跨模块调用的唯一落点
        └─ M10 的 api/ServerExecutionFacade.execute(tenantId, serverId, command, timeout)
             └─ M10 的 ServerConnectionService（过 CommandPolicy + 写命令日志 + 审计）
                  └─ M10 的 SshTransport
```

**⚠️ M11 的三个「不做」**：

| # | 不做 | 为什么 |
|---|---|---|
| 1 | **不读凭据** | M10 的 `ServerSnapshot` 刻意不带凭据；M11 也没有理由需要它 |
| 2 | **不直接 import M10 的 `adapter/output/transport`** | 违反硬约束（跨模块只能用 Facade / Event / Infrastructure Adapter） |
| 3 | **不自己判危险命令** | 复用 M10 的 `CommandPolicy` —— 否则策略有两份，**必然分叉** |

> ⚠️ **第 3 条容易被反驳**：「M11 执行的是平台生成的命令，不是用户输入」。
> **但这个说法无法被机器验证** —— `DiscoveryCommandCatalog` 里的命令是常量，
> 而**没有任何机制阻止**将来有人加一条「带参数的」命令。
> **判据：一个无法被机器验证的前提，不能作为绕过安全检查的理由。**

### 2.2 D2　**解析器：固定样本 + 纯函数**（沿用 M10 的形态）

**问题**：9 条命令的输出格式**随版本变化**（M10 的 D7 已记录：
`free` 的列名在 procps 3.3 前后变过）。

**采用**：
1. 每条命令**显式加稳定选项**（D3）；
2. 解析器**只接收 `String`**，因此可以用**固定的样本字符串**逐条断言；
3. 样本**取自真实输出**（本机 Docker 29.3.1 的实测，见 D3），不是编造的。

**⚠️ 采不到 ≠ 0**（与 M10 的指标同源）：
某个分节解析失败时，对应字段是 `null` / 空集合，**不是 0 或空字符串**。
理由：`null` 与「真的没有」在界面上是两件事。

### 2.3 ⭐ D3　**命令格式：制表符分隔 + `{{.Label "..."}}`，<u>不用</u> `{{json .}}`**

**这条是实测出来的，不是推的**（2026-10-03，本机 Docker 29.3.1）。

#### 实测结果

`docker ps --no-trunc --format '{{json .}}'` 的 `Labels` 字段是：

```
"Labels":"desktop.docker.io/ports.scheme=v2,desktop.docker.io/ports/10000/tcp=:10000,…,
          org.opencontainers.image.description=Sanitized big-data environment …,
          org.opencontainers.image.title=bigdata-major-rustfs"
```

**它是一个逗号拼接的字符串，不是对象。**

#### 为什么这是危险的

`docker ps` 把 labels 用 `,` 拼起来，**且不做转义**。
而 label 的值**可以包含逗号**（`org.opencontainers.image.description` 就是自由文本）。

于是 `split(",")` 会把一个 label 切成两半 ——
表现为**「有些标签名莫名其妙」**，而它**不报错**。

> ⚠️ **如实说明核实程度**：我实测了**格式**（它确实是逗号拼接的字符串），
> 但**没有构造一个「值里含逗号」的容器**去复现（那会在你的环境里起一个容器）。
> 因此这一条是**「按构造推断的风险」**，不是「已复现的缺陷」。
> **缓解措施无论如何都成立** —— 见下。

#### 采用：显式字段 + 制表符分隔 + `{{.Label "x"}}`

```bash
docker ps --no-trunc --format \
  '{{.ID}}\t{{.Names}}\t{{.Image}}\t{{.State}}\t{{.Status}}\t{{.Ports}}\t{{.Label "com.docker.compose.project"}}\t{{.Label "com.docker.compose.service"}}\t{{.Label "com.docker.compose.project.working_dir"}}'
```

**实测输出**（本机）：

```
e09812135a097e18c1272b9d41b3cd2e836f7aab11698e5c211b64b0dc36bd6d	bigdata-major	eighteenyear/bigdata-pytorch:2.6.1	running	0.0.0.0:2181-2182->2181-2182/tcp, …
```

**为什么这个形状对**：

| 优点 | 说明 |
|---|---|
| **标签值里的逗号不再有影响** | `{{.Label "x"}}` 由 Docker 自己取值，**只输出值**（不含 `key=`） |
| **只取需要的标签** | 输出量小（`{{json .}}` 会把几十个 label 全打出来，见实测） |
| **制表符不会出现在任何字段里** | 容器名/镜像名/端口串都不含 `\t`；而**逗号会出现**（`Ports` 字段本身就是逗号分隔的） |
| **字段数固定** | 缺值时是空串，因此位置对应 |

> ⚠️ **字段数是「8 个字段 / 7 个制表符」**（**实测确认**，2026-10-03）：
> `tr -cd '\t' \| wc -c` → **7**；`split("\t")` → **8 段**。
> ⚠️ **本稿初稿在这里写成了「8 个制表符 → 9 字段」，是数错的** ——
> 8 个字段之间的分隔符是 **7** 个。**这类「自己数一遍」的错误只靠读是发现不了的。**
>
> ⚠️ **必须用 `split("\t", -1)`（保留末尾空串）**：
> 实测本机的容器**没有 Compose 标签**，因此输出的**最后 3 个字段都是空串**，
> 行尾**以制表符结束**。
> Java 的 `split("\t")`（不带 limit）**会删掉所有末尾空串** ——
> 于是 `parts.length` 变成 **5**，而 `parts[5]` 会 **`ArrayIndexOutOfBoundsException`**。
> **判据：外部命令的字段用 `split(sep, -1)` 切，永远不假设「末尾字段非空」。**

#### ⚠️ `{{.Label "不存在的标签"}}` 输出**空串**，不报错（实测）

这意味着**「标签不存在」与「标签值为空串」在输出里不可区分**。
对 M11 无影响（两者都表示「不是 Compose 容器」），
但**必须写下来** —— 否则下一个人会以为「空串 = 标签存在但为空」。

#### `--no-trunc` 是**必须的**（实测）

不加时 `docker ps` 的 `ID` 是 **12 位**（截断），而 12 位**不保证唯一**
（概率上约 1/16^12，但在「同一台机器上很多容器」时不是零）。
本稿的自然键是 `container_id`（`00-scope` D4），**截断的 id 会让去重逻辑失效**。

#### ⚠️ `CreatedAt` **不是 ISO-8601**

实测：`"CreatedAt":"2026-08-27 10:02:31 +0800 CST"`（`docker ps`）
与 `"CreatedAt":"2026-09-04 07:16:50.525336776 +0000 UTC"`（`docker network ls`）。

**两种格式还不一样**（后者带纳秒与 `UTC`，前者带 `CST`）。

**采用**：
- **不用它做任何判定**（不用它排序、不用它算差异）—— 它只用于**界面展示**；
- 展示时**解析失败就原样显示字符串**（与 M10 的「不认识的取值原样展示」同一处理）；
- 需要机器可读的时间时，用**发现轮次的 `discoveredAt`**（平台自己记的，恒为 ISO-8601）。

> **判据**：**「外部系统给的时间格式」不进入平台的判定逻辑。**
> 否则一个时区后缀的变化会让排序静默错乱。

### 2.4 D4　**Resolver：规则产出「建议」，人做「决定」**（`00-scope` D3 的落点）

```java
public record ResolveSuggestion(
        long applicationId,
        Long suggestedProjectId,   // 可为 null（推不出来）
        String reason,             // 「为什么这么建议」—— 必须给用户看
        Confidence confidence);    // HIGH / MEDIUM / NONE
```

**`ResourceResolvePolicy` 是纯函数**：给定「一组应用 + 一组项目」，产出建议。
它**不写库** —— 写库是应用层的事。

**三条硬规则**：

| # | 规则 | 理由 |
|---|---|---|
| 1 | **用户确认过的关联，永不被自动覆盖** | 否则「用户的决定」会在下一次发现时被静默改掉 |
| 2 | **`confidence = NONE` 时不显示建议** | 空建议比错建议好 —— 用户会把它当成「系统认为没有」 |
| 3 | **`reason` 必须可读** | 「为什么它觉得这是项目 A 的容器」是用户能否信任它的**唯一依据** |

### 2.5 D5　**发现轮次（DiscoveryRun）+ 差异**（`00-scope` D4 的落点）

```
DiscoveryRun (一次发现)
   ├─ status: RUNNING / SUCCEEDED / PARTIAL / FAILED
   ├─ 9 条命令各自的执行结果（成功 / 失败 / 解析失败）
   ├─ 本轮快照（按自然键去重）
   └─ 与上一轮的差异：ADDED / REMOVED / CHANGED
```

**⚠️ 为什么状态有 `PARTIAL`**：
9 条命令里可能有 2 条失败（比如机器上没装 nginx）。
**「没装 nginx」不是「发现失败」** —— 它是**正常情况**。
因此 `PARTIAL` 是一个**常态**，而不是异常。

**⚠️ 差异的计算是「按自然键比」**（`00-scope` D4）：
`ADDED` = 本轮有、上轮没有；`REMOVED` = 上轮有、本轮没有；
`CHANGED` = 两边都有但**关键字段**变了（关键字段逐类定义，见 `02-domain-model`）。

### 2.6 D6　**操作：生成命令 → 走 M10 的门面**（**M11 不自己执行**）

```
ResourceOperationService.start(containerId)
   → 查容器 → 取它的名字
   → 生成命令：docker start <name>
   → 调 ServerExecutionAdapter.execute(tenantId, serverId, command, timeout)
   → 解析结果（退出码）→ 写审计 → 发事件
```

**⚠️ 四个必须写清的**：

| # | 约束 | 理由 |
|---|---|---|
| 1 | **用容器名而不是 id** | id 是 64 位十六进制，在命令里**没有可读性**（审计里看不出操作了什么）；而名字在 Docker 里唯一 |
| 2 | **名字必须经过校验才能拼进命令** | 容器名可能含**空格或引号**（`docker run --name "a b"`）—— 直接拼接会变成**命令注入**。见 D7 |
| 3 | **`Clean` 的命令必须在 `CommandPolicy` 的危险清单里** | `docker system prune` **已经在 M10 的策略里**（§58 明列）—— 这正是「策略同源」的收益：M11 不需要额外做什么 |
| 4 | **一次操作一条审计** | 与 M10 同源 |

> ⚠️ **第 3 条值得展开**：M10 的 `CommandPolicy` 内置九条里就有
> `DOCKER_SYSTEM_PRUNE`（`CONFIRM`）。
> 因此 M11 的「清理」操作**自动获得**了二次确认 ——
> **而 M11 一行策略代码都不用写**。
> 这是 M10 的 D4「策略是数据、两侧同源」的**直接兑现**。

### 2.7 ⚠️⚠️ D7　**命令注入：容器名 / 镜像名 / 路径都必须转义**

**问题**：Docker 允许容器名含 `-`、`_`、`.`，而 **Compose 的 `container_name` 可以是任意合法 Docker 名**。
但 **`docker run --name "a b"` 是允许的**（含空格），
而 Nginx 的 `server_name` 更是**任意字符串**。

**若直接拼接**：

```
docker stop a b        ← 容器名是 "a b" 时，这会停两个容器！
```

**采用**：**白名单校验**（不是转义）—— 因为我们要拼的是命令，
而**转义规则会随 shell 变化**（`sh` vs `bash` vs `zsh`）。

```java
// domain/model/ContainerName.java
// 允许：字母、数字、-、_、. ；长度 1–255 ；不得以 - 开头
private static final Pattern SAFE = Pattern.compile("^[a-zA-Z0-9][a-zA-Z0-9_.-]{0,254}$");
```

**⚠️ 为什么是白名单而不是转义**：
- **转义**：`a b` → `'a b'`。但引号本身也可能出现，于是要**层层转义**；
- **白名单**：`a b` → **拒绝**，并给用户一条可读的错误。

> **判据**：**「白名单拒绝」的失败方向是「用户不能操作一个奇怪的容器名」；
> 「转义」的失败方向是「命令注入了，但没人发现」。**
> 两者都不可接受时，选**失败得更响**的那个。

**⚠️ 而它有一个真实代价**（如实写明）：
用户**真的**有一个叫 `my app` 的容器时，平台**不能操作它**（只能去终端里手动操作）。
**这是刻意的取舍** —— 与 M10 的 D8「文件管理不做删除」同一判据。

### 2.8 D8　**同一台服务器**不允许并发发现

**问题**：用户连点两次「发现」，或定时任务与手动触发撞在一起。

**采用**：**应用层的「进行中」检查**（不是分布式锁）：

| 层 | 手段 |
|---|---|
| 应用层 | 发现前查「这台服务器有没有 `RUNNING` 的轮次」；有则**返回 409**（不是排队） |
| 数据库层 | **部分唯一索引**：`UNIQUE (tenant_id, server_id) WHERE status = 'RUNNING'` |

> ⚠️ **为什么两层都要**：
> 应用层检查是**体验**（给用户一条可读的 409），
> 数据库索引是**正确性**（两个并发请求都能通过应用层检查）。
> **只有应用层 = 偶发重复发现；只有数据库层 = 用户看到 500 而不是 409。**

**⚠️ 为什么是 409 而不是「排队」**：
排队会让用户以为「点了没反应」，而发现本身是**可重复的幂等操作** ——
「已经在跑了，稍等」比「排队中」更准确。

### 2.9 D9　**审计清单**（逐条列出**发什么、不发什么**）

| 操作 | 发审计 | 载荷（**脱敏后**） |
|---|---|---|
| 触发发现 | ✅ | `serverId` / 轮次 id |
| 发现完成 | ✅ | 轮次 id / 状态 / **各类资源的数量**（不是清单） |
| 确认「应用 → 项目」关联 | ✅ | `applicationId` / `oldProjectId` / `newProjectId` |
| **容器操作**（start/stop/restart/remove） | ✅ | `serverId` / 容器名 / 动作 / 退出码 |
| **清理**（clean） | ✅ | `serverId` / 命令摘要 / 退出码 |
| 查看日志 / Inspect | ❌ | **只读**，且日志内容可能含敏感信息 —— **不落审计** |
| 打开终端 | ❌（M11 不发） | 它走 **M10 的终端**，**M10 已经记了** —— 再记一次是重复 |

> ⚠️ **最后一行是「同一规则一个实现」的体现**：
> M11 的「终端」是**跳转到 M10 的终端页**，它不是一个新能力。
> 若 M11 也发一条「打开终端」的审计，同一个动作会有**两条**记录 ——
> 而它们的字段还不一样（M11 只知道 applicationId，不知道 serverId 的上下文）。

### 2.10 D10　**降级矩阵**（依赖挂掉时各功能的表现）

| 依赖 | 挂掉时 | 降级行为 | 用户看到 |
|---|---|---|---|
| **被管机器不可达** | 常见 | **不降级** —— 这是业务事实 | 「服务器不可达」+ 失败分类（复用 M10 的分类） |
| **机器上没装 Docker** | 常见 | **不降级** —— `PARTIAL`，Docker 类资源为空 | 「这台机器上没有 Docker」 |
| **机器上没装 Nginx** | 常见 | 同上 | 「没有发现 Nginx」 |
| **`docker compose` 是 v1** | 少见 | `PARTIAL` —— Compose 项目为空 | 「Compose 版本过低，无法列出项目」 |
| **M10（执行门面）不可用** | 少见 | **fail-closed**：发现整体失败 | 「服务器模块不可用」 |
| **M06（项目名解析）不可用** | 少见 | 降级：显示 `#12` | 「项目 #12」 |
| **`Nexora_Audit`** | 少见 | **不降级**：审计写不进去则**整个操作失败**（与 M10 同源） | 「审计不可用，操作已拒绝」 |
| **Redis** | 少见 | 不影响（M11 **不用 Redis**） | — |

> ⚠️ **前三行是本模块与 M10 的一处差异**：
> M10 的「不可达」是**异常**；而 M11 的「没装 Docker / Nginx」是**常态** ——
> 一台只跑静态站的机器上本来就没有 Docker。
> **因此 M11 的 `PARTIAL` 比 M10 的 `FAILED` 常见得多**，
> 界面必须把它渲染成**正常状态**，而不是错误。

---

## 三、与其它模块的边界

### 3.1 M11 依赖谁

| 模块 | 依赖什么 | 形态 | 风险 |
|---|---|---|---|
| **M10 Server** | **新增** `ServerExecutionFacade`（`00-scope` D2）+ 现有 `ServerQueryFacade` | Public API | **中** —— 它是 M10 的第一个「执行」类契约 |
| M06 Project | 「这个项目存在吗 / 叫什么」 | Public API | 低 |
| M03 IAM | 权限点判定 | Core 的 `@RequiresPermission` | — |
| M05 Audit | 审计 | **Core 的端口**（不依赖 M05 模块，与 M10 同源） | — |

### 3.2 谁依赖 M11

| 模块 | 读什么 | 本模块要提供什么 |
|---|---|---|
| M12 Monitor | 「这台机器上有哪些容器/应用」 | `ResourceQueryFacade` |
| M13 Log | 「哪些容器有日志可采」 | 同上（+ 容器 id） |
| M15 Deployment | 「这个应用对应的容器是哪个」 | 同上（+ 应用 id） |
| M17 Database | 「哪些是数据库容器」 | 同上（+ 类型推断） |

### 3.3 模块边界规则（本模块必须遵守）

| 规则 | 落点 |
|---|---|
| 只通过 Facade / Event / Infrastructure Adapter 通信 | 对 M10 用**新增的** Facade；对 M06 用现有 Facade |
| **同一规则一个实现** | `ResourceResolvePolicy` **1 处**；`DiscoveryDiffPolicy` **1 处**；命令拦截复用 **M10 的** `CommandPolicy`（**不复制**） |
| 不改上游文件 | 对 M10 是**加法**（新增 Facade）；对 M06 **无改动** |

---

## 四、需同步修改的其它模块（**M11 自己不改，先登记**）

| # | 文件 | 改什么 | 风险 |
|---|---|---|---|
| 1 | `Nexora_Server/api/ServerExecutionFacade.java` | **新增** | **中** —— 见 `00-scope` D2 |
| 2 | `Nexora_Server/infrastructure/ServerExecutionFacadeImpl.java` | **新增** | 低 |
| 3 | `Nexora_Server/application/ServerConnectionService.java` | **新增一个公开方法**供门面调用（现有的 `executeCommand` 要 `CommandText` 与二次确认参数） | 低（加法） |
| 4 | `IamPermissionCatalog` | 三处（同 M06–M10） | **低但必须做** |
| 5 | `Nexora_Server/00-scope.md` D9 | **已回写**（`00-scope` D1 推翻了它的一句话） | 已完成 |

### 4.1 ⚠️ 第 3 项是本模块唯一「碰到 M10 现有代码」的地方

M10 的 `ServerConnectionService.executeCommand(...)` 的签名是：

```java
CommandExecutionView executeCommand(long serverId, String rawCommand,
        Integer timeoutSeconds, Integer maxOutputBytes, Boolean confirmed);
```

**它是 Web 层的形状**（`confirmed` 是给 HTTP 的二次确认用的）。
M11 需要的是一条**没有确认参数**的路径（因为 M11 的执行不来自用户输入）。

**采用**：**新增**一个方法（不改现有签名）：

```java
/** 供 ServerExecutionFacade 调用的无确认路径（策略仍生效）。 */
CommandExecutionView executeInternal(long tenantId, long serverId, String command, Duration timeout);
```

**⚠️ 为什么是「新增」而不是「改签名」**：
改签名会**同时**影响 M10 的 Web 层与 M11 ——
而 M10 的 32 个端点与 139 个测试都建立在现有签名上。
**加法不会破坏任何既有调用方。**

**⚠️ 但它必须过 `CommandPolicy`**（D1 第 3 条）——
`executeInternal` 里**照样调用** `commandPolicy.decide(...)`，
只是**把 `confirmed` 视为 `true`**（因为调用方是平台，不是用户）。

> ⚠️ **这处「视为 true」是本模块最需要评审的一行**：
> 它意味着**命中 `CONFIRM` 规则的命令会被直接执行**。
> **理由**：`CONFIRM` 的语义是「让**用户**确认」，而 M11 的执行没有用户在场
> （`docker system prune` 是用户点了「清理」按钮触发的，**按钮本身就是确认**）。
> **但它必须仍然能被 `DENY` 规则拦住** —— 因此 `deny` 的分支不变。

### 4.2 ⚠️ 第 3 项的**签名细节**（**实测后定稿**）

**实测**（2026-10-03）：`ServerConnectionService` 的现有构造器**没有注入 `ServerRepository`**，
而 `executeInternal` 需要「用**显式租户**查服务器」（不能走 `ServerAccessGuard` —— 它读 `TenantContext`）。
→ **构造器新增一个参数**（加法，不改现有方法的签名）。

**定稿签名**：

```java
public CommandExecutionView executeInternal(
        long tenantId, long serverId, String command,
        Duration timeout, int maxOutputBytes, String operator);
```

| 参数 | 为什么必须有 |
|---|---|
| `tenantId` | ⚠️ **异步线程没有 `TenantContext`** |
| `operator` | ⚠️ **异步线程里 `CurrentOperatorResolver` 会返回 `anonymous`** —— 而审计里丢失操作人是**最不该发生**的一件事 |
| `maxOutputBytes` | 发现的复合脚本输出远超默认的 256 KiB |

> ⚠️ **`operator` 这个参数是我实现时才发现必须加的**：
> 设计稿只写了 `tenantId`，但**审计与命令日志都要记操作人**，
> 而它们在异步线程里取不到。**若不加，审计里所有 M11 触发的命令都记成 `anonymous`。**
> **判据：一个「跑在后台线程上」的调用，必须把「所有来自请求上下文的东西」显式传进去。**

### 4.3 ⚠️⚠️ **M11 需要 `@EnableAsync`（本模块的第三处全局改动）**

**实测**（2026-10-03）：全仓**没有** `@EnableAsync`，也**没有** `@Async`
（只有一处测试注释提到它）。

而 `04-api-contract` §1.3 定了**发现是异步的**（202 + 轮询）→ **必须有地方跑那个后台任务**。

| 项 | 决定 |
|---|---|
| 在哪启用 | ⚠️ **不加 `@EnableAsync`** —— 见下方更正 |
| 用哪个执行器 | **专用 `ThreadPoolTaskExecutor`**（`nexoraResourceDiscoveryExecutor`），**不用默认的** |
| 为什么不用默认 | ⚠️ Spring 的默认 `SimpleAsyncTaskExecutor` **每次新建一个线程且不复用** —— 发现是**可能被高频触发**的操作（`resource:discover`），它会把线程数打满 |
| 池大小 | 核心 2 / 最大 4 / 队列 50 —— 发现是**低频**的（人工触发），2 个并发足够；<br>⚠️ **队列满了要用 `CallerRunsPolicy`**（而不是 `AbortPolicy`）—— 前者让调用方**慢下来**，后者会让用户看到一个**看不懂的拒绝异常** |
| 线程名前缀 | `nexora-resource-discovery-`（**排查时一眼能认出是谁的线程**） |

> ⚠️ **`@EnableAsync` 是全局的**（与 `@EnableScheduling` 一样）——
> 它会让**所有** `@Async` 注解生效。当前全仓没有别的 `@Async`，因此是安全的加法。
> **但这是本模块对平台的一处全局影响，登记在 §四。**

> ⚠️⚠️ **2026-10-04 更正：不加 `@EnableAsync`**（**实现时推翻本稿**）
>
> 本稿原写「加 `@EnableAsync` + 专用执行器」。**实际实现里没有加**，理由：
>
> | 判据 | 结论 |
> |---|---|
> | `DiscoveryService` 用 `@Async` 吗 | ❌ **不用** —— 它**注入 `Executor` 并显式 `executor.execute(...)`** |
> | 为什么不用 `@Async` | ⚠️ `@Async` 依赖**代理**，而「本类自己调用本类的方法」会**绕过代理**（与 `@Transactional` 同一个坑）。显式提交任务没有这个问题 |
> | 那 `@EnableAsync` 有消费者吗 | ❌ **没有** |
>
> **→ 它是一个「没有消费者的全局开关」，因此不加。**
>
> **判据：一个全局开关，如果没有消费者，它带来的只有「别人以为它有用」。**
>
> ⚠️ 这与本稿 D1 的「`@EnableAsync` 是全局的」那段**不矛盾**：
> 那段论证的是「加了也安全」，而**这里是「根本不需要加」** —— 两件事。

> ⚠️ **后台线程的三条纪律**（M11 的实现必须遵守）：
> ① **不读 `TenantContext`**（没有）→ 显式传；
> ② **不读 `CurrentOperatorResolver`**（会得到 `anonymous`）→ 显式传；
> ③ **不依赖 `@RequestScope` 的 bean**（没有请求作用域）→ 若 M11 引入了任何请求作用域的 bean，
> 在后台线程里访问会抛 `ScopeNotActiveException`。

---

## 五、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1 | `00-scope.md` | ✅ |
| 2 | `01-module-design.md` | ✅ **本稿** |
| 3 | `02-domain-model.md` | ⬜ |
| 4 | `03-database-design.md` | ⬜ |
| 5 | `04-api-contract.md` | ⬜ |
| 6 | `05-permission-matrix.md` | ⬜ |
| 7 | `06-event-contract.md` | ⬜ |
| 8 | `07-ui-pages.md` | ⬜ |
| 9 | `08-reference-projects.md` | ⬜ |
| 10 | `09-test-plan.md` | ⬜ |

### 5.1 本稿新增的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **命令格式用制表符 + `{{.Label}}`，不用 `{{json .}}`**（D3，**实测依据**） | 采用 |
| 2 | **容器名用白名单校验而不是转义**（D7） | 采用（失败得更响） |
| 3 | **`PARTIAL` 是常态而不是异常**（D5 / D10） | 采用 |
| 4 | **M10 新增 `executeInternal`**（§4.1），`confirmed` 视为 `true` 但 `DENY` 仍生效 | 采用（**最需要评审的一行**） |
| 5 | **发现并发用「应用层 409 + 部分唯一索引」两层**（D8） | 采用 |
