-- V1400：Nexora_CICD（M14）核心表 —— 仓库 / 流水线 / 修订 / 变量 / 秘密 / 运行 / 运行日志
--
-- 依据：实施文档 §24（CI/CD）/ §34（页面）/ §57（pipeline_secret）/ §58（危险命令，经 M10 生效），
--      以及 `docs/modules/Nexora_CICD/` 的 `00`–`03`（本迁移的权威来源）。
--
-- ## schema 归属：devops（**与 M15/M16 共用**）
--
-- 读 `V1__init_schemas.sql` 的权威注释（不猜，第 15 行逐字）：
--     COMMENT ON SCHEMA devops IS 'CI/CD、部署、制品（M14-M16）';
--
-- ## ⚠️ 与全仓同约定：表间用**软引用**（不建外键）
--
-- `repository_id` / `pipeline_id` / `runner_server_id` 都是软引用——
-- 后者还指向 **M10** 的实体（跨模块）：执行前**每次**校验归属与存在（`02` §3.1）。
--
-- ## ⚠️ 七张表的删除语义各不相同（看清楚）
--
--   · `ci_repository` / `ci_pipeline`：**软删**（`deleted_at` + 部分唯一索引释放名字）；
--   · `ci_pipeline_revision`：**append-only，不删**（运行溯源的锚点：按 `pipeline_id + revision_no`
--     直取「这条 run 当时用的 YAML」）；随 pipeline 生命周期（软删后仍可回溯）。
--   · `ci_variable` / `ci_secret`：**硬删**（无历史引用价值；秘密轮换走 `rotation_no + 1` 的行内替换）。
--   · `ci_run`：**不软删**（保留期滚动删除——`nexora.cicd.run.retention-days`，缺省 30）；
--     ⚠️ **没有 `deleted_at`**：它的「消失」只有一种原因——超期。
--   · `ci_run_log`：随 run 保留期删除（**先脱敏后落库**——D105 在写侧，本层不参与）。
--
-- ## ⚠️ 两条「此坑的正面用例」（照 MEMORY 3.1⑥）
--
--   1. `ci_variable` / `ci_secret` 的**作用域键唯一**：可空列（`pipeline_id`）进唯一索引会让
--      去重失效（两个 NULL 不相等）→ **必须用 `COALESCE(pipeline_id, 0)` 表达式索引**
--      （「39 项真插一条」的 v02/v03/v04 已实测此写法的正确行为）。
--   2. `ci_secret.encrypted_value` 的密文前缀用**正则 `~ '^v[0-9]+:'`** 而非 `LIKE`——
--      `LIKE 'v%:'` 是整串匹配（V1003 的教训，s02 实测拒明文）。
--
-- ## ⚠️ 不许出现「美元符紧跟左花括号」
--
-- Flyway 会把它当占位符（MEMORY 3.1④）——本文件用不到，写下备忘。
--
-- ## ✅ 「真插一条」预实测（2026-10-13）
--
-- DDL 已在本机 PG 的临时 schema 实测 **39 项 = 11 合法 / 28 被拒，0 与预期不符**
-- （明细 `.wb-tmp-m14/v1400-result.txt`；`03` §四 的账）——本文件与那一版**逐字同形**。

