# Nexora_Server　M10　领域模型

> 承接 `00-scope.md` / `01-module-design.md`。
> 依据：§20（业务清单）/ §40（Agent）/ §41（资源识别）/ §57（Secrets）/ §58（高危命令）。

---

## 一、聚合清单（4 个）

| # | 聚合根 | 为什么是聚合 | 事务边界 |
|---|---|---|---|
| 1 | **`Server`** | 服务器本身 + 它的连接信息 | 单条 `server` 行 + 它的 `server_port` |
| 2 | **`ServerGroup`** | 分组（**平铺，无层级**，`00-scope` D5） | 单条 |
| 3 | **`ServerTag`** | 标签（**独立于 M06 的项目标签**，`00-scope` D6） | 单条 |
| 4 | **`ServerCredential`** | 凭据（**唯一有状态机的聚合**） | 单条 + 它的 `key_version` |

**非聚合（内嵌或独立表但不是聚合根）**：

| 实体 | 形态 | 理由 |
|---|---|---|
| `ServerPort` | **独立表，但不是聚合根** | 它是 Agent/SSH 上报的**观测结果**（一台机器可能有几十个），整组替换；与 M09 的 `TestCaseStep` 同一形态 |
| `ServerCommand` | **独立表，只追加** | 命令执行日志。**不是聚合** —— 它没有业务行为，只有「记录」 |
| `ServerMetricSample` | **独立表，只追加 + 滚动清理** | 指标样本。同上 |
| `ServerHostKey` | **内嵌在 `Server` 里**（值对象） | 见 D3：主机密钥指纹是服务器的**属性**，不是独立实体 |

---

## 二、`Server` 聚合

### 2.1 字段

| 字段 | 类型 | 不变式 |
|---|---|---|
| `id` | `long` | 数据库生成 |
| `tenantId` | `long` | **> 0**（`ck_server_tenant_positive`） |
| `name` | `ServerName` | 1–128 字符；**租户内唯一**（`uk_server_name`） |
| `host` | `HostAddress` | IPv4 / IPv6 / 域名；**不做 DNS 解析**（见 D2） |
| `port` | `SshPort` | 1–65535，默认 22 |
| `user` | `SshUser` | 1–64 字符；**不以 `-` 开头**（防参数注入，见 D4） |
| `credentialId` | `Long` | 可空（**允许「先登记机器、后配凭据」**） |
| `groupId` | `Long` | 可空（未分组） |
| `environment` | `ServerEnvironment` | 枚举：`DEV` / `STAGING` / `PROD`（`00-scope` §7.3 待确认项 2） |
| `description` | `String` | ≤ 2000 |
| `onlineStatus` | `OnlineStatus` | `ONLINE` / `OFFLINE` / `UNKNOWN` —— **由心跳推导，不是用户可改的** |
| `lastSeenAt` | `Instant` | 最近一次心跳 |
| `hostKey` | `HostKeyFingerprint` | 见 D3 |
| `osInfo` | `OsInfo` | jsonb（`00-scope` §5 第 1 条：**必须专门测它**） |
| `version` | `long` | 乐观锁 |

### 2.2 不变式（**全部在构造器或领域方法里强制**）

| # | 不变式 | 违反时的错误码 |
|---|---|---|
| 1 | `name` 非空且 ≤ 128 | `SERVER_NAME_REQUIRED` / `SERVER_NAME_TOO_LONG` |
| 2 | `host` 是合法 IPv4 / IPv6 / 域名 | `SERVER_HOST_INVALID` |
| 3 | `user` 不以 `-` 开头（**防 SSH 参数注入**） | `SERVER_USER_INVALID` |
| 4 | `onlineStatus` **不可由用户直接设置**（无 setter） | —（编译期保证） |
| 5 | `PROD` 环境的服务器**删除需要二次确认** | `SERVER_CONFIRMATION_REQUIRED` |
| 6 | 凭据轮换后**在线状态回到 `UNKNOWN`** | —（见 D5） |

> ⚠️ **第 4 条是「用类型强制」而不是「用校验强制」**：
> `Server` **没有** `setOnlineStatus()` 方法，只有 `recordHeartbeat(Instant)`。
> 这样「谁能改在线状态」这个权限问题**不存在** —— 它只能被心跳改。
> 与 `00-scope` §1.4「`Server` 不做状态机」是同一取舍的两种表达。

### 2.3 `HostAddress` 值对象

```java
public record HostAddress(String value) {
    public HostAddress {
        // 三类之一：IPv4 / IPv6（含方括号）/ 域名
        // ⚠️ **不做 DNS 解析** —— 解析会把「用户输入」变成「网络调用」，
        //    而后者在构造器里是不可接受的（会超时、会 SSRF）
    }
    public boolean isLiteral();   // 是 IP 字面量而不是域名
}
```

