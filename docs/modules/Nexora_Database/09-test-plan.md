# Nexora_Database　M17　测试计划

> 承接 `00`–`08` 的全部决策。编号沿用全仓惯例：M12=300 段、M13=551–800
> （⚠️ **801 已被 M13 的实现期补充占用**）→ **本模块使用 802–1050**。
> ⚠️ 本文的决策编号 D901+。

---

## 一、⚠️ 本模块的测试重心：**不是 CRUD，是「SQL 语义裁判 + 三层只读 + 连接串注入面」**

| 重心 | 为什么 | 用例区间 |
|---|---|---|
| **① ⚠️⚠️ SQL 检查器（六规则 + 全部绕过面）** | ⚠️ **本模块独有**：判「这条 SQL 会不会改数据」——判错的表现是「**读功能变成了写入口**」；⚠️ E1 已实测定型 57 例（5 类绕过面） | 802–840 |
| **② ⚠️⚠️ 只读三层（真实拒写）** | ⚠️ E2 实测的**反面教训**：PG 的 `setReadOnly` 是纸糊的 → 必须验「**平台真的发了会话只读**」+「**服务器真的拒了**」（写账号反例） | 941–960 |
| **③ ⚠️⚠️ 连接串注入面（JDBC URL 攻击）** | 与 ① 同级：`autoDeserialize`/CVE-2022-44645 那条链的**最短入口**（`08` §3.1）——host/参数/驱动三处 | 841–862 + 931–940 |
| **④ ⚠️ 凭据「不存在」纪律** | §57：不返回/不打日志/不进审计明文——**响应 DTO 里根本没有密文字段**（形状即防线） | 877–886 + 985–1005 |
| **⑤ 截断 ≠ 错误（§62 是限制不是禁令）** | 第三次应用「结果不是错误」判据的**变体**：M12 探测、M13 collect、**M17 是「截断状态位」与「test 结论信封」** | 973–984 + 985–1005 |
| **⑥ 元数据四层形状** | 两库的层级模型**不同形**（MySQL 无 schema）——适配器吸收；大库 `truncated` | 961–972 |
| **⑦ 历史 append-only + 双向形状 + 清理边界** | 「状态 ↔ 计数列」的双向约束（库层已预实测）；清理用 **epoch 算术**判界 | 907–930 + 1006–1016 |
| **⑧ 跨模块零改动但要**验证接线** | M10 `ServerQueryFacade`（serverName 补齐/归属校验）、M04 配置、M05 审计端口——**都是既有契约**，重点验「真的调了/真的没越权」 | 931–940 + 941–960 |

> ⚠️ **重心①+②是评审重点**：其余模块没有「用户输入的是**另一种语言**（SQL）」这一步，
> 也没有「依赖**两个数据库家族**各不相同的只读语义」这一步。

---

## 二、真实样本与实测事实（**本机，2026-10-13**）

### 2.1 ✅ E1：JSqlParser 5.4 检查器（57 例矩阵 **0 与预期不符**）

对拍 4.9/5.4；白名单（SELECT/WITH/EXPLAIN 含 `(FORMAT JSON)`）全过；禁令（9 条）全拒；
**5 类绕过面全部拦下**：多语句（`parse()` 静默截断 → `parseStatements` 纪律）、DML-CTE（特性位 `MODIFIES_DATA`）、
`FOR UPDATE/SHARE`（`MODIFIES_TRANSACTION`）、`SELECT INTO` + MySQL `INTO OUTFILE/DUMPFILE`、`/*!` 可执行注释（原文预检）。

### 2.2 ✅ E2：真库语义（PG 18.6 + MySQL 8.0.45，bigdata-major）

- ⚠️⚠️ **PG JDBC `setReadOnly(true)` 不发任何语句**（写账号下 DELETE **真的执行**、CREATE TEMP TABLE 成功）；
  **MySQL 驱动反而会发**（`@@transaction_read_only=1` 且写入被 1792 拒）——**两库相反** → 平台显式发；