-- ── 一、ci_repository（聚合 —— 软删）──
CREATE TABLE devops.ci_repository (
    id                 bigserial    PRIMARY KEY,
    tenant_id          bigint       NOT NULL,
    name               varchar(64)  NOT NULL,
    provider_kind      varchar(16)  NOT NULL,
    repo_url           varchar(512) NOT NULL,
    default_branch     varchar(128) NOT NULL,
    webhook_token_hash varchar(64)  NOT NULL,
    checkout_secret_key varchar(64),
    enabled            boolean      NOT NULL DEFAULT true,
    version            bigint       NOT NULL DEFAULT 0,
    created_by         varchar(64),
    created_at         timestamptz  NOT NULL,
    updated_by         varchar(64),
    updated_at         timestamptz  NOT NULL,
    deleted_at         timestamptz,
    CONSTRAINT ck_ci_repository_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_ci_repository_kind CHECK (provider_kind IN ('GITEA', 'GITLAB', 'GITHUB')),
    CONSTRAINT ck_ci_repository_url_shape
        CHECK (repo_url ~ '^https://' AND repo_url !~ '\s' AND char_length(repo_url) <= 512),
    CONSTRAINT ck_ci_repository_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_ci_repository_name_length CHECK (char_length(name) <= 64),
    CONSTRAINT ck_ci_repository_branch_not_blank CHECK (btrim(default_branch) <> ''),
    CONSTRAINT ck_ci_repository_secret_key_shape
        CHECK (checkout_secret_key IS NULL OR checkout_secret_key ~ '^[A-Z][A-Z0-9_]{0,63}$'),
    CONSTRAINT ck_ci_repository_version_non_negative CHECK (version >= 0),
    -- token 只存哈希（写侧 SHA-256 hex——形状 CHECK 顺带防「顺手存明文」）
    CONSTRAINT ck_ci_repository_token_shape CHECK (webhook_token_hash ~ '^[0-9a-f]{64}$')
);
CREATE UNIQUE INDEX uk_ci_repository_name ON devops.ci_repository (tenant_id, name) WHERE deleted_at IS NULL;
-- ⚠️ token 全局唯一：webhook 的 URL 只有 provider+token（无 repoId）——它必须能唯一定位一个仓库
CREATE UNIQUE INDEX uk_ci_repository_token ON devops.ci_repository (webhook_token_hash);

-- ── 二、ci_pipeline（聚合 —— 软删）──
CREATE TABLE devops.ci_pipeline (
    id               bigserial    PRIMARY KEY,
    tenant_id        bigint       NOT NULL,
    repository_id    bigint       NOT NULL,
    name             varchar(64)  NOT NULL,
    yaml_text        text         NOT NULL,      -- 原文（≤64KB 字节——与 M17 SqlText 同尺）
    parsed_json      jsonb        NOT NULL,      -- 解析快照（键集合恰好=record 分量——02 §3.2）
    revision_no      int          NOT NULL,      -- 每次保存 +1（聚合唯一自增处）
    triggers         jsonb        NOT NULL,      -- 触发配置（形状 04 定稿）
    runner_server_id bigint       NOT NULL,      -- Runner = M10 服务器（执行前校验归属）
    enabled          boolean      NOT NULL DEFAULT true,
    version          bigint       NOT NULL DEFAULT 0,
    created_by       varchar(64),
    created_at       timestamptz  NOT NULL,
    updated_by       varchar(64),
    updated_at       timestamptz  NOT NULL,
    deleted_at       timestamptz,
    CONSTRAINT ck_ci_pipeline_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_ci_pipeline_repo_positive CHECK (repository_id > 0),
    CONSTRAINT ck_ci_pipeline_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_ci_pipeline_yaml_not_blank CHECK (btrim(yaml_text) <> ''),
    CONSTRAINT ck_ci_pipeline_yaml_size CHECK (octet_length(yaml_text) <= 65536),
    CONSTRAINT ck_ci_pipeline_parsed_object CHECK (jsonb_typeof(parsed_json) = 'object'),
    CONSTRAINT ck_ci_pipeline_triggers_object CHECK (jsonb_typeof(triggers) = 'object'),
    CONSTRAINT ck_ci_pipeline_revision_positive CHECK (revision_no >= 1),
    CONSTRAINT ck_ci_pipeline_runner_positive CHECK (runner_server_id > 0),
    CONSTRAINT ck_ci_pipeline_version_non_negative CHECK (version >= 0)
);
CREATE UNIQUE INDEX uk_ci_pipeline_name
    ON devops.ci_pipeline (tenant_id, repository_id, name) WHERE deleted_at IS NULL;

