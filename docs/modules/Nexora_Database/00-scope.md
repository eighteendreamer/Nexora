# Nexora_Database　M17　范围与边界

> 承接实施文档 **§27**（业务与技术）、**§62**（数据库查询限制）、**§57**（Secrets）、
> **§36**（数据库总体分区）、**§34**（页面规划）、**§47**（开发顺序）、**§53/§54**（参考项目）。
> ⚠️ 本文是 M17 的**第一份设计文档**（9 份中的 `00`），其余 8 份以它为准。
> 环境事实（2026-10-13）：
> - `backend/modules/Nexora_Database` **只有骨架**（`pom.xml` + `package-info.java`），
>   已注册进 `backend/pom.xml`（模块 + 依赖管理）/ `Nexora_App/pom.xml` / `application.yml`
>   的 `database: {artifact: Nexora_Database, display-name: 数据库, order: 180}`；
> - `docs/modules/` 下**没有**本模块目录（本文起建立）；
> - 迁移号段 **V1700–V1799 空**（已核对全仓已用：V1xx–V2xxx 各模块自用，V1700 未被占用）；
> - **schema 归属已定**：`V1__init_schemas.sql` 第 18 行注释逐字写着
>   `'服务器、资源发现、数据库连接（M10、M11、M17）'` → 本模块表落 **`infra`**，
>   表名前缀 `database_`（与 `server_`（M10）/ `resource_`（M11）同族）。

---

## 一、上游原文**逐条归位**（不是概括）

### 1.1 §27 业务：原文 **8 项**

| # | §27 原文 | 归位 | 落点 / 说明 |
|---|---|---|---|
| 1 | **Connection** | ✅ 本模块**落库**：`infra.database_connection` | 连接 = 「在哪台库 + 用什么凭据 + 连什么参数」——见 D1/D7 |
| 2 | **Credential** | ✅ 本模块**落库**：`infra.database_credential`（1:1 连接） | 加密用 **Core `SecretCipher`**（§57 三类凭据之一 `database_credential`）——见 D7 |
| 3 | **Database** | ✅ **实时**（不落库）：连上目标库后列出库/目录 | 元数据来自目标库本身，**不存快照**（存快照=多一个会说谎的副本）——见 D8 |
| 4 | **Schema** | ✅ **实时**：JDBC `DatabaseMetaData.getSchemas()` | ✅ 实测（E2c）：PG 返回 `information_schema/pg_catalog/public`，MySQL 经 `getCatalogs()` —— 两库形状不同，适配器吸收 |
| 5 | **Table** | ✅ **实时**：`DatabaseMetaData.getTables()` | ✅ 实测：两库都可按 `%` 过滤、分页由适配器做 |
| 6 | **Column** | ✅ **实时**：`DatabaseMetaData.getColumns()` | ✅ 实测：含类型名（`text`/`VARCHAR(128)`）——列类型映到平台的「列类型标签」，**不做完整类型系统** |
| 7 | **Query** | ✅ **执行能力**（不落库）：POST 执行 → 结果信封 | 「Query」是**动作**不是实体：每次执行都过 §27 的安全链路；结果**不持久化**——见 D9 |
| 8 | **Query History** | ✅ **落库**：`infra.database_query_history` | 每次执行记一行（谁、哪条连接、什么库、SQL 原文、行数、耗时、状态）——见 D9 |

### 1.2 §27 第一阶段：白名单与禁令

```text
只允许：SELECT / WITH / EXPLAIN
禁止：  INSERT / UPDATE / DELETE / DROP / ALTER / TRUNCATE / CREATE / GRANT / REVOKE
```

| # | 归位 | 落点 |
|---|---|---|
| 1 | 白名单三条 = **解析器层的语句类型判定** | `ReadOnlySqlValidator`（JSqlParser 5.4）——见 D4；⚠️ **不是**字符串黑名单（E1 实测：字符串/注释里的关键字必须放行、可执行注释必须拒绝——见 §十） |
| 2 | 禁令九条 = **多层拦截** | 检查器（语句类）→ 会话只读（服务器拒）→ 只读账号（权限拒）——三层**逐条实测**过 9 条禁令中的代表（E2） |

### 1.3 §27 安全链路：**7 段逐段归位**

```text
SQL → SQL Parser → Permission → Read Only → Timeout → Limit → Execute
```

