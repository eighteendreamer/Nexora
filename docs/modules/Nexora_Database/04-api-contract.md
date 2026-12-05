# Nexora_Database　M17　API 契约

> 承接 `00-scope.md`（D1–D13）、`01-module-design.md`（D101–D113）、`02-domain-model.md`（D201–D207）、
> `03-database-design.md`（D301+）。依据：实施文档 §27（业务）、§62（查询限制）、§44/§45（API 通用约定）、§34（页面）。
> ⚠️ 本文的决策编号 D401+。

---

## 一、通用约定（与 M12/M13 **同源**，只在有差异处注明）

| 项 | 约定 |
|---|---|
| 前缀 | **`/api/v1/database`**（统一前缀） |
| 信封 | `Result<T>`（平台统一，**不另造**） |
| 分页 | `PageResult<T>`（连接列表 / 历史列表）——⚠️ **元数据列表不用它**（树形懒加载，见 §3.4；**结果集也不用**——行是数据不是「记录」） |
| 租户 | 从**服务端上下文**取（前端永不传 tenantId——平台铁律）；创建连接要求正数业务租户，平台上下文 0 返回 **400 `TENANT_REQUIRED`**，在分配主键、加密、写库前拒绝；读列表仍可返回空集 |
| 鉴权 | `@RequiresPermission`（v1 三个权限点，`00` D12） |
| 高危 | **连接/凭据的写操作** → `CommandSupport.requireConfirmed`（缺 `confirmed` → **428**）；⚠️ **执行查询不要**（见 §2.4 的判据） |
| 乐观锁 | 走 `version`；冲突 → **409 `DATABASE_VERSION_CONFLICT`** |
| 时间 | 一律 **ISO-8601 带偏移**（`2026-10-13T02:40:00+08:00`） |
| ⭐ **凭据字段写-only** | 请求可带 `username/password`；**任何响应都不含密码（含密文）**——DTO 里根本没有那个字段（`01` D113：形状即防线） |
| ⭐ **五类用户可见的区别**（不得合并） | ① 检查器拒 → **400 + 规则号**；② 连接/认证/执行失败 → **502** + 分类码；③ 超时 → **504**；④ **截断 → 200 的状态位**（不是错误）；⑤ 测试连接 → **200 结论信封**（§3.5） |
| ⭐ **错误方向的判据**（对每一条问「往哪个方向查」） | 「**配置/输入写错了**」→ 4xx（改配置）；「**世界的当前状态**」（目标库不可达/拒绝凭据）→ 502（查环境）；「**等太久了**」→ 504（改查询） |
| ⭐ **`serverName` 服务端补齐** | 连接列表的 `serverName` 由服务端经 M10 `ServerQueryFacade` 批量补（**前端不跨模块调 M10**——照 M13 `sourceName` 的手法）；M10 不可用 → `serverName=null`（降级，`01` D111） |

---

## 二、端点清单（**12 条**）

### 2.1 连接（**5 条**）

| # | 方法 | 路径 | 权限点 | 高危 | 说明 |
|---|---|---|---|---|---|
| 1 | `GET` | `/database/connections` | `database:connection:view` | | 列表（含 `credential.username`（**只显示账号名**）、`serverName`、`status`） |
| 2 | `POST` | `/database/connections` | `database:connection:manage` | **是** | 新建（**body 必带凭据**：`username`+`password`——同事务建两行，`03` §三） |
| 3 | `PATCH` | `/database/connections/{id}` | `database:connection:manage` | **是** | 修改（含 `status` 启停；**`kind` 不可改**；凭据字段**成对**可选——见 §3.3） |
| 4 | `DELETE` | `/database/connections/{id}` | `database:connection:manage` | **是** | **软删**（连带软删凭据；历史保留快照——`02` §3.5） |
| 5 | `POST` | `/database/connections/{id}/test` | `database:connection:view` | | **测试连接**（⚠️ 恒 200 的**结论信封**；**DISABLED 连接也允许测**——`02` §3.4 的刻意例外） |

⚠️ **没有「按 id 单条 GET」**：编辑弹窗从**列表行**取（与 M12/M13 同一取舍——登记；
列表行因此必须带**全部非敏感字段**，含 `params` 与 `version`）。

### 2.2 元数据（**4 条**——树形懒加载的每一层一次调用）

| # | 方法 | 路径 | 权限点 | 说明 |
|---|---|---|---|---|
| 6 | `GET` | `/database/connections/{id}/databases` | `database:connection:view` | 库/目录列表（MySQL=目录，PG=仅回连接默认库一项——`02` §6.1） |
| 7 | `GET` | `/database/connections/{id}/schemas?database=` | `database:connection:view` | schema 列表（PG 有意义；MySQL 单层） |
| 8 | `GET` | `/database/connections/{id}/tables?database=&schema=&keyword=&limit=` | `database:connection:view` | 表/视图列表（⚠️ **keyword + limit + `truncated`**——大库上万张表） |
| 9 | `GET` | `/database/connections/{id}/columns?database=&schema=&table=` | `database:connection:view` | 列列表（名 + 类型名 + `kind`） |