- 显式会话只读后（写账号反例）：DELETE / DML-CTE / **nextval** / 多语句 DROP 全被服务器硬拒；
- 超时四机制实测（PG 服务端 2003ms 中止 / 驱动 / 看门狗 / MySQL KILL QUERY）；
- 双库 `DatabaseMetaData`（库/表/列）可用；MySQL 8 明文连接需 `allowPublicKeyRetrieval=true`
  （实测否则 RSA 握手失败）；pgjdbc **未实现 `setLargeMaxRows`**。

### 2.3 ✅ V1700：三表「真插一条」（39 项 = 14 合法 / 25 被拒，**0 与预期不符**）

含核心防线：**明文密码入库被 `ck_..._secret_prefix` 拒**；host 含 `?`/`/`/空白被拒；
历史双向形状拒；SQL 超 64KB 拒；软删后重名重建放行（部分索引）。⚠️ 同场对照：
`'v1:QUJD' LIKE 'v%:'` = **f**（V1003 教训）vs `~ '^v[0-9]+:'` = t。

### 2.4 集成测试的前置（本机实测）

`bigdata-major` 容器的 PG（18.6，127.0.0.1:5432）与 MySQL（8.0.45，:3306）；
演示库 `nexora_m17_demo` + 只读账号（`nexora_m17_ro`）/ 写账号（MySQL `nexora_m17_rw`）；
集成测试照惯例带 `-Dnexora.test.datasource=local`。
⚠️ **MySQL 侧需要两个账号做反例**（「写账号 + 会话只读」的对照）——这是 E2 证明三层防线**不依赖账号**的方法。

---

## 三、单元测试（用例 802–904）

### 3.1 ⚠️⚠️ `ReadOnlySqlValidator`：六规则 + 绕过面（用例 802–840）⭐ 本模块独有

> E1 的 57 例转化为**代表性清单**（全集在 `.wb-tmp-m17/ReadOnlyValidatorProto.java`，实现期平移为测试类）。

| # | 用例组 | 期望 |
|---|---|---|
| 802–809 | 白名单：简单 SELECT / WITH…SELECT / EXPLAIN 三形态 / `(FORMAT JSON)` / UNION / 子查询 / 尾部分号 / 字符串与注释里的关键字 | ✅ 全部放行 |
| 810–818 | 禁令九条（INSERT…REVOKE）+ MERGE | ❌ 全拒（语句类） |
| 819–824 | **多语句族**：`SELECT 1; DROP…` / 双分号 / `DROP…; SELECT 1` / **⚠️ `parse()` 单条截断的反例**（钉死「用 parseStatements」） | ❌ 全拒 |
| 825–828 | **DML-CTE 族**：DELETE/INSERT/UPDATE 三种入 CTE、嵌套 WITH | ❌ 全拒（特性位） |
| 829–832 | **锁定族**：FOR UPDATE / FOR SHARE / NOWAIT / SKIP LOCKED | ❌ 全拒 |
| 833–836 | **写文件族**：SELECT INTO / INTO TEMP / MySQL OUTFILE / DUMPFILE | ❌ 全拒 |
| 837–838 | **可执行注释**：`/*! */` 变体（含**字符串字面量里出现 `/*!` 的代价**——拒，如实登记） | ❌ 拒 |
| 839 | `EXPLAIN` 内层递归：`EXPLAIN DELETE` / `EXPLAIN (JSON) DELETE` | ❌ 拒（**语义化消息**） |
| 840 | ⚠️ **函数边界**（`pg_sleep`/`nextval`/未知函数 → **放行**）+ 注释写明「安全在账号层」（E2 兜底） | ✅ 放行（**刻意**） |

### 3.2 值对象与连接串注入面（用例 841–862）—— D103 的注入用例组

`HostName`（禁 `?`/`/`/空白；IPv4/IPv6/域名**正例**，IPV6 字面量含 `::1` 与 `[::1]`——`02` §九-6）；
`PortNumber`（0/65536/负数拒）；`DatabaseName`（含 `"`/空白拒）；`ConnectionName`；
`ConnectionParams`（白名单键：`sslmode`/`useSsl`/`connectTimeout`/`allowPublicKeyRetrieval`——
**白名单外键拒**；值形状逐键）；**`JdbcUrlBuilder`**（结构化字段拼 URL；✅ 断言 URL 精确形状；
⚠️ **反例：参数值里塞 `&autoDeserialize=true` 不生效**——它会被编码/拒绝，不是静默拼接）；
`JdbcDriverRegistry`（kind↔驱动类映射恰好 2 个；`acceptsURL` 守卫：喂 PG URL 给 MySQL kind → 拒）。

