# Nexora_Audit API 契约

> 依据：实施文档 §44（API 规范）、§45（返回规范）、§15（M05 业务）、§57（Secrets）、§62（查询限制）
> 前缀：`/api/v1/audit`　状态：设计稿

---

## 1. 通用约定

### 1.1 响应体（§45）

```json
{ "code": "SUCCESS", "message": "success", "data": {}, "traceId": "..." }
```

分页 `data`：`{ "records": [], "page": 1, "pageSize": 20, "total": 100 }`

### 1.2 通用规则

| 规则 | 说明 |
|---|---|
| DTO 与领域模型分离 | 请求/响应 DTO 不暴露领域实体（§44） |
| **租户上下文** | **租户一律取自服务端上下文（`TenantContext`），任何接口都不接受客户端指定 `tenantId`**——查询参数、请求体、请求头都不行 |
| **没有写记录接口** | 本模块**不提供**任何创建 / 修改 / 删除审计记录的接口（见 §9） |
| **查询必须带时间范围** | `from` / `to` 必填，窗口上限 90 天；不带 → `AUDIT_QUERY_TIME_RANGE_REQUIRED` |
| 默认排序 | `occurred_at DESC`（最新的在最上面） |
| 校验 | Jakarta Validation |
| 审计 | 导出、归档、平台级查询**自身**产生审计记录（`01-module-design.md` §10） |
| 布尔字段 | 装箱类型 + `@NotNull`（本模块查询参数中 `highRisk` 为可空三态：`null` = 不过滤） |
| 高危操作 | 导出、归档批次操作需 `confirmed: true` |
| 模块守卫 | 写操作（导出 / 归档）在模块禁用后返回 `MODULE_DISABLED`；**读操作放行** |

### 1.3 为什么租户只能来自服务端上下文（决策 D51）

沿用 M04 已确立并写进契约的原则（`Nexora_System/04-api-contract.md` §1.2 决策 D30），
但**审计场景的后果更严重**：

| 模块 | 跨租户越权的后果 |
|---|---|
| M04 配置 | 读到/改到别人的配置 |
| **M05 审计** | 拿到别人的**操作人姓名、客户端 IP、User-Agent、操作对象、操作时间**——等于一份完整的内部人员行为档案 |

把 `tenantId` 做成可自由传入的参数，等于任何持有 `audit:log:view` 的租户管理员
都能读取**别的租户**的完整操作轨迹。而这类越权**不会报错**，只会静默串数据。

平台级审计（`tenant_id = 0`）由平台管理员自身的上下文天然命中，不需要额外参数。
若确需「平台管理员查看指定租户」，走 `GET /api/v1/audit/platform/logs`
（受 `audit:platform:view` 保护，且**自身带审计**），而不是放宽现有接口。

### 1.4 本模块错误码（`AuditErrorCode`）

定义在 `com.nexora.audit.domain`，不堆进 `Nexora_Core.ErrorCode`（AGENTS.md：不把 Common 变成业务垃圾桶）。

| 错误码 | HTTP | 说明 |
|---|---|---|
| `AUDIT_QUERY_TIME_RANGE_REQUIRED` | 400 | 查询必须带时间范围（分区表纪律，§6.1） |
| `AUDIT_QUERY_TIME_RANGE_INVALID` | 400 | `from` 晚于 `to` |
| `AUDIT_QUERY_TIME_RANGE_TOO_WIDE` | 400 | 时间窗口超过上限（默认 90 天） |
| `AUDIT_RECORD_NOT_FOUND` | 404 | 审计记录不存在（或不属于当前租户） |
| `AUDIT_EXPORT_ROW_LIMIT_EXCEEDED` | 400 | 导出结果超过单次上限（100,000 行），请缩小时间范围 |
| `AUDIT_EXPORT_NOT_CONFIRMED` | 428 | 导出需二次确认（数据外带） |
| `AUDIT_TENANT_INVALID` | 400 | 租户标识非法（防御性，正常不可达） |
| `AUDIT_PLATFORM_SCOPE_REQUIRED` | 403 | 需要平台级权限才能查询平台级 / 跨租户审计 |
| `AUDIT_ARCHIVE_PARTITION_INVALID` | 400 | 分区名格式非法或分区不存在 |
| `AUDIT_ARCHIVE_IN_PROGRESS` | 409 | 该分区已有进行中的归档批次 |
| `AUDIT_ARCHIVE_STATE_INVALID` | 409 | 归档批次状态不允许该操作（如跳步） |
| `AUDIT_ARCHIVE_NOT_FOUND` | 404 | 归档批次不存在 |
| `AUDIT_ARCHIVE_NOT_ELIGIBLE` | 409 | 该分区尚未超出在线保留期，不可归档 |
| `UNAUTHORIZED` / `FORBIDDEN` / `MODULE_DISABLED` / `CONFIRMATION_REQUIRED` | 401 / 403 / 503 / 428 | 取自 `Nexora_Core.ErrorCode` |