| # | 链路段 | 落点 | 实测依据（§十） |
|---|---|---|---|
| 1 | SQL Parser | **JSqlParser 5.4** + 本模块 `ReadOnlySqlValidator`（六条规则，见 D4） | E1：57 例矩阵，含 5 类绕过面 |
| 2 | Permission | `@RequiresPermission("database:query:execute")` + 门面层的租户/连接归属检查 | 照既有平台模式（`05` 定稿矩阵） |
| 3 | Read Only | ⚠️ **平台显式发会话只读语句**（PG：`SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY`；MySQL：`SET SESSION TRANSACTION READ ONLY`）**+ 只读账号（部署前提）** | ⚠️⚠️ E2 的**反面证据**：PG JDBC 的 `setReadOnly(true)` **一个字节都不发给服务器**（有写权限的账号在它之下 DELETE 照样成功）——**这就是本模块不把 JDBC `setReadOnly` 当防线的实证**——见 D3 |
| 4 | Timeout | 驱动 `setQueryTimeout`（统一）+ PG 补服务端 `SET statement_timeout`（双保险） | E2：PG 服务端超时 2003ms 拒 / 看门狗 cancel 1007ms 拒；MySQL 四种机制实测均能中止 |
| 5 | Limit | §62 三值 → **M04 配置键**（管理员可调） | 见 D6；行数帽 + 结果字节帽都在**流式读取循环**里执行（不改写用户 SQL） |
| 6 | Execute | JDBC（PG / MySQL 驱动白名单，见 D2）；**连接不池化**（v1） | E2：两库实连、元数据、超时全链路实测 |
| 7 | （审计） | ⚠️ §27 没写审计，但 **§15 把「数据库查询」列为审计动作** → 走 M05 审计端口（路径 1），**不记 SQL 原文**——见 D10 |

### 1.4 §62（数据库查询限制）：原文逐条

```text
默认：Max Rows = 10,000 / Timeout = 10s / Max Result Size = 20MB   管理员可调整
```

| # | 归位 | 落点 |
|---|---|---|
| 1 | 三个默认值 | `DatabaseSettings`（照 M12 `MonitorSettings` / M13 `LogSettings` 手法：M04 不可用 → 缺省 + WARN）——见 D6 |
| 2 | 「管理员可调整」 | 走 **M04 配置键**（平台默认 + 租户覆盖，照既有两级配置），**不做本模块自己的设置表** |

### 1.5 §34 页面：**本模块有段落** ✅（与 M13 的缺口不同）

§34「数据」段逐条核对（2026-10-13）：`Database Connections / Schema / Query / Query History / Dataset / Report / Dashboard`。
**前 4 项 = M17；后 3 项 = M18 Report**（`ROADMAP` §4.2 原文：「第四批 M18 Report，依赖 M17 Database」）。
→ 本模块按 4 页设计（D13），路由 `/database` 前缀；**不需要**回写 §34。

### 1.6 §54 参考项目：**本模块有条目** ✅（与 M13 的缺口不同）

§54 原文：Appsmith 用途含 `Database Query / Data Source / Dashboard / Internal Tool / Table / Chart`；
ToolJet 用途含 `Data Source / Query / Permission / Internal Tool`。逐个的「参考/不采用」结论见 `08`（§53 格式）。

### 1.7 §57（Secrets）：`database_credential` 的落点

§57 要求「统一 Secret Service 管理」。**已交付的先例**（M10 §3.1 决策 D1，逐条核过）：
`SecretCipher` 接口 + `AesGcmSecretCipher` 实现在 **`Nexora_Core`**（`com.nexora.core.security.secret`），
**bean 由 M10 的 `ModuleConfiguration` 声明**（其注释写明「**平台唯一的 SecretCipher bean**」）。
→ M17 **复用同一个 bean**（构造注入 Core 的接口，不新建实现）；⚠️ 登记这条**隐含依赖**：
「M10 若不在了，平台没有加密 bean」——它是 M10 设计稿里明写的平台级决定，本模块**照做并引用**，不改。

---

## 二、本模块的真实定位：**只读的数据库工作台**（执行在外，治理在内）

| | M10 Server | M13 Log | **M17 Database** |
|---|---|---|---|
| 目标 | 服务器 | 服务器上的日志 | **服务器上的数据库** |
| 「读到什么」 | 命令输出 | 日志行 | **表数据（业务数据本体）** |
| 通道 | SSH（M10 自持） | SSH 复合命令（M10 的 api） | **JDBC 直连**（D1） |
| 敏感度 | 命令 = 可执行 | 日志正文（可能含业务数据） | **数据 + 凭据 + 结构**——⚠️ **本平台目前敏感度最高的只读面** |
| 存储 | PG（`infra.server`） | Loki（平台不自建） | **PG（`infra.database_*`，仅 3 表）** |
| 执行者 | 用户/调度 | 调度（采集）+ 用户（查询） | **只有用户**（v1 无定时查询） |

