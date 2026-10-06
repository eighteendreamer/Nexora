# Nexora_Server　M10　模块设计

> 承接 `00-scope.md`。本稿定**分层、包结构、关键决策、边界与降级、审计清单**。
> 依据：实施文档 §20 / §40 / §41 / §57 / §58 / §4 / §49 / §52。

---

## 一、分层与包结构

```
com.nexora.server
├── api/                     对外契约（其它模块只能 import 这里）
│   ├── ServerQueryFacade.java        被 M11/M12/M13 读「服务器在哪、怎么连」
│   ├── ServerSnapshot.java
│   ├── ServerStatus.java             ONLINE / OFFLINE / UNKNOWN
│   └── package-info.java
│
├── domain/                  领域层（不依赖 application / adapter / infrastructure）
│   ├── model/               Server / ServerGroup / ServerTag / ServerCredential
│   │                        ServerCommand / ServerMetricSample / ServerPort
│   │                        + 值对象（HostAddress / SshPort / ServerName / CredentialName …）
│   ├── service/             ServerCredentialPolicy / ServerNamePolicy
│   ├── repository/          仓储接口 + ServerSecretPort
│   ├── event/               6 个事件（见 06-event-contract.md）
│   └── ServerErrorCode.java
│
├── application/             应用层（编排 + 跨模块判定）
│   ├── ServerAccessGuard.java       可见性（同 M08/M09 的形状）
│   ├── ServerWriteSupport.java      乐观锁 + 二次确认 + 命令校验（同 M09 的形状）
│   ├── ServerConnectionService.java **连接与执行的门面**（唯一入口）
│   ├── command/             命令对象
│   ├── query/               读模型
│   └── （命令服务与查询服务）
│
├── infrastructure/          防腐层（跨模块调用只在这里）
│   ├── SecretCipherAdapter.java     调 Core 的 SecretCipher
│   ├── IamPermissionAdapter.java
│   ├── AuditEventAdapter.java
│   ├── OrganizationFacadeAdapter.java
│   └── ServerQueryFacadeImpl.java
│
└── adapter/
    ├── input/web/           控制器 + DTO
    ├── input/ws/            **WebSocket 终端**（本模块唯一的 WS 入口）
    └── output/
        ├── persistence/     实体 / Mapper / 仓储实现
        └── transport/       **SSH 与 Agent 两种传输**
            ├── ServerTransport.java        接口（两个实现的公共形状）
            ├── ssh/SshTransport.java       Apache MINA SSHD
            ├── ssh/SshConnectionPool.java  **常驻连接池**（见 D2）
            ├── agent/AgentTransport.java   预留（见 00-scope D9）
            └── agent/AgentGateway.java     预留
```

### 1.1 ⚠️ `adapter/output/transport` 是本模块与 M01–M09 的**最大结构差异**

M01–M09 的 `adapter/output` 只有 `persistence`（数据库是唯一的外部系统）。
M10 的「外部系统」**有两类**：数据库**和**被管的服务器。

**因此 `transport` 与 `persistence` 平级**，而不是塞进 `persistence` 里。
判据：**它们是两种不同的「输出」**（一个存自己的数据，一个操作别人的机器），
混在一起会让「哪些代码会碰生产机」变得看不出来。

---

## 二、十个关键设计决策

### 2.1 D1　**SSH 库选 Apache MINA SSHD**（`00-scope` D9 的实现层落点）

**候选与实测**（2026-10-01 一手核对，见 `08-reference-projects.md`）：

| 判据 | `com.jcraft:jsch`（原版） | `com.github.mwiede:jsch` | **`org.apache.sshd`**（采用） |
|---|---|---|---|
| RSA-SHA2（RFC 8332） | ❌ **不支持** | ✅ 默认启用 | ✅ |
| ssh-ed25519 / curve25519 | ❌ | ⚠️ 需 Java 15+ 或 **BouncyCastle** | ✅ **原生** |
| chacha20-poly1305 | ❌ | ⚠️ **强制** BouncyCastle | ✅ **原生** |
| **PuTTY 私钥解析** | ❌ | ❌ | ✅ **`sshd-putty`** |
| **OpenPGP 私钥解析** | ❌ | ❌ | ✅ **`sshd-openpgp`** |
| 文档 | — | ⚠️ **README 自承「文档不多」** | ✅ 完善（client-setup / sftp / scp / port-forwarding 各有专页） |
| License | BSD 系 | BSD 系 | **Apache-2.0** |