**`AUDIT_QUERY_TIME_RANGE_REQUIRED` 是本模块最重要的错误码**：
它把「分区表必须带分区键查询」这条性能纪律变成了**契约**
（`01-module-design.md` §6.2）。没有它，第一个不带时间范围的查询
就会变成「偶尔很慢」的谜题，而**随着分区数增长会变成必然打满 IO**。

---

## 2. 审计日志查询（主接口）

```
GET /api/v1/audit/logs
```

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `from` | `Instant` | **是** | 起始时间（含） |
| `to` | `Instant` | **是** | 结束时间（不含）；`to - from` ≤ 90 天 |
| `operatorId` | `String` | 否 | 操作人过滤 |
| `action` | `String` | 否 | 动作过滤（精确匹配，如 `iam.auth.login`） |
| `actionPrefix` | `String` | 否 | 动作前缀（如 `iam.auth.`，用于登录日志视角） |
| `resourceType` | `String` | 否 | 资源类型过滤 |
| `resourceId` | `String` | 否 | 资源标识过滤 |
| `result` | `String` | 否 | `SUCCEEDED` / `FAILED` / `DENIED` |
| `highRisk` | `Boolean` | 否 | `null` = 不过滤 |
| `actorType` | `String` | 否 | `USER` / `SYSTEM` / `AGENT` / `ANONYMOUS` |
| `traceId` | `String` | 否 | 链路标识（排障用） |
| `page` / `pageSize` | `int` | 否 | 默认 1 / 20，`pageSize` ≤ 200 |

响应：

```json
{
  "records": [
    {
      "id": 1048576,
      "occurredAt": "2026-09-17T10:22:31.412Z",
      "createdAt": "2026-09-17T10:22:31.418Z",
      "tenantId": 7,
      "actorType": "USER",
      "operatorId": "42",
      "action": "iam.user.disable",
      "resourceType": "iam",
      "resourceId": "88",
      "result": "SUCCEEDED",
      "highRisk": true,
      "detail": "禁用用户 zhangsan（原因：离职）",
      "detailTruncated": false,
      "detailRedacted": false,
      "clientIp": "203.0.113.24",
      "userAgent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) ...",
      "traceId": "8f3c1a9b4e2d4f10"
    }
  ],
  "page": 1,
  "pageSize": 20,
  "total": 1284
}
```

**说明**

- `tenantId` 在响应里**回显**，但它**永远等于服务端上下文给出的租户**（§1.3）——
  回显是为了让调用方确认自己看的是哪个租户的数据，不是为了让调用方指定它
- `detail` 是**已脱敏 + 已截断**的文本（§57）
- `truncated` / `redacted` 必须返回：界面要能告诉用户「这条记录的说明被截断过」
  或「原文含敏感值已替换」，否则用户会以为审计漏记了内容
- `createdAt` 必须返回：`occurredAt` 与 `createdAt` 的差值就是写入延迟，
  是排查「审计写入是否积压」的直接依据（`02-domain-model.md` §2.2）

---

## 3. 审计详情

```
GET /api/v1/audit/logs/{id}?occurredAt={occurredAt}
```

**`occurredAt` 是必填查询参数**（决策 D52）：

