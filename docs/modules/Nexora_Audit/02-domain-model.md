# Nexora_Audit 领域模型

> 依据：实施文档 §15（M05 Audit）、§57（Secrets）、§60（日志生命周期）、§4.2（模块通信）
> 状态：设计稿

---

## 1. 聚合划分

本模块只有 **2 个聚合**，且它们的性质完全不同：

| 聚合根 | 标识 | 性质 | 写入频率 |
|---|---|---|---|
| `AuditLog` | `(id, occurredAt)` | **不可变记录**，只有「追加」一个操作 | 极高频 |
| `AuditArchiveBatch` | `batchId` | **有状态流程**（导出 → 校验 → detach → drop），有状态机 | 极低频（每月 1 条） |

```text
AuditLog（记录）              AuditArchiveBatch（流程）
   │                              │
   │ 只追加，无修改                │ 状态机，可推进
   │ 无 updated_at                │ 有 created_at / updated_at
   │ 分区表，按月                 │ 普通表
```

> **为什么不是 3 个聚合**：曾考虑把「保留期策略」也做成聚合（`AuditRetentionPolicy`），
> 否决——保留期是**两级配置**，权威在 M04 的 `sys_config`（`01-module-design.md` §4.6）。
> M05 再存一份就是两套配置真相（AGENTS.md：同一规则只能有一个可信实现）。

---

## 2. 聚合：AuditLog（审计记录）

### 2.1 属性

| 属性 | 类型 | 可空 | 说明 |
|---|---|---|---|
| `id` | `long` | 否 | 主键（`bigserial`），与 `occurredAt` 共同构成标识 |
| `occurredAt` | `Instant` | 否 | **事件发生时间**（来自 `AuditEvent.occurredAt`），**分区键** |
| `createdAt` | `Instant` | 否 | **落库时间**（数据库 `now()`） |
| `tenantId` | `long` | 否 | `0` = 平台级；由 `AuditEvent.tenantId` 归一而来 |
| `actorType` | `ActorType` | 否 | `USER` / `SYSTEM` / `AGENT` / `ANONYMOUS` |
| `operatorId` | `String` | 是 | 操作人标识；无法解析时为 `null`（与 `actorType = ANONYMOUS` 对应） |
| `action` | `AuditAction` | 否 | 操作标识，形如 `iam.user.disable` |
| `resourceType` | `String` | 是 | 资源类型（各模块传自己的模块名） |
| `resourceId` | `String` | 是 | 资源标识，**已脱敏** |
| `result` | `AuditResult` | 否 | `SUCCEEDED` / `FAILED` / `DENIED` |
| `highRisk` | `boolean` | 否 | 是否高危操作（§15） |
| `detail` | `String` | 是 | 说明，**已脱敏 + 已截断** |
| `truncated` | `boolean` | 否 | `detail` 是否因超长被截断 |
| `redacted` | `boolean` | 否 | 是否发生过敏感值替换（供安全侧统计「上游在往审计里塞敏感值」） |
| `clientIp` | `InetAddress` | 是 | 客户端 IP，非 HTTP 触发为 `null` |
| `userAgent` | `String` | 是 | User-Agent，已截断至 512 |
| `traceId` | `String` | 是 | 链路标识，用于与业务日志关联核对 |

### 2.2 `occurredAt` 与 `createdAt` 的区别（**必须保留两个**）

| 字段 | 含义 | 为什么不能合并 |
|---|---|---|
| `occurredAt` | 业务动作**发生**的时刻 | 分区键 + 检索排序键。审计问的是「什么时候发生的」 |
| `createdAt` | 记录**写进库**的时刻 | 二者在降级重试、事件订阅延迟、跨进程场景下会差几秒到几分钟 |

**合并的后果**：若只留 `createdAt`，一条「22:00:03 发生的登录失败、22:00:47 才落库」的记录
会显示为 22:00:47；而排障时对齐业务日志（用 `occurredAt` 那一侧的时间）就会**对不上**，
表现为「审计里没有这条记录」——实际是时间戳错位。**这类问题排查成本极高，多一列的成本极低。**

