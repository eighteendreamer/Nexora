# Nexora_Database　M17　模块设计

> 承接 `00-scope.md`（D1–D13 已定稿）与实施文档 §27/§62/§57。
> ⚠️ **本文的决策编号 D101+ 与 `00` 的 D1–D13 <u>独立编号</u>**（两份是不同视角：00 = 范围与取舍，01 = 结构与机制）。

---

## 一、模块结构（包布局）

```text
com.nexora.database
├── ModuleConfiguration.java            bean 装配（调度器开关、端口实现选择）
├── api/                                跨模块面（@NamedInterface("api")）
│   ├── package-info.java
│   ├── DatabaseQueryFacade.java        供 M18 将来取数：执行受控只读查询（复用整链，无旁路）
│   └── QueryResultSnapshot.java        跨模块结果快照（列头 + 行 + 截断标志；record）
├── domain/
│   ├── DatabaseErrorCode.java          错误码族（DATABASE_*，`04` 定稿清单）
│   ├── model/
│   │   ├── DatabaseConnection.java     聚合根：name / kind / host / port / database /
│   │   │                               params / serverId? / status / version 审计四件套
│   │   ├── DatabaseKind.java           POSTGRESQL | MYSQL（= 驱动白名单的枚举，见 D103）
│   │   ├── ConnectionStatus.java       ENABLED | DISABLED（有引用就停用不删除——判据 4.14）
│   │   ├── DatabaseCredential.java     username + 密文 + keyVersion + rotationNo + status
│   │   ├── QueryHistoryEntry.java      一次执行的历史行
│   │   ├── QueryOutcome.java           执行结果值对象：columns / rows / rowCount /
│   │   │                               truncated / elapsedMillis
│   │   └── 值对象组：ConnectionName / HostName / PortNumber / DatabaseName /
│   │                   TableName / ColumnName / SqlText（原文 + 长度上限）/ QueryStats
│   ├── repository/                     Connection / Credential / History 三个仓储接口
│   ├── port/
│   │   └── DatabaseAccessPort.java     ⭐ 唯一「出站」端口：打开连接 + 执行 + 元数据
│   │                                   （实现 = JDBC 适配器；测试用桩）
│   └── service/
│       └── ReadOnlySqlValidator.java   ⚠️ **检查器 = 领域规则**（纯函数；依赖 JSqlParser 这一
│                                        个三方库——它不是 Spring、不是适配器，是 SQL 的语义裁判）
├── application/
│   ├── QueryExecutionService.java      ⭐⭐ 安全链路的**唯一编排点**（D101）
│   ├── ConnectionCommandService.java   连接的增改删（含凭据写入/轮换）
│   ├── ConnectionQueryService.java     连接列表/详情（凭据字段永不出现在视图里）
│   ├── ConnectionTestService.java      测试连接（复用探测，见 D106）
│   ├── SchemaQueryService.java         元数据 → 统一层级模型（D108）
│   ├── QueryHistoryQueryService.java   历史查询（分页）
│   ├── DatabaseWriteSupport.java       写侧公共（照 M10/M11 的 WriteSupport 惯例）
│   └── command/                        命令 record 组（Create/Update/Disable/RotateCredential…）
├── adapter/
│   ├── input/web/
│   │   ├── DatabaseConnectionController.java   连接 CRUD + test
│   │   ├── DatabaseSchemaController.java       库/表/列浏览
│   │   ├── DatabaseQueryController.java        执行 + 限额端点（/limits）
│   │   ├── DatabaseHistoryController.java      历史列表
│   │   └── dto/                                请求/响应 DTO（凭据输入写-only）
│   └── output/
│       ├── persistence/                3 实体 + mapper + 仓储实现（`infra.database_*`）
│       └── jdbc/
│           ├── JdbcDatabaseAccessAdapter.java  ⭐ 唯一 JDBC 处（D102/D106）
│           ├── JdbcUrlBuilder.java              ⭐ 唯一 URL 拼接处（D103）
│           └── JdbcDriverRegistry.java          kind → Driver + acceptsURL 守卫（D103）
└── infrastructure/
    ├── DatabaseSettings.java            §62 配置键（照 LogSettings 手法）
    ├── DatabaseHousekeepingTask.java    历史清理（专用调度器，D109）
    └── DatabaseSchedulerConfiguration.java
```

**分层纪律**（既有 ArchUnit 面）：domain 不依赖 Spring / 适配器；application 只经 repository/port；
`adapter` 之间不互调；`api` 包有 `@NamedInterface("api")`（守卫测试钉住）。

---

## 二、决策

### 2.1 D101　⭐⭐ **执行链路的唯一编排点：`QueryExecutionService`**

「校验了什么就执行什么」是一条**流程纪律**，只能靠**单一入口**保证：