| 理由 | 说明 |
|---|---|
| 分区裁剪 | 分区表的主键是 `(id, occurred_at)`；只给 `id` 会**扫描全部分区**（`03-database-design.md` §6） |
| 租户归属确认 | 仓储 `findById(tenantId, id, occurredAt)` 顺带确认这条记录属于当前租户，避免拿着别的租户的 `id` 来查 |

**这是「物理约束驱动 API 形状」的一个例子**：不是我们想让调用方多传一个参数，
而是分区表的物理结构决定了「只有 id 无法高效定位一行」。
把它写进契约，比在实现里默默全扫要诚实。

响应：与列表项同构（单个对象）。

---

## 4. 视角接口（登录日志 / 高危操作）

三个视角接口**共享同一个查询实现**，只是固定了部分过滤条件——
避免为每个视角写一套查询（AGENTS.md：同一规则只能有一个可信实现）。

```
GET /api/v1/audit/login-logs          登录日志（成功 / 失败 / 锁定）
GET /api/v1/audit/high-risk-logs      高危操作
GET /api/v1/audit/denied-logs         权限拒绝与二次确认缺失
```

### 4.1 登录日志

固定 `actionPrefix = "iam.auth."`，可选参数同 §2。

| 说明 | 内容 |
|---|---|
| 覆盖的动作 | `iam.auth.login`（成功）、`iam.auth.login.failed`（失败）、`iam.auth.logout`（登出） |
| **登录失败的 `resourceId` 是登录名** | 来自 M03 的真实实现（失败时可能没有对应账号，用 `userId` 会丢失「有人试图猜账号」这一信息） |
| **登录失败时 `operatorId` 为 `null`** | `actorType = ANONYMOUS`（尚未登录），这是正常情况，不是缺陷 |
| **登录失败时 `tenantId` 可能为 `0`** | 租户上下文无法解析（`02-domain-model.md` §5.1）→ 归并为平台级，**只有平台方能看到** |

> **最后一条是本接口最容易设计歪的地方**：若把「租户解析失败的登录失败」当成租户级记录，
> 租户管理员就能看到「有人在用我租户的名字尝试登录」——看似有用，
> 但也意味着**任何未认证的请求都能在任意租户的审计页里写入记录**（拒绝服务 + 噪声注入）。
> 归并为平台级后，这类记录只有平台方可见，租户侧的登录失败审计仍由
> 「租户解析成功、密码错误」的路径提供（那一条 `tenantId` 是有效的）。

### 4.2 高危操作

固定 `highRisk = true`。

- 界面上对 `result = DENIED` 的高危操作**单独标注**：
  「尝试执行但被拒绝」与「执行成功」是完全不同的安全信号（`02-domain-model.md` §4）
- 该视角是 §15「高危操作必须二次确认」的**核验入口**：
  安全人员用它检查「有没有高危动作没走二次确认」

### 4.3 权限拒绝

固定 `result = DENIED`。

**这一视角的数据只来自 `PermissionDeniedEvent` 订阅**（`01-module-design.md` §4.4），
因为权限拒绝发生在拦截器，没有命令服务调用点。

---

## 5. 平台级审计（跨租户，**独立接口**）

```
GET /api/v1/audit/platform/logs
```

| 参数 | 必填 | 说明 |
|---|---|---|
| `from` / `to` | 是 | 同 §2 |
| `tenantId` | 否 | **仅本接口接受**：`null` = 全部（含平台级 `0`）；`0` = 只看平台级 |
| 其余 | 否 | 同 §2 |

**为什么这一个接口接受 `tenantId`**：平台方本来就有权看所有租户，
这里的 `tenantId` 是**缩小范围**的过滤器，不是**越权**的开关。
它受 `audit:platform:view` 保护（仅 `PLATFORM_ADMIN` 持有），
且**每次调用自身产生一条审计记录**——平台方看谁的审计，这件事本身要被记录。

> **不做「让租户管理员通过参数看别人」的折中方案**：一旦现有接口接受 `tenantId`，
> 权限校验就必须在每个查询里判断「这个 tenantId 是不是他自己的」，
> 而这个判断只要漏一处就是跨租户泄露。**用两个接口把「有权」与「无权」分开**，
> 比在一个接口里靠条件分支区分要安全得多。

