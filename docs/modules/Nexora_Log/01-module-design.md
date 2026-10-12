# Nexora_Log　M13　模块设计

> 承接 `00-scope.md`（D1–D10 已全部拍板）与四组判定实验（E1/E2/E4/E5 已实测、E3 部分）。
> 本文的决策编号独立于 `00`（**D101 起**）——与 M12 的约定一致。

---

## 一、模块结构（包布局）

```
com.nexora.log
├── api/                          ← 对外契约（@NamedInterface("api")）
│   └── LogQueryFacade             （M18/M22 按「服务器+时间+关键字」查日志；v1 先最小面）
├── events/                       ← 领域事件（@NamedInterface("events")；v1 **0 个**——见 D111）
├── domain/
│   ├── model/                    LogSource / SourceKind / SourceCursor / CursorKind /
│   │                             LogRule / LogRuleState / LogQuery / LogLine / LogPage / QueryWindow
│   ├── port/                     LogIngestPort（推 Loki）/ LogSearchPort（查 Loki）/
│   │                             LogReadPort（经 M10 读目标机）
│   ├── repository/               LogSourceRepository / LogRuleRepository / LogCursorRepository
│   └── service/                  ⚠️ 全部纯函数：CursorAdvance / LabelPolicy / LogQueryTranslator
├── application/                  LogSourceCommandService / LogSourceQueryService /
│                                 LogIngestService（采集编排）/ LogSearchService /
│                                 LogRuleCommandService / LogEvaluationService
├── adapter/
│   ├── input/web/                3 个控制器 + dto
│   └── output/
│       ├── loki/                 LokiPushAdapter / LokiSearchAdapter（自写 HTTP——**无 Loki SDK**，D2）
│       ├── server/               ServerExecAdapter（M10 门面的**唯一**跨模块落点）
│       └── persistence/          三组仓储实现
└── infrastructure/               LogSettings / LogSchedulingConfiguration（两个专用调度器）/
                                  LogIngestTask / LogEvaluationTask
```

⚠️ 与 M12 的两处**刻意不同**：
- **没有 `MetricQueryPort` 式的「读库」端口**——本模块的存储**不在 PG**（在 Loki），
  因此两个端口都指向外部（推/查），持久化只存**本模块自己的配置与游标**；
- **`events` 包 v1 为空**（D111 逐条核过订阅方，一个都不成立——M12 的教训：不发没人听的事件）。

---

## 二、决策

### 2.1 D101　⭐⭐ **采集通道：复用 M10 的 `ServerExecutionFacade`（<u>替换</u> `00` D3 的原案）**

**`00` D3 的原案**是「扩 M10 的 `api`：加一个受控只读采集通道」。**实现阶段开工前的仓库核对
推翻了它**（技能 §三 ①：仓库里已有什么比设计理由更强）——三条实测：

| # | 事实（实测） | 影响 |
|---|---|---|
| 1 | M10 的 `api` **已有** `ServerExecutionFacade.execute(tenantId, serverId, command, timeout, maxOutputBytes, operator)` | 「通道」**已经存在**，且已满足三条不可协商约束（不带凭据 / 必过 `CommandPolicy` / 写命令日志+审计） |
| 2 | `CommandPolicy` 是「**默认 `ALLOW`** + 危险黑名单」（`defaultMode = ALLOW`） | `journalctl` / `tail` / `docker logs` 是**只读命令**，天然放行 |
| 3 | M11 已在生产路径上这样用（`ServerExecutionAdapter` 薄委托 + 9 条平台生成的命令） | **有先例**：调用方自建命令 + 平台策略兜底，是被接受的模式 |

→ **决策**：M13 经 M10 门面执行采集命令，**不新增通道**。
⚠️ 但有**一处必须改 M10**（见下）——改动规模从「一个新通道」缩到「**一个枚举参数**」。

