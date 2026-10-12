-- V1700：Nexora_Database（M17）核心表 —— 连接 / 凭据 / 查询历史
--
-- 依据：实施文档 §27（业务与技术）/ §62（查询限制）/ §57（Secrets），
--      以及 `docs/modules/Nexora_Database/` 的 `00`–`03`（本迁移的权威来源）。
--
-- ## schema 归属：infra（**与 M10/M11 共用**）
--
-- 读 `V1__init_schemas.sql` 的权威注释（不猜）：
--     COMMENT ON SCHEMA infra IS '服务器、资源发现、数据库连接（M10、M11、M17）';
--
-- ⚠️ 因此表名**必须带 `database_` 前缀** —— 同 schema 三模块
--    （`server_` / `resource_` / `database_`）互不撞名（照 V1300 的先例论证）。
--
-- ## ⚠️ 与 V1000/V1200/V1300 同约定：表间用**软引用**（不建外键）
--
-- 理由相同：`server_id` 指向 M10 的表（跨模块），`credential_id` / `connection_id`
-- 的一致性由应用的「先插父行（同事务）」保证 + 集成测试断言。
-- ⚠️ 本模块**有删除路径**（连接软删）——但历史**永不删连接行**（软删保留），
--    因此 `database_query_history` 的引用不会成为孤儿。
--
-- ## ⚠️ 三张表的删除语义各不相同（看清楚）
--
--   · `database_connection`：**软删**（`deleted_at` + 部分唯一索引释放名字）；
--   · `database_credential`：随连接**连带软删**（同事务）；
--   · `database_query_history`：**append-only，没有 `deleted_at`** ——
--     只有 Housekeeping 按保留期做的**时间界删除**（`created_at < cutoff`）。
--
-- ## ⚠️ 不许出现「美元符紧跟左花括号」
--
-- Flyway 会把它当占位符（`MEMORY.md` 3.1）——本文件用不到，写下备忘。
--
-- ## ⚠️ 本文件的 DDL 已做过「真插一条」预实测
--
-- 39 项 = 14 合法 / 25 被拒、0 与预期不符（`03` §四；含「明文密码被
-- `ck_database_credential_secret_prefix` 拒」的核心防线）。
--

-- ============================================================
-- 一、database_connection（数据库连接）
-- ============================================================

