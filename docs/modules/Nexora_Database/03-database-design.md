# Nexora_Database　M17　数据库设计

> 承接 `00-scope.md` / `01-module-design.md` / `02-domain-model.md`。
> ⚠️ 本文的决策编号 D301+（四份文档各自独立编号）。

---

## 一、文件与号段

| 项 | 值 | 依据 |
|---|---|---|
| schema | **`infra`**（与 M10/M11 共用） | `V1__init_schemas.sql` 第 18 行注释**逐字**含「数据库连接（M10、M11、M17）」——不猜 |
| 表名前缀 | **`database_`** | 同 schema 三模块（`server_` / `resource_` / `database_`）互不撞名（照 V1200/V1300 的先例论证） |
| 号段 | **V1700–V1799** | 全仓已核对（V1xxx–V2xxx 各段归属清晰，V17 空） |
| 迁移文件 | `db/migration/database/V1700__database_core.sql`（**一个文件、三张表**） | 照 V1300 的「一个文件、4 张表」粒度 |
| 表间引用 | **软引用（不建外键）** | V1200/V1300 的平台约定：一致性由应用的「先插父行」+ 集成测试断言；跨模块引用（`server_id`）更是只能软引用 |
| 时间列 | 应用侧显式写入（`created_at/updated_at` **无数据库默认**） | 照 V1300 形状（最新先例） |
| 占位符纪律 | 文件内**不得出现「美元符紧跟左花括号」** | Flyway 占位符坑（`MEMORY.md` 3.1④） |

---

## 二、三张表（**与 V1700 逐字同形**——本节的 SQL 就是实现期的迁移内容，仅差 `infra.` 前缀与文件头注释）

### 2.1 `infra.database_connection`

```sql
CREATE TABLE infra.database_connection (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    name           varchar(64)  NOT NULL,
    kind           varchar(16)  NOT NULL,
    host           varchar(255) NOT NULL,
    port           int          NOT NULL,
    database_name  varchar(63),
    params         jsonb        NOT NULL DEFAULT '{}',
    server_id      bigint,
    credential_id  bigint       NOT NULL,
    status         varchar(16)  NOT NULL DEFAULT 'ENABLED',
    version        bigint       NOT NULL DEFAULT 0,
    created_by     varchar(64),
    created_at     timestamptz  NOT NULL,
    updated_by     varchar(64),
    updated_at     timestamptz  NOT NULL,
    deleted_at     timestamptz,

    CONSTRAINT ck_database_connection_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_database_connection_kind CHECK (kind IN ('POSTGRESQL', 'MYSQL')),
    CONSTRAINT ck_database_connection_status CHECK (status IN ('ENABLED', 'DISABLED')),
    CONSTRAINT ck_database_connection_port CHECK (port BETWEEN 1 AND 65535),
    CONSTRAINT ck_database_connection_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_database_connection_name_length CHECK (char_length(name) <= 64),
    CONSTRAINT ck_database_connection_host_not_blank CHECK (btrim(host) <> ''),
    -- ⚠️ host 注入面（`01` D103）：禁 `?`（URL 参数）/ `/`（路径）/ 空白
    CONSTRAINT ck_database_connection_host_shape
        CHECK (host !~ '[?/\s]' AND char_length(host) <= 255),
    CONSTRAINT ck_database_connection_database_shape CHECK (
        database_name IS NULL
     OR (btrim(database_name) <> '' AND database_name !~ '["\s]'
         AND char_length(database_name) <= 63)),
    -- params 必须是 JSON 对象（键白名单在应用层——PG 的 CHECK 里不能用子查询）
    CONSTRAINT ck_database_connection_params_object CHECK (jsonb_typeof(params) = 'object'),
    CONSTRAINT ck_database_connection_credential_positive CHECK (credential_id > 0),
    CONSTRAINT ck_database_connection_server_positive CHECK (server_id IS NULL OR server_id > 0),
    CONSTRAINT ck_database_connection_version_non_negative CHECK (version >= 0)
);

-- 租户内唯一（**软删后释放名字** —— 部分索引）
CREATE UNIQUE INDEX uk_database_connection_name
    ON infra.database_connection (tenant_id, name) WHERE deleted_at IS NULL;
-- 凭据 1:1（一个凭据只能被一个**未删**连接引用）
CREATE UNIQUE INDEX uk_database_connection_credential
    ON infra.database_connection (credential_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_database_connection_tenant
    ON infra.database_connection (tenant_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_database_connection_server
    ON infra.database_connection (tenant_id, server_id) WHERE deleted_at IS NULL;
```