> ⚠️ **D2：为什么不做 DNS 解析**
> ① 构造器里做网络调用会让**领域对象的构造可能超时**；
> ② 会引入 **SSRF** 面（用户填 `169.254.169.254` 就能让平台去访问云元数据服务）；
> ③ **解析结果会变** —— 今天解析到 A、明天到 B，而 `host` 存的是**用户填的那个串**，
> 这反而是**更可预测**的行为。
> **解析放在连接时由 SSH 库做**（它有超时与错误处理）。

---

## 三、`ServerCredential` 聚合（**唯一有状态机的**）

### 3.1 字段

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | `long` | |
| `tenantId` | `long` | |
| `name` | `CredentialName` | 租户内唯一 |
| `type` | `CredentialType` | `SSH_KEY` / `PASSWORD`（见 D1） |
| `encryptedSecret` | `String` | **密文**（由 Core 的 `SecretCipher` 产出） |
| `keyVersion` | `String` | 主密钥版本（`00-scope` §2.5 第 3 条） |
| `fingerprint` | `String` | **公钥指纹**（仅 `SSH_KEY`；用于界面显示与去重） |
| `rotationNo` | `int` | 轮换次数 |
| `status` | `CredentialStatus` | `ACTIVE` / `RETIRED` |
| `version` | `long` | 乐观锁 |

### 3.2 ⚠️ D1：`CredentialType` 只有两种，**不加 `SSH_CERTIFICATE`**

| 候选 | 判断 |
|---|---|
| `SSH_KEY` | ✅ §20 明列「SSH Key」 |
| `PASSWORD` | ✅ §20 明列「密码凭据」 |
| `SSH_CERTIFICATE`（短时证书） | ❌ **不做** —— §20 未列；且证书需要「CA 私钥托管 + 签发 + 续期」一整条链路，那是**另一个模块的工作量**。**登记为待办** |
| `AGENT_TOKEN` | ❌ 不做 —— Agent 的鉴权用**平台下发的 token**，不走「服务器凭据」这个概念（它是**反向**的：平台发给 Agent，不是平台拿它连服务器） |

> **判据**：**凭据类型应当等于「平台用它去连服务器的方式」。**
> `SSH_CERTIFICATE` 也是「连服务器的方式」，但它需要额外的基础设施（CA）。
> **不因为「现代运维平台都有」就加** —— §20 没列，且它不是本模块的最小闭环。

### 3.3 状态机：**两态 + 一条单向边**

```
ACTIVE ──retire()──> RETIRED
```

| 边 | 动作 | 前置条件 |
|---|---|---|
| `ACTIVE → RETIRED` | 退役 | **没有任何 `ACTIVE` 的服务器引用它**（见下） |

**没有反向边**（`RETIRED → ACTIVE`）：退役是**不可逆**的。
「重新启用一个退役凭据」的语义是「我改主意了」——而正确做法是**新建一个凭据**，
因为退役通常伴随「这个密钥可能已泄漏」的判断。

> ⚠️ **退役的前置条件为什么是「没有 ACTIVE 的服务器引用它」**：
> 若允许，那些服务器会在**下一次连接时失败**，而失败发生在**心跳任务里**
> （后台、无人看着），表现为「服务器莫名变成 OFFLINE」——
> **用户不会联想到是自己退役了凭据**。
>
> 因此 `retire()` 在**有引用时拒绝**，错误码 `SERVER_CREDENTIAL_IN_USE`，
> 且错误信息**列出引用的服务器名**（而不是数量）—— 让用户知道要先去哪几台改。

### 3.4 ⚠️ D5：凭据轮换后**必须把引用它的服务器打回 `UNKNOWN`**

| 项 | 处理 |
|---|---|
| 连接池 | **逐出**该凭据关联的所有桶（`01-module-design` D2 的「池的失效必须显式」） |
| 服务器状态 | 打回 `UNKNOWN`（**不是 `OFFLINE`**） |
| 心跳 | 下一次心跳会重新判定 |

**为什么是 `UNKNOWN` 而不是 `OFFLINE`**：
`OFFLINE` 是**观测结论**（「我连了，连不上」）；轮换后我们**还没连过**，
因此正确的状态是**未知**。显示 `OFFLINE` 会让用户以为「服务器挂了」，
而真实情况是「我们刚换了密码，还没试过」。

> **判据**：**「未知」与「否」是两个不同的答案。**
> 把「还没测」显示成「测了，失败」是**编造观测结果** ——
> 这与 §41 的「采集与解释分离」同源。

---

## 四、⚠️ D3：主机密钥校验策略（**本稿新增的关键决策**）

### 4.1 问题

`01-module-design` D3 的 `ServerConnectionSpec` 里有 `knownHostsPolicy` 字段，但**没定它的取值**。
而这是**安全关键**决策：选错会让平台**可被中间人攻击**，且**不会有任何报错**。