⚠️ **一句话**：本模块是**受控只读的数据库客户端**——平台不建数仓、不做 ETL、不写目标库；
「安全链路」（§27 的 7 段）就是**产品本身**，其余都是工作量。

---

## 三、关键决策

### 3.1 D1　连接路径：**JDBC 直连（v1）**；SSH 隧道 = 第二阶段（登记）

- **直连**：平台进程 → `host:port` 的 JDBC。**先例**：M12 的 cAdvisor 抓取就是「平台直连目标机的端口」
  （当时的部署前提在本模块**同样成立且必须写明**：平台与目标库网络可达）；
- **SSH 隧道（经 M10 的服务器连接）**：参考项目里 Navicat/DBeaver/CloudBeaver 的一等公民能力——
  但 **M10 的传输层（Apache MINA sshd）目前没有端口转发能力**（已核实：`ServerTransport` 只有
  exec/shell/sftp 会话），加它=扩 M10 的传输面（第二阶段专项，登记）；
- v1 的「服务器」引用是**信息性**的：连接可挂到 M10 的某服务器（`server_id` 可空——
  「这台库在哪台机器上」，展示与排查用；**不参与连接建立**）。

### 3.2 D2　数据库家族与驱动：**PostgreSQL + MySQL**；驱动白名单两个

| 家族 | 驱动 | 版本 | 许可（一手来源核过） |
|---|---|---|---|
| PostgreSQL | `org.postgresql:postgresql` | **42.7.13**（平台已在用——`Nexora_Core/pom.xml`） | **BSD 式**（jar 内 `META-INF/LICENSE`：PostgreSQL Global Development Group，BSD 条款） |
| MySQL | `org.mariadb.jdbc:mariadb-java-client` | **3.5.10**（新增依赖） | **LGPL-2.1-or-later**（中央仓官方 pom `<licenses>` 字段） |

⚠️ **为什么不用 MySQL Connector/J**：中央仓官方 pom 的许可字段逐字是
「**The GNU General Public License, v2 with Universal FOSS Exception, v1.0**」——
FOSS 例外只覆盖开源项目，**闭源产品需要 Oracle 商业许可**（本项目是闭源 SaaS → 不采用）。
MariaDB Connector/J 是 LGPL（未修改、动态使用，可接受），且**兼容 MySQL 服务器**——
✅ **实测**：3.5.10 驱动连 **MySQL 8.0.45** 全流程通过（SELECT / 元数据 / 超时 / 会话只读）。
⚠️ MySQL 8 的 `caching_sha2_password` 在**明文连接**下需要 `allowPublicKeyRetrieval=true`
（实测否则连不上）——它进 URL 构造器的**受控参数白名单**，默认连接加密 `PREFERRED`（见 D7 的构造器纪律）。

### 3.3 D3　⚠️⚠️ 只读防线：**三层**，且**不把 JDBC `setReadOnly` 当防线**（实测推翻）

| 层 | 是什么 | 为什么可信 |
|---|---|---|
| ① 检查器 | `ReadOnlySqlValidator`（D4） | 语义级语句判定（E1 实测 57 例） |
| ② 会话只读 | **平台显式发** `SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY`（PG）/ `SET SESSION TRANSACTION READ ONLY`（MySQL） | 服务器**真的拒**：E2b 实测（写权限账号下）DELETE → `cannot execute DELETE in a read-only transaction`；DML-CTE → 拒；**nextval → 拒**；多语句 DROP → 拒 |
| ③ 只读账号 | 部署前提（文档化 + 连接测试时**探测并提示**，见下） | 最强的一道：E2 实测只读账号下 DELETE/DROP/OUTFILE 全被权限拒 |

⚠️⚠️ **实测推翻的假设**（写进本模块的第一条「教训」）：
- **PG JDBC `setReadOnly(true)` 不发任何语句给服务器**：设置前后 `default_transaction_read_only`
  都是 `off`；**有写权限的账号 + setReadOnly(true) 下 DELETE <u>真的执行了</u>**（E2 实测——这条也顺手删了实验表的数据，
  成为实验中最诚实的证据）；`CREATE TEMP TABLE` 同样成功。