### 2.2 `infra.database_credential`

```sql
CREATE TABLE infra.database_credential (
    id               bigserial    PRIMARY KEY,
    tenant_id        bigint       NOT NULL,
    connection_id    bigint       NOT NULL,
    username         varchar(128) NOT NULL,
    encrypted_secret text         NOT NULL,
    key_version      varchar(16)  NOT NULL,
    rotation_no      int          NOT NULL DEFAULT 0,
    version          bigint       NOT NULL DEFAULT 0,
    created_by       varchar(64),
    created_at       timestamptz  NOT NULL,
    updated_by       varchar(64),
    updated_at       timestamptz  NOT NULL,
    deleted_at       timestamptz,

    CONSTRAINT ck_database_credential_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_database_credential_connection_positive CHECK (connection_id > 0),
    CONSTRAINT ck_database_credential_username_shape
        CHECK (btrim(username) <> '' AND username !~ '["\s]' AND char_length(username) <= 128),
    CONSTRAINT ck_database_credential_secret_not_blank CHECK (btrim(encrypted_secret) <> ''),
    -- ⚠️⚠️ 密文前缀（**用正则，不用 LIKE** —— V1003 的教训：
    --    `LIKE 'v%:'` 在 PG 里是**整串匹配**且要求以 `:` 结尾，真实密文 `v1:<base64>`
    --    永远不满足 → M10 的凭据功能曾因此「从交付起就是坏的」）
    CONSTRAINT ck_database_credential_secret_prefix
        CHECK (encrypted_secret ~ '^v[0-9]+:'),
    CONSTRAINT ck_database_credential_rotation_non_negative CHECK (rotation_no >= 0),
    CONSTRAINT ck_database_credential_version_non_negative CHECK (version >= 0)
);

CREATE UNIQUE INDEX uk_database_credential_connection
    ON infra.database_credential (connection_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_database_credential_tenant
    ON infra.database_credential (tenant_id) WHERE deleted_at IS NULL;
```

`encrypted_secret` 的格式 = Core `SecretCipher` 的自包含串 `v<keyVersion>:base64(nonce‖ciphertext‖tag)`
（与 M10 `server_credential` 同格式、同唯一写入点纪律）；`key_version` 由 `encrypt()` 返回值写入。

### 2.3 `infra.database_query_history`

```sql
CREATE TABLE infra.database_query_history (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    connection_id   bigint       NOT NULL,
    connection_name varchar(64)  NOT NULL,   -- 快照（02 §5.1）
    user_id         bigint       NOT NULL,
    username        varchar(64)  NOT NULL,   -- 快照
    database_name   varchar(63),             -- 快照（连接未指定库时为空）
    sql_text        text         NOT NULL,
    status          varchar(16)  NOT NULL,
    violation_rule  varchar(32),
    row_count       int,
    elapsed_millis  bigint,
    created_at      timestamptz  NOT NULL,

    CONSTRAINT ck_database_query_history_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_database_query_history_connection_positive CHECK (connection_id > 0),
    CONSTRAINT ck_database_query_history_user_positive CHECK (user_id > 0),
    CONSTRAINT ck_database_query_history_status
        CHECK (status IN ('SUCCEEDED', 'TRUNCATED', 'TIMEOUT', 'REJECTED', 'FAILED')),
    CONSTRAINT ck_database_query_history_sql_not_blank CHECK (btrim(sql_text) <> ''),
    -- SQL 上限 64KB（字节——与应用层 SqlText 的 utf8 字节判定**同一口径**）
    CONSTRAINT ck_database_query_history_sql_size CHECK (octet_length(sql_text) <= 65536),
    -- ⚠️⚠️ 状态与计数列**双向**形状（02 §5.1；照 `ck_log_alert_state_shape` 的判据）：
    CONSTRAINT ck_database_query_history_status_shape CHECK (
        (status = 'REJECTED'
            AND violation_rule IS NOT NULL AND row_count IS NULL AND elapsed_millis IS NULL)
     OR (status IN ('SUCCEEDED', 'TRUNCATED')
            AND violation_rule IS NULL AND row_count IS NOT NULL AND row_count >= 0
            AND elapsed_millis IS NOT NULL AND elapsed_millis >= 0)
     OR (status IN ('TIMEOUT', 'FAILED')
            AND violation_rule IS NULL AND row_count IS NULL))
);

CREATE INDEX idx_database_query_history_recent
    ON infra.database_query_history (tenant_id, created_at DESC);
CREATE INDEX idx_database_query_history_conn
    ON infra.database_query_history (tenant_id, connection_id, created_at DESC);
```