**为什么还需要改：高频采集的<u>留痕等级</u>**。`runAndRecord` 每次执行写**三样**：
命令日志行 + `ServerCommandExecutedEvent` + **审计**。而采集是**定时**的（每源每秒级/分钟级）——
按 M12 的既有教条「**定时任务不写审计**（高频、无用户动作）」，每轮采集写一条审计会把 M05 的
审计表淹成噪声（它回答的是「**谁**做了什么」，不是「系统又跑了一轮」）。
⚠️ 而 M10 **自己已有同样的先例**：`collectMetrics`（心跳采指标）**直接调 `transport`、
不走 `runAndRecord`** —— 即「内部/定时」与「用户发起」**本来就有两个留痕等级**，只是**没有显式化**。

**改法（M10 侧，逐条）**：

| # | 改动 | 说明 |
|---|---|---|
| 1 | `api` 加 `enum CommandOrigin { USER, SCHEDULER }` | 语义 = 「谁触发的」，**由 M10 决定留痕级别**（策略不下放给调用方） |
| 2 | `execute(...)` **加一个重载**（7 参，带 `origin`）；**6 参版保留**（委托 `USER`） | ⚠️ **不改现有签名** —— M11 的调用零改动（`MEMORY.md` 1.8：公开 API 一字不改 ⇒ 调用方零改动） |
| 3 | `runAndRecord` 按 `origin` 分级：`SCHEDULER` **不写审计**、仍写命令日志与事件 | 命令日志保留（可查、可轮转）；审计不写（对齐 M12 的教条与 `collectMetrics` 的先例） |
| 4 | `ServerExecutionFacade` 的 javadoc「消费方」列表加 M13；`00-scope` §八 的改动登记更新 | 文档回写 |
| 5 | M10 的测试：新增「`SCHEDULER` 不写审计、仍写命令日志」 | ⚠️ 既有的 `USER` 路径用例全部保持绿 |

⚠️ **不做的替代方案**：M13 绕过门面直连（❌ 违规）；M13 自带「够不够审计」的判断（❌ 两份策略）；
把采集降频到「审计可接受」（❌ 那是用产品缺陷换留痕噪声）。

### 2.2 D102　⚠️⚠️ **每服务器一条<u>复合命令</u>** —— 不是「每源一次调用」

**实测证据（M11 的 `DiscoveryCommandCatalog` 逐字）**：`ServerTransport.execute`
**每次调用都新建一条 SSH 会话**（`try (ClientSession session = openSession(spec))`），
顺利时 1.8–9s、机器半死不活时**最坏 9 × 连接超时**。→ 「N 个源 = N 次调用」不可接受。

**设计**（照 M11 已验证的手法）：

```
==NEXORA:S<sourceId>==
<该源的读取命令（journalctl / tail / docker logs）>
rc=$?
cursor=<供下一轮使用的游标回显>
==NEXORA:S<sourceId+1>==
...
```

- **分节前缀复用 M11 的 `==NEXORA:`**（同一手法的同一记号；两模块的命令不会进同一个输出）；
- 每节**紧跟 `rc=$?`**（M11 的教训：中间插别的命令会让 `$?` 变成上一条的）；
- **每节回显新游标**（M13 特有：`cursor=<值>` / `offset=<字节>:<inode>`）——
  ✅ E5 实测该形状可解析且异常节（文件不存在 rc=1）可区分；
- ⚠️ 一条复合命令的总长受 `CommandText.MAX_LENGTH = 4096` 限制 → **每轮最多 N 个源**
  （具体 N 在 `02` 算——按最长路径串估算），超出的源下一轮再采（**公平轮转**，登记）。

### 2.3 D103　⚠️⚠️ **命令构造的安全边界**（本模块的**最高危面**）

与 M11 的**本质差别**：M11 的 9 条命令是**完全固定**的模板；
M13 的命令带**用户提供的参数**（unit 名 / 文件路径 / 容器名）→ **注入面就在这里**。

四条纪律（缺一不可）：