### 2.3 不变式

1. `occurredAt` 不得晚于 `createdAt`（允许时钟偏差：`occurredAt <= createdAt + 5min`）
2. `action` 必须匹配 `^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*){1,4}$`（至少两段，形如 `模块.实体.动作`）
3. `actorType = ANONYMOUS` ⟺ `operatorId == null`
4. `detail` 与 `resourceId` 已过脱敏；`redacted = true` 表示发生过替换
5. `detail.length() <= 2000`；超长时截断并置 `truncated = true`（**不拒绝**，见 §7.3）
6. **没有任何修改方法**。聚合只有一个静态工厂 `AuditLog.append(...)`，没有 setter

### 2.4 为什么 `action` 用值对象而不是裸 `String`

`action` 是审计检索的主维度之一（`(tenant_id, action, occurred_at DESC)` 索引）。
裸字符串会放进两类脏数据：

| 脏数据 | 后果 |
|---|---|
| 大小写不一（`IAM.User.Disable`） | 按 `action` 过滤时漏掉一半记录，而**不报错** |
| 只有一段（`login`） | 无法按模块聚合统计 |

**值对象构造即校验**，与 M04 的 `ThemeVariables`（白名单在构造器里）同一思路：
只要拿得到 `AuditAction` 实例，就一定是合法形态，不存在「某条写入路径忘了校验」。
**但校验失败不抛异常**（`publish` 不得影响主流程）——非法 `action` 归一为 `unknown.invalid` 并计数告警（§7.3）。

---

## 3. 聚合：AuditArchiveBatch（归档批次）

### 3.1 状态机

```text
PENDING ──► EXPORTED ──► VERIFIED ──► DETACHED ──► PURGED
   │            │            │            │
   └────────────┴────────────┴────────────┴──► FAILED
```

| 状态 | 含义 | 可执行动作 |
|---|---|---|
| `PENDING` | 批次已创建，未导出 | 导出 |
| `EXPORTED` | 已导出到目标路径，**未校验** | 校验 |
| `VERIFIED` | 校验和与行数一致 | detach 分区 |
| `DETACHED` | 分区已从主表分离，数据仍在（可回滚窗口） | purge |
| `PURGED` | 分区表已 drop，**终态** | — |
| `FAILED` | 任一步失败，**终态**，保留失败原因 | 重新创建批次 |

### 3.2 属性

| 属性 | 说明 |
|---|---|
| `batchId` | 主键 |
| `partitionName` | 被归档的分区名，如 `audit_log_2026_03` |
| `rangeStart` / `rangeEnd` | 该分区的 `occurred_at` 范围 |
| `rowCount` | 导出时的行数 |
| `checksum` | 导出文件的 SHA-256 |
| `targetUri` | 归档目标（第一阶段 `file:///...`，第二阶段 `s3://...`） |
| `status` | 状态机 |
| `failureReason` | 失败原因（`FAILED` 时必填） |
| `createdAt` / `createdBy` | 创建 |
| `updatedAt` / `updatedBy` | 状态推进（**这是本模块唯一有 `updated_*` 的表**） |

### 3.3 不变式

1. 同一 `partitionName` 同时只能有一个**非终态**批次
2. `status = VERIFIED` 才允许 detach；`status = DETACHED` 才允许 purge
3. **不允许跳步**（`PENDING` 直接到 `DETACHED` 被拒绝）——跳步意味着「没校验就删了」
4. `PURGED` 与 `FAILED` 是终态，不可再推进
5. 每次状态推进**必须发审计**（`AuditArchiveCompletedEvent` + 一条 `audit_log` 记录）

> 第 3 条是这套流程的核心价值：**「先校验再删」必须由状态机强制，而不是靠操作顺序的约定。**
> 校验和比对是发现「导出文件损坏」的唯一手段，跳过它等于把数据删了却不知道备份能不能用。