CREATE TABLE infra.database_connection (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    name           varchar(64)  NOT NULL,
    kind           varchar(16)  NOT NULL,
    host           varchar(255) NOT NULL,
    port           int          NOT NULL,
    database_name  varchar(63),
    -- 连接参数（键白名单在应用层 —— PG 的 CHECK 不能用子查询，03 §三 已对账）
    params         jsonb        NOT NULL DEFAULT '{}',
    -- 信息性引用（哪台机器上）；归属由应用层经 M10 校验
    server_id      bigint,
    -- 凭据引用（1:1，非空 —— 创建必须同事务先建凭据）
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
    -- ⚠️ host 注入面（01 D103）：禁 `?`（URL 参数）/ `/`（路径）/ 空白
    --    —— 库层第二道闸（应用层还有 HostName 值对象）
    CONSTRAINT ck_database_connection_host_shape
        CHECK (host !~ '[?/\s]' AND char_length(host) <= 255),
    CONSTRAINT ck_database_connection_database_shape CHECK (
        database_name IS NULL
     OR (btrim(database_name) <> '' AND database_name !~ '["\s]'
         AND char_length(database_name) <= 63)),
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

COMMENT ON TABLE infra.database_connection IS
    '数据库连接（M17）。kind 不可变；凭据 1:1（两侧唯一索引互为防呆）；'
    'host 禁 ? / / / 空白（注入面闸门，01 D103）';

-- ============================================================
-- 二、database_credential（数据库凭据 —— 1:1 连接）
-- ============================================================

CREATE TABLE infra.database_credential (
    id               bigserial    PRIMARY KEY,
    tenant_id        bigint       NOT NULL,
    connection_id    bigint       NOT NULL,
    -- 账号名是**明文列**（它不是秘密：界面与审计都要显示「用哪个账号连的」）
    username         varchar(128) NOT NULL,
    -- 密文：单一自包含串 v<keyVersion>:base64(nonce||ciphertext||tag)（Core SecretCipher 产出）
    encrypted_secret text         NOT NULL,
    -- 主密钥版本：由 SecretCipher.encrypt() 的返回值写入 —— **只有一个写入点**
    key_version      varchar(16)  NOT NULL,
    -- 轮换计数（每次替换 +1 —— 「换过几把」可追溯）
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

COMMENT ON TABLE infra.database_credential IS
    '数据库凭据（M17）。密文由 Core SecretCipher 产出（v<keyVersion>:...）；'
    '**绝不解密到响应**（01 D113：响应 DTO 里根本没有该字段）';
COMMENT ON COLUMN infra.database_credential.encrypted_secret IS
    '单一自包含密文 v<keyVersion>:base64(nonce||ciphertext||tag)。'
    '⚠️ 前缀 CHECK 必须用正则（V1003 的 LIKE 事故）。';

-- ============================================================
-- 三、database_query_history（查询历史 —— append-only）
-- ============================================================

CREATE TABLE infra.database_query_history (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    connection_id   bigint       NOT NULL,
    -- 快照列（02 §5.1）：连接改名/软删后旧史仍可读，且显示「当时的名字」
    connection_name varchar(64)  NOT NULL,
    user_id         bigint       NOT NULL,
    username        varchar(64)  NOT NULL,
    -- 执行时的默认库名快照（连接未指定库时为 NULL）
    database_name   varchar(63),
    sql_text        text         NOT NULL,
    status          varchar(16)  NOT NULL,
    -- 被拒时命中的检查器规则号 R1–R6（其余状态为 NULL）
    violation_rule  varchar(32),
    -- 返回行数（成功族必非空）
    row_count       int,
    -- 耗时毫秒（成功族必非空；超时/失败可空 —— 02 §5.1）
    elapsed_millis  bigint,
    created_at      timestamptz  NOT NULL,

    CONSTRAINT ck_database_query_history_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_database_query_history_connection_positive CHECK (connection_id > 0),
    CONSTRAINT ck_database_query_history_user_positive CHECK (user_id > 0),
    CONSTRAINT ck_database_query_history_status
        CHECK (status IN ('SUCCEEDED', 'TRUNCATED', 'TIMEOUT', 'REJECTED', 'FAILED')),
    CONSTRAINT ck_database_query_history_sql_not_blank CHECK (btrim(sql_text) <> ''),
    -- SQL 上限 64KB（字节 —— 与应用层 SqlText 的 utf8 字节判定**同一口径**）
    CONSTRAINT ck_database_query_history_sql_size CHECK (octet_length(sql_text) <= 65536),
    -- ⚠️⚠️ 状态与计数列**双向**形状（02 §5.1；照 ck_log_alert_state_shape 的判据）：
    --    被拒 → 必有规则号、必无计数；成功族 → 必无规则号、必有行数与耗时；
    --    超时/失败 → 必无规则号、必无行数（耗时允许有 —— 「在第 N ms 中止」是已知信息）
    CONSTRAINT ck_database_query_history_status_shape CHECK (
        (status = 'REJECTED'
            AND violation_rule IS NOT NULL AND row_count IS NULL AND elapsed_millis IS NULL)
     OR (status IN ('SUCCEEDED', 'TRUNCATED')
            AND violation_rule IS NULL AND row_count IS NOT NULL AND row_count >= 0
            AND elapsed_millis IS NOT NULL AND elapsed_millis >= 0)
     OR (status IN ('TIMEOUT', 'FAILED')
            AND violation_rule IS NULL AND row_count IS NULL))
);

-- 历史列表分页（ORDER BY created_at DESC）+ Housekeeping 的按时间清理都走它
CREATE INDEX idx_database_query_history_recent
    ON infra.database_query_history (tenant_id, created_at DESC);
-- 按连接过滤历史
CREATE INDEX idx_database_query_history_conn
    ON infra.database_query_history (tenant_id, connection_id, created_at DESC);

COMMENT ON TABLE infra.database_query_history IS
    '查询历史（M17，append-only）。无 deleted_at —— 只有 Housekeeping 的保留期时间界删除；'
    '连接名/用户名是**写入时刻的快照**（02 §5.1）';