**采用 MINA SSHD。三条理由，按权重排序**：

1. **用户上传的私钥格式不可控**。`sshd-putty` / `sshd-openpgp` 直接解决
   「用户从 Windows 导出的是 `.ppk`」这一类问题 —— 而这是**运维平台的常见输入**。
2. **不需要额外引入 BouncyCastle**。mwiede/jsch 的 ed25519 与 chacha20 **依赖 BC**，
   而 BC 是一个**与 JDK 安全提供者交互**的重依赖，引入它会多一处版本冲突面。
3. **文档完善**。M10 是**安全关键模块**（持有生产机凭据），
   **「库的文档不多」本身就是风险** —— 出问题时无从查证。

**代价如实登记**：依赖体积比 JSch 大（`sshd-core` + `sshd-common` + `sshd-sftp`）。
**判据**：**体积是可测量的成本，而「私钥格式不支持」是功能缺失。**

> ⚠️ **原版 `com.jcraft:jsch` 不可用**：OpenSSH 8.8 起默认禁用 `ssh-rsa`，
> 而原版 JSch 不支持 `rsa-sha2-*` —— 用它会导致「**用 RSA 密钥的服务器全部连不上**」，
> 且报错是「认证失败」，看起来像密码错了。

### 2.2 D2　**SSH 连接池：常驻 + 按服务器分桶 + 空闲回收**

**依据**：Coolify 的做法是「**SSH 连接是常驻的（由后端进程池管理），而非每次操作都新建连接，以降低延迟**」（`00-scope` §7.4 引用）。

**设计**：

| 项 | 值 | 说明 |
|---|---|---|
| 桶的键 | `(tenantId, serverId)` | **租户进键**（见下） |
| 每桶连接数 | 1（串行） | 单服务器的命令**天然串行**；并发命令用**多个 Session**而不是多个 TCP 连接 |
| 空闲回收 | 5 min | 低于 SSH 服务端常见的 `ClientAliveInterval` 默认 |
| 保活 | 每 60s 发 keepalive | 防 NAT 超时 |
| 失效检测 | 取用时 `isOpen()` + 一次轻量探针 | **不能只信 `isOpen()`** —— TCP 半开时它仍为 `true` |

> ⚠️ **为什么 `tenantId` 必须进键**：
> 若只用 `serverId`，那么「A 租户的请求拿到 B 租户的连接」在
> **serverId 恰好被猜到/复用**时就会发生 —— 而这**不会报错**（连接是合法的，只是属于别人）。
> 这与 M09 §2.8 的「单例 bean 持有每次请求都不同的字段」是**同一类缺陷**：
> **共享状态里混入了租户维度。**

**池的失效必须显式**：凭据轮换、服务器改端口/地址、命令被拒 3 次 → **主动逐出该桶**。
漏了逐出的表现是「改了密码之后一直认证失败，直到 5 分钟后空闲回收」——
**用户会以为新密码错了**。

### 2.3 D3　**`ServerTransport` 的抽象形状**（两个实现的公共契约）

```java
public interface ServerTransport {
    /** 一次连接性探测（§20 的「SSH 测试」）。 */
    ConnectionProbeResult probe(ServerConnectionSpec spec);

    /** 执行一条命令（受 CommandPolicy 与超时/输出限制约束）。 */
    CommandResult execute(ServerConnectionSpec spec, CommandRequest request);

    /** 打开一个交互式 shell（在线终端用）。 */
    ShellSession openShell(ServerConnectionSpec spec, ShellOptions options);

    /** 打开 SFTP 会话（文件管理用）。 */
    SftpSession openSftp(ServerConnectionSpec spec);

    /** 采集一次主机指标（§20 的 CPU/内存/磁盘/网络/端口）。 */
    HostMetrics collectMetrics(ServerConnectionSpec spec);
}
```

**五个方法，一个不多**：它们**一一对应 §20 的功能清单**
（SSH 测试 / 命令执行 / 在线终端 / 文件管理 / 指标采集）。
**不加 `executeBatch`、不加 `copyFile`** —— 那些是**组合**，应当由上层用这五个拼出来。

> **判据**：**接口的方法数应当等于「不可再分的操作数」。**
> 加一个「便捷方法」= 同一件事的第二条路径（MEMORY §1.12）。