---

## 4. 值对象：`AuditResult`（三态而非布尔）

```java
/**
 * 审计结果。
 *
 * <p>为什么不是 boolean：{@code AuditEvent.success} 恒为 true（CommandSupport 硬编码），
 * 而「被拒绝」与「执行失败」是完全不同的安全信号——
 * 前者是「有人在敲门」，后者是「门锁坏了」。合并成 false 会让这两类无法区分。
 */
public enum AuditResult {
    /** 动作执行成功。 */
    SUCCEEDED,
    /** 动作执行失败（业务异常）。 */
    FAILED,
    /** 动作被拒绝（权限不足、二次确认缺失）。 */
    DENIED;
}
```

### 4.1 从现有输入推导 `result` 的规则

| 输入 | `result` | 说明 |
|---|---|---|
| 端口调用，`success = true` | `SUCCEEDED` | 现有 14 个命令服务的全部调用 |
| 端口调用，`success = false` | `FAILED` | 目前无调用点，为将来预留 |
| `PermissionDeniedEvent` 订阅 | **`DENIED`** | 权限拒绝的唯一来源 |
| 高危操作未二次确认 | `DENIED` | 由 `CONFIRMATION_REQUIRED` 的拒绝路径产生（**已查证：当前该路径既不发事件、也不写审计** —— `CommandSupport.requireConfirmed` 只抛异常；故第一阶段 `DENIED` 只有「权限拒绝」一条来源 → 见 [10-open-questions.md](10-open-questions.md) Q12） |

> **`DENIED` 只从事件订阅来，不从端口来**，因为拒绝发生在拦截器/校验层，
> 那里没有命令服务、拿不到 `AuditEventPublisher`（`01-module-design.md` §4.4）。
> 这是「单一写入路径」规则下唯一允许的例外。

---

## 5. 值对象：`AuditTenant`（租户标识的归一）

### 5.1 问题

`AuditEvent.tenantId` 是 `String`，且**确实可能为 null**：

| 场景 | `TenantContext.get()` | 真实代码位置 |
|---|---|---|
| 登录失败（租户从请求头解析，但解析失败） | `null` | `AuthCommandService.recordLoginFailure` |
| 权限拒绝且未登录 | `null` | `PermissionCheckerImpl.publishDenied` |
| 定时任务 / Agent 回调 | `null` | 尚未交付的模块 |
| 正常命令服务 | `"7"` | 绝大多数调用点 |

而库中 `tenant_id` 是 `bigint NOT NULL`（与 M01–M04 一致）。

### 5.2 归一规则

```java
public record AuditTenant(long id, boolean resolved) {
    public static final long PLATFORM = 0L;
    // 规则见下表
}
```

| 输入 | `id` | `resolved` | 说明 |
|---|---|---|---|
| `"7"` | `7` | `true` | 正常 |
| `null` / `""` / `"  "` | `0` | `false` | 无租户上下文 → 平台级 |
| `"abc"` | `0` | `false` | 非数字（当前不可能，为将来非数字租户标识预留） |
| `"0"` | `0` | `true` | 显式的平台级（平台管理员操作） |
| `"-1"` | `0` | `false` | 非法 |

**`resolved = false` 时递增 `audit_tenant_unresolved` 指标并记 WARN 日志**（不是 ERROR：登录失败本来就可能没有租户上下文）。

### 5.3 为什么归并为 `0` 而不是拒绝

- **拒绝写入 = 丢记录**，而「无法识别租户的访问」恰恰是最需要留痕的安全信号（可能是扫描、爆破）。
- 归并到平台级后，它的**可见范围更严**（只有平台方能看到），不会泄露给任何租户。
- 平台级审计里混入少量「本该属于某租户」的记录，代价是平台方排障时多看一眼；收益是**一条都不丢**。