### 3.3 `SqlText` / `ColumnKind` / `QueryOutcome`（用例 863–876）

SqlText：空/空白拒、**64KB 字节口径**（多字节字符的边界——「恰好 65536 字节」与「65537」两个用例）；
ColumnKind 映射表逐类型（`Types` → 6 个 kind）；QueryOutcome：截断标志与 rowCount 的关系（`truncated=true` 时 rowCount=帽值）。

### 3.4 凭据领域（用例 877–886）

username 形状；**类型上没有明文密码字段**（编译期事实 + 构造器只收密文）；
`replace` 的 rotationNo+1 与 keyVersion 更新；凭据与连接的租户一致性（应用层守卫）。

### 3.5 状态机与软删（用例 887–896）

ENABLED⇄DISABLED；**自转换**（重复 disable → **幂等**，不是 409——`02` §3.4 的刻意划界）；
软删后任意动作 404；**对 DISABLED 连接测试连接——允许**（刻意例外，正例用例）；
软删连带软删凭据（同事务，孤儿密文=0）。

### 3.6 `DatabaseSettings`（用例 897–904）

四个键的缺省/夹取；非法值（0/负/超大）→ 缺省 + WARN；M04 不可用 → 缺省 + WARN（查询绝不因此失败）。

---

## 四、集成测试（用例 905–1005）

### 4.1 ⚠️⚠️ 库层形状不变式（用例 905–930）—— V1700 的 39 项转永久

按 `03` §四的账逐条转（合法 `INSERT 0 1` / 非法对应约束名）+ 迁移真的跑过（`flyway_schema_history`
的 `V1700 success=true`——⚠️ 不是「Flyway 报成功」）+ 迁移文件不含「美元符紧跟左花括号」。

### 4.2 租户隔离与越权（用例 931–940）

跨租户的连接/凭据/历史一律 **404**（不泄露存在性）；**旁路尝试**（请求体/参数带 tenantId → 被忽略）；
平台管理员（租户 0）→ ⚠️ **实测更正（2026-10-13，实现期）**：**读=200 + 空列表、写=500**
（库层 `tenant_id > 0` CHECK 兜底）——原稿「4xx（设计内）」的守卫**未实现**（M13 的 672 同）；
用例只断言「写**不成功**」不冻结 500 形状（将来谁补上 4xx 守卫照样绿），并记「平台管理员
**在租户内**可用」的活体验证（M03 第二处注册）；**serverId 套用别人租户的服务器 → 404
`DATABASE_SERVER_NOT_FOUND`**；无 `database:*` 权限的角色 → 403（**并验证 member 的侧栏不可达**
由前端测试覆盖）。

### 4.3 ⭐ 只读执行链（用例 941–960）—— **真库两家族 + 写账号反例**