**`ServerConnectionSpec` 是值对象，不是实体**：它只含
`(host, port, user, credentialRef, connectTimeout, knownHostsPolicy)` ——
**不含任何明文凭据**。凭据由 `ServerSecretPort` 在**建立连接的那一刻**取用并解密。

> ⚠️ **这个形状本身就是一条安全约束**：`ServerTransport` 的任何方法签名里
> **都不出现明文密码/私钥**，因此「不小心把凭据传进日志」在**类型层面就不可能**。
> 与 §2.2（`00-scope`）的「不存在 > 置空」同源。

### 2.4 D4　`CommandPolicy`：**策略是数据，判定是纯函数**

```java
public record CommandPolicy(List<CommandRule> rules, PolicyMode defaultMode) {
    /** 纯函数：给定命令文本，返回判定。 */
    public CommandDecision decide(String commandText);
}

public record CommandRule(
        String id,                   // 规则标识（审计里用）
        Pattern pattern,             // 匹配（如 ^\s*rm\s+-rf\s+/）
        PolicyMode mode,             // DENY / CONFIRM / ALLOW
        String reason                // 给用户看的说明
);
```

**§58 的九条危险命令逐条落成规则**（`rm -rf /` / `mkfs` / `dd` / `shutdown` /
`reboot` / `iptables flush` / `docker system prune` / `DROP DATABASE` / `TRUNCATE`），
**默认 `CONFIRM`**（§58 原文「默认：Deny / Confirm」）。

**为什么 `decide` 是纯函数**：
① 它可以被**逐条枚举测试**（九条危险命令 + 边界）；
② **两侧（平台与 Agent）用同一个实现**（`00-scope` §2.3 的「策略同源」）；
③ 它不碰数据库、不碰网络，因此测试不需要起 Spring。

**规则的顺序有意义**（先匹配先返回），因此 `rules` 是 `List` 不是 `Set`。
**最后一条是兜底规则**（`ALLOW`），保证 `decide` **永不返回 null**。

> ⚠️ **不能只靠正则**：`rm -rf /` 有无数种写法（`rm -fr /`、`rm --recursive --force /`、
> `$(echo cm0gLXJmIC8= | base64 -d)`）。
> **正则拦不住有心人，它的作用是拦住「手滑」与「习惯性粘贴」。**
> 这一点必须写进 `04-api-contract.md` 的响应说明与 `07-ui-pages.md` 的界面文案 ——
> **不能让用户以为「平台能拦住所有危险命令」。**

### 2.5 D5　**命令执行的五项约束逐条落点**（§40 原文「所有命令必须…」）

| §40 要求 | 落点 | 漏掉的后果 |
|---|---|---|
| **权限验证** | `@RequiresPermission(server:command:execute)` + `ServerAccessGuard` | 越权执行 |
| **审计** | `AuditEventPublisher` + `server_command_log` 表（**脱敏**） | 无法追溯 |
| **超时** | `CommandRequest.timeoutSeconds`（默认 30s，**硬上限 600s**） | 命令挂死占住连接 |
| **输出限制** | `CommandRequest.maxOutputBytes`（默认 256 KiB，**硬上限 4 MiB**） | **平台被 `yes` 打满内存** |
| **危险命令拦截** | `CommandPolicy.decide()` + Agent 侧同源策略 | 见 D4 |

**五项都必须在同一条路径上生效**，因此它们**都在 `ServerConnectionService.execute()` 里**，
而不是分散在控制器与传输层。

> **判据**：**「必须同时满足的 N 个条件」应当写在同一个方法里。**
> 分散写会让「新增一条执行路径时漏掉其中一项」成为可能 ——
> 而漏掉的那一项**不会有任何报错**。

### 2.6 D6　**在线终端：一次性票据 + WebSocket + PTY**

链路（`00-scope` D7 的实现层落点）：

```
① POST /servers/{id}/terminal-ticket   （普通 HTTP，带 nexora-token）
   → 返回 { ticket, expiresAt }        （票据 60s 一次性，绑定 user + server）
② WS  /ws/servers/{id}/terminal?ticket=xxx
   → 服务端校验票据 → 开 PTY shell → 双向转发
```

**为什么票据走 query 而令牌不走**（`00-scope` D7）：
票据是**一次性 + 60s**，泄漏窗口极小；而 `nexora-token` 是**长期会话令牌**，
放 query 会进访问日志、浏览器历史、Referer。

**票据的存储**：Redis（已有基础设施），键 `terminal-ticket:{ticket}`，
值 `{tenantId, serverId, userId, expiresAt}`，**取用即删**（一次性）。