```text
POST /database/query
   ↓
① ReadOnlySqlValidator.validate(sql)            ← 拒绝 => 不碰连接、不碰历史？(记"被拒"历史，见下)
   ↓
② 归属与状态检查（连接属于本租户 && ENABLED）
   ↓
③ 解密凭据 → 打开连接（JdbcDatabaseAccessAdapter）→ 初始化包（D102）
   ↓
④ Statement 限额（setQueryTimeout / setMaxRows）→ 执行（流式）
   ↓
⑤ 结果装配（字节帽/行数帽 → QueryOutcome）
   ↓
⑥ 审计（D110）+ 历史落库（D109，**含被拒与超时的记录**）
   ↓
⑦ 返回信封（含 truncated / 分类错误）
```

- **`api` 的 Facade 复用同一个服务**（M18 取数=同一条链）——**不开旁路**是硬口径；
- ⚠️ 被检查器拒绝的请求**也记历史**（`status=REJECTED`，含命中规则）——「谁在什么时候试图执行什么」
  是安全信息，比「成功过什么」更值得留痕（但**审计**（M05）只记「尝试执行被拒」这一条，
  不记原文——与 D110 口径一致）；
- 前端**永不**传：JDBC URL、驱动类名、凭据、或任何「已校验」标记（只传 connectionId + SQL + 可选 database）。

### 2.2 D102　⚠️ 连接初始化包：**两方言各一条会话只读语句**（E2 落点）

打开连接后、执行前，**必发**（失败 = 连接失败，fail-closed）：

| 家族 | 语句 | 依据 |
|---|---|---|
| PostgreSQL | `SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY` | E2b：设置后 DELETE/CTE-DML/**nextval**/多语句 DROP 全被服务器拒；⚠️ **不用 JDBC `setReadOnly`**（E2：PG 驱动不发任何语句——写账号下 DELETE 真的执行了） |
| MySQL | `SET SESSION TRANSACTION READ ONLY` | E2b/E2c：写账号下 DELETE → 1792 拒（驱动自己也会发，但平台**不赌驱动**，显式发） |

超时随连接初始化：PG 额外 `SET statement_timeout = <N>ms`；MySQL 额外 `SET SESSION max_execution_time = <N>ms`（E2 实测能中止）。

### 2.3 D103　⚠️⚠️ URL 与驱动的注入面（**本模块第二高危面**，仅次于「写出去了」）

- **`JdbcUrlBuilder` 是唯一拼接处**：输入 = 结构化字段（kind/host/port/database/SSL 档位），
  **绝不接受用户传整条 URL**（PG 的 `options=`、MySQL 的 `allowLoadLocalInfile` 是公开的注入面）；
- 参数**白名单**（每项有默认值与说明）：`connectTimeout`；SSL 档位（PG `sslmode`；MySQL 族 `useSsl`/`sslMode`）；
  ⚠️ `allowPublicKeyRetrieval`（MySQL 8 + 明文 + caching_sha2 的**实测必需项**，默认**跟随 SSL 档位**：
  要求 TLS 时不设、允许明文时设——风险文案进 `07`）；
- **`JdbcDriverRegistry`**：`kind → 驱动实例`（白名单就两个类名）；`Driver.acceptsURL` 双验——
  防止「kind 与 URL 前缀不一致」时静默换驱动；
- host 值做形状校验（值对象 `HostName`）：**禁止其中出现 `?`/`/`/空白**（防「host 里夹参数」）。

### 2.4 D104　检查器：七条规则 + 用例矩阵（`00` D4 的落点）

`ReadOnlySqlValidator.validate(String sql)` → `Optional<Violation>`（`Violation = 规则号 + 说明`）：
原文预检（`/*!`）→ 单语句（`parseStatements`，⚠️ **绝不用 `parse()`**）→ 顶层类型（Select / Explain 内层递归 / Values 拒）
→ 特性位（certain 修饰类位拒）→ 显式项（FOR / SELECT INTO / MySQL INTO OUTFILE/DUMPFILE）→ **R7 会话副作用** → WITH 递归。
**57 例矩阵**（E1）直接转为 `09` 的用例清单；规则号进错误信息（用户知道「为什么被拒」）。

#### ⚠️⚠️ R7（2026-10-23 新增）：拦「执行时会改会话状态」的表达式

对抗性探针跑了 27 条在 PG / MySQL 上**真的会改数据或改会话**的输入，原实现放行 **8** 条，
其中**三条关掉的正是本模块第 ② 层防线自己**：

