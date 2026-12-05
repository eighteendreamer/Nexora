# Nexora_Database　M17　领域模型

> 承接 `00-scope.md`（D1–D13）与 `01-module-design.md`（D101–D113）。
> ⚠️ 本文的决策编号 D201+（三份文档各自独立编号）。

---

## 一、聚合清单（**2 个聚合 + 1 个日志式记录 + 1 族只读模型 + 1 个纯函数服务**）

| # | 模型 | 身份 | 落库 | 说明 |
|---|---|---|---|---|
| 1 | **`DatabaseConnection`** | 聚合根 | ✅ `infra.database_connection` | 「连哪儿、怎么连、连的口径」——引用 `credentialId` |
| 2 | **`DatabaseCredential`** | **独立聚合**（与连接 **1:1**） | ✅ `infra.database_credential` | 「用谁连」——轮换/替换有自己的生命周期（D202） |
| 3 | **`QueryHistoryEntry`** | **日志式记录**（不是聚合） | ✅ `infra.database_query_history` | **append-only**：没有更新路径 = 没有并发语义（D204） |
| 4 | 只读查询模型族 | 无身份、不落库 | ❌ | `DatabaseList` / `SchemaList` / `TableList` / `ColumnList` / `QueryOutcome`（§六） |
| 5 | `ReadOnlySqlValidator` | **纯函数**领域服务 | — | 无状态、无 IO；`01` D104 的落点 |

---

## 二、领域语言：三组容易混的词（`00` §5.3 的落点在类型上）

1. **「连接」vs「凭据」**：连接回答「**去哪儿**」（host/port/database/参数），凭据回答「**以谁的身份**」
   （username + 密码密文）。它们 1:1 但**不同表、不同端点、不同审计**——
   改了 host 不该动密码，轮换密码不该动 host。
2. **「库」的三层歧义**：本模块统一语汇：
   - **库（Database/Catalog）**：MySQL 的 database；PG 里则是连接时指定的 database（一个连接一个）；
   - **模式（Schema）**：PG 有、MySQL 没有（适配器回单层）；
   - **表 / 列**：两库同义。
   ⚠️ **执行 scope 的决定**（D203）：**执行与浏览都限定在"连接的默认库"内**（两库统一口径）——
   ⚠️ 但对 MySQL 这只是**界面纪律**：MySQL 单连接语法上可跨库（`SELECT * FROM other_db.t`），
   检查器拦不住也不该拦（它是合法 SELECT）——**真正的边界是只读账号的授权范围**（§九 登记）。
3. **「执行查询」vs「查询历史」vs「审计」**：执行=当下的动作；历史=产品的记录（含 SQL 原文，
   有 `database:connection:view` 就能看）；审计=M05 的合规记录（**不记原文**，`00` D10）。

---

## 三、`DatabaseConnection` 聚合

### 3.1 字段

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | long | 身份 |
| `tenantId` | long | `> 0` 的业务租户；查询必须按租户隔离 |
| `name` | `ConnectionName` 值对象 | 租户内唯一（库层 `uk`） |
| `kind` | `DatabaseKind` | `POSTGRESQL` / `MYSQL`——**创建后不可改**（D205） |
| `host` | `HostName` 值对象 | 形状校验（D206——注入面） |
| `port` | `PortNumber` 值对象 | 1–65535 |
| `database` | `DatabaseName?` | 可空：PG 空=连默认库；MySQL 空=不预选（v1 UI 要求填——见 D203） |
| `params` | `ConnectionParams` 值对象 | **白名单键**的 SSL 档位等（`01` D103） |
| `serverId` | `Long?` | 信息性引用（哪台机器上）——**归属由 application 层经 M10 校验**（组合外部判定，1.9） |
| `credentialId` | long | 引用凭据（1:1，NOT NULL——创建必须同事务先建凭据） |
| `status` | `ConnectionStatus` | `ENABLED` / `DISABLED` |
| `version` | long | 乐观锁（平台惯例） |
| 审计四件套 | `createdAt/By`、`updatedAt/By` | 与全平台同形 |
| `deletedAt` | `Instant?` | **软删**（照 M10 形状：`deleted_at` + 部分索引） |

### 3.2 不变式（全部在构造器或领域方法里强制——**逐条与库层 CHECK 对账在 `03`**）