> ⚠️ **「取用即删」必须与「校验通过」原子**：若先校验再删，
> 两个并发的 WS 连接可以**同时**通过校验 —— 那就不是一次性了。
> 用 Redis 的 `GETDEL`（或 `Lua` 脚本）保证原子。

**WebSocket 的三个硬约束**：
1. **单条会话一个 shell**，不做多路复用（多标签 = 多个 WS 连接）；
2. **空闲 30 min 断开**（`00-scope` §2.4 的硬上限）；
3. **关闭时先关 shell 再关 WS** —— 反过来会让远端 shell 变成孤儿进程。

### 2.7 D7　**指标采集：一条 `sh` 脚本，而不是 N 次往返**

**问题**：CPU / 内存 / 磁盘 / 网络 / OS / Kernel / IP / Hostname / 端口 —— 9 类数据。
若每类一次 SSH 往返，一次采集要 9 次 RTT。

**采用**：**一条复合命令**，输出**约定格式的文本**，服务端解析：

```sh
echo "== os =="; cat /etc/os-release 2>/dev/null | head -5
echo "== uname =="; uname -srm
echo "== uptime =="; cat /proc/uptime
echo "== loadavg ==="; cat /proc/loadavg
echo "== meminfo =="; grep -E '^(MemTotal|MemAvailable|SwapTotal|SwapFree)' /proc/meminfo
echo "== cpu =="; grep '^cpu ' /proc/stat
echo "== disk =="; df -kP | grep -vE '^(tmpfs|devtmpfs|overlay)'
echo "== net =="; cat /proc/net/dev
echo "== hostname =="; hostname -f 2>/dev/null || hostname
echo "== ip =="; ip -o -4 addr show 2>/dev/null | awk '{print $2, $4}'
echo "== ports =="; (ss -H -ltn 2>/dev/null || netstat -ltn 2>/dev/null) | head -200
```

**为什么读 `/proc/*` 而不是 `top` / `free` / `vmstat`**：
- `/proc` 是**内核的原始接口**，格式稳定；
- `top` / `free` 的**输出格式随发行版与版本变化**（`free` 的列名在 procps 3.3 前后就变过），
  解析它们等于**把「解析器」绑在几十个发行版版本上**；
- `/proc/stat` 与 `/proc/net/dev` 给的是**累计计数**，两次采样可算**速率**（这是 M12 需要的）。

> ⚠️ **`df` 与 `ss` 是例外**（它们没有 `/proc` 等价物），因此必须**显式依赖它们的稳定选项**：
> `df -kP`（`-P` 是 POSIX 格式，`-k` 固定 1024 字节块）与 `ss -H -ltn`（`-H` 去表头）。
> **不带这些选项会让解析器依赖默认输出**，而默认输出是随版本变的。

**采集频率**：M10 自己的**心跳任务**（每 60s）。M12 交付后可按需调高（那时走 Agent）。

**存储**：`server_metric_sample`，**保留 7 天**（`00-scope` D4）。

### 2.8 D8　**可见性：只有两层**（**本稿删掉了原设计稿的第 ③ 层**）

| 层 | 判据 | 来源 |
|---|---|---|
| ① 租户 | `tenant_id` 强制 | §56 |
| ② 权限点 | `server:*` 23 个 | `05-permission-matrix.md` |

> ⚠️ **本稿原有一层 ③「服务器组范围」**（「用户能看哪些 `ServerGroup`」），
> **编码阶段删掉了它**（2026-10-02）。理由是<strong>三份设计文档里两份不支持它</strong>：
>
> | 文档 | 有没有「组级可见性」 |
> |---|---|
> | 本稿 §2.8（**原**） | ✅ 有（第 ③ 层） |
> | `03-database-design.md` | ❌ **没有那张表**（8 张表里没有任何成员/授权表） |
> | `05-permission-matrix.md` | ❌ **没有组级权限点**（只有 `server:view` 等 23 个） |
>
> **`01` 是唯一的少数派。** 按「以逐字列出取值的那份为准」的判据
> （MEMORY §1.11），**删掉它**。
>
> ⚠️ **另一条更实际的理由**：§20 的 22 项业务里**没有「按组授权」**，
> 而实现它需要 **一张新表 + 一个守卫查询 + 一整套分配界面 + 对应测试** ——
> 那是**一个独立的功能**，不是「顺手加一层」。
> **它不在 §66 的 MVP 路径上。**
>
> **登记为待办**：若确需「组级可见性」，它是一次**加法**
> （加 `server_group_member` 表 + 在 `ServerAccessGuard` 里加一个查询），
> 不会推翻已交付的内容。