**没有 `deleted_at`**：历史是 append-only 记录（`02` §五），删除只有 Housekeeping 的**时间界**
（`DELETE ... WHERE tenant_id = ? AND created_at < cutoff`——`idx_..._recent` 覆盖该路径）。
⚠️ 清理语句的时间判定用 **`epoch` 算术**，不用 `extract(...)`（会话时区坑，`MEMORY.md` 3.1⑧）。

---

## 三、⚠️ 约束与不变式**逐条对账**（02 §3.2/4.2/5.1 ↔ 库层）

> 纪律：**构造器不变式与库层 CHECK 逐条对一遍，不一致必有一边错**。分三档：

| 档 | 含义 | 条目 |
|---|---|---|
| **库层** | 库层拦（应用被绕过也拦得住） | 形状/枚举/范围/唯一/长度/前缀（下表带 ✅） |
| **应用层** | 组合判定或需要 IO（库层表达不了） | serverId 归属（要问 M10）、凭据与连接租户一致（跨行）、params 键白名单（子查询不可入 CHECK）、kind 不可改（**PATCH 路径**） |
| **测试层** | 时序/并发类 | 双引用创建环的三步序（**§3.1**）；清理任务只删过保留期行 |

| 02 不变式 | 库层落点 | 判定 |
|---|---|---|
| 连接名非空/长度/字符 | `ck_..._name_not_blank` / `ck_..._name_length`（**应用层再做字符集**） | ✅ 对账一致 |
| host 形状（禁 `?` `/` 空白） | `ck_..._host_shape`（`~ '[?/\s]'` 取反） | ✅（`~` 而非 `LIKE`——3.1⑤ 纪律） |
| port 范围 | `ck_..._port` | ✅ |
| kind 白名单 | `ck_..._kind` + 应用枚举 | ✅ |
| params 白名单键 | `jsonb_typeof = 'object'`（库层只保形状；**键白名单在应用层**——CHECK 不能用子查询，实测确认） | ✅ 分档说明 |
| database_name 形状 | `ck_..._database_shape` | ✅ |
| 凭据引用非空 | `credential_id NOT NULL` + `> 0` | ✅ |
| 凭据 1:1 | `uk_..._credential`（连接侧）+ `uk_..._credential_connection`（凭据侧）——**两侧都有**（互为防呆） | ✅ |
| 凭据与连接同租户 | **应用层**（跨行判定）+ `03` 集成测试用例 | 登记 |
| username 形状 | `ck_..._username_shape` | ✅ |
| 密文非空 + 前缀 | `ck_..._secret_not_blank` + `ck_..._secret_prefix`（正则） | ✅ |
| rotation/version 非负 | 两条 `ck_...` | ✅ |
| 名称软删后可复用 | 部分唯一索引（`WHERE deleted_at IS NULL`） | ✅ 实测（c24–c26） |
| 历史五态 + 双向形状 | `ck_..._status` + `ck_..._status_shape` | ✅ |
| SQL 非空 + ≤ 64KB | `ck_..._sql_not_blank` + `ck_..._sql_size`（`octet_length`——与应用层同为**字节**口径） | ✅ |

### 3.1 ⚠️ 双引用的<u>创建环</u>与解法「预取主键」（**实现期补记**，2026-10-13）

两侧引用**互相非空且都 `> 0`**（`connection.credential_id` ↔ `credential.connection_id`）——
同一事务内谁先插入都拿不到对方的 id，这是**环**。上面约束表原写的
「先插连接的凭据再插连接」只说对了一半（顺序对了，但没说 id 从哪来）。

**解法（唯一入口，`ConnectionCommandService#create` 逐字）：**

```text
① connectionId = reserveNextId()        // SELECT nextval(...) —— 非事务性，
                                        //   回滚只浪费序号，不会造出悬空引用
② 凭据插入（connection_id = ①，加密后的密文） → 拿到 credId
③ 连接插入（主键 = ①，credential_id = ②）   // mapper.insertWithPk——
                                        //   ⚠️ 普通 insert 对 KeyType.Auto 会忽略显式主键
                                        //   （已读 flex 源码确认：Auto 不进 insertPrimaryKeys）
```

三步同一 `@Transactional`：任一步失败两行都不存在（不存在「孤儿凭据」的中间态）。
`03` 的「测试层」条目由此从「先插凭据再插连接」精确化为上述三步序。

---