| # | 不变式 | 判据来源 |
|---|---|---|
| 1 | `name` 非空、长度 2–64、字符集 `[A-Za-z0-9_-]` 与中文（照平台命名惯例） | 既有多模块惯例 |
| 2 | **`host` 禁含 `?` `/` 空白**（防「host 里夹 URL 参数」——`01` D103 的注入面），长度 ≤ 255 | E2 后新增的判据 |
| 3 | `port` ∈ 1–65535 | §27 的隐含 |
| 4 | `kind` ∈ 白名单两族（枚举本身即白名单） | D2 |
| 5 | `params` 键 ∈ 白名单（`sslmode`/`connectTimeout` 等），值形状逐键校验 | D103 |
| 6 | `database` 非空时：长度 ≤ 63、禁 `"` 与空白 | 防 SQL/URL 层面的歧义 |
| 7 | **凭据引用不可空**（没有凭据的连接没有意义）；凭据与连接租户一致（application 层） | D202 |
| 8 | 软删后：所有写行为拒；读行为 404（不可见） | M10 形状 |
| 9 | 连接、凭据和查询历史的 `tenantId > 0`；统一校验返回 `TENANT_REQUIRED` | V1700 正数 CHECK；创建入口在副作用前校验 |

### 3.3 行为

`rename` / `disable` / `enable` / `updateTarget`（host/port/database/params——**kind 不可改**，试改 → D205 的 400）/
`bindServer` / `unbindServer` / `softDelete`。每个写方法都 `version` 守卫（乐观锁）。

### 3.4 ⚠️ 状态机：`ENABLED ⇄ DISABLED` + 软删（终态）

| 当前 | 动作 | 结果 | 备注 |
|---|---|---|---|
| ENABLED | `disable` | DISABLED | 执行/测试端点对 DISABLED 连接 → 409（D208） |
| DISABLED | `enable` | ENABLED | — |
| ENABLED/DISABLED | `softDelete` | 软删（不可见） | 停用可恢复；删除=消失（仍可被历史的 FK 引用） |
| 软删 | 任何动作 | **404** | 防「删除后还能操作」的静默 |

**非法转换清单**（显式拒绝、有用例）：enable 一个已软删的连接；disable 一个已 DISABLED 的连接（**幂等还是 409？→ 幂等**：
重复 disable 返回当前态——它是幂等动作不是状态冲突；⚠️ 与"自转换"最易漏的教训对应（5.10），`09` 要有自转换用例）；
对 DISABLED 连接测试连接（**允许**——测试是诊断动作，409 只拦执行；这个「例外」是刻意的，写在这里划边界）。

### 3.5 删除语义（D201）

- **一律软删**（`deleted_at`，照 M10）——历史里的引用（`connectionId`）永远有效；
- 软删时**连带软删凭据**（1:1；同一事务，防「孤儿密文」）；
- 软删的连接对任何端点都不可见（404），**但历史列表仍显示其名（快照，§五）**。

---

## 四、`DatabaseCredential` 聚合

### 4.1 字段

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | long | 身份 |
| `tenantId` | long | — |
| `connectionId` | long | **UNIQUE**（1:1 由库层 UK 保证——不是"约定"） |
| `username` | `CredentialUsername` 值对象 | **明文列**（它不是秘密：界面/审计都要显示「用哪个账号连的」） |
| `encryptedSecret` | String | **密文**（Core `SecretCipher`；格式与 keyVersion 由 Core 定义） |
| `keyVersion` / `rotationNo` | — | 照 M10（轮换可追溯）；⚠️ **不做 `fingerprint`**——M10 的指纹是 SSH 公钥专用（密码凭据没有可比对的公开部分；`03` 的三表 DDL 已定稿无此列） |
| `version` | long | 乐观锁 |
| 审计四件套 | — | — |

### 4.2 不变式

1. `username` 长度 1–128、禁空白/`"`；
2. `encryptedSecret` 非空且**构造器只接受密文**——⚠️ **类型上不存在「明文密码」字段**
   （形状即防线：任何把它写进明文的地方编译不过）；
3. `connectionId` 不可改（1:1 绑定；换连接=新建凭据）。

### 4.3 行为

`replace`（更换 username/密码——密码经 Core 加密后才进构造器；`rotationNo+1`、`fingerprint` 重算）/
`softDelete`（只由连接软删连带触发——**不提供独立删除端点**）。

### 4.4 ⚠️ 明文只在两处存在