| # | 用例 | 期望 |
|---|---|---|
| 941 | PG 只读账号：SELECT 往返（列/类型/string 化） | ✅ 行值精确 |
| 942 | MySQL 只读账号：同上（含中文/emoji 字符集往返） | ✅ |
| 943 | ⚠️⚠️ **写账号 + 平台连接**：DELETE → 被**会话只读**拒（`cannot execute DELETE in a read-only transaction` 类） | ❌ 服务器拒——**证明防线不依赖账号**（E2 的落点） |
| 944 | 写账号 + `WITH d AS (DELETE…) SELECT` → 会话只读拒 | ❌（**检查器被绕过**情形下的第二层） |
| 945 | 写账号 + `nextval` → 拒 | ❌ |
| 946 | 执行后**会话状态**核对：`SHOW default_transaction_read_only` = on（PG）/ `@@transaction_read_only`=1（MySQL）——「**真的发了**」的直接证据 | ✅ |
| 947–950 | EXPLAIN（含 FORMAT JSON）两库往返；EXPLAIN ANALYZE SELECT 可行；EXPLAIN 内层 DML 检查器拒（API 层 400） | ✅/❌ |
| 951–954 | 超时：PG（服务端 statement_timeout 生效——耗时 ≈ 阈值）；MySQL（驱动超时）；看门狗兜底；超时行落历史 `TIMEOUT` | ✅ |
| 955–956 | 截断：≤帽行、20MB 字节帽（行数 / `truncated` 标志 / 历史 `TRUNCATED`） | ✅ |
| 957–958 | 历史与审计：成功 → 历史行 + 审计一条（**不含 SQL 原文**——断言审计 detail 不含 SQL 子串）；被拒 → `REJECTED` 历史 + 审计 `database.query.rejected` | ✅ |
| 959 | **连接失败族**：不可达端口 → 502 `DATABASE_CONNECT_FAILED`；错凭据 → 502 `DATABASE_AUTH_FAILED`；两者**历史都落 `FAILED`** | ✅ |
| 960 | 软删连接 → 执行/元数据全 404；**历史仍可读**（快照名） | ✅ |

### 4.4 ⭐ 元数据四层（用例 961–972）

PG：`databases`=单元素、`schemas`=public/information_schema 等、`tables`/`columns` 与 `demo_user` 精确匹配
（名/类型/kind/nullable）；MySQL：`databases`=目录列表、`schemas` 单层、表/列同验；
`keyword` 过滤与 `truncated` ⚠️ **靶子更正（2026-10-13，实现期）**：**不能用 `information_schema`**
——PG 驱动把它的表报成 `SYSTEM VIEW`，会被适配器的 `TABLE/VIEW` 类型过滤排除（实测 0 行 → 假绿）；
改用固定装置里的**专属 schema `m17_meta`**（3 张表，`scripts/m17-demo-fixture.sh`），`limit=2` → `truncated=true`；
四层各自的 502 `DATABASE_METADATA_FAILED`（死端口连接）。

### 4.5 API 状态码与 16 错误码（用例 973–1005）

16 个码**逐一**触发路径 + 状态码映射（`04` §四的表）；
**`/test` 恒 200 结论信封**（五种 kind 各一条——断死「不是错误码」）；
`confirmed` 缺省 → **428**（POST/PATCH/DELETE 连接各一）；执行查询**不要** confirmed（正例）；
乐观锁 409；PATCH 凭据**半对** → 400；`kind` 出现 → 400；**响应永不含密文/密码**（序列化断言：
响应体不含 `encryptedSecret` 键、不含密码值）。

---

## 五、架构测试（用例 1006–1016）

领域层不依赖 Spring/适配器；`api` 包有 `@NamedInterface("api")` 且**声明面恰好** =
{`DatabaseQueryFacade`, `QueryResultSnapshot`}（**且验证守卫会红**）；
**没有 `events` 包**（`06`——断言不存在，不是「空包」）；
`NexoraModulithTest`（跨模块只经 api）；控制器不调控制器；服务类 ≤500 行（checkstyle）；
**`QueryHistoryRepository` 无 update/delete-by-id 方法**（append-only 的架构断言——`02` §5.3）。

---

## 六、守卫测试（用例 1017–1036）—— 回报最高的一组