| # | 纪律 | 说明 |
|---|---|---|
| 1 | **参数白名单正则**（在值对象构造器里） | unit：systemd 单元名字符集（字母数字 + `@ . _ -`）；容器名：`^[A-Za-z0-9][A-Za-z0-9_.-]*$`；**路径**：必须是**绝对路径**且不含 `'`、换行、控制字符（⚠️ 故意**不**用「路径必须存在」之类需要远端配合的校验） |
| 2 | **单引号包裹 + `'` → `'\''`**（POSIX shell 的标准转义） | ⚠️ 远端是 **shell 解释执行**（`session.exec`）——不转义 = 任意命令注入 |
| 3 | **拒绝控制字符**（`\n` / `\r` / `\0` 等） | 换行能把「一条命令」变成两条 |
| 4 | **不依赖 `CommandPolicy` 兜底** | 它是**黑名单**（默认放行）——安全必须由**构造器**保证；策略是**第二道**（纵深） |

⚠️ 落点：`domain/service/LogCommandBuilder`（纯函数）+ 参数值对象（`UnitName` / `LogPath` / `ContainerName`）；
`09` 必须有一组**注入用例**（`'; rm -rf / #`、`$(...)`、换行、反引号）**逐条断言被拒**。
⚠️ 直接跑真实 `ssh` 的端到端注入测试**不做**（本机没有可 SSH 的机器）——用**构造器的纯函数用例**替代，
并在 `09` 如实登记该边界（与 M10「从未跑过心跳」同一族）。

### 2.4 D104　**增量游标：三类来源 + <u>推送成功后</u>才推进**

| 来源 | 读取命令（示意） | 游标 | ✅ 实测依据 |
|---|---|---|---|
| `SYSTEMD` | `journalctl -u <unit> -o json --after-cursor '<c>' --lines=<n> --no-pager` | journalctl 的 `__CURSOR`（取**最后一行**的） | ⚠️ E3：本机**无法端到端**（无 journald 在写）——字段形状靠文档核实 + 夹具 |
| `FILE` | `tail -c +<offset+1> '<path>' \| head -c <maxBytes>` + `stat -c '%s %i'` | **`字节 offset : inode`** | ✅ E4/E5：`tail -c +N` 语义、inode 变化=轮转、**`size < offset`=收缩** |
| `DOCKER` | `docker logs --timestamps --since <ts> --until <ts> <name>` | 最后一行的时间戳（⚠️ **E6 实测**：`--since` **纳秒**过滤含边界 → 下一轮**丢弃 `ts ≤ 游标`** 的行） | 命令形状按 `docker logs --help` 的稳定选项；⚠️ 原写「秒级精度」已按 E6 实测修正 |

⚠️ **游标只在「推送 Loki 成功后」推进**（at-least-once）：推失败 → 游标不动 → 下一轮重读
→ **可能重复**（Loki 不承诺跨批次去重）——**选择重复而不是丢失**（`MEMORY.md` 5.14 的同族判据）。
⚠️ **两条失效检测**（E5 的实测坑）：**不能靠 `tail` 的 rc**（offset 超出时它 **rc=0 且无输出**）——
靠游标里的 `size`/`inode` 与**本次** `stat` 的对比：inode 变 → 按新文件从头读；
`size < offset` → 文件被截断 → 从 0 读（两条都要有用例）。

### 2.5 D105　**Loki 推送：批量 + 纳秒<u>字符串</u> + 有限重试**

- 端点 `POST /loki/api/v1/push`，header `X-Scope-OrgID: <tenantId>`（只从服务端上下文取——`00` D4）；
- ⚠️ **时间戳必须是纳秒字符串**——✅ E1 实测：数字会 **400**；
- 批量：**一次 push 尽量装完一轮的多个源**（按 `(tenant, stream labels)` 分组）；
  单次体量上限自己定（登记值），超过则拆多次；