① 请求体的入参（瞬时）→ 立即 `SecretCipher.encrypt`；② `01` D107 的唯一解密点（执行连接那一瞬）。
不缓存、不打日志（错误码族里有专用的「凭据格式非法」码，其 message**不含任何值**）。

---

## 五、`QueryHistoryEntry`（日志式记录，**append-only**）

### 5.1 字段（**快照 + 引用并存**的取舍已定）

| 字段 | 说明 |
|---|---|
| `id` / `tenantId` | — |
| `connectionId` | 引用（软删后仍有效——可回看，不可点跳转） |
| `connectionNameSnapshot` | **快照**：历史是「当时的记录」，连接改名不改旧史 |
| `userId` / `usernameSnapshot` | 同上（操作者是快照——用户改名不影响旧史） |
| `databaseNameSnapshot` | 执行时的库名快照 |
| `sqlText` | SQL 原文（产品选择，`00` D9）；长度 ≤ `SqlText` 上限（64 KB） |
| `status` | `SUCCEEDED` / `TRUNCATED` / `TIMEOUT` / `REJECTED` / `FAILED`（5 态） |
| `violationRule` | 被拒时命中的规则号（`01` D104 的六个规则号）——`REJECTED` 之外为 null |
| `rowCount` / `elapsedMillis` | 成功族才有值；被拒 null |
| `createdAt` | — |

### 5.2 ⚠️ 为什么 `TRUNCATED` 是独立状态

截断不是错误（`00` D6），但**过滤价值**独立：「哪些查询会爆结果」是要看的信号——
把它混进 `SUCCEEDED` 就再也筛不出来。同理 `REJECTED` 独立（安全信号，`01` D101）。

### 5.3 仓储形状（**无修改路径**）

`append(entry)` / `listByTenant(分页过滤)` / `deleteBefore(cutoff)`（仅 Housekeeping 用）。
**架构测试**（`09`）：该仓储接口**不存在** update/delete-by-id 方法（照 M05 的「仓储不得有 update/delete」先例）。

---

## 六、只读查询模型族（**统一层级模型**，不落库）

### 6.1 层级与 scope（D203）

```text
连接的默认库（execution scope）
 ├── Database（MySQL：目录列表 · PG：仅回默认库一项）
 ├── Schema（PG 有意义 · MySQL 单层 null）
 ├── Table / View（带 keyword 过滤 + 上限 + truncated 标志）
 └── Column（名 + 类型名 + ColumnKind）
```

### 6.2 `QueryOutcome`（执行结果，跨模块快照同形——`api` 复用）

```text
QueryOutcome(columns: List<ColumnMeta>, rows: List<String[]>, rowCount, truncated, elapsedMillis)
ColumnMeta(name, typeName, kind: ColumnKind)
ColumnKind = NUMBER | TEXT | DATETIME | BOOLEAN | BINARY | OTHER
```

### 6.3 列值规则（**string 化的边界，逐条登记**）

| 输入类型 | 输出 | 理由 |
|---|---|---|
| 普通值 | `ResultSet.getString`（驱动负责格式化；null 保 null） | 统一信封、避免平台侧类型系统 |
| 二进制（bytea/blob） | `"[binary N bytes]"` 占位 | 防把图片塞进 JSON（20MB 帽也怕它先到） |
| 时区 | 字符串保留驱动原样 | ⚠️ 登记：不做时区归一（`09` 有边界用例） |
| 高精度数 | 字符串原样（**不**转 double） | 精度不丢——string 化的好处 |

### 6.4 `ColumnKind` 映射（v1 粗粒度，`03` 附完整映射表）

按 JDBC `Types`：`NUMERIC/DECIMAL/INTEGER/BIGINT/FLOAT/DOUBLE… → NUMBER`；
`CHAR/VARCHAR/TEXT… → TEXT`；`DATE/TIME/TIMESTAMP… → DATETIME`；`BOOLEAN/BIT(1) → BOOLEAN`；
`BINARY/VARBINARY/BLOB → BINARY`；其余 `OTHER`。

---

## 七、错误码族（D207；HTTP 码在 `04` 定稿；⚠️ 逐条问过「调用方拿到它会往哪个方向查」）