### 4.2 三个取值（OpenSSH 的定义）

| 取值 | 语义 | 问题 |
|---|---|---|
| `yes` | 只接受**已在 known_hosts 里**的密钥 | **新服务器加不进来** —— 用户必须先手工导入指纹 |
| `accept-new` | **首次接受并记录**；**已变更则拒绝** | 首次连接可能是 MITM（TOFU 的固有弱点） |
| `no` | 从不校验 | ❌ **明文等价**。搜索结果原文：**「绝对禁止在生产环境或公共网络中使用，会直接暴露在中间人攻击」** |

> **事实核对（2026-10-01）**：`accept-new` 由 **OpenSSH 7.6（2017-10-03）** 引入，
> 官方发布说明原文：「The first "**accept-new**" will automatically accept
> hitherto-unseen keys but will **refuse connections for changed** keys」。
> —— **「接受未见过的、拒绝已变更的」正是 TOFU 的标准语义。**

### 4.3 采用：**默认 `accept-new`（TOFU）+ 指纹可见 + 变更必须显式确认**

| 项 | 设计 |
|---|---|
| 默认策略 | `accept-new` |
| 首次连接 | 记录指纹到 `server.host_key_fingerprint`，**并在界面显示** |
| 指纹**变更** | **拒绝连接**（`SERVER_HOST_KEY_CHANGED`）+ 发**安全事件** |
| 界面 | 详情页显示指纹（`SHA256:…`），附「与 `ssh-keyscan -t ed25519 host` 的结果比对」的说明 |
| 高级选项 | 可切「严格模式」（`yes`）+ 手工粘贴指纹 |

### 4.4 ⚠️ 最关键的一条：**指纹绝不静默更新**

若指纹变更时**自动接受并覆盖**，那么 `accept-new` **退化为 `no`** ——
因为 MITM 只要在第二次连接时冒充即可。

**因此**：
- `Server.hostKey` 的更新**只能**通过一个**显式的**领域方法
  `confirmHostKeyChange(newFingerprint, confirmedBy, reason)`；
- 该方法**要求权限点** `server:hostkey:confirm`（**高危**）；
- 它**必须发审计**（`ServerHostKeyChangedEvent`）；
- **心跳任务不调用它** —— 心跳遇到指纹变更时只标记 `OFFLINE` + 发安全事件，
  **不改指纹**。

> **判据**：**「自动接受变更」与「不校验」是等价的。**
> TOFU 的价值**全部**在「变更时拒绝」这一条上；
> 把这一条去掉，剩下的部分（首次接受）**恰恰是它不安全的那一半**。

### 4.5 指纹的存储

```java
public record HostKeyFingerprint(
        String algorithm,     // ssh-ed25519 / rsa-sha2-512 / ecdsa-sha2-nistp256 …
        String sha256,        // Base64，不含 "SHA256:" 前缀
        Instant firstSeenAt
) {}
```

**存 `SHA256` 而不是整个公钥**：指纹是**单向的**，即使库被读也无法伪造主机密钥；
而存公钥虽然也能校验，但会让「密钥材料」多一份副本。
（`known_hosts` 存的是公钥，因为它要用于**校验**；我们存指纹即可，
因为校验由 SSH 库在连接时做，我们只负责**比对结果**。）

---

## 五、值对象清单

| 值对象 | 不变式 | 备注 |
|---|---|---|
| `ServerName` | 1–128，非空白 | 租户内唯一由库层 `uk_server_name` 保证 |
| `HostAddress` | IPv4 / IPv6 / 域名；**不解析** | D2 |
| `SshPort` | 1–65535 | |
| `SshUser` | 1–64；**不以 `-` 开头** | D4：防参数注入 |
| `CredentialName` | 1–64 | |
| `HostKeyFingerprint` | `sha256` 是 43 字符 Base64 | D3 |
| `CommandText` | 非空白；≤ 4096 | **命令长度上限**（防用超长命令绕过正则） |
| `CommandOutput` | ≤ 4 MiB（硬上限） | `00-scope` §2.4 |
| `OnlineStatus` | 枚举 3 值 | |
| `ServerEnvironment` | 枚举 3 值 | |

### 5.1 ⚠️ D4：`SshUser` 的「不以 `-` 开头」是**防参数注入**

SSH 的用户名会出现在命令行参数里（`ssh user@host`）。
若用户名是 `-oProxyCommand=...`，那么某些实现会**把它当成选项**。

**两条防线**：
1. **值对象层**：`SshUser` 拒绝以 `-` 开头的值（**构造器强制**）；
2. **传输层**：MINA SSHD 是**编程式 API**（不是拼命令行），因此没有 shell 注入面。