- `Content-Encoding: gzip`（日志体量大，白拿的带宽优化；Loki 3.x 支持——E1 的文档依据）；
- 重试：**有限次 + 退避**（3 次）；全部失败 → 本轮记为失败、**游标不推进**（D104 的落点）；
- ⚠️ 适配器**自写 HTTP**（`java.net.http`）：D2 决定**不引 Loki SDK**（AGPL 传染面为零 + 版本兼容面自持）。

### 2.6 D106　**查询翻译：前端<u>永不</u>传 LogQL**

`LogQuery`（平台的参数形状）→ **纯函数** `LogQueryTranslator` → LogQL：

| 平台参数 | 翻译 |
|---|---|
| 服务器 / 源 / 应用（可选） | **标签选择器**（仅白名单标签——`LabelPolicy` 一处定义，D104 的写入侧同源） |
| 关键字 / 正则 / 大小写 | 行过滤：`\|=`（含）/ `\|~`（正则）；⚠️ **转义**用户输入里的 `"` 与 `\`` |
| 时间区间 | `start` / `end`（纳秒）；⚠️ **夹紧到保留期**（`LogSettings` 的只读配置，`01` 的 v1 取值见 D107） |
| 条数上限 | `limit`（**服务端夹紧**；分页用 `direction=backward` + 游标——`04` 定） |

⚠️ 两条红线：**前端传不了 LogQL 原文**（那是「让租户在平台里执行查询语言」的越权面）；
**查询区间有上限**（防「拉整个保留期」——M12 的同类教训）。

> ⚠️⚠️ **实现期对真 Loki 的两条实测修正（2026-10-13，`nexora-loki` 3.7.8）**：
> 1. **`|=` 不支持 `(?i)`**：`|= "(?i)x"` 是**字面匹配**（匹配不到任何含「x」的行），
>    而 `|~ "(?i)x"` 可以 —— → **大小写不敏感（默认）一律走 `|~`**，且关键词先经
>    **RE2 元字符转义**（`quoteRe2Meta`；⚠️ 不能用 `Pattern.quote` —— RE2 无 `\Q\E`）；
>    `caseSensitive=true` 才用 `|=`（纯字面包含）。
> 2. **`query_range` 的 `end` 是排他的**（`start` 含）：`end=t` 不含 `ts==t` 的行 ——
>    → 适配器统一 **`end = to + 1ns`** 补偿，否则翻页游标那一纳秒的行会在下一页**整组消失**
>    （`|k` 排他机制失去前提）。
> ⚠️ 这两条都进了单测（`LogQueryTranslatorTest` 元字符用例）与集成测试（真容器）。

### 2.7 D107　**保留期：Loki 侧执行，平台侧只做「区间夹紧」**（`00` D7 的落点）

- **删除**由 Loki 的 `compactor + limits_config.retention_period` 执行（✅ E1 实测生效：
  `/config` 里 `retention_period: 30d` 归一化 + compactor 开启）；
- ⚠️ **平台的配置键不承诺「改了 Loki 的删除策略」**（那是 Loki 的部署配置，运维面）——
  M13 的 `LogSettings.retentionDays` **只用于**：① 查询区间的夹紧；② 页面文案（「保留 30 天」）。
  ⚠️ **如实登记这个语义**（否则「配了 7 天但 Loki 还是留 30 天」是静默的不一致）；
- per-tenant 覆盖（`00` D7 的 B）与归档（C）**第二阶段**。

### 2.8 D108　**调度与反压：两个专用调度器 + 每轮预算**

- 照 M12 的 `MonitorSchedulingConfiguration` 手法：**专用 `ScheduledExecutorService`**
  （⚠️ 不声明 `TaskScheduler`——那会按类型顶掉平台默认，M12 的实测教训）；
- `LogIngestTask`（采集）与 `LogEvaluationTask`（评估）**各自一个**：
  采集是「SSH 长任务」（每命令秒级到分钟级），评估是「Loki 聚合查询」——**不能互相拖**；