| # | 断言 | 落点 |
|---|---|---|
| 1017 | `database:*` 权限点**恰好 3 个** | `IamPermissionCatalogTest.数据库权限点恰好三个`（`containsExactlyInAnyOrder` view / connection:manage / query:execute）。⚠️ 2026-10-30 核实：本行原写「落点 `IamPermissionCatalogTest`」，但该文件里**没有对应方法**（全仓也搜不到 `database:connection:manage` 的测试引用）—— 文档承诺 ≠ 已覆盖，本轮补齐 |
| 1018 | `high_risk` 恰好 `connection:manage` / `query:execute` | `IamPermissionCatalogTest.数据库高危点恰好两个`（同上，2026-10-30 补）。⚠️ 变异：把 `connection:view` 标成高危 → 本行与 1017 同时红 |
| 1019 | ⚠️ `TENANT_MEMBER` 对 `database:` **恰好 0 个**（**正向断言空集**——第一例的写法） | 同上 |
| 1020 | `TENANT_MEMBER` 全集恰好 11 个（**全平台总量守卫**——回归 M13 事故的守卫会自动覆盖本模块改动的误伤） | 已有守卫确认覆盖 |
| 1021 | `PLATFORM_ADMIN` 持有全部已注册 `database:*` | 既有通用守卫确认覆盖 |
| 1022 | `ORG_*` 一条 `database:*` 都没有 | ④ 处清单守卫 |
| 1023 | 不存在四段的 `database:*` | 命名约束 |
| 1024 | 错误码**恰好 16 个** | `DatabaseErrorCode` |
| 1025 | 错误码 HTTP 码与 `04` §四逐条一致 | 防「清单漂移」 |
| 1026 | `DatabaseConfigKeys` **恰好 4 个键**、命名前缀正确 | 清单守卫 |
| 1027 | `JdbcDriverRegistry` 恰好 2 个家族 | 白名单守卫 |
| 1028 | 检查器规则号恰好 R1–R6（文案映射全覆盖） | 前后端各一条 |
| 1029–1036 | （预留：实现期发现的清单类守卫） | — |

### 6.1 ✅ 已落地：`DatabaseEnumConsistencyTest`（18 项，2026-10-30）

**测试类不抄库层字面量，而是从迁移文件里解析出来比对。** 抄一份副本只能证明「我抄得对」。
本模块 **27 条唯一命名 `CHECK` 逐条被引用**（`grep` 反向核过，没有一条漏网）。

> 与 §四 4.1 的关系：4.1 是「真插一条」的**集成**验证（V1700 的 39 项转永久，需要数据库）；
> 本节是**不依赖数据库的静态守卫**（`mvn test` 就跑）。4.1 抓「DDL 写错了」，
> 本节抓「改了一边没改另一边」。

| # | 用例 | 守的约束 |
|---|---|---|
| 1 | ★ 连接家族与库层一致 | `ck_database_connection_kind` + 默认端口落在 `port` 区间 |
| 2 | ★ 连接状态与库层一致 | `ck_database_connection_status` |
| 3 | ★ 端口两侧边界 | `ck_database_connection_port`（1 / 65535 接受，0 / 65536 拒） |
| 4 | ★ 连接名形状 | `_not_blank` + `_length`(64) + 列宽 + 控制字符 |
| 5 | **★ 主机名注入面** | `_host_shape`（禁 `?` `/` 空白、≤255）+ 领域层更严（控制字符） |
| 6 | ★ 数据库名形状 | `_database_shape`（可空 + 禁引号/空白 + ≤63）+ 列宽 63 |
| 7 | ★ 连接参数是 JSON 对象 | `_params_object` + 键白名单**单侧** |
| 8 | ★ 连接标识与库层一致 | `_credential_positive` / `_server_positive` / `_version_non_negative` |
| 9 | ★ 凭据账号形状 | `_username_shape` + 列宽 128 |
| 10 | **★★ 密文前缀与密钥格式一致** | `_secret_prefix`（**正则不是 LIKE**）+ `_secret_not_blank` |
| 11 | ★ 凭据轮换与版本非负 | `_rotation_non_negative` / `_version_non_negative` + `replace` 只递增 `rotation_no` |
| 12 | ★ 历史状态与库层一致 | `ck_database_query_history_status` |
| 13 | **★★ 历史状态形状三分支穷举** | `_status_shape`（5 状态分 3 组，穷举 `2^3`） |
| 14 | ★ SQL 上限按 UTF-8 字节 | `_sql_size`（`octet_length` ≤ 65536）↔ `SqlText.MAX_BYTES` |
| 15 | ★ SQL 非空白由校验器兜住 | `_sql_not_blank` + 领域层不校验空白（**如实登记**） |
| 16 | ★ 历史标识为正 | 三处 `*_positive`（tenant / connection / user） |
| 17 | ★ 软删部分唯一索引 | 两处 `WHERE deleted_at IS NULL` + 凭据 1:1 两侧互为防呆 |
| 18 | ★ 软引用与占位符 | 无 `FOREIGN KEY` / 无 `${` / 历史表无 `deleted_at` |

