-- Nexora_Server 服务器核心：分组 / 标签 / 凭据 / 服务器 / 标签关联
-- 依据：docs/modules/Nexora_Server/03-database-design.md §三
--
-- Schema 归属：infra。依据 V1__init_schemas.sql 的注释逐字覆盖
-- 「服务器、资源发现、数据库连接（M10、M11、M17）」——**本模块不新建 schema**。
--
-- ⚠️ 同 schema 不构成跨模块读表的许可：
--    本模块的 SQL 不得 JOIN infra.resource（M11）或 infra.database（M17）。
--    跨模块数据一律走对方的 api 包（Facade）。同 schema 只是物理布局便利。
--
-- ⚠️ 号段 V1000：依据既有 9 个模块「每模块 ×100」的规律（V100 / V200 / … / V900）。
--    实施文档未写这条规则，因此**这是推断**（03-database-design.md §一）。
--
-- 隔离层次（全部表）：
--   tenant_id  租户隔离（强制，**无 DEFAULT 0**）
--   **复合外键** (tenant_id, x)：本模块是第一个用复合外键的模块 ——
--   单列外键**无法阻止跨租户引用**，而那种坏数据能存进去、
--   查询时按 tenant_id 过滤**看不到它**（表现为「一批永远查不出来的行」）。
--   代价：被引用表上需显式 UNIQUE (tenant_id, id)（id 已是主键，看似冗余，
--   但 PostgreSQL 的复合外键**要求目标列上有唯一约束**）。


-- ────────────────────────────────────────────────────────────
-- 1. 服务器分组（**平铺，无层级** —— 00-scope D5）
-- ────────────────────────────────────────────────────────────
-- ⚠️ 刻意没有 parent_id：§20 只说「Server Group」，**没说层级**。
--    做成树会引入「移动子树」「删除级联」「路径物化」等一整类问题
--    （M07 与 M09 各踩过一次）。若确需层级，加列 + 路径是**加法**，不是重构。
CREATE TABLE infra.server_group (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    name        varchar(64)  NOT NULL,
    description varchar(500),
    sort_order  int          NOT NULL DEFAULT 0,
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT uk_server_group_name UNIQUE (tenant_id, name),
    -- 复合外键 (tenant_id, group_id) 的目标 —— 见文件头
    CONSTRAINT uk_server_group_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_server_group_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_server_group_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_server_group_name_length CHECK (char_length(name) <= 64),
    CONSTRAINT ck_server_group_version_non_negative CHECK (version >= 0)
);

COMMENT ON TABLE infra.server_group IS
    '服务器分组（平铺，无层级 —— 00-scope D5）';


-- ────────────────────────────────────────────────────────────
-- 2. 服务器标签（**独立于 M06 的 project_label** —— 00-scope D6）
-- ────────────────────────────────────────────────────────────
-- ⚠️ 不复用 M06 的标签表：M06 的标签以 project_id 为第一维，
--    而**服务器不属于任何项目**。硬套会让 project_id 变成 null，
--    而 M06 的标签表**没有这一列**。
CREATE TABLE infra.server_tag (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    name        varchar(64)  NOT NULL,
    color       varchar(16),
    sort_order  int          NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),

    CONSTRAINT uk_server_tag_name UNIQUE (tenant_id, name),
    CONSTRAINT uk_server_tag_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_server_tag_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_server_tag_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_server_tag_name_length CHECK (char_length(name) <= 64),
    -- 与 M06 的 project_label 同形：#RGB 或 #RRGGBB
    CONSTRAINT ck_server_tag_color_format
        CHECK (color IS NULL OR color ~ '^#[0-9a-fA-F]{3}([0-9a-fA-F]{3})?$')
);

COMMENT ON TABLE infra.server_tag IS
    '服务器标签（独立于 M06 的 project_label —— 服务器不属于任何项目）';