| 输入 | 后果 |
|---|---|
| `SELECT set_config('default_transaction_read_only','off',false)` | **关掉会话只读**（后续写不再被服务器拒） |
| `SELECT @@max_execution_time := 0` / `/*+ MAX_EXECUTION_TIME(…) */` | **关掉 / 拉长超时兜底** |
| `SELECT @x := 1` | MySQL 用户变量赋值（会话状态） |
| `SELECT nextval('s')` | 推进序列（原口径是「靠会话只读拒」，现在显式拒，不依赖第 ② 层） |

**R7 的判据（三条，全在 AST 上，不做文本匹配）**：禁止函数名集合（去 schema 前缀、小写）+
变量赋值（{@code VariableAssignment}）+ 语句级提示（{@code getOracleHint()}）。

> ⚠️ **刻意保持窄**：只拦「执行时产生会话副作用」的确切形状。
> `pg_read_file` / `dblink_exec` / `lo_import` / `pg_terminate_backend` 属**账号权限**层，
> 按本节原口径**不在检查器展开**（已在 `ReadOnlySqlValidatorAdversarialTest` 的
> 「刻意放行」里逐条登记，避免下一个人当成漏拦）。

> ⚠️⚠️ **实现期两条判定实验结论（都反直觉，别再踩）**：
> ① `ExpressionVisitorAdapter` **默认不向下递归** ——
> `WHERE x = (SELECT set_config(…))` 在 `EqualsTo` 层既不访问 `Function` 也不访问子查询；
> 要进子查询**必须**在构造时给一个 `SelectVisitor`；
> ② 5.4 的 API 名字与 4.x 不同：括号子查询是 `ParenthesedSelect`、`SelectItem` 自带 `getExpression()`
> （4.x 的 `SelectExpressionItem` 已并入）、变量赋值是 `VariableAssignment`（**不是** `UserVariable`，
> 后者只对应无副作用的「读」）。

### 2.5 D105　限额执行：**不重写 SQL** + 截断≠错误

- 行数帽＝`Statement.setMaxRows`（⚠️ pgjdbc 未实现 `setLargeMaxRows`，实测）＋读取计数双保险；
- 字节帽＝流式读取时按列值长度累计（20MB 帽），**超帽即停止读取**并置 `truncated=true`；
- **不往用户 SQL 里注入 LIMIT**（校验的文本 = 执行的文本）；截断在信封里是**结果状态**不是错误（`00` D6）。

### 2.6 D106　连接**不池化**（v1）：每执行一条连接的生命周期

`JdbcDatabaseAccessAdapter.open(spec)` → try-with-resources → 初始化包（D102）→ 执行 → 关闭。
「测试连接」= 同一路径的**探测变体**（连接 + 取一句元数据 + 权限查询（是否只读账号）→ 结论信封）。
性能取舍如实登记（跨网单次建连 ~50–200ms 量级；`00` 拍板项 5）。

### 2.7 D107　凭据写入与解密

- 写入：`username` 明文列 + password 经 `SecretCipher.encrypt` 后存密文列（`key_version`/`fingerprint`/`rotation_no` 照 M10）；
- ⚠️ **`SecretCipher` bean 由 M10 声明**（Core 的接口/实现，`ModuleConfiguration` 里注明「平台唯一」）——
  本模块构造注入**接口**；登记这条隐含依赖（`00` §1.7）；
- 解密**只发生在 D101 的 ③ 一步**；不缓存；异常信息不含密文/明文（错误码族里有专用码）；
- PATCH 语义：凭据字段**缺省 = 不修改**（照平台 PATCH 惯例 2.14）；轮换走独立端点（显式动作）。

### 2.8 D108　元数据 → **统一层级模型**（吸收两库的形状差异）

| 层 | PG | MySQL | 统一模型 |
|---|---|---|---|
| 第 1 层 | database（连接里已指定） | catalog（库） | `Database`（PG 只回自己那个；MySQL 回目录列表） |
| 第 2 层 | schema | （无） | `Schema`（MySQL 固定回 `null`/单层） |
| 第 3 层 | table/view | table/view | `Table`（含类型） |
| 第 4 层 | column | column | `Column`（含类型名） |

每层一次 `DatabaseMetaData` 调用；**表层带 `keyword` 过滤 + 上限**（大库的表数量可能上万——
返回 `truncated` 标志，前端提示收窄）；**不落库**（`00` D8）。

### 2.9 D109　历史与清理

- `QueryHistoryEntry` 落 `infra.database_query_history`：connection / 用户 / 库 / SQL 原文 /
  status（`SUCCEEDED`/`TRUNCATED`/`TIMEOUT`/`REJECTED`/`FAILED`）/ 规则号（被拒时）/ 行数 / 耗时；
- `DatabaseHousekeepingTask`（专用调度器，照 M10/M13 先例）：按 `nexora.database.history.retention-days`
  清理；独立容错（清理失败不影响查询）；每轮共享 `now`。

### 2.10 D110　审计（路径 1）