**不做的事**（避免发明新模型）：
- ❌ 不做「服务器的数据范围快照」（M03 的 `DataScope` 是给**研发域**的，
  服务器属于**运维域**，且 §56 只要求租户隔离）；
- ❌ 不做「按环境授权」（§20 只说环境是属性，没说它是权限维度）；
- ❌ **不做「组级可见性」**（见上）。

> **判据：可见性的层数应当等于「实施文档明确要求的维度数」。**
> §56 要求租户；`05-permission-matrix` 定义了权限点。
> **再多一层就是发明新模型** —— 而它的成本（表 + 守卫 + 界面 + 测试）
> 会被低估，因为「加一个 `WHERE` 条件」听起来很小。

### 2.9 D9　**审计清单**（逐条列出**发什么、不发什么**）

| 操作 | 发审计 | 载荷（**脱敏后**） |
|---|---|---|
| 登记服务器 | ✅ | `serverId` / `name` / `host` / `port` |
| 更新服务器 | ✅ | 变更字段名 + **变更前后的脱敏值** |
| 删除服务器 | ✅ | `serverId` / `name` |
| **新增/轮换凭据** | ✅ | `credentialId` / **类型** / **`keyVersion`** —— **绝不含凭据内容** |
| 删除凭据 | ✅ | `credentialId` |
| 连接测试 | ✅ | `serverId` / 成功与否 / **失败原因分类**（不含服务端原始报错） |
| **命令执行** | ✅ | `serverId` / **命令的 SHA-256 + 脱敏摘要** / 退出码 / 耗时 |
| **命令被拦截** | ✅（**安全事件**） | `serverId` / 命中规则 id / **脱敏摘要** |
| 打开终端 | ✅ | `serverId` / `userId` |
| 文件上传 | ✅ | `serverId` / **目标路径** / 字节数 |
| 指标采集 | ❌ | **高频、无用户动作** —— 采集失败写**应用日志**，不进审计 |

> ⚠️ **「命令的脱敏摘要」怎么取**：取**前 32 个字符**并把疑似凭据替换为 `***`，
> 再附整条的 SHA-256。**哈希保证可比对（同一命令两次执行哈希相同），摘要保证可读。**
> 不存全文的理由见 `00-scope` §6.1（命令里可能含 `-p密码`）。

### 2.10 D10　**降级矩阵**（依赖挂掉时各功能的表现）

| 依赖 | 挂掉时 | 降级行为 | 用户看到 |
|---|---|---|---|
| **被管服务器不可达** | 常见 | **不降级** —— 这是业务事实，如实报错 | 「服务器不可达」+ 失败原因分类 |
| `Nexora_IAM`（权限） | 少见 | **fail-closed**：拒绝 | 403 |
| `Nexora_Organization`（员工姓名） | 少见 | 降级：显示 `#88` | 「操作人 #88」 |
| `Nexora_Audit` | 少见 | **不降级**：审计写不进去则**整个操作失败** | 「审计不可用，操作已拒绝」 |
| **Core 的 `SecretCipher`** | 启动期 | **fail-fast**：应用起不来 | 启动日志 |
| Redis（票据 / 池） | 少见 | **终端与命令不可用**，其余正常 | 「终端服务暂时不可用」 |

> ⚠️ **`Nexora_Audit` 挂掉时「整个操作失败」是本模块与 M08/M09 的一处差异**：
> M08/M09 的审计是「发事件，失败不阻塞业务」。
> **M10 不同** —— §40 把「审计」列为命令执行的**必要项**，
> 且 §58 的语义是「高危操作必须留痕」。**没有审计的执行 = 没有追责依据**，
> 因此 M10 在审计不可用时**拒绝执行命令**，而不是「执行了但没记上」。

---

## 三、与其它模块的边界

### 3.1 M10 依赖谁

| 依赖 | 通过 | 用途 |
|---|---|---|
| `Nexora_Core` | 直接 | `SecretCipher`（**新增**）/ 权限 / 审计 / 分页 / 响应 |
| `Nexora_IAM` | `api` | 权限判定（经 Core 的 `PermissionChecker`） |
| `Nexora_Organization` | `api` | 操作人姓名解析（**只读**） |
| `Nexora_Audit` | Core 的 `AuditEventPublisher` | 审计（**不直接依赖 M05**） |