- **MySQL 驱动反而会发**（`@@transaction_read_only` 变 1，写入被服务器拒 1792）——
  **两库行为相反**——所以平台的纪律是：**两个方言都显式发自己的 SET 语句**（不赌驱动行为）。
- 「连接测试」端点的输出将包含**探测结论**：「该账号是否具备写权限」（尝试发一条
  `SET TRANSACTION READ ONLY` 后的 `CREATE TEMP TABLE`-类探测？——**不做**：探测本身是写操作。
  改为**只读探测**：查 `has_table_privilege(current_user,...)`（PG）/ `SHOW GRANTS`（MySQL）
  判断是否只读账号，返回建议文案）。

### 3.4 D4　SQL 检查器：**JSqlParser 5.4** + 六条规则（E1 实测定型）

**选型对拍**（E1，同代码两版本跑）：4.9 vs **5.4**（中央仓 latest；LGPL-2.1，同族许可）：

| 差异点 | 4.9 | 5.4（**采用**） |
|---|---|---|
| `EXPLAIN (FORMAT JSON) SELECT` | ❌ 解析失败（UX 差：PG 的 JSON 计划是标准用法） | ✅ 支持 |
| `EXPLAIN DELETE`（内层 DML） | 解析失败（拒——**靠运气**） | 能解析 → **检查器语义化拒**（内层递归） |
| MySQL `#` 行注释 | 解析失败 | ✅ 支持 |
| 数据修改型 CTE（PG `WITH d AS (DELETE…) SELECT`） | 解析失败（拒——靠运气） | **能解析** → 必须靠特性位拦（见下） |
| 多语句 | `parse()` 报错（拒——靠运气） | ⚠️ **`parse()` 静默截断**（只取第一条！）→ 必须 `parseStatements` |

**六条规则**（`ReadOnlySqlValidator`，fail-closed；每一条都有 E1 用例）：

1. **原文预检**：含 `/*!` → 拒（MySQL 可执行注释：解析器当普通注释忽略，MySQL 却会执行其内容——
   实测 `SELECT 1 /*!50000 INTO OUTFILE…*/` 在 4.9/5.4 下都被当纯 SELECT；
   ⚠️ 代价：字符串字面量里出现 `/*!` 也会被拒——如实登记）；
2. **单语句**：`parseStatements(sql).size() == 1`（⚠️ **绝不用 `parse()`**——5.4 会静默截断多语句，
   这是升级后行为变化的**静默绕过**典型，钉死在规则与用例里）；
3. **顶层类型**：必须是 `Select`；`ExplainStatement` → 递归校验内层；**`Values` 显式拒**
   （它 `extends Select` 但不在 §27 白名单）；
4. **特性位（certain）**：命中 `MODIFIES_DATA / MODIFIES_SCHEMA / MODIFIES_SESSION /
   MODIFIES_TRANSACTION / OPAQUE` 任一 → 拒。
   ⚠️ **这一条是 DML-CTE 的主拦截**（5.4 把 CTE 内的 DML 传染到顶层 `getFeatures()`——实测）；
   `FOR UPDATE/FOR SHARE` 也在此被拦（`MODIFIES_TRANSACTION`）；
5. **显式项**（特性位盲区 + 双保险）：`getForClause()/getForMode()/getForUpdateTable()`、
   `SELECT INTO`（`getIntoTables/getIntoTempTable`）、**MySQL `INTO OUTFILE/DUMPFILE`**
   （`getMySqlSelectIntoClause()`——⚠️ **特性位不覆盖它**，实测）；
6. **WITH 项递归**（双保险）：逐个查 `getStatement()`/`getSelect()`。

**边界（如实登记，不冒充已覆盖）**：**函数调用放行**（`pg_sleep` / `nextval` / `dblink` / 未知函数——
特性位标 uncertain，不拒）。安全由兜底层负责：`pg_sleep` → 超时层；`nextval` → **会话只读真的拒**（E2b 实测）；
`pg_read_file` 等 → 只读账号的角色限制。**函数名级过滤不做**（黑名单永不完备——参考项目也不做）。

### 3.5 D5　多语句：**拒**（单语句，见 D4 规则 2）

§27 未表态。理由：结果信封只能表达一个结果集；多语句把「看了什么就执行了什么」撕成两半
（校验-执行 TOCTOU 的温床）。用户可依次执行。

### 3.6 D6　结果上限与超时：§62 → **M04 配置键**；执行机制实测定型