- 成功与**被拒**都调 `CommandSupport.audit(...)`（resourceType=`database`，action=
  `database.query.execute` / `database.query.rejected`，highRisk=true）；
- detail 只写「连接名 + 目标库 + 行数/耗时/规则号」——⚠️ **不写 SQL 原文**（`00` D10）；
- 处理口径与 M01–M10 的 14 个命令服务**同款**（`CommandSupport` + M05 端口；失败影响面由端口实现定义，本模块不自创）。

### 2.11 D111　降级矩阵

| 依赖 | 不可用时 | 判据 |
|---|---|---|
| M04 配置 | 缺省值 + WARN | 查询**不因配置读不到而失败**（照 M12/M13） |
| M10（`ServerQueryFacade`）| `serverName` 降级为 null / 显示 `#id`；**连接功能不受影响**（serverId 只是标注） | 读可降级 |
| M05 审计 | 与平台惯例一致（不阻断只读查询） | 只读操作可补偿，「读可降级」 |
| M20（通知）| **无依赖**（0 事件，`00` D11） | — |

### 2.12 D112　`api` 最小面（M18 的将来接口）

- `DatabaseQueryFacade.execute(tenantId, connectionId, sql, maxRows)` → `Optional<QueryResultSnapshot>`；
- **复用 D101 整链**（校验/限额/审计/历史全在）；⚠️ 调用方**不能**绕过（签名里没有「已校验」开关，
  也没有 raw 执行方法——「形状上不给旁路」）；
- `package-info.java` 有 `@NamedInterface("api")`；**现在零调用方** → `09` 配「声明守卫」
  （清单恰好 = {DatabaseQueryFacade, QueryResultSnapshot}，防「顺手加公开方法」）。

### 2.13 D113　前端可见/不可见（契约层面的红线）

- **可见**：连接（无凭据字段）、统一层级模型、结果信封（列 + 行 + 截断/耗时）、历史（含 SQL 原文）、limits；
- **不可见**：`encrypted_secret`/`key_version`/`fingerprint`、驱动类名、完整 JDBC URL、
  `server` 的敏感字段——DTO 里**根本不存在**这些字段（不是「置空」，是「没有」——形状即防线）。

---

## 三、与其它模块的边界

### 3.1 本模块依赖谁（= `00` §5.1 的落点）

maven 依赖新增（`Nexora_Database/pom.xml`）：`Nexora_Core`、`Nexora_Server`（api）、`Nexora_IAM`（api/权限注解）、
`Nexora_System`（api）、`Nexora_Audit`（api/端口）、+ `postgresql`（已在 Core，显式声明钉版本）、
`mariadb-java-client 3.5.10`、`jsqlparser 5.4`。

### 3.2 谁依赖本模块

零调用方（v1）；M18 将经 `api`（D112）。

### 3.3 ⚠️ 本模块**改动**已交付模块的地方（与 `00` §八 对齐）

| # | 对象 | 改动 | 时机 |
|---|---|---|---|
| 1 | M03 `IamPermissionCatalog` | 四处注册 + 「成员恰好 0 个」守卫 | **开工前置** |
| 2 | M05 `06-event-contract.md` | 预判表 B → A（文档） | 实现期回写 |
| 3 | M10 / 其它 | **无代码改动**（只读 api/bean） | — |

### 3.4 ⚠️ 运维前置（不仅是代码）

**建议目标库使用只读账号**——D3 的第③层防线。文档与「测试连接」的提示共同承担
（`07` 定稿文案；不强制、不探测性写）。

---

## 四、需同步修改的其它模块（同 `00` §八，先登记后执行）

同上表 3.3——**开工时逐条执行并在此处勾销**。

---

## 五、判定实验的结果（01 视角：三个机制被实测钉死）

| 机制 | 结论 | 若不实测会怎样 |
|---|---|---|
| D102 会话只读 | 显式 SET 后两库都**硬拒**写（含 CTE-DML/nextval/多语句） | 会照参考文章用 `setReadOnly(true)` → **PG 上形同虚设**（写访问真的会执行） |
| D103 MySQL 明文档位 | `allowPublicKeyRetrieval=true` 是 8.0.45 明文连接的**必需项** | 会在实现期卡住握手，或草率关 SSL |
| D105 限额 API | `setMaxRows` 两库有效；pgjdbc `setLargeMaxRows` 未实现 | 会用 setLargeMaxRows 然后困惑于 `SQLFeatureNotSupportedException` |

（E1/E2 全量证据见 `00` §10.2。）

---

## 六、下一步

`02-domain-model.md`：聚合边界（Connection/Credential/History 三者）、值对象清单与不变式、
状态机（连接 ENABLED/DISABLED 的转换清单）、`QueryOutcome` 的形状、错误码族的完整清单。