-- ────────────────────────────────────────────────────────────
-- 3. 服务器凭据（**含密文列** —— 本模块最关键的一张表）
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.server_credential (
    id               bigserial    PRIMARY KEY,
    tenant_id        bigint       NOT NULL,
    name             varchar(64)  NOT NULL,
    type             varchar(16)  NOT NULL,
    -- 密文：单一自包含串，格式 v<keyVersion>:base64(nonce||ciphertext||tag)
    encrypted_secret text         NOT NULL,
    -- 主密钥版本：由 SecretCipher.encrypt() 的返回值写入 —— **只有一个写入点**
    key_version      varchar(16)  NOT NULL,
    -- 公钥指纹（仅 SSH_KEY；用于界面显示与去重）
    fingerprint      varchar(128),
    rotation_no      int          NOT NULL DEFAULT 0,
    status           varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    version          bigint       NOT NULL DEFAULT 0,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       varchar(64),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    updated_by       varchar(64),

    CONSTRAINT uk_server_credential_name UNIQUE (tenant_id, name),
    CONSTRAINT uk_server_credential_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_server_credential_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_server_credential_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_server_credential_name_length CHECK (char_length(name) <= 64),

    -- 只有两种类型（02-domain-model D1：不加 SSH_CERTIFICATE）
    CONSTRAINT ck_server_credential_type CHECK (type IN ('SSH_KEY', 'PASSWORD')),

    -- 两态（02-domain-model §3.3）
    CONSTRAINT ck_server_credential_status CHECK (status IN ('ACTIVE', 'RETIRED')),

    CONSTRAINT ck_server_credential_secret_not_blank
        CHECK (btrim(encrypted_secret) <> ''),

    -- ⚠️ 本表最重要的一条约束：密文必须以 v<数字>: 开头。
    --    它拦住「忘了加密、把明文存进去了」这类事故 ——
    --    明文（SSH 私钥以 -----BEGIN 开头，密码是任意串）**不会**是这个形式。
    --    这类事故**不报错**，只有 dump 数据库时才发现。
    --    与 M04 的「jsonb 列用 varchar 写 → 静默拒绝」同一类：
    --    **库层约束是唯一不依赖应用代码正确性的防线**。
    CONSTRAINT ck_server_credential_secret_prefix
        CHECK (encrypted_secret LIKE 'v%:'),

    -- 只有 SSH_KEY 有指纹
    CONSTRAINT ck_server_credential_fingerprint_by_type
        CHECK ((type = 'SSH_KEY' AND fingerprint IS NOT NULL)
            OR (type = 'PASSWORD' AND fingerprint IS NULL)),

    CONSTRAINT ck_server_credential_rotation_non_negative CHECK (rotation_no >= 0),
    CONSTRAINT ck_server_credential_version_non_negative CHECK (version >= 0)
);

COMMENT ON TABLE infra.server_credential IS
    '服务器凭据。密文由 Core 的 SecretCipher 产出；**绝不解密到响应**（00-scope §2.2）';
COMMENT ON COLUMN infra.server_credential.encrypted_secret IS
    '单一自包含密文 v<keyVersion>:base64(nonce||ciphertext||tag)。'
    'nonce 12 字节（NIST SP 800-38D），SecureRandom 生成。'
    '**绝不解密到响应**（「不存在」比「置空」强）';
COMMENT ON COLUMN infra.server_credential.key_version IS
    '主密钥版本。由 SecretCipher.encrypt() 的返回值写入 —— **只有一个写入点**，'
    '因此与密文头里的版本不会分叉';