#### ★★ 用例 10：密文前缀必须是**正则**，不是 `LIKE`

M10 的 `V1000` 曾写 `CHECK (encrypted_secret LIKE 'v%:')`。PG 的 `LIKE` 是**整串匹配**，
因此它的语义是「以 `v` 开头**且以 `:` 结尾**」—— 真实密文 `v1:<base64>` 末尾是 base64 字符，
**永远不满足** ⇒ **任何凭据都插不进去**，凭据功能从交付起就是坏的。

用例 10 做四件事：

1. 断言块里**不含** `LIKE`、且含 `^v[0-9]+:`；
2. 把正则解析出来，用**真实密文形态** `v1:q83v…` 探测 → 必须放行；
3. 断言 `ciphertext.endsWith(":")` 为 **false** —— 把旧写法的成因钉死；
4. 断言领域层 `DatabaseCredential` 同样拒绝明文密码（**两层都要有**）。

#### ★★ 用例 13：三分支穷举 + 五个工厂反查

`ck_database_query_history_status_shape` 把 5 个状态分成三组：

| 分支 | 必有 | 必空 |
|---|---|---|
| `REJECTED` | `violation_rule` | `row_count`、`elapsed_millis` |
| `SUCCEEDED` / `TRUNCATED` | `row_count`（≥0）、`elapsed_millis`（≥0） | `violation_rule` |
| `TIMEOUT` / `FAILED` | — | `violation_rule`、`row_count`（**耗时可有**） |

穷举 `2^3 = 8` 种组合，断言每种状态放行的组合数**恰好 `2^可选列数`**
（前两组各 **1**，`TIMEOUT`/`FAILED` 各 **2**）；再把五个工厂
（`rejected` / `succeeded` / `truncated` / `timeout` / `failed`）产出的行
**逐个与解析出的子句比对**（`present ⊇ required` ∧ `present ∩ forbidden = ∅`）。

> ⚠️ 「`TIMEOUT`/`FAILED` 的 `elapsed_millis` 可有」是刻意的：超时是
> 「在**第 N ms** 中止」，那是**已知信息**，抹掉它会让超时排查失去唯一线索。
> 用例 13 用两个方向（带耗时 / 不带耗时）各造一条，把这条不对称钉住。

#### ★ 用例 14：上限按**字节**，不是字符

库层是 `octet_length(sql_text) <= 65536`，领域层 `SqlText` 用 `getBytes(UTF_8).length`——
**同一口径**。用例 14 的边界必须**凑出恰好 65536 字节**：

```java
// ⚠️ 65536 / 3 = 21845（余 1）⇒ 只写 repeat(21845) 是 65535 字节，边界差 1
String justFits = "中".repeat(SqlText.MAX_BYTES / 3) + "a";
```

> 第一次写时直接 `"中".repeat(MAX_BYTES / 3)`，断言 65536 实际得到 **65535** ——
> **整数除法把边界挪走了 1**。补一条 `"中".repeat(21846)`（65538 字节、21846 字符）
> 证明「按字符数判定会放行」。

#### ⚠️ 用例 15：空白 SQL 是**库层单侧**，由只读校验器兜住

`SqlText` 只判 `null` 与字节数 ⇒ `new SqlText("   ")` **能构造出来**，而库层
`btrim(sql_text) <> ''` 会拒 ⇒ 若空白 SQL 真走到库层就是 **500**。
上游 `ReadOnlySqlValidator.validate` 把空/空白归到「单语句」违规，因此路径上是安全的。

用例 15 因此断言三件事：库层有那条 CHECK、领域层**不**校验空白（钉住现状）、
**校验器必须拒空白**。第三条才是真正的守卫 —— 哪天有人把校验器从路径里摘掉，它会红。

#### ⚠️ 两处「库层单侧」：`tenant_id > 0` 与 `version >= 0`