- **反压三条**：① 每租户**并发上限**（同时在采的服务器数）；② 每轮**总预算**（时间 + 命令数）；
  ③ 服务器失败 → **退避**（连续失败拉长间隔，成功后恢复）。

### 2.9 D109　**留痕分级（D101 的落点）与「默认值选安全侧」**

- 采集（SCHEDULER）：命令日志 ✓ / 事件 ✓ / **审计 ✗**；
- 未来若加「**立即采集一次**」手动动作（`04` 定）：USER 等级（全留痕）；
- ⚠️ 降级矩阵（D110）里所有「采不到」的默认值都选**安全侧**：「游标不动」（宁可重读，不丢数据）。

### 2.10 D110　**降级矩阵**（依赖挂掉时）

| 依赖 | 故障 | 处置 |
|---|---|---|
| **M10 通道** | 服务器不可达（502）/ 超时（504） | 该服务器本轮跳过（游标不动）+ 退避；**其它服务器不受影响** |
| **M10 通道** | 命令被策略拒绝（403） | 该源标 `BLOCKED`（**不重试**——重试也不会变）；页面上给原因 |
| **M10 通道** | 未配凭据（400） | 该源标 `NO_CREDENTIAL`；提示去 M10 配 |
| **Loki**（推） | 不可达 / 5xx | 重试 3 次 → 仍失败则本轮失败（**游标不动**）；连续失败 → 退避 |
| **Loki**（查） | 不可达 | 查询端点 **200 + `degradations`**（`impact = LOG_STORAGE_UNAVAILABLE`，照 M12 的容器页手法） |
| **M20**（投递） | 不可达 | 告警**照常推进状态机**，投递按 M20 的 `sendByEvent` 结果记 WARN（M12 的同款） |

### 2.11 D111　**`api` 必须有 `@NamedInterface("api")`；`events` v1 为空**

- `api` 包：`package-info.java` 上 `@NamedInterface("api")`（M12 的守卫测试会断言这一行）；
- ⚠️ **`events` 包 v1 不发任何事件**——**逐条核对候选订阅方**（M12 的教训：5 个候选一个都不成立时就不发）：
  「日志告警触发」→ 订阅方是 M20 ✓ **但投递走 `sendByEvent` 是「调用」不是「订阅」**（M12 已定型的形状）；
  M18/M22 要的是**查询**（走 `api`），不是订阅。→ **v1 0 事件**，`06` 里如实写。

---

## 三、与其它模块的边界

### 3.1 本模块依赖谁

| 依赖 | 方式 | 用途 | 状态 |
|---|---|---|---|
| **M10 Server** | `api` 的 `ServerExecutionFacade`（**+ D101 的 `origin` 重载**）+ `ServerQueryFacade.findByIds`（⚠️ `07` 增补：源列表补**服务器名**） | 在目标机执行采集命令 / 服务器名批量查询 | ⚠️ 需 M10 按 D101 改（唯一的代码级**改动**）；`ServerQueryFacade` 是**既有门面**，直接使用 |
| **M01 Tenant** | `api` 的 `TenantQueryFacade.listActiveTenantIds` | 后台任务枚举租户 | ✅ 已有（M12 加的） |
| **M04 System** | `api` 的 `SystemConfigFacade` | 保留期等只读配置 | ✅ 已有 |
| **M03 IAM** | 平台机制 | 权限点 + 租户上下文 | ✅ 已有 |
| **M20 Notification** | `api` 的 `sendByEvent` | 日志告警投递 | ✅ 已有（M12 让 M20 加的） |
| **Loki** | HTTP | 存与查 | ✅ 本机已起（E1/E2 6/6） |

### 3.2 谁依赖本模块

| 模块 | 用途 | 形态 |
|---|---|---|
| **M22 AI**（后续） | 日志作为分析输入 | 经 `api` 的 `LogQueryFacade`（**v1 先留最小面**） |
| **M18 Report**（后续） | 日志统计报表 | 同上（⚠️ 需评估「聚合查询」是否要扩面——登记） |