> **为什么要两条**：第 2 条是「当前实现恰好安全」，
> 而第 1 条是**不依赖实现的**约束。**若将来换成拼命令行的实现，第 1 条仍然成立。**

---

## 六、领域服务（**只有 1 个**）

### 6.1 `ServerCredentialPolicy`（纯函数）

```java
public final class ServerCredentialPolicy {
    /** 校验凭据的明文格式（在加密之前调用）。 */
    public void requireValidPlaintext(CredentialType type, String plaintext);

    /** 从 SSH 公钥计算指纹（仅 SSH_KEY）。 */
    public String fingerprintOf(String publicKeyLine);
}
```

**为什么它是领域服务而不是值对象的不变式**：
它需要**解析 SSH 公钥格式**（`ssh-ed25519 AAAA... comment`），
而那是**格式解析**而不是「某个值自身的性质」。

**为什么 `CommandPolicy` 不在领域层**：
它读的是**配置**（可运行时调整的策略列表），因此它是
**应用层**的服务 —— 与 `00-scope` §1.3 的「采集在 M10、解释在 M11/M12」同一判据：
**依赖配置的判定属于应用层。**

> ⚠️ **与 M09 §1.13 的对照**：M09 把 `TestCaseStepsPolicy` 放进了**构造器**
> （因为它是聚合的不变式）。M10 的 `ServerCredentialPolicy` **不放进构造器** ——
> 因为**凭据的明文在校验完就丢弃**，它**不是聚合的一个字段**。
> **判据不变：是聚合不变式的进构造器；不是的做成服务。**

---

## 七、事件（6 个，`06-event-contract.md` 给载荷）

| 事件 | 触发 | 载荷**不含**什么 |
|---|---|---|
| `ServerRegisteredEvent` | 登记成功 | — |
| `ServerDeletedEvent` | 软删除 | — |
| `ServerOnlineStatusChangedEvent` | 状态**翻转**（不是每次心跳） | — |
| `ServerCredentialRotatedEvent` | 轮换 | **绝不含凭据内容**（`00-scope` §6.1） |
| `ServerCommandExecutedEvent` | 命令执行完成 | **不含命令全文**（只带 SHA-256 + 脱敏摘要） |
| `ServerCommandDeniedEvent` | 危险命令被拦 | **不含命令全文** |

### 7.1 ⚠️ `ServerOnlineStatusChangedEvent` 只在**翻转**时发

若每次心跳都发，一台服务器一天会产生 **1440 个事件**（60s 间隔）。
M12/M13 交付后会订阅它 —— 那将是**每天 1440 次无效唤醒 × N 台服务器**。

**判据**：**「状态事件」的语义是「状态变了」，不是「我检查过了」。**
这与 M09 的「`ChangeSet` 为空则不发 `TestCaseUpdatedEvent`」同一取舍。

---

## 八、不变式汇总（**测试的落点**，详见 `09-test-plan.md`）

| # | 不变式 | 违反方向 |
|---|---|---|
| 1 | `onlineStatus` 无 setter | 编译期 |
| 2 | `host` 不做 DNS 解析 | 构造期 |
| 3 | `user` 不以 `-` 开头 | 构造期 |
| 4 | 凭据退役要求无 `ACTIVE` 引用 | 领域方法 |
| 5 | 凭据轮换把引用服务器打回 `UNKNOWN` | 领域方法 |
| 6 | 指纹变更**只能**经 `confirmHostKeyChange` | 领域方法 + 权限点 |
| 7 | `PROD` 环境删除需二次确认 | 应用层（`ServerWriteSupport`） |
| 8 | 命令长度 ≤ 4096 | 值对象 |
| 9 | 输出 ≤ 4 MiB | 传输层（硬截断 + 标记） |
| 10 | 状态事件只在翻转时发 | 应用层 |

---

## 九、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1 | `00-scope.md` | ✅ 526 行 |
| 2 | `01-module-design.md` | ✅ 415 行 |
| 3 | `02-domain-model.md` | ✅ **本稿** |
| 4 | `03-database-design.md` | ⬜（含 **V1000–V100x** 迁移与全部 CHECK 约束） |
| 5–10 | `04`–`09` | ⬜ |

### 9.1 本稿新增的需确认项

| # | 需确认 | 影响 | 暂定 |
|---|---|---|---|
| 1 | **主机密钥默认 `accept-new`（TOFU）** | 安全边界 | 采用（D3），附「严格模式」开关 |
| 2 | **`CredentialType` 不加 `SSH_CERTIFICATE`** | 功能范围 | 采用（D1），登记待办 |
| 3 | **`Environment` 取值 `DEV`/`STAGING`/`PROD`** | 库层 CHECK | 暂定，可改 |
| 4 | **凭据退役时「有引用则拒绝」** | 可用性 vs 安全 | 采用（更保守） |