**M10 不依赖 M06 / M07 / M08 / M09**（研发域与运维域无交叉）。

### 3.2 谁依赖 M10

| 消费方 | 通过 | 用途 |
|---|---|---|
| M11 Resource | `ServerQueryFacade` | 「这台服务器上有什么」 |
| M12 Monitor | `ServerQueryFacade` + `server_metric_sample` | 指标展示 |
| M13 Log | `ServerQueryFacade` | 日志采集的目标 |
| M15 Deployment | `ServerQueryFacade` + `ServerCommandFacade` | 在服务器上发布 |

> ⚠️ **M15 需要「执行命令」的 facade** —— 本稿预留 `ServerCommandFacade`，
> 但**第一版不实现**（M15 未交付）。**预留的理由**：让 M11 交付时能一次定好 facade 形状，
> 避免 M15 交付时再改 M10 的 api 包（**改 api 包 = 改别人的模块**）。

### 3.3 模块边界规则（本模块必须遵守）

| 规则 | 本模块的落点 |
|---|---|
| 禁止跨模块 Mapper / Entity | `infrastructure` 的适配器只用 `api` |
| 禁止 Controller 调 Controller | 无 |
| 同一规则一个实现 | `CommandPolicy` / `SecretCipher` / `ServerCredentialPolicy` 各一处 |
| 不直接暴露 Entity | 控制器只返回 DTO |

---

## 四、需同步修改的其它模块（**M10 自己不改，先登记**）

| # | 文件 | 改什么 | 风险 |
|---|---|---|---|
| 1 | `V1__init_schemas.sql` | 新增 `server` schema | 低（加法） |
| 2 | `Nexora_Core`：`security/secret/` | 新增 `SecretCipher` + `AesGcmSecretCipher` | **中** —— 见下 |
| 3 | `backend/pom.xml` | `sshd-core` / `sshd-sftp` / `sshd-putty` 版本管理 | 低 |
| 4 | `Nexora_App/pom.xml` | 引入上述依赖 | 低 |
| 5 | `application.yml` | `NEXORA_SECRET_MASTER_KEY` 必需性说明 | **中** —— 缺失即启动失败 |
| 6 | `IamPermissionCatalog` | `server:*` 权限点（**四处**） | 低（同 M09） |
| 7 | 前端 `module-registry.ts` + `App.tsx` | 登记 `serverModule` | 低（同 M09） |
| 8 | `docs/PROGRESS.md` | M10 章节 | — |

### 4.1 ⚠️ 第 2 项（Core 新增 `SecretCipher`）是本模块**唯一的高风险改动**

它是**唯一会影响到已交付的 9 个模块**的改动（虽然只是**新增**一个包）。

**风险与缓解**：

| 风险 | 缓解 |
|---|---|
| 新增的 `@Configuration` 让**所有**模块的启动都要求主密钥 | **`SecretCipher` 不做成自动生效的 bean** —— 只有 M10 的配置类显式声明它。**其余模块的启动不要求主密钥** |
| `AesGcmSecretCipher` 的 bean 名与将来 M14/M17 的冲突 | 用一个明确的 bean 名 `nexoraSecretCipher`，并在 M14/M17 复用它（**不各建一份**） |
| 主密钥缺失导致**全平台起不来** | 见上：只有 M10 的配置类要求它。**M10 未交付时不影响任何模块** |

> **判据**：**在共享层（Core）加东西时，先问「它会不会让不相关的模块多一个启动前提」。**
> 会 → 把它做成**显式引入**而不是**自动装配**。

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
| 9 | `08-reference-projects.md` | ⬜（**含 License 待补**） |
| 10 | `09-test-plan.md` | ⬜ |

### 5.1 本稿新增的需确认项

| # | 需确认 | 影响 | 暂定 |
|---|---|---|---|
| 1 | **SSH 库选 MINA SSHD 是否接受**（体积换能力） | 影响依赖与实现 | 采用（D1） |
| 2 | **审计不可用时拒绝命令执行**（与 M08/M09 不同） | 影响可用性 | 采用（D10） |
| 3 | **票据走 query 是否接受**（`00-scope` D7） | 影响终端实现 | 采用（D6） |
| 4 | **指标采集频率 60s 是否合适** | 影响服务器负载 | 暂定 60s，可配置 |