> **不新建「未识别」第 4 类归属**：三值（租户级 / 平台级 / 未识别→平台级）
> 比四值更容易在查询条件与权限矩阵里写对。多一类就要在每一处 `WHERE` 与每个权限判断里多一个分支，
> 而分支越多越容易漏——而漏掉的那个分支会让记录对**不该看到它的人**可见。

---

## 6. 值对象：`ActorType` 与操作人解析

### 6.1 为什么要区分 `actorType`

实施文档 §40 定义了 Agent 架构，且「不要让 Agent 承担业务规则」是明确约束。
审计必须能回答「这个动作是**人**做的还是**系统/Agent**做的」：

| `actorType` | 判定 | 例子 |
|---|---|---|
| `USER` | 有登录态（Sa-Token 有 loginId） | 管理员停用用户 |
| `SYSTEM` | 无登录态，但在应用进程内（命令服务被定时任务/初始化器调用） | 启动初始化器建内置角色 |
| `AGENT` | 来自 Agent 通道（**已查证：项目未规定 Agent 身份标识形态，M10 未交付**；建议标识取自网关认证而非 Agent 自报 → 见 [10-open-questions.md](10-open-questions.md) Q13） | Agent 执行 SSH 命令 |
| `ANONYMOUS` | 无登录态且无法归类 | 登录失败（尚未登录） |

### 6.2 解析顺序

```text
1. AuditEvent.operatorId 非空      → 用它，actorType 按来源判定
2. CurrentOperatorResolver 有值     → 用它，actorType = USER
3. 应用进程内（无请求上下文）        → actorType = SYSTEM，operatorId = null
4. 其余                            → actorType = ANONYMOUS，operatorId = null
```

> **第 1 步优先于第 2 步**：事件里显式带的操作人比运行期上下文更可信——
> 异步场景下（事件在另一个线程被处理）`CurrentOperatorResolver` 读到的是**处理线程**的身份，
> 而不是**发起动作的人**。这个顺序搞反会产生「操作人张冠李戴」的审计，
> 而这种错误在测试里几乎不可见（都有值，只是值不对）。

**当前实现状态**：`CommandSupport.audit` 硬编码 `operatorId = null`，
所以现有 14 个调用点全部走第 2 步。这是**已知的现状**，不是缺陷——
M05 补全后审计才有操作人（`01-module-design.md` §3.2 G3）。

---

## 7. 领域服务

### 7.1 `SensitiveValueRedactor`（敏感值脱敏，**本模块最重要的领域服务**）

#### 7.1.1 规则表

| 规则 | 模式（示意） | 替换 |
|---|---|---|
| 键值形态（密码类） | `(?i)\b(password\|passwd\|pwd)\s*[:=]\s*\S+` | `$1=***REDACTED***` |
| 键值形态（令牌类） | `(?i)\b(token\|access[_-]?token\|refresh[_-]?token\|api[_-]?key\|apikey\|secret\|credential)\s*[:=]\s*\S+` | `$1=***REDACTED***` |
| HTTP 授权头 | `(?i)\b(authorization\|bearer)\s*[:=]?\s*[A-Za-z0-9._~+/-]{16,}=*` | `Authorization=***REDACTED***` |
| JWT | `\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\b` | `***REDACTED***` |
| 私钥块 | `-----BEGIN [A-Z ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z ]*PRIVATE KEY-----` | `***REDACTED***` |
| 连接串内嵌凭据 | `(?i)\b\w+://[^:/\s]+:[^@/\s]+@` | 把 `user:pass@` 替换为 `***:***@` |
| 云厂商 Key | `\b(AKIA\|ASIA)[0-9A-Z]{16}\b` | `***REDACTED***` |

#### 7.1.2 明确**不**脱敏的（**这一节比上面那张表更重要**）

| 不脱敏 | 理由 |
|---|---|
| `vault://smtp-password` | §57 明确 `vault://` 是**引用**而非明文。脱掉它，就查不出「谁改了哪个密钥」 |
| `重置了用户密码` | 不含键值形态。把裸关键词也脱敏会让 detail 变成一句「***」而失去全部信息 |
| `token 刷新失败` | 同上 |
| `***`（已是掩码） | 幂等：二次处理不应把掩码再变一次 |