租户来自上下文、`version` 由仓储维护，**请求体里都没有它们** ⇒ `0` 不可达（同 M14 的判据）。
用例 8/11/16 用 `accepts(...) == true` 把「领域层不校验」这个**现状**钉住 ——
若哪天有人给聚合补了校验，这几条会红，提示把断言改成「抛」。

#### 变异验证：24 次，24 红

| # | 变异 | 红 |
|---|---|---|
| 1 | `V1700` 密文前缀改回 `LIKE 'v%:'`（V1003 事故复现） | 1 |
| 2 | `V1700` 密文前缀允许无版本号（`[0-9]+`→`[0-9]*`） | 1 |
| 3 | `V1700` 主机名放过 `?` | 1 |
| 4 | `V1700` 主机名限长 255→256 | 1 |
| 5 | `V1700` 数据库名放过引号 | 1 |
| 6 | `V1700` 连接家族少 `MYSQL` | 1 |
| 7 | `V1700` 连接状态多一个 `PENDING` | 1 |
| 8 | `V1700` 端口上界 65535→65534 | 1 |
| 9 | `V1700` 连接名限长 64→32 | 1 |
| 10 | `V1700` `params` 形状改 `array` | 1 |
| 11 | `V1700` 历史状态少 `FAILED` | 1 |
| 12 | `V1700` `TIMEOUT`/`FAILED` 也禁耗时 | 1 |
| 13 | `V1700` 成功族不再要求行数非负 | 1 |
| 14 | `V1700` SQL 上限 65536→65535 | 1 |
| 15 | `V1700` SQL 非空白改成只判空串 | 1 |
| 16 | `V1700` 连接名唯一索引丢掉软删谓词 | 1 |
| 17 | `V1700` 凭据 1:1 索引丢掉软删谓词 | 1 |
| 18 | `HostName` 放过 `?` | 1 |
| 19 | `PortNumber` 上界 65535→65534 | 1 |
| 20 | `ConnectionName` 限长 64→32 | 1 |
| 21 | `DatabaseName` 放过引号 | 1 |
| 22 | `SqlText` 上限 65536→65535 | 1 |
| 23 | `DatabaseCredential` 不再校验密文前缀 | 1 |
| 24 | `DatabaseKind.MYSQL` 默认端口 3306→3307 | 1 |

> 迁移变异必须**字节级还原**（读原字节 → 改 → 跑 → 写回原字节 → 断言字节一致），
> 否则 Flyway 报 `checksum mismatch`。每轮结束用 `git diff --stat -- src/main` 核验为空。

#### 解析陷阱（与 M05 / M10 / M12 / M13 / M14 / M20 同一族）

| 陷阱 | 本模块的落点 | 解法 |
|---|---|---|
| 同一约束定义多次 | 本模块**没有** | 仍统一走「取最后一次」 |
| 约束名**前缀重叠** | `ck_database_connection_name_not_blank` / `_name_length` 同族 | 词边界 `CONSTRAINT\s+<name>\b` |
| 多分支约束切分 | `ck_database_query_history_status_shape`（三分支） | 按 `\s+OR\s+\(` 切；状态锚点同时支持 `status = 'X'` 与 `status IN (...)` |
| `BETWEEN` 解析 | `ck_database_connection_port` | `BETWEEN\s+(\d+)\s+AND\s+(\d+)` |
| 块必须在语句边界截断 | 同 M20 | `;` 与下一个 `CONSTRAINT` 取**近者** |
| 唯一索引断言 | 三个 `uk_*` 都带 `WHERE deleted_at IS NULL` | 用 `containsPattern` **整行**匹配（只 `contains("WHERE deleted_at")` 会被别的索引满足） |

#### 验证

- `DatabaseEnumConsistencyTest`：**18 条 / 0 失败**。
- `Nexora_Database` 全量单测：**191 条 / 0 失败**；9 份 XML / **191 个 `testcase` 元素**（与 console 一致）。
- 24 次变异全部定向还原，`git diff --stat -- src/main` 为空（含 `V1700` 的字节级还原）。
- 未跑集成组（本轮改动只有单元测试）。

---

## 七、前端测试（用例 1037–1050）