-- ────────────────────────────────────────────────────────────
-- 4. 服务器（本模块的主实体）
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.server (
    id               bigserial    PRIMARY KEY,
    tenant_id        bigint       NOT NULL,
    name             varchar(128) NOT NULL,
    host             varchar(253) NOT NULL,
    port             int          NOT NULL DEFAULT 22,
    ssh_user         varchar(64)  NOT NULL,
    credential_id    bigint,
    group_id         bigint,
    environment      varchar(16)  NOT NULL DEFAULT 'DEV',
    description      varchar(2000),

    -- 在线状态（**由心跳推导，用户不可直接设置** —— 02-domain-model §2.2 第 4 条）
    online_status    varchar(16)  NOT NULL DEFAULT 'UNKNOWN',
    last_seen_at     timestamptz,

    -- 主机密钥指纹（02-domain-model D3：TOFU + 变更必须显式确认）
    host_key_algorithm     varchar(64),
    host_key_sha256        varchar(64),
    host_key_first_seen_at timestamptz,

    -- OS / Kernel / IP / Hostname（jsonb —— 00-scope §5 第 1 条：**必须专门测它**）
    os_info          jsonb,

    version          bigint       NOT NULL DEFAULT 0,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       varchar(64),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    updated_by       varchar(64),
    deleted_at       timestamptz,
    deleted_by       varchar(64),

    CONSTRAINT uk_server_name UNIQUE (tenant_id, name),
    -- 复合外键 (tenant_id, server_id) 的目标（server_tag_link / server_port 用）
    CONSTRAINT uk_server_tenant_id UNIQUE (tenant_id, id),

    -- ⚠️ 复合外键：单列外键无法阻止跨租户引用（见文件头）
    CONSTRAINT fk_server_group FOREIGN KEY (tenant_id, group_id)
        REFERENCES infra.server_group (tenant_id, id),
    CONSTRAINT fk_server_credential FOREIGN KEY (tenant_id, credential_id)
        REFERENCES infra.server_credential (tenant_id, id),

    CONSTRAINT ck_server_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_server_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_server_name_length CHECK (char_length(name) <= 128),

    CONSTRAINT ck_server_host_not_blank CHECK (btrim(host) <> ''),
    CONSTRAINT ck_server_host_length CHECK (char_length(host) <= 253),

    CONSTRAINT ck_server_port_range CHECK (port BETWEEN 1 AND 65535),

    -- ⚠️ 用户名不以 '-' 开头（防 SSH 参数注入 —— 02-domain-model D4）
    --    两条防线之一：本条是**不依赖实现**的那一条
    --    （若将来换成拼命令行的传输实现，它仍然成立）
    CONSTRAINT ck_server_ssh_user_not_blank CHECK (btrim(ssh_user) <> ''),
    CONSTRAINT ck_server_ssh_user_length CHECK (char_length(ssh_user) <= 64),
    CONSTRAINT ck_server_ssh_user_no_dash_prefix CHECK (ssh_user !~ '^-'),

    CONSTRAINT ck_server_environment CHECK (environment IN ('DEV', 'STAGING', 'PROD')),
    CONSTRAINT ck_server_online_status
        CHECK (online_status IN ('ONLINE', 'OFFLINE', 'UNKNOWN')),

    -- 指纹三元组：要么全有，要么全无（防「半个指纹」这个部分状态）
    CONSTRAINT ck_server_host_key_all_or_none CHECK (
        (host_key_algorithm IS NULL AND host_key_sha256 IS NULL
            AND host_key_first_seen_at IS NULL)
        OR (host_key_algorithm IS NOT NULL AND host_key_sha256 IS NOT NULL
            AND host_key_first_seen_at IS NOT NULL)),

    CONSTRAINT ck_server_version_non_negative CHECK (version >= 0)
);

COMMENT ON TABLE infra.server IS
    '服务器。online_status 由心跳推导，**没有 setter**（用类型强制，不是用校验强制）';
COMMENT ON COLUMN infra.server.host_key_sha256 IS
    '主机密钥指纹（SHA256 Base64，不含 SHA256: 前缀）。'
    '⚠️ **绝不静默更新** —— 指纹变更只能经 confirmHostKeyChange()，'
    '否则 TOFU 退化为「不校验」';

CREATE INDEX idx_server_tenant ON infra.server (tenant_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_server_group  ON infra.server (tenant_id, group_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_server_status ON infra.server (tenant_id, online_status) WHERE deleted_at IS NULL;
-- ⚠️ 本索引服务「凭据退役的前置检查」。漏建它**不会报错**，
--    只表现为检查退化为全表扫 —— 而慢在小数据量下完全看不出来。
--    因此 09-test-plan.md 用例 151 断言它存在。
CREATE INDEX idx_server_credential ON infra.server (credential_id) WHERE deleted_at IS NULL;


-- ────────────────────────────────────────────────────────────
-- 5. 服务器 ↔ 标签关联
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.server_tag_link (
    tenant_id  bigint NOT NULL,
    server_id  bigint NOT NULL,
    tag_id     bigint NOT NULL,

    PRIMARY KEY (server_id, tag_id),
    CONSTRAINT fk_tag_link_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_tag_link_tag FOREIGN KEY (tenant_id, tag_id)
        REFERENCES infra.server_tag (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_tag_link_tenant_positive CHECK (tenant_id > 0)
);

COMMENT ON TABLE infra.server_tag_link IS
    '服务器与标签的关联。⚠️ **软删除不走 CASCADE** —— '
    '服务器被软删除后关联仍在（恢复服务器时标签应当还在）';

CREATE INDEX idx_tag_link_tag ON infra.server_tag_link (tenant_id, tag_id);