> **脱敏的目标是「值」，不是「引用的名字」，也不是「出现过的词」。**
> 过度脱敏的代价常被低估：detail 被脱成一句 `***` 之后，审计记录仍在、但**信息量为零**，
> 事后取证只能靠 `action` 猜。这等于用「看起来安全」换掉了「真的有用」。

#### 7.1.3 作用范围

`detail`、`resourceId`、`action`、`userAgent` **四个字段都要过**。

**`resourceId` 必须过**：上游可能把「配置键」当 `resourceId` 传（M04 的
`system.config.update` 就很可能传 `storage.upload.max-size`），
而配置的**值**可能被顺手拼进 id。`action` 也过一遍是廉价的结构性保险。

#### 7.1.4 误伤监控

`redacted = true` 的记录数是一个**安全指标**：

| 指标异常 | 含义 |
|---|---|
| `redacted` 比例突然上升 | 有上游模块在往审计里塞敏感值，应去修那个模块，而不是放宽脱敏规则 |
| `redacted` 恒为 0 | 要么真的没有敏感值，要么**脱敏没生效**（需用 `09-test-plan.md` §2.1 的用例守住） |

> 第二个可能性更危险：脱敏「静默失效」不会有任何报错，只会在某次安全审计时被发现。

### 7.2 `AuditQueryWindowPolicy`（查询窗口校验）

```java
public record AuditQueryWindow(
        long tenantId,              // 必填，来自服务端上下文
        Instant from,               // 必填
        Instant to,                 // 必填
        int maxDays) { }            // 上限，默认 90
```

| 校验 | 失败 |
|---|---|
| `from` / `to` 为空 | `AUDIT_QUERY_TIME_RANGE_REQUIRED` |
| `from > to` | `AUDIT_QUERY_TIME_RANGE_INVALID` |
| `to - from > maxDays` | `AUDIT_QUERY_TIME_RANGE_TOO_WIDE` |
| `tenantId < 0` | `AUDIT_TENANT_INVALID`（正常不可达，防御性） |

**这个服务的存在本身就是设计**：它把「分区表必须带分区键查询」这条**性能纪律**
变成了**契约**（`01-module-design.md` §6.2）。写在文档里的纪律会被忘记，
写在错误码里的不会——因为调用方会立刻收到 400。

### 7.3 `AuditRecordNormalizer`（记录归一，把「不抛异常」落实）

`publish` 的契约是**不得抛异常影响主流程**（`AuditEventPublisher` 的 Javadoc 明确写了）。
因此所有校验都必须「归一 + 告警」而不是「抛异常」：

| 输入问题 | 归一动作 | 告警 |
|---|---|---|
| `action` 格式非法 | → `unknown.invalid` | 计数 + WARN（含原始值） |
| `tenantId` 无法解析 | → `0`（§5.2） | 计数 + WARN |
| `detail` 超 2000 字符 | 截断 + `truncated = true` | 计数 + DEBUG |
| `userAgent` 超 512 字符 | 截断 | — |
| `occurredAt` 为 null | → `Instant.now()` | 计数 + WARN |
| `occurredAt` 远晚于当前时间（> 5min） | → `Instant.now()` | 计数 + WARN（时钟错乱的信号） |
| `detail` / `resourceId` 命中敏感值 | 脱敏 + `redacted = true` | 计数 + WARN |
| `resourceType` 为空 | → `unknown` | 计数 + DEBUG |

> **为什么「告警」而不是「静默归一」**：归一保证了不丢记录（正确），
> 但如果没人知道发生了归一，上游的坏数据就会长期存在，最终审计质量整体下降。
> **每个归一动作都对应一个指标**，这是「不丢」与「数据可用」之间的桥。

### 7.4 `AuditRetentionPolicy`（保留期判定）