⚠️ 四层各自的失败 → **502 `DATABASE_METADATA_FAILED`**（目标库是**用户配置的资源**，不是平台基础设施——
不做 200 降级；判据见 §一 的「错误方向」行）。

### 2.3 查询（**2 条**）

| # | 方法 | 路径 | 权限点 | 高危 | 说明 |
|---|---|---|---|---|---|
| 10 | `POST` | `/database/query` | `database:query:execute` | **是**（审计口径） | 执行一条只读 SQL（⚠️ **不要 `confirmed`**——见 §2.4） |
| 11 | `GET` | `/database/limits` | `database:connection:view` | | 只读的有效上限（前端**不硬编码**）：`{ maxRows, timeoutSeconds, maxResultMb, historyRetentionDays }`——照 M13 端点 9 的手法 |

### 2.4 ⚠️ 执行查询为什么**不要** `confirmed`（三层判据）

| 判据 | 说明 |
|---|---|
| 对**已经确认过的配置**的重复动作 | 连接创建时已二次确认过「平台拿什么凭据连哪儿」（`Connection + Credential` 的写操作要 `confirmed`）；查询是**对该配置的高频使用**——照 M13 `collect` 对已确认源的判据 |
| 动作**可逆/只读** | 查询不改变任何状态（会话只读 + 检查器 + 只读账号三层保证——`00` D3） |
| 治理在**别的机制**里 | 权限点（`database:query:execute`）+ 审计（每次执行一条，`01` D110）+ 限额（§62）——不靠二次确认 |

⚠️ 如实登记：`query:execute` 在权限目录里仍标 **highRisk=true**（审计与警示口径——§15 命中）；
「highRisk 标记」与「端点要 confirmed」在本模块**刻意解耦**（M13 的先例：`collect` 也是 highRisk 权限面下的免确认端点）。

### 2.5 历史（**1 条**）

| # | 方法 | 路径 | 权限点 | 说明 |
|---|---|---|---|---|
| 12 | `GET` | `/database/history?connectionId=&status=&from=&to=&page=&pageSize=` | `database:connection:view` | 分页列表（含 SQL 原文——`00` D9 的产品选择；`status` 五态过滤） |

---

## 三、请求与响应形状（关键端点）

### 3.1 `GET /database/connections`

```json
{
  "records": [
    {
      "id": 7, "name": "主库", "kind": "POSTGRESQL",
      "host": "db.example.com", "port": 5432, "databaseName": "shop",
      "params": { "sslmode": "require" },
      "serverId": 11, "serverName": "web-01",
      "credential": { "username": "nexora_ro", "rotationNo": 1 },
      "status": "ENABLED", "version": 3,
      "createdAt": "2026-10-13T01:00:00+08:00", "updatedAt": "2026-10-13T02:00:00+08:00"
    }
  ],
  "page": 1, "pageSize": 20, "total": 1
}
```

⚠️ `credential` 子对象**只有** `username` + `rotationNo`（无指纹列——`03` §2.2 已定稿无 `fingerprint`）。

### 3.2 `POST /database/connections`

```json
{
  "name": "报表库", "kind": "MYSQL", "host": "mysql.example.com", "port": 3306,
  "databaseName": "report", "params": { },
  "serverId": null,
  "username": "rpt_ro", "password": "••••••",
  "confirmed": true
}
```

响应 = 单条连接读模型（同 §3.1 的行形状）。错误：`DATABASE_CREDENTIAL_REQUIRED`（缺凭据）、
`DATABASE_CONNECTION_NAME_DUPLICATE`、`DATABASE_CONNECTION_TARGET_INVALID`（message 说明**哪个字段**）、
`DATABASE_SERVER_NOT_FOUND`。

### 3.3 `PATCH /database/connections/{id}` —— ⚠️ 凭据字段的「成对」规则

```json
{ "name": "主库-新", "status": "DISABLED", "version": 3, "confirmed": true }
```

- 普通字段：**缺省 = 不修改**（平台 PATCH 惯例，`MEMORY.md` 2.14）；
- 凭据字段：**`username` 与 `password` 要么都给、要么都不给**——只给其一 → **400 `DATABASE_CREDENTIAL_INVALID`**
  （半对更新会产生「账号换了密码没换」这种**不报错的错**——形状上拒绝）；
- 成对给 = **替换凭据**（`rotationNo+1`；`02` §4.3）；
- `kind` 出现在 body → **400 `DATABASE_CONNECTION_KIND_IMMUTABLE`**（照 M12「类型不可变」先例：显式拒绝，不是静默忽略）；
- 对 `DISABLED` 连接改配置 **允许**（停用不冻结编辑）；对软删连接 → 404。