- 配置键（照 M13 `LogConfigKeys`）：
  `nexora.database.query.max-rows`（10000）/ `nexora.database.query.timeout-seconds`（10）/
  `nexora.database.query.max-result-mb`（20）/ `nexora.database.history.retention-days`（30）；
- **超时实现**（E2 实测定型）：统一 `Statement.setQueryTimeout(N)`（两库都实测能中止）+
  **PG 额外** `SET statement_timeout`（服务端拒：实测 2003ms 中止，错误为
  `canceling statement due to statement timeout`）+ **应用侧看门狗**（另一线程 `cancel()`，
  两库实测有效）作为代码路径里的统一兜底；
- **行数帽**：`Statement.setMaxRows(N)`（实测有效；⚠️ pgjdbc 未实现 `setLargeMaxRows`）+
  读取循环里的计数双保险；**不改写用户 SQL**（不注入 LIMIT——「校验了什么就执行什么」）；
- **字节帽**：流式读取时按列值估算累计，超 20MB → 截断 + 信封标 `truncated`（**不是错误**——
  §62 是「限制」不是「禁令」；文案说明「已截断，请加 WHERE / LIMIT」）；
- **连接不池化**（v1）：每查询新建连接 + 初始化包（会话只读 + 超时）——只读与超时**与连接同生共死**，
  池化会把「配置改了旧连接还带旧超时」变成新问题；第二阶段再评估（登记）。

### 3.7 D7　凭据模型：`database_credential`（1:1 连接）+ Core `SecretCipher`

- 表形状照 M10 `server_credential`（已核对实体字段）：`name / type / encrypted_secret /
  key_version / fingerprint / rotation_no / status / version / 审计四件套`；**username 单独列**
  （它不是秘密——查询/审计/界面都要显示「用哪个账号连的」），password 走密文列；
- 加密 = **Core `SecretCipher`（M10 声明的唯一 bean）**；轮换照 M10 的 `rotation_no` 手法；
- **界面永不回显**（§57）：编辑时留空 = 不修改；新建必须提供；
- **凭据解密只发生在执行连接的那一瞬**（不缓存、不打日志——§57 四条禁令逐条对）。
- URL 构造器纪律（**唯一的 URL 拼接处**）：结构化字段（host/port/database/参数白名单）→ 平台拼 URL；
  **绝不接受用户传整条 URL**（JDBC URL 参数注入面：PG 的 `options=`/MySQL 的
  `allowLoadLocalInfile` 一类——白名单只有 `sslmode`/`connectTimeout`/`allowPublicKeyRetrieval`
  等受控项，每项有默认与说明）。

### 3.8 D8　「实时 vs 落库」的分界：**结构与数据实时，配置与历史落库**

- 实时（**不落库**）：Database / Schema / Table / Column（`DatabaseMetaData`，E2c 双库实测）
  ——存快照 = 造一个**会说谎的副本**（DDL 变化后它悄悄过期）；
- 落库（**3 张表**）：`database_connection` / `database_credential` / `database_query_history`。

### 3.9 D9　Query History：落库含 SQL 原文；**结果集不落库**

- 每次执行记一行：连接、库、**SQL 原文**、行数、耗时、状态（成功/超时/被拒/失败）、操作者；
- 原文落库的理由：它是产品能力（回看与「重跑」——前端把原文**填回编辑器**，重跑=一次新执行）；
  历史行会**检查器再跑一遍**（重跑不是旁路）；
- **结果集不落库**（20MB×N 会把平台库变垃圾场；需要留存时用户自己导出——导出 v1 不做，登记）；
- 清理：`DatabaseHousekeepingTask`（本模块专用调度器，照 M10/M13 先例）按配置保留期删。

### 3.10 D10　审计：走 M05 端口（路径 1），**不记 SQL 原文**

- §15 把「数据库查询」列为审计动作 → `CommandSupport.audit(...)`（M10 同款手法），
  记「连接名 / 目标库 / 耗时 / 行数 / 状态」，**不记 SQL 原文**——
  判据与 §57「不写审计明文」同族：SQL 的字面量里可能有数据，原文已在 Query History（有权限控制）里；
- ⚠️ **回写 M05**：`Nexora_Audit/06-event-contract.md` 的预判表写着「数据库查询（M17）→ **B**（异步回报）」——
  那是「假定了 Agent 链路」的预判（该表自己注明「各模块交付时**必须回来更新**」）。
  实际：**同步执行 + 路径 1 端口调用**。→ 回写为 **A**（见 §八）。

### 3.11 D11　领域事件：**0 个**（照 M13 判据）