| # | 码 | 场景 | 方向 |
|---|---|---|---|
| 1 | `DATABASE_CONNECTION_NOT_FOUND` | 连接不存在/软删/跨租户（一律 404，不泄露存在性） | 换连接 |
| 2 | `DATABASE_CONNECTION_NAME_DUPLICATE` | 租户内重名 | 改名 |
| 3 | `DATABASE_CONNECTION_DISABLED` | 对停用连接执行/测试（测试见 3.4 例外） | 启用 |
| 4 | `DATABASE_CONNECTION_KIND_IMMUTABLE` | PATCH 改 kind（照 M12 的「类型不可变」先例） | 新建 |
| 5 | `DATABASE_CONNECTION_TARGET_INVALID` | host/port/database/params 形状非法（message 说明哪个字段） | 改字段 |
| 6 | `DATABASE_CREDENTIAL_REQUIRED` | 新建连接未带凭据 | 补凭据 |
| 7 | `DATABASE_CREDENTIAL_INVALID` | username/密码形状非法（**不回显值**） | 改凭据 |
| 8 | `DATABASE_SERVER_NOT_FOUND` | serverId 不属于本租户 | 换服务器 |
| 9 | `DATABASE_SQL_NOT_ALLOWED` | 检查器拒（message 带规则号与原因） | 改 SQL |
| 10 | `DATABASE_SQL_TOO_LARGE` | SQL 超 64 KB | 缩短 |
| 11 | `DATABASE_AUTH_FAILED` | 目标库拒绝凭据 | 查凭据 |
| 12 | `DATABASE_CONNECT_FAILED` | 网络不通/库不存在/超时连不上 | 查网络/库名 |
| 13 | `DATABASE_METADATA_FAILED` | 元数据读取失败（浏览页） | 查连接 |
| 14 | `DATABASE_QUERY_TIMEOUT` | 执行超时（504） | 加条件/调限额 |
| 15 | `DATABASE_QUERY_FAILED` | 目标库报错（**目标库原文进 message**——它是诊断信息不是秘密） | 看原文 |
| 16 | `DATABASE_VERSION_CONFLICT` | 乐观锁 | 重读重试 |

⚠️ 数一下：**恰好 16 个**——`09` 写「恰好是那 16 个」守卫。测试连接（`/test`）**不产生错误码**：
它的失败是**结论信封**（200 + ok=false + 分类原因），不是 HTTP 错误（照 `01` D106）。

---

## 八、配置键（`DatabaseSettings`，键集中在 `DatabaseConfigKeys`——照 M12/M13）

| 键 | 缺省 | 用途 |
|---|---|---|
| `nexora.database.query.max-rows` | 10000 | 行数帽（§62） |
| `nexora.database.query.timeout-seconds` | 10 | 超时（§62） |
| `nexora.database.query.max-result-mb` | 20 | 结果字节帽（§62） |
| `nexora.database.history.retention-days` | 30 | 历史保留（D109；`00` 拍板项 4） |

⚠️ 非法值 → 夹回缺省 + WARN；M04 不可用 → 缺省 + WARN（查询绝不因此失败）——照 M12/M13 纪律。

---

## 九、⚠️ 已知边界与登记（如实，不冒充已覆盖）

| # | 事项 | 说明 |
|---|---|---|
| 1 | **MySQL 跨库语法**：单连接可读默认库之外的表 | scope 是**界面纪律**不是技术边界；真边界=只读账号的授权范围（部署建议：按单库授权） |
| 2 | **函数副作用**（`pg_read_file`/`dblink`…） | 检查器放行（D104 边界）；账号兜底；不承诺函数级过滤 |
| 3 | `EXPLAIN ANALYZE` 对内层 SELECT **会真执行** | 允许（它本就是只读）；内层 DML 由检查器拒（E1） |
| 4 | 列值 string 化 | 二进制占位、时区不归一、精度不丢——三条规则见 6.3；跨库类型名原样展示（不翻译） |
| 5 | **平台自身库可被配置为连接** | 无运行时禁连校验（`00` §5.3-2 的论证：假防线比没有更糟）；文档警示 |
| 6 | IPv6 / 非常见 host 形状 | 值对象用例覆盖（`[::1]`/`::1`/域名/IDN 待测——`09`） |
| 7 | 时区/字符集会话设置 | v1 不动（驱动默认 UTF-8；登记） |
| 8 | 「已截断」的行数 | `rowCount` 是**返回的**行数；是否恰好=帽值即被截断（多取一行即知——实现细节 `01` D105） |
| 9 | 软删连接的凭据 | 连带软删（3.5）；**不做物理清洗**（密文留档——审计可回看；登记） |