-- ── 三、ci_pipeline_revision（append-only）──
CREATE TABLE devops.ci_pipeline_revision (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    pipeline_id  bigint       NOT NULL,
    revision_no  int          NOT NULL,
    yaml_text    text         NOT NULL,
    created_by   varchar(64),
    created_at   timestamptz  NOT NULL,
    CONSTRAINT ck_ci_revision_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_ci_revision_pipeline_positive CHECK (pipeline_id > 0),
    CONSTRAINT ck_ci_revision_no_positive CHECK (revision_no >= 1),
    CONSTRAINT ck_ci_revision_yaml_not_blank CHECK (btrim(yaml_text) <> '')
);
CREATE UNIQUE INDEX uk_ci_revision ON devops.ci_pipeline_revision (pipeline_id, revision_no);

-- ── 四、ci_variable（配置 —— 硬删）──
CREATE TABLE devops.ci_variable (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    pipeline_id    bigint,                       -- NULL = 租户级（作用域）
    variable_key   varchar(64)  NOT NULL,
    variable_value text         NOT NULL,
    version        bigint       NOT NULL DEFAULT 0,
    created_by     varchar(64),
    created_at     timestamptz  NOT NULL,
    updated_by     varchar(64),
    updated_at     timestamptz  NOT NULL,
    CONSTRAINT ck_ci_variable_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_ci_variable_scope_positive CHECK (pipeline_id IS NULL OR pipeline_id > 0),
    CONSTRAINT ck_ci_variable_key_shape CHECK (variable_key ~ '^[A-Z][A-Z0-9_]{0,63}$'),
    -- 值拒换行/NUL（E1a 定型）+ ≤4KB
    CONSTRAINT ck_ci_variable_value_shape
        CHECK (btrim(variable_value) <> '' AND variable_value !~ E'[\\n\\x00]'
               AND octet_length(variable_value) <= 4096),
    CONSTRAINT ck_ci_variable_version_non_negative CHECK (version >= 0)
);
-- ⚠️ 可空列（pipeline_id）进唯一索引 → 去重失效（两个 NULL 不相等）→ **COALESCE 表达式索引**
--    （MEMORY 3.1⑥——实测：v03/v04 两例证明此写法正确）
CREATE UNIQUE INDEX uk_ci_variable_key ON devops.ci_variable (tenant_id, COALESCE(pipeline_id, 0), variable_key);

-- ── 五、ci_secret（配置 —— 硬删；值 write-only）──
CREATE TABLE devops.ci_secret (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    pipeline_id     bigint,
    secret_key      varchar(64)  NOT NULL,
    encrypted_value text         NOT NULL,       -- §57 的 pipeline_secret（Core SecretCipher 密文）
    key_version     varchar(16)  NOT NULL,
    rotation_no     int          NOT NULL DEFAULT 0,
    version         bigint       NOT NULL DEFAULT 0,
    created_by      varchar(64),
    created_at      timestamptz  NOT NULL,
    updated_by      varchar(64),
    updated_at      timestamptz  NOT NULL,
    CONSTRAINT ck_ci_secret_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_ci_secret_scope_positive CHECK (pipeline_id IS NULL OR pipeline_id > 0),
    CONSTRAINT ck_ci_secret_key_shape CHECK (secret_key ~ '^[A-Z][A-Z0-9_]{0,63}$'),
    -- ⚠️ 密文前缀**用正则不用 LIKE**（V1003 教训——同场对照已做过）
    CONSTRAINT ck_ci_secret_prefix CHECK (encrypted_value ~ '^v[0-9]+:'),
    CONSTRAINT ck_ci_secret_rotation_non_negative CHECK (rotation_no >= 0),
    CONSTRAINT ck_ci_secret_version_non_negative CHECK (version >= 0)
);
CREATE UNIQUE INDEX uk_ci_secret_key ON devops.ci_secret (tenant_id, COALESCE(pipeline_id, 0), secret_key);