「事件的判据是订阅方存在」：现在没有订阅方。未来的消费者是 **M18 Report**（Dataset 取数）——
它将经 **`api` Facade 同步取数**（不是事件）；本模块 `api` 一开始就按「可被 M18 用」的最小面设计
（`DatabaseQueryFacade`：按连接执行受控查询，**复用**检查器/限额/审计整链——绝不给 M18 开后门）。

### 3.12 D12　权限点：**3 个**（两个高危）；⚠️ **TENANT_MEMBER 默认「一个都不给」**

| 权限点 | 说明 | highRisk | 落点 |
|---|---|---|---|
| `database:connection:view` | 看连接列表 / 详情（**不含凭据**）/ Schema 结构 / 查询历史 | false | 读端点 |
| `database:connection:manage` | 连接与凭据的增改删 + 连接测试 | **true**（决定「平台拿什么凭据连哪儿」——与 `log:source:manage` 同判据） | 写端点 |
| `database:query:execute` | **执行查询**（能读该连接可达的任意数据——本平台最重的只读能力） | **true**（§15「高危操作」直接命中） | 执行端点 |

⚠️ **TENANT_MEMBER 的默认集 = 空**（`database:*` 一条不给）——本项目**第一例「全不给」**：
- 与 M13 `log:view`（给了）的差别：日志是**运维过程数据**，数据库是**业务数据本体**——
  「默认授权指向更严」判据（D73）在这里指向 0；
- 与 M20「notification:view 刻意不给成员」同型（那条已立了「刻意不同」的先例与守卫写法）；
- 后果如实登记：**普通成员的侧栏不出现数据库入口**（设计内）；租户要放开=自定义角色（权限点齐全）。
- M03 的**四处注册**照做（cross 两处 + ORG 排除清单 + **成员「恰好 0 个」守卫**——见 §八）。

### 3.13 D13　页面：**4 页**（§34「数据」段前 4 项；order 180）

| 页 | 路由 | 核心内容 |
|---|---|---|
| Database Connections | `/database` | 连接列表 + 新建/编辑/删除 + **测试连接**（探测结论降级为**建议文案**，见 D3） |
| Schema | `/database/schema` | 选连接 → 库 → 表 → 列（懒加载树；**实时**，D8） |
| Query | `/database/query` | SQL 编辑器（单语句）+ 执行 + 结果表格 + 截断/超时提示 + 「从历史回填」 |
| Query History | `/database/history` | 分页列表（SQL 摘要 + 状态 + 行数 + 耗时）+ 「回填到编辑器」 |

### 3.14 D14　执行模型：**同步**；结果信封带「为什么截断/被拒」

- 同步（用户等结果；10s 上限内）——**不是** M05 预判的异步回报（D10 已回写）；
- 错误一律**分类呈现**：`DATABASE_PORTAL_*` 错误码族（`04` 定稿）——
  「检查器拒（说明哪条规则）」「连接失败（网络/凭据/库不存在）」「执行失败（目标库报错原文）」
  「超时」「截断（不是错误）」——**五种面向用户的区别**，前端的文案映射见 `07`。

---

## 四、参考项目（§53 格式结论；`08` 定稿）

| 项目 | 用途文件 | 参考什么 | 不采用什么 |
|---|---|---|---|
| **Appsmith**（Apache-2.0） | `08` | Data Source / Query 工作台的**信息架构**（连接管理 → 查询工作台的动线）；「查询在服务端执行、前端只拿结果」的边界；只读执行**多层防御**的取舍 | 其前端低代码平台形态（本平台是固定页面）；不抄代码（无授权） |
| **ToolJet**（**AGPL-3.0**） | `08` | Query/Datasource 的**领域建模**（连接与查询分离、权限点划分） | ⚠️ AGPL：**只参考产品与架构，不链接、不复制代码**（§53 规则） |

⚠️ 补充条目（§54 之外、本模块实测需要的）：「JDBC 只读的三层防御」一节的**反面教训**来自
本模块自己的 E2 实验（PG `setReadOnly` 纸糊）——**不需要**新增参考项目条目，但 `08` 会引用
Navicat/DBeaver 类的 SSH 隧道形态（第二阶段参考，仅形态）。

---

## 五、与其它模块的边界

### 5.1 本模块依赖谁