### 5.1 平台级与租户级的可见范围

| 记录归属 | 租户管理员（`audit:log:view`） | 平台管理员（`audit:platform:view`） |
|---|---|---|
| `tenant_id = 7` | ✅ 仅自己租户 | ✅ |
| `tenant_id = 0`（平台级） | ❌ **看不到** | ✅ |
| `tenant_id = 8`（其它租户） | ❌ | ✅（经本接口） |

---


### 5.2 三个视角接口只接受时间范围（实现修正）

`/login-logs`、`/high-risk-logs`、`/denied-logs` 的实现**只接受
`from` / `to` / `page` / `pageSize`**，不接受 §2 的维度筛选参数。

这是刻意的：这三个视角本身已经是一个固定过滤条件
（登录相关 / 高危 / 被拒），再叠加维度筛选的用途有限，
而多一组参数就多一处「传了但不生效」的困惑。
需要维度筛选的场景走 §2 的通用列表接口。


## 6. 统计

```
GET /api/v1/audit/statistics?from=&to=
```

响应：

```json
{
  "total": 128400,
  "highRisk": 37,
  "byResult": 512,
  "failed": 89,
  "topActions": [
    { "action": "iam.auth.login", "count": 8421 },
    { "action": "iam.auth.login.failed", "count": 156 }
  ],
  "topOperators": [
    { "operatorId": "42", "count": 1204 }
  ],
  "byResult": [
    { "result": "SUCCEEDED", "count": 127710 },
    { "result": "DENIED", "count": 512 },
    { "result": "FAILED", "count": 89 }
  ]
}
```

**`from` / `to` 必填且窗口上限更严（≤ 31 天）**：统计是聚合查询，比列表查询更重。
用更窄的窗口把代价控制在可预期范围内。

**`byOperator` 的数量上限为 20**（按 count 倒序取前 20）：
「操作最多的前 20 个人」是安全分析的实际需求；
返回全部操作人的聚合结果与列表查询没有区别，却更贵。

---

## 7. 导出

```
POST /api/v1/audit/export
```

请求（过滤条件与 §2 完全一致）：

```json
{
  "from": "2026-08-01T00:00:00Z",
  "to": "2026-08-31T23:59:59Z",
  "action": "iam.auth.login.failed",
  "confirmed": true
}
```

响应：`Content-Type: text/csv`，流式下载（不是 JSON 包装）。

| 项 | 规则 |
|---|---|
| 行数上限 | 100,000 行，超限返回 `AUDIT_EXPORT_ROW_LIMIT_EXCEEDED`（**已查证：项目未规定**；§62 的 10,000 行属 M17 数据库查询，不适用；建议另加字节上限 → 见 [10-open-questions.md](10-open-questions.md) Q6） |
| 二次确认 | `confirmed` 必填，否则 `AUDIT_EXPORT_NOT_CONFIRMED`（428） |
| 时间窗口 | ≤ 90 天（同列表查询） |
| 导出内容 | **已脱敏的 detail**（导出的不是原始文本，脱敏在落库时就完成了） |
| 审计留痕 | 每次导出**自身产生一条审计记录**，含导出的过滤条件与行数 |
| 敏感字段 | `clientIp` / `userAgent` **包含在导出中**——这是取证必需的 |

**为什么导出是响应体直出 CSV 而不是返回一个下载链接**：

| 方案 | 问题 |
|---|---|
| 返回下载链接（异步生成 + 存储） | 需要任务表 + 对象存储（M19 未交付）；且**下载链接本身就是数据外带通道**，链接一旦泄露，任何人可下载，而下载动作不再受权限校验 |
| **流式直出（本稿）** | 每次导出都经过完整的权限校验 + 二次确认 + 审计留痕；代价是长时间占用连接（受行数上限约束） |

**为什么导出要二次确认**：导出的数据里有**操作人、IP、User-Agent**——
这是一份完整的内部人员行为档案，可以离线分析。它比「看列表」的风险高一个量级，
因为看列表受在线权限约束，而导出文件可以无限复制。

---

## 8. 归档批次