| 方法 | 语义 |
|---|---|
| `onlineDays(tenantId)` | 读 M04 `SystemConfigFacade` 的 `audit.retention.online-days`（两级配置，未配置回落平台默认 180） |
| `archiveDays(tenantId)` | 读 `audit.retention.archive-days`（默认 1095） |
| `isArchivable(partitionRange, now, tenantId)` | 分区**整体**超出在线窗口才算可归档 |

**必须「整体」超出**：分区是按月的，若按「部分超出」判定，
会把当月分区切开——而 PostgreSQL 的分区 detach 是**整分区**操作，
无法只归档一半。因此可归档的条件是 `rangeEnd < now - onlineDays`。

**按租户配置的保留期与按月分区的冲突（**已查证：项目未规定处置方式** → 见 [10-open-questions.md](10-open-questions.md) Q14）**：
租户 A 设 30 天、租户 B 设 365 天，而两者数据在**同一个按月分区**里，
无法只 detach 租户 A 的那部分。本稿的处理：

| 阶段 | 处理 |
|---|---|
| 第一阶段 | **平台级保留期生效，租户级保留期只影响「查询可见窗口」**（更短则更早查不到），不影响物理归档 |
| 第二阶段 | 若确需物理隔离，按租户拆分区（`PARTITION BY LIST (tenant_id)` 再子分区按时间） |

**这是本稿最重要的一处诚实标注**：AGENTS.md 要求「配置影响租户行为就必须支持租户维度」，
但**分区是物理的、租户是逻辑的**，两者在「物理归档」这一层无法同时满足。
本稿选择「租户级配置生效在可见性层」，并在决策点 D8 明确标注冲突。

---

## 8. 仓储接口

```java
/**
 * 审计记录仓储。
 *
 * <p><strong>刻意只有 append 一个写方法</strong>：不可变性靠「没有方法」保证，
 * 而不是靠「约定不要调用」。任何新增的写方法都必须先经过评审。
 */
public interface AuditLogRepository {

    /** 追加一条审计记录。这是唯一的写方法。 */
    void append(AuditLog log);

    /** 按标识查询。分区表必须同时给出 occurredAt 才能裁剪分区。 */
    Optional<AuditLog> findById(long tenantId, long id, Instant occurredAt);

    /** 按窗口查询。窗口内已含 tenantId，不可缺省。 */
    List<AuditLog> query(AuditLogQuery query);

    long count(AuditLogQuery query);

    /** 统计高危记录（供高危视角页与告警）。 */
    long countHighRisk(long tenantId, Instant from, Instant to);

    // 刻意没有 update / delete / deleteById / deleteAll
}

public interface AuditArchiveBatchRepository {
    AuditArchiveBatch save(AuditArchiveBatch batch);
    Optional<AuditArchiveBatch> findById(long batchId);
    List<AuditArchiveBatch> findAll(int page, int pageSize);
    boolean existsActiveByPartition(String partitionName);
}
```

**`findById` 必须带 `occurredAt`**（与 M04 的「字典项操作必须带 `typeId`」同一思路）：

- 分区表上，不带分区键的主键查询会**扫描所有分区**才能定位；
- 顺带确认这条记录确实属于该租户，避免拿着别的租户的 `id` 来查。

**`AuditLogQuery` 的构造器强制 `tenantId` 与时间范围**（值对象不变式），
让「忘了带租户」或「忘了带时间」在**编译期/构造期**就失败，而不是在数据库里全表扫描。

---

## 9. 领域事件

| 事件 | 触发 | 载荷 | 订阅方 |
|---|---|---|---|
| `HighRiskOperationRecordedEvent` | 落库一条 `highRisk = true` 的记录 | tenantId, operatorId, action, resourceType, resourceId, result, occurredAt | M20 通知（高危操作实时告警）、M12 监控 |
| `AuditWriteFailedEvent` | 审计落库失败（降级到日志时） | action, resourceType, tenantId, failureReason, occurredAt | M12 监控、M13 日志（**不依赖 DB，因为 DB 可能正是故障源**） |
| `AuditArchiveCompletedEvent` | 归档批次到达 `DETACHED` / `PURGED` | batchId, partitionName, rangeStart, rangeEnd, rowCount, status | M12、M13、运维 |