| 依赖 | 用什么 | 备注 |
|---|---|---|
| **M10 Server** | `api` 的 `ServerQueryFacade`（校验 `server_id` 归属 + 显示服务器名）；**`SecretCipher` bean**（M10 声明） | **零改动**（只读其 api/bean） |
| M03 IAM | 权限点注册（§八 前置） | 四处注册 |
| M04 System | `SystemConfigFacade`（配置键读取） | 照 M13 `LogSettings` |
| M05 Audit | 审计端口（`auditPublisher`） | 路径 1（见 D10） |
| Core | `SecretCipher` / 错误码基座 / 租户上下文 | — |

### 5.2 谁依赖本模块（未来）

- **M18 Report**：Dataset 取数走本模块 `api` Facade（登记；M18 设计时为其定契约）。

### 5.3 ⚠️ 三处辨析（别混）

1. **M17 vs M11 的「数据库容器」**：M11 的发现结果里可能有「MySQL 容器」——那是**这台机器上有什么**（展示）；
   本模块负责**怎么连上读数据**。⚠️ M11 **没有 `api` 包**（M12 时核实过）→ 「从容器推断连接」v1 **不做**（登记）；
2. **「项目数据库」vs 平台自己的库**：本模块的连接**必须是目标环境的库**；
   ⚠️ **平台自身库（nexora / 各模块 schema）在 UI 上无特殊标记也无禁连校验**——防呆靠
   「连接由租户自己配」这一事实 + 文档警示（**不新增**「禁止连平台库」的运行时校验：
   平台库与业务库在 JDBC 面无法可靠区分，一个假的防线比没有更糟——如实登记）；
3. **MySQL 的「库」= PG 的「schema」？** 不是：MySQL 的 database≈catalog、无 schema 层——
   适配器吸收为**统一的「层级」模型**（`02` 定稿形状），前端只认统一模型。

### 5.4 与 M12/M13 的独立性

同属 ROADMAP §4.2 第二批（「观测与数据访问，互相独立」）：**无共享存储、无共享调度、无互相调用**。

---

## 六、明确**不做**的事（v1；如实登记，不冒充已覆盖）

1. **SSH 隧道**（D1：M10 无转发能力；第二阶段）；
2. **写操作的一切形态**（§27；含「带 RETURNING 的 CTE」——检查器的存在理由）；
3. **多语句 / 脚本执行**（D5）；
4. **保存的查询 / 定时查询**（§27 只有 Query 与 Query History；第二阶段评估）；
5. **结果导出（CSV/Excel）**（登记；20MB 帽内用户可复制）；
6. **结果集持久化 / 缓存**（D9）；
7. **函数级安全过滤**（D4 边界：账号兜底）；
8. **连接池**（D6；第二阶段）；
9. **从 M11 容器推断连接 / 「一键接入」**（5.3-1）；
10. **数据库管理操作**（建库/建表/用户/权限——那是 DBA 工具，不是只读工作台）；
11. **指标类功能**（慢查询统计、连接数监控——归 M12/M18 的场景，本模块不越界）；
12. **非 PG/MySQL 家族**（Oracle/SQL Server/ClickHouse…——驱动白名单外一律拒；
    新增家族=评估驱动许可 + 测试面，走设计变更）。

---

## 七、权限点（v1 三个 —— `05` 定稿角色矩阵）

见 D12。四处注册清单（**开工前置**，照 M13 的处置）：

| 处 | 动作 | 漏掉的后果 |
|---|---|---|
| ① `PERMISSION_POINTS` | 加 3 个点（两个 highRisk） | 高危操作**不弹二次确认**（静默） |
| ② `TENANT_COMMON_CROSS` / `PLATFORM_ADMIN.crossModulePrefixes` | 加 `"database:"` | 管理员**全 403**（静默；M04/M05/M06/M07/M13 已连续踩过） |
| ③ `TENANT_MEMBER` | **不加任何一条**（D12）——⚠️ 但同时加**「恰好 0 个 database:*」守卫**（第一例「全不给」的守卫写法：正向断言空集） | 若「不加」却没人守，将来某模块顺手加了不会红 |
| ④ ORG 排除清单 | 加 `"database:"` | 企业级角色意外持有（不报错） |

---

## 八、需同步修改的其它模块（开工后逐条执行）

| # | 对象 | 改什么 | 为什么 |
|---|---|---|---|
| 1 | **M03 `IamPermissionCatalog`** | 四处注册（§七） | 开工前置（照 M13 先例——它是**跨模块改动**，开工前完成） |
| 2 | **M05 `06-event-contract.md`** | 预判表：「数据库查询（M17）」B → **A**（同步 + 路径 1） | 该表自己要求「交付时回来更新」；不改会让审计设计照错的预判走 |
| 3 | §54 / §34 / §36 / §57 | **无需回写**（逐条核过：有条目、有页面段、schema 已含 M17、Secrets 已含 `database_credential`） | — |