```
GET  /api/v1/audit/archive-batches
GET  /api/v1/audit/archive-batches/{batchId}
POST /api/v1/audit/archive-batches
POST /api/v1/audit/archive-batches/{batchId}/verify
POST /api/v1/audit/archive-batches/{batchId}/detach
POST /api/v1/audit/archive-batches/{batchId}/purge?confirmed=true
```

创建请求：

```json
{ "partitionName": "audit_log_2026_03", "targetUri": "file:///archive/audit/", "confirmed": true }
```

| 规则 | 说明 |
|---|---|
| 分区名格式 | `^audit_log_\d{4}_\d{2}$`，否则 `AUDIT_ARCHIVE_PARTITION_INVALID` |
| 可归档判定 | 分区 `rangeEnd` 必须已超出在线保留期，否则 `AUDIT_ARCHIVE_NOT_ELIGIBLE` |
| 并发保护 | 同分区已有非终态批次 → `AUDIT_ARCHIVE_IN_PROGRESS`（库层部分唯一索引兜底） |
| **不允许跳步** | `PENDING → detach` 被拒 → `AUDIT_ARCHIVE_STATE_INVALID` |
| 权限 | `audit:archive:manage`（仅平台方） |
| 每一步留痕 | 状态推进写 `audit_archive_batch` + 产生审计记录 |

**`targetUri` 由调用方给出而不是服务端拼**：归档目标（本地路径 / 将来的对象存储桶）
是**部署环境相关**的，写死在代码里会让「测试环境归档到生产目录」这种事变成可能。

**第一阶段 `file://` 前缀**：M19 Storage 未交付（`01-module-design.md` §11）。
服务端**必须校验 URI 的路径在允许的归档根目录内**（配置 `nexora.audit.archive-root`），
否则这是一个**任意文件写入漏洞**——调用方可以把审计导到任意路径。

---



### 8.1 创建批次时即完成导出（实现修正）

`POST /archive-batches` 的实现**在创建批次的同时就执行导出**，
因此 `PENDING` 是**瞬时状态**，正常情况下调用方看不到它。

这意味着：
- 创建的响应里 `status` 通常已是 `EXPORTED`，`rowCount` 与 `checksum` 已填充
- 紧接着调 `verify` 是合法的（`EXPORTED → VERIFIED`）
- **不会出现「创建后停在 PENDING 等人工触发导出」的流程**——
  导出是本地文件操作，没有需要人工介入的理由

`PENDING` 仍然保留在状态机里，用于「导出进行中」与「导出失败」的区分
（失败会转 `FAILED` 并带 `failureReason`）。

## 9. 明确不提供的接口（**本模块的设计声明**）

| 不提供 | 原因 |
|---|---|
| `POST /api/v1/audit/logs` | 审计记录只能由 `AuditEventPublisher` 端口产生，没有对外的创建接口 |
| `PATCH / PUT /api/v1/audit/logs/{id}` | **审计不可修改** |
| `DELETE /api/v1/audit/logs/{id}` | **审计不可删除** |
| 批量删除 | 同上 |
| 清理任务接口 | 清理只能通过归档（分区 DDL），且由平台方按批次执行 |

> **这一节必须写进契约文档，而不是只在代码里「没实现」**：
> 契约的完整性包括「明确不做什么」。只在代码里省略，会被理解成「还没做」，
> 于是将来有人「补上」它——而这类接口一旦存在，不可变性就结束了。
> 界面上也要显式说明（`07-ui-pages.md` §4.4）。

---

## 10. 对外 Facade（非 HTTP）

定义在 `com.nexora.audit.api`：

```java
public interface AuditQueryFacade {

    /** 按窗口查询审计记录。window 内含 tenantId，不可缺省。 */
    List<AuditLogSnapshot> query(AuditQueryWindow window);

    /** 计数。 */
    long count(AuditQueryWindow window);

    /** 高危操作计数（供监控与告警）。 */
    long countHighRisk(long tenantId, Instant from, Instant to);
}
```

```java
public record AuditQueryWindow(long tenantId, Instant from, Instant to, int maxDays) {
    // 构造器校验：from/to 必填、from <= to、跨度 <= maxDays
}
```