**`HighRiskOperationRecordedEvent` 的载荷刻意不含 `detail`**：detail 是自由文本，
可能被上游误塞入敏感值。告警只需要「谁在什么时候做了什么高危动作」——
需要细节的去看审计详情页（那里有权限校验与脱敏后的文本）。

**`AuditWriteFailedEvent` 的价值在于它不依赖数据库**：审计写入失败的**最常见原因就是数据库不可用**，
此时如果告警链路也要写库，告警和审计会一起消失。进程内事件 + 日志 + 指标是唯一可用的通道。

---

## 10. 值对象约束汇总

| 值对象 | 约束 |
|---|---|
| `AuditAction` | `^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*){1,4}$`，非法归一为 `unknown.invalid` |
| `AuditResult` | `SUCCEEDED` / `FAILED` / `DENIED` |
| `ActorType` | `USER` / `SYSTEM` / `AGENT` / `ANONYMOUS` |
| `AuditTenant` | `id >= 0`；`resolved` 标记是否来自可解析的上下文 |
| `AuditDetail` | 长度 ≤ 2000；已脱敏；`truncated` / `redacted` 标记 |
| `ClientIp` | 合法 IPv4/IPv6；不可信来源时用 `RemoteAddr` |
| `AuditQueryWindow` | `from` / `to` 必填，`from <= to`，跨度 ≤ 90 天 |
| `ArchivePartitionName` | `^audit_log_\d{4}_\d{2}$` |
| `ArchiveChecksum` | 64 位十六进制（SHA-256） |

---

## 11. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D21 | `result` 是否用三态 | 三态（`SUCCEEDED`/`FAILED`/`DENIED`） | 沿用 `success` 布尔（区分不出「被拒绝」） |
| D22 | `occurredAt` 与 `createdAt` 是否都保留 | 都保留 | 只留一个（时间戳错位，排障对不上） |
| D23 | `action` 是否用值对象 | 是（构造即校验，非法归一 + 告警） | 裸 String（大小写不一致会静默漏查） |
| D24 | 租户无法解析时归属 | 归并为 `0`（平台级）+ 指标告警 | 新建「未识别」第 4 类（分支多易漏） |
| D25 | 操作人解析的优先级 | 事件字段 > 运行期上下文 > SYSTEM > ANONYMOUS | 只用运行期上下文（异步场景张冠李戴） |
| D26 | 脱敏是否处理裸关键词（如「密码」） | **不处理**，只处理键值形态 | 处理（detail 会退化成 `***`，信息量为零） |
| D27 | `vault://` 引用是否脱敏 | **不脱敏**（它是引用不是明文） | 脱敏（查不出改的是哪个密钥） |
| D28 | 超长 detail 是截断还是拒绝 | 截断 + `truncated` 标记 | 拒绝（`publish` 不得抛异常，只能拒绝，会丢记录） |
| D29 | `resourceId` / `action` 是否也脱敏 | 都过脱敏 | 只处理 detail（resourceId 可能被塞配置值） |
| D30 | 归档批次状态机是否允许跳步 | 不允许（先校验再删由状态机强制） | 允许（跳步等于没校验就删了） |
| D31 | 租户级保留期与按月分区的冲突 | 第一阶段租户级只影响**查询可见窗口**，物理归档按平台级 | 按租户拆分区（第二阶段） |
| D32 | `findById` 是否要求同时给 `occurredAt` | 要求（分区裁剪 + 租户归属确认） | 只按 id（全分区扫描） |
| D33 | 高危事件载荷是否含 `detail` | 不含（detail 是自由文本，可能含敏感值） | 含（告警更详细，但泄露面更大） |