---

## 九、⚠️ 需你拍板的事（**待确认**）

| # | 事项 | 建议 | 影响面 |
|---|---|---|---|
| 1 | 页面 **4 页**（连接 / Schema / 查询 / 历史） | ✅ 按 §34 前 4 项 | `07` 定稿 |
| 2 | **TENANT_MEMBER 默认 0 权限**（第一例） | ✅ 建议（D12 论证） | 普通成员侧栏无数据库入口 |
| 3 | **MySQL 支持进 v1**（新增下载依赖 + 双库测试面） | ✅ 建议（本机已实测全通） | 实现与测试工作量 +1 个家族 |
| 4 | 查询历史**存 SQL 原文**；保留期默认 **30 天** | ✅ 建议（重跑能力的依据） | `03` 的列与清理策略 |
| 5 | **不池化连接**（每查询建连 + 初始化包） | ✅ 建议（D6；跨网单次建连 ~50–200ms 量级，登记为性能取舍） | `01` 的端口形状 |
| 6 | 连接测试**不做写探测**，用权限查询推断「是否只读账号」 | ✅ 建议（D3：探测本身是写操作） | `04` 的 test 端点信封 |

---

## 十、✅ 设计阶段状态 + 开工前**必须**先解决（技能 §四 的三件事）

### 10.1 三件事

| # | 事 | 状态 |
|---|---|---|
| 1 | **集成测试的外部依赖从哪来** | ✅ **本机实连**：`bigdata-major` 容器的 PG（18.6，:5432）与 MySQL（8.0.45，:3306）；本模块已建演示库 `nexora_m17_demo` + 只读账号 `nexora_m17_ro`（E2 全套实验跑过）；集成测试照 `-Dnexora.test.datasource=local` 惯例 |
| 2 | **对已交付模块的跨模块改动** | 🟡 三条：M03 权限注册（前置）、M05 文档回写（§八）、M10 **零改动**（只读 api/bean）；`Nexora_Database/pom.xml` 需加依赖：M10/M03/M05 的 api 或端口 + Core + 两个驱动 |
| 3 | **定时任务谁跑** | ✅ `DatabaseHousekeepingTask`（本模块专用调度器——照 M10 `ServerHousekeepingTask` / M13 双调度器先例） |

### 10.2 ✅ 判定实验（E1/E2，2026-10-13，**全部在写实现之前**）

| 实验 | 问题 | 结论（要点） | 证据 |
|---|---|---|---|
| **E1** | 检查器选型与绕过面 | JSqlParser **5.4** vs 4.9 对拍；57 例矩阵 **0 例与预期不符**；5 类绕过面（多语句/DML-CTE/FOR/SELECT INTO+OUTFILE/可执行注释）全部拦下；`parse()` 静默截断 = 必须 `parseStatements` | `.wb-tmp-m17/`：`ReadOnlyProbe*.java` + `e1/e2-*.txt`（临时物，结论已入本文与后续文档） |
| **E2** | 真库语义（全链） | ⚠️ **PG `setReadOnly` 不发任何语句**（写账号下 DELETE 真的执行——**这条是本模块最重要的一条实测**）；显式会话只读**两库都硬拒**（DELETE/CTE-DML/nextval/多语句）；只读账号拦 OUTFILE 等；PG 服务端超时 / MySQL 四机制超时全实测；双库元数据（库/表/列）可用；MySQL 8 明文需 `allowPublicKeyRetrieval` | 同上：`E2*Probe.java` + `e2*-db.txt` |

### 10.3 ✅ 后续 8 份文档（**2026-10-13 已全部定稿**）

`01-module-design`（D101–D113）→ `02-domain-model`（D201–D207）→ `03-database-design`（D301+，**V1700 三表「真插一条」39 项预实测**）
→ `04-api-contract`（D401+，**12 端点 / 16 错误码**）→ `05-permission-matrix` → `06-event-contract`（**0 事件**）
→ `07-ui-pages`（4 页 + 文案映射）→ `08-reference-projects`（§53 格式，许可一手核验）→ `09-test-plan`（用例 **802–1050**）。
⚠️ 开工前：**§九 的 6 项待拍板需确认**；**M03 四处注册是开工前置**（§八 第 1 条）。