### 3.4 元数据四层 —— 统一「节点」形状 + 表层的 `truncated`

```json
// GET .../databases                       // GET .../schemas?database=shop
{ "databases": [ { "name": "shop" } ] }    { "schemas": [ { "name": "public" } ] }

// GET .../tables?database=shop&schema=public&keyword=order&limit=200
{ "tables": [ { "name": "orders", "type": "TABLE" } ], "truncated": false }

// GET .../columns?...&table=orders
{ "columns": [ { "name": "id", "typeName": "int8", "kind": "NUMBER",
                 "nullable": false } ] }
```

⚠️ 表层没有 `total`（**数总量本身就可能很贵**——`truncated=true` 即「还有，收窄关键词」）。

### 3.5 `POST /database/connections/{id}/test` —— ⭐ **恒 200 的结论信封**

```json
{
  "ok": false,
  "kind": "AUTH_FAILED",
  "message": "目标库拒绝该凭据（postgresql）：FATAL: password authentication failed for user \"nexora_ro\"",
  "serverVersion": null,
  "accountReadOnly": null,
  "elapsedMillis": 152
}
```

| `kind` | 含义 | `accountReadOnly` |
|---|---|---|
| `CONNECTED` | 连通 | `true` / `false` / `null`（探不出）——见下 |
| `HOST_UNREACHABLE` | 网络不通/端口拒绝 | — |
| `AUTH_FAILED` | 认证失败 | — |
| `DATABASE_NOT_FOUND` | 库不存在 | — |
| `TLS_FAILED` | SSL 档位与服务器不匹配 | — |
| `TIMEOUT` | 连接超时 | — |

- ⚠️ **`accountReadOnly` 的探测是只读的**（`01` D106：**不做写探测**——PG 查
  `has_table_privilege(current_user,…)` 类、MySQL 查 `SHOW GRANTS`；探不出=null，**不猜**）；
- ⚠️ 测试**不执行任何用户 SQL**、不进历史（它是诊断，不是查询）；
- ⚠️ 结果**不进审计**的 highRisk 轨（只读诊断）；失败详情给**可操作的下一步**（前端文案 `07`）。

### 3.6 `POST /database/query` —— ⭐ 本模块最核心的端点

请求：

```json
{ "connectionId": 7, "sql": "SELECT id, name FROM demo_user WHERE id > 100 ORDER BY id" }
```

响应（成功 / 截断——**同一个 200**）：

```json
{
  "status": "SUCCEEDED",
  "columns": [ { "name": "id", "typeName": "int4", "kind": "NUMBER" },
               { "name": "name", "typeName": "text", "kind": "TEXT" } ],
  "rows": [ [ "101", "alice" ], [ "102", "bob" ] ],
  "rowCount": 2,
  "elapsedMillis": 12,
  "historyId": 556
}
```

- `status ∈ {SUCCEEDED, TRUNCATED}`（**截断不是错误**——`00` D6；`rowCount` 是**返回的**行数）；
- `rows` 是 **string 化的二维数组**（列值规则 `02` §6.3：二进制→占位、精度不丢、null 保 null）；
- `historyId` 供前端「这次执行 ⇒ 历史行」跳转（成功与失败**都有**历史——失败时通过 `GET /history` 找）；
- 错误路径：`DATABASE_SQL_NOT_ALLOWED`（**400**，message 带规则号与一句人话）、`DATABASE_SQL_TOO_LARGE`（400）、
  `DATABASE_CONNECTION_NOT_FOUND`（404）、`DATABASE_CONNECTION_DISABLED`（409）、
  `DATABASE_AUTH_FAILED` / `DATABASE_CONNECT_FAILED`（**502**）、`DATABASE_QUERY_FAILED`（**502**，message 含目标库原文）、
  `DATABASE_QUERY_TIMEOUT`（**504**）。
- ⚠️ 被拒/超时/失败**同样落历史**（`01` D101）与审计（被拒= `database.query.rejected`）。

### 3.7 `GET /database/history`

```json
{
  "records": [
    { "id": 556, "connectionId": 7, "connectionName": "主库",
      "userId": 9, "username": "alice", "databaseName": "shop",
      "sqlText": "SELECT id, name FROM demo_user WHERE id > 100",
      "status": "SUCCEEDED", "violationRule": null,
      "rowCount": 2, "elapsedMillis": 12,
      "createdAt": "2026-10-13T02:40:11+08:00" }
  ],
  "page": 1, "pageSize": 20, "total": 41
}
```

⚠️ `sqlText` **完整返回**（产品选择）；`REJECTED` 行的 `violationRule` 必非空、计数列必空——
库层双向约束（`03` §2.3）保证「读到的形状」与「写入的形状」一致。