## 四、✅「真插一条」预实测（2026-10-13，**39 项 = 14 合法 / 25 被拒，0 与预期不符**）

方法：临时 schema `m17_ddl_probe`（跑完即 DROP）建**与本文逐字同形**的三表 +
`attempt(name, stmt)` 辅助函数（捕获约束违例并回报）——合法插入断言 `EXECUTED`、非法断言 `REJECTED`。

| 组 | 项数 | 明细（期望 → 实测） |
|---|---|---|
| 连接·合法 | 4 | 完整 PG（含 params/服务器）✅ / 完整 MySQL ✅ / 最简（无库名）✅ / 异租户同名 ✅ |
| 连接·非法 | 13 | kind=ORACLE、port=0、port=70000、**host 含 `?`**、host 含空格、host 含 `/`、空名、status=ACTIVE、tenant=0、同租户重名、**凭据复用**、库名含引号、params 为数组 —— 全被对应 CHECK/UK 拒 ✅ |
| 连接·软删 | 3 | 建→软删→**同名重建放行**（部分索引语义）✅ |
| 凭据·合法 | 2 | 正常密文 ✅ / 异租户 ✅ |
| 凭据·非法 | 5 | **明文密码入库**（`ck_..._secret_prefix` 拒——**核心防线**）、空白密文、username 含引号、rotation 负数、**同连接第二条凭据**（1:1 UK 拒）✅ |
| 历史·合法 | 5 | REJECTED / SUCCEEDED / TRUNCATED / TIMEOUT（空耗时）/ FAILED（带耗时）✅ |
| 历史·非法 | 7 | status 不在枚举、SUCCEEDED 缺行数、**REJECTED 却带行数（双向）**、REJECTED 缺规则号、空白 SQL、SQL 超 64KB、TIMEOUT 带规则号 ✅ |

**抽查的精确约束名**（错误消息被截断的补验）：host=`db?options=-c` → `ck_database_connection_host_shape`；
密文=`mypassword123` → `ck_database_credential_secret_prefix`；SQL=65537 字节 → `ck_database_query_history_sql_size`。

**同场跑的对照实验**（V1003 教训再次实证）：

```sql
SELECT 'v1:QUJD' LIKE 'v%:'      -- f  ← LIKE 是整串匹配，永远为假（M10 曾经的事故）
SELECT 'v1:QUJD' ~ '^v[0-9]+:'   -- t  ← 正则才是原意（本表的写法）
```

### 4.1 ⚠️ 本次未测（如实登记，进 `09` 用例）

- **并发**：两个事务同时建同名连接——由 UK 兜底，但**竞争时的错误码映射**（唯一违例 → `DATABASE_CONNECTION_NAME_DUPLICATE`）要集成用例钉住（照既有「假绿：唯一约束用例用递增编码」教训的对照写法）；
- **清理语句**：`DELETE ... created_at < cutoff` 的保留期边界（`epoch` 算术、恰好等于 cutoff 不算过期）——实现期用例；
- **`deleted_at` 与部分索引在 UPDATE 路径的行为**：本轮只测了 INSERT 方向（软删→重建）。实现期补「软删后旧行不可见」的仓储用例。

---

## 五、索引与查询形状（谁在用它们）

| 索引 | 服务的查询 |
|---|---|
| `uk_database_connection_name` | 创建/改名的重名检查；列表按名排序 |
| `uk_database_connection_credential` | 1:1 兜底（应用不需要主动查） |
| `idx_database_connection_tenant` | 连接列表（工作台主页） |
| `idx_database_connection_server` | 「某服务器上有哪些连接」（连接页按服务器筛） |
| `uk_database_credential_connection` | 执行时按 connection 取凭据（**热路径**，唯一索引即点查） |
| `idx_database_query_history_recent` | 历史列表分页（`ORDER BY created_at DESC`）+ Housekeeping 清理 |
| `idx_database_query_history_conn` | 按连接过滤历史；执行写入后回看 |

---

## 六、需同步修改的其它模块

**无新增**（本文只落本模块的表）。`00` §八 的三条（M03 注册 / M05 回写 / M10 零改动）维护原状。

---

## 七、下一步

`04-api-contract.md`：13 个左右的端点（连接 CRUD + test + 元数据四层 + 执行 + 历史 + limits）、
请求/响应信封、16 个错误码的 HTTP 映射（**被截断不是错误**、测试连接是 200 结论信封）、
`confirmed` 二次确认的适用范围（连接/凭据写操作要，执行查询不要——`02` §七 的口径）。