-- ── 六、ci_run（聚合 —— 不软删，保留期滚动删除）──
CREATE TABLE devops.ci_run (
    id                     bigserial    PRIMARY KEY,
    tenant_id              bigint       NOT NULL,
    pipeline_id            bigint       NOT NULL,
    pipeline_name_snapshot varchar(64)  NOT NULL,
    repository_id          bigint       NOT NULL,
    revision_no            int          NOT NULL,
    runner_server_id       bigint       NOT NULL,
    trigger_kind           varchar(16)  NOT NULL,
    triggered_by           varchar(128) NOT NULL,
    status                 varchar(16)  NOT NULL,
    failed_step_name       varchar(128),
    cancel_requested       boolean      NOT NULL DEFAULT false,
    started_at             timestamptz,
    finished_at            timestamptz,
    retry_of_run_id        bigint,
    created_at             timestamptz  NOT NULL,
    updated_at             timestamptz  NOT NULL,
    CONSTRAINT ck_ci_run_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_ci_run_pipeline_positive CHECK (pipeline_id > 0),
    CONSTRAINT ck_ci_run_repo_positive CHECK (repository_id > 0),
    CONSTRAINT ck_ci_run_revision_positive CHECK (revision_no >= 1),
    CONSTRAINT ck_ci_run_runner_positive CHECK (runner_server_id > 0),
    CONSTRAINT ck_ci_run_trigger CHECK (trigger_kind IN ('MANUAL', 'WEBHOOK', 'SCHEDULE', 'RETRY')),
    CONSTRAINT ck_ci_run_status CHECK (status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED')),
    -- 双向形状（02 §4.3 的表——五态各一条）
    CONSTRAINT ck_ci_run_status_shape CHECK (
        (status = 'PENDING' AND started_at IS NULL AND finished_at IS NULL AND failed_step_name IS NULL)
     OR (status = 'RUNNING' AND started_at IS NOT NULL AND finished_at IS NULL AND failed_step_name IS NULL)
     OR (status = 'SUCCEEDED' AND started_at IS NOT NULL AND finished_at IS NOT NULL AND failed_step_name IS NULL)
     OR (status = 'FAILED' AND started_at IS NOT NULL AND finished_at IS NOT NULL AND failed_step_name IS NOT NULL)
     OR (status = 'CANCELLED' AND finished_at IS NOT NULL AND failed_step_name IS NULL)
    )
);
-- ⚠️⚠️ **并发闸门**（D107 的落点）：同一 pipeline 至多一个活跃 run（PENDING/RUNNING 各一行）——
--    条件插入：影响 0 行 = 被抢先 → 409「已有运行中的 run #N」（照「只能一个人领到」先例）
CREATE UNIQUE INDEX uk_ci_run_active ON devops.ci_run (pipeline_id) WHERE status IN ('PENDING', 'RUNNING');
CREATE INDEX idx_ci_run_recent ON devops.ci_run (tenant_id, created_at DESC);

-- ── 七、ci_run_log（append-only）──
CREATE TABLE devops.ci_run_log (
    id         bigserial    PRIMARY KEY,
    tenant_id  bigint       NOT NULL,
    run_id     bigint       NOT NULL,
    seq        int          NOT NULL,
    kind       varchar(16)  NOT NULL,
    step_name  varchar(128),
    payload    text         NOT NULL,
    truncated  boolean      NOT NULL DEFAULT false,
    created_at timestamptz  NOT NULL,
    CONSTRAINT ck_ci_run_log_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_ci_run_log_run_positive CHECK (run_id > 0),
    CONSTRAINT ck_ci_run_log_seq_positive CHECK (seq >= 1),
    CONSTRAINT ck_ci_run_log_kind CHECK (kind IN ('RUN_META', 'STEP_STARTED', 'STEP_OUTPUT', 'STEP_FINISHED')),
    CONSTRAINT ck_ci_run_log_payload_not_blank CHECK (btrim(payload) <> '')
);
CREATE UNIQUE INDEX uk_ci_run_log_seq ON devops.ci_run_log (run_id, seq);