```java
public record AuditLogSnapshot(
        long id,
        Instant occurredAt,
        long tenantId,
        String actorType,
        String operatorId,
        String action,
        String resourceType,
        String resourceId,
        String result,
        boolean highRisk,
        String detail,
        Instant createdAt) {
}
```

**约定**

| 约定 | 理由 |
|---|---|
| 仓储与 Facade 方法**必须显式带 `tenantId`**，不提供「不带 tenantId 查全部」的重载 | 否则调用方很容易写出「忘了带租户」的查询，表现为跨租户读到别人的审计 |
| `AuditQueryWindow` 的构造器**强制时间范围** | 让「忘了带时间」在构造期失败，而不是在数据库里全分区扫描 |
| 快照**不含 `clientIp` / `userAgent`** | 这两个字段敏感（人员行为档案）。**跨模块传递必须有明确需求**，需要时另开带权限的接口，而不是顺手放进快照 |
| 快照返回**脱敏后的 detail** | 与 HTTP 接口一致 |

**`AuditLogSnapshot` 刻意不含 IP 与 UA**：M12 监控需要的是「高危操作计数」，
M18 报表需要的是「按动作/结果的聚合」，都不需要 IP。
把 IP 放进所有跨模块快照，等于给每个模块开了一条读 IP 的路径，
而这条路径没有任何权限校验（Facade 调用不走 HTTP 拦截器）。

---

## 11. 接口与权限对照

| 接口 | 权限 |
|---|---|
| `GET /logs`、`GET /logs/{id}` | `audit:log:view` |
| `GET /login-logs`、`GET /denied-logs` | `audit:log:view` |
| `GET /high-risk-logs` | `audit:log:view` |
| `GET /statistics` | `audit:log:view` |
| `POST /export` | `audit:log:export`（**高危**，需二次确认） |
| `GET /platform/logs` | `audit:platform:view`（仅平台方） |
| `GET /archive-batches*` | `audit:archive:manage`（仅平台方） |
| `POST /archive-batches*` | `audit:archive:manage`（**高危**，需二次确认） |

---

## 12. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D51 | 审计接口是否接受客户端传 `tenantId` | **不接受**（一律取服务端上下文） | 接受（跨租户泄露操作人/IP/行为轨迹） |
| D52 | 详情接口是否要求 `occurredAt` | 要求（分区裁剪 + 租户归属确认） | 只按 id（扫全部分区） |
| D53 | 查询是否强制时间范围 | 强制，上限 90 天 | 不强制（分区表全扫，随分区数恶化） |
| D54 | 统计接口窗口是否更严 | 更严（≤ 31 天） | 与列表一致（聚合更贵） |
| D55 | 平台级审计是否用独立接口 | **独立接口**（`/platform/logs`） | 现有接口加 `tenantId` 参数（权限判断易漏） |
| D56 | 租户解析失败的登录失败归谁 | 平台级（`tenant_id = 0`，仅平台方可见） | 租户级（任何未认证请求都能往租户审计页写噪声） |
| D57 | 导出是流式直出还是返回链接 | 流式 CSV 直出（每次经权限 + 确认 + 留痕） | 返回下载链接（链接泄露即绕过权限，且依赖 M19） |
| D58 | 导出是否需要二次确认 | 需要（含操作人/IP/UA，可离线分析） | 不需要 |
| D59 | 导出上限 | 100,000 行（**已查证：项目未规定** → [10-open-questions.md](10-open-questions.md) Q6） | 无上限（打满内存） |
| D60 | `targetUri` 由谁给出 | 调用方给出 + 服务端校验在 `archive-root` 内 | 服务端拼接（环境相关配置硬编码） |
| D61 | 跨模块快照是否含 `clientIp` / `userAgent` | **不含**（Facade 调用不过拦截器，无权限校验） | 含（多一条无校验的读 IP 路径） |
| D62 | 是否提供审计的创建 / 修改 / 删除接口 | **都不提供**，并在契约中显式声明 | 提供（不可变性结束） |
| D63 | `action` 过滤是否支持模糊 | 只支持精确 + 前缀（`actionPrefix`） | 支持 LIKE 模糊（无法用索引） |