---

## 四、错误码清单（`DatabaseErrorCode`，**恰好 16 个**——`09` 配「恰好」守卫）

| # | 码 | HTTP | 场景 | 前端该引导的方向 |
|---|---|---|---|---|
| 1 | `DATABASE_CONNECTION_NOT_FOUND` | **404** | 不存在/软删/跨租户（一律 404，不泄露存在性） | 刷新列表 |
| 2 | `DATABASE_CONNECTION_NAME_DUPLICATE` | **409** | 租户内重名 | 改名 |
| 3 | `DATABASE_CONNECTION_DISABLED` | **409** | 对停用连接执行（测试除外） | 先启用 |
| 4 | `DATABASE_CONNECTION_KIND_IMMUTABLE` | **400** | PATCH 里出现 `kind` | 新建连接 |
| 5 | `DATABASE_CONNECTION_TARGET_INVALID` | **400** | host/port/databaseName/params 形状非法（message 指名） | 改字段 |
| 6 | `DATABASE_CREDENTIAL_REQUIRED` | **400** | 新建未带凭据 | 补凭据 |
| 7 | `DATABASE_CREDENTIAL_INVALID` | **400** | username/password 形状非法 或 **只给其一** | 成对提供 |
| 8 | `DATABASE_SERVER_NOT_FOUND` | **404** | serverId 不属于本租户 | 换服务器 |
| 9 | `DATABASE_SQL_NOT_ALLOWED` | **400** | 检查器拒（message 带规则号 R1–R6） | 改 SQL |
| 10 | `DATABASE_SQL_TOO_LARGE` | **400** | SQL 超 64 KB | 缩短 |
| 11 | `DATABASE_AUTH_FAILED` | **502** | 目标库拒绝凭据 | 查凭据（→ 编辑连接） |
| 12 | `DATABASE_CONNECT_FAILED` | **502** | 网络不通/库不存在/建连超时 | 查网络与库名 |
| 13 | `DATABASE_METADATA_FAILED` | **502** | 元数据读取失败（四层浏览） | 用「测试连接」定位 |
| 14 | `DATABASE_QUERY_TIMEOUT` | **504** | 执行超时（§62 的 timeout） | 加条件/收窄 |
| 15 | `DATABASE_QUERY_FAILED` | **502** | 目标库执行报错（**原文进 message**——诊断信息不是秘密） | 看原文 |
| 16 | `DATABASE_VERSION_CONFLICT` | **409** | 乐观锁 | 重读重试 |

### 4.1 ⚠️ 不做成错误码的四件事（容易想当然）

| 事 | 为什么不是错误码 |
|---|---|
| **结果被截断** | 它是**成功的一种**（`status=TRUNCATED`）——「限制」不是「禁令」（§62 原文） |
| **测试连接失败** | 测试**正是为了知道这个**——200 结论信封（§3.5；照 M13 `collect` 的判据） |
| **`accountReadOnly=false`** | 它是**提示**不是错误（部署建议：只读账号——`01` §3.4）；`07` 里是一句建议文案 |
| **表列表 `truncated=true`** | 同「截断」判据——列表状态位 |

---

## 五、与前端页面的对应（`00` D13 的 4 页）

| 页 | 用到的端点 |
|---|---|
| Database Connections（`/database`） | 1 / 2 / 3 / 4 / 5 |
| Schema（`/database/schema`） | 1 / 6 / 7 / 8 / 9 |
| Query（`/database/query`） | 1（连接选择器）/ 10 / 11 |
| Query History（`/database/history`） | 12（+「回填」跳 Query 页） |

---

## 六、与 M12/M13 契约的对照（复用哪些、刻意不同哪些）

| 维度 | 复用（同源） | 刻意不同 |
|---|---|---|
| 信封/分页/时间/租户 | ✅ 全部 | — |
| 「结果不是错误」 | ✅ 同判据 | 载体不同：M13 是 `collect`；本模块是 **`/test` 结论信封** |
| 降级矩阵 | ✅ M04/M10 判据 | **不做 200 降级**（元数据/查询失败=502——目标库是用户资源配置，不是平台基础设施；§一 的「错误方向」行） |
| `confirmed` 的适用 | ✅ 写操作要 | **执行查询不要**（§2.4 三层判据） |
| 单条 GET | ✅ 都不提供 | — |
| 元数据端点 | — | **本模块新增形状**（树形懒加载 + `truncated`）——M13 的 `limits` 端点同款「前端不硬编码」精神 |

---

## 七、下一步

`05-permission-matrix.md`：三个权限点的角色矩阵（`00` D12 定稿：**TENANT_MEMBER 恰好 0 个**）、
M03 四处注册的逐条清单（含「成员恰好 0 个」守卫的写法）、与端点的逐条对应（**每个权限点必须有端点落点**）。