- `module.test.ts`：**navItems 恰好 4 项**、`order: 180`、路由一一对应（`07` §一）；
- `error-message-parity.test.ts`：`DATABASE_` 前缀存在 + 16 码覆盖 + KNOWN_DIFFERENCES 清单；
- 4 页的组件用例：连接页「凭据成对」前端拦截、测试结论条五类渲染、查询页四态状态条、
  历史页「回填」（**点击后到查询页且 SQL/连接都填上**）、Schema 树懒加载（每层展开才发请求）；
- ⚠️ v1 哪些靠 **真实浏览器 e2e**（不写组件级）：页内全链路（从侧栏进入 4 页）、
  SQL 执行 → 结果表格 → 历史出现（截图式断言）；
- ⚠️ **页面用例必须从侧栏进入**（M12 的教训 → M13 的固化纪律——`07` §九）。

---

## 八、⚠️ 本模块**不做**的测试（如实登记，不冒充已覆盖）

| # | 不做的事 | 理由 |
|---|---|---|
| 1 | SSH 隧道 | **功能不存在**（`00` D1——第二阶段）；不测不存在的东西 |
| 2 | 连接池行为 | **v1 不池化**（不是缺口——是设计） |
| 3 | 并发查询压测 | 第一阶段单用户场景；登记为性能阶段的事 |
| 4 | MySQL「跨库语法」的**界面外**可达性 | 语义已在 `02` §九-1 登记（授权范围才是边界）——**测试无法把它变成「不可达」**，不写假装拦住的用例 |
| 5 | 函数级安全过滤（`pg_read_file` 等） | **设计内不做**（`01` D104 边界）——不写「以为拦住了」的假用例；只测「放行且账号兜底」的事实 |
| 6 | 时区归一 | `02` §6.3 登记（原样展示） |
| 7 | 编辑器语法高亮/未保存即测 | 第二阶段增强（`07` §十 登记） |

---

## 九、⚠️ 本模块已知的「坑」（**逐条，供实现时对照**）

1. **PG 的 `setReadOnly` 是纸糊的**（E2）——防线是**显式 SET**，代码里见到 `setReadOnly(true)` 要当**坏味道**review；
2. **`parse()` 在 5.4 会静默截断**——检查器只能走 `parseStatements` + 恰好 1 条；
3. **`/*!` 字符串字面量的误拒**——代价登记（`01` D104 规则 1），用例钉住行为而不是「假装没这回事」；
4. **MySQL 明文连接需要 `allowPublicKeyRetrieval`**——URL 构造器的受控项，默认随 SSL 档位；
5. **`setLargeMaxRows` 在 pgjdbc 未实现**——用 `setMaxRows`；
6. **`octet_length` 是字节**——与应用层 SqlText 的字节口径**必须同口径**（多字节用例）；
7. **清理边界用 `epoch` 算术**，不用 `extract(...)`（会话时区）；
8. **`deleted_at` 部分索引**：unique 是 `(tenant_id, name) WHERE deleted_at IS NULL`——仓储层的「查重」也要带同样的谓词，否则会「查到幽灵」；
9. **M03 的清单编辑纪律**：逐行核对差集（`b70931d` 顶替事故 + M12 删行事故，同型两次）——四处注册时**对着本文件 §六 的断言写**。

---

## 十、下一步：**9 份齐了 → 开工前后三件事**

| # | 事 | 状态 |
|---|---|---|
| 1 | 集成测试外部依赖 | ✅ 本机 PG/MySQL + 演示库就绪（§2.4） |
| 2 | 跨模块改动 | 🟡 M03 四处注册（**开工前置**）+ M05 文档回写（实现期）+ M10 **零改动** |
| 3 | 定时任务执行者 | ✅ `DatabaseHousekeepingTask`（专用调度器） |

**开工顺序建议**：`00`–`09` 定稿提交 → M03 注册（前置）→ 领域层（检查器优先——它复用 E1 的矩阵最直接）
→ 持久化 + V1700 → 适配器（JDBC）→ 应用/Web → 前端 → 集成/守卫/前端测试 → 真实浏览器 e2e。