### 3.3 ⚠️ 本模块**改动**已交付模块的地方（**逐条，与 `00` §八 对齐**）

| # | 模块 | 改什么 | 规模 |
|---|---|---|---|
| 1 | **M10 Server** | `api`：`CommandOrigin` 枚举 + `execute` 重载 + `runAndRecord` 分级留痕（**D101 的 5 条**） | ⚠️ **唯一的代码级跨模块改动**（原案「新通道」已缩为一个枚举参数） |
| 2 | **M03 IAM** | 权限点按**四处**注册（`00` §七 的 4 个候选） | 照 M12 的清单（第四次） |
| 3 | **M04 System** | 配置键：`nexora.log.retention-days`（**只读用途**，见 D107）、采集间隔上限等 | `03` 定稿后给全清单 |
| 4 | **§34（权威文档）** | 补「日志」页面段（3 页） | 文档（用户已确认 3 页） |
| 5 | **§38（权威文档）** | 写明「第一阶段日志走 Loki、ES 是量级触发后的选项」 | 文档 |
| 6 | **§54（权威文档）** | 补「Grafana Loki / Explore」条目（只参考交互与 API，不抄码） | 文档 |

### 3.4 ⚠️ 一条**运维前置**（不仅是代码）

M13 依赖一个**已部署的 Loki**（本机已就绪，见 `00` §10.1）——
**它必须在 M13 上线前存在**；⚠️ 还有一条与 D101 相关的**遗留**：
M10 的**命令日志清理从未被调用**（`ServerCommandLogRepository.deleteOlderThan` 无调用方——
M12 时已登记）——采集会持续写命令日志，**这个缺口从「观察项」升级为「M13 的运行前提」**：
→ 处置见 §四 第 2 条（**建议本次一并补上 M10 的清理任务**）。

---

## 四、需同步修改的其它模块（**本模块自己不改，先登记**）

| # | 改什么 | 为什么必须 |
|---|---|---|
| 1 | M10 按 D101 的五条改 | 见 2.1 |
| 2 | ⚠️ **M10 补「命令日志清理」的驱动任务**（把已交付但**从未运行**的 `deleteOlderThan` 接上调度） | 采集使命令日志变成**持续流量**；不清理 = 无界增长（M12 已发现该缺口，本模块把它变成前提） |
| 3 | M03 四处注册 / M04 配置键 / §34/§38/§54 回写 | 见 3.3 |

---

## 五、判定实验的结果

| # | 实验 | 结果 |
|---|---|---|
| E1/E2 | Loki 最小闭环 + 租户隔离 | ✅ **6/6**（`00` §10.1；无 org 头 401 / 字符串时间戳 204 / **数字时间戳 400** / org=1 命中 / org=2 空 / 保留期配置生效） |
| E3 | journalctl 字段与游标 | ⚠️ **部分**：本机读不出日志 → `SYSTEMD` 端到端记为**未覆盖**（D104） |
| E4 | 文件游标原语 | ✅ **已做**：`tail -c +N` 语义、**inode 变化=轮转**、`size<offset`=收缩 |
| E5 | 复合命令分节形状 | ✅ **已做**（D102 的形状逐项验证）；⚠️ **顺带实测到一个坑**：offset 超出时 `tail` **rc=0 且无输出** —— 收缩检测**不能靠 rc**（已折进 D104） |

---

## 六、下一步

1. **`02-domain-model.md`**：LogSource / SourceCursor / LogRule 三组模型 + 标签策略（`LabelPolicy` 一处定义，读写的**唯一来源**）；
2. **`03-database-design.md`**：⚠️ 先读 `V1__init_schemas.sql` —— **`observability` 注释逐字写着「监控指标、告警、日志（M12、M13）」** → 表进该 schema、**表名带 `log_` 前缀**；迁移段 **V1300–V1399**；DDL 写完**在临时 schema 真插一条**；
3. 之后 `04`–`09`；**9 份齐了才开工编码**（`AGENTS.md`）。
