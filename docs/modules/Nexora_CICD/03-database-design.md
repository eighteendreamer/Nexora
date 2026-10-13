# Nexora_CICD（M14）　03　数据库设计

> 承接 `02-domain-model.md`。schema 归属读 **`V1__init_schemas.sql` 第 15 行注释**（不猜）：
> `COMMENT ON SCHEMA devops IS 'CI/CD、部署、制品（M14-M16）';` → 本模块表落 **`devops`**，前缀 `ci_`。
> 迁移段：**V1400–V1499**（已核对全仓无占用）。DDL 已做「真插一条」预实测（§四——**39 项 0 不符**）。

---

## 一、七张表总览

| # | 表 | 类别 | 删除语义 |
|---|---|---|---|
| 1 | `devops.ci_repository` | 聚合 | **软删**（`deleted_at`；部分唯一索引释放名字与 token 路由） |
| 2 | `devops.ci_pipeline` | 聚合 | **软删**（运行历史保留快照） |
| 3 | `devops.ci_pipeline_revision` | append-only | **不删**（随 pipeline 生命周期——运行溯源的锚点） |
| 4 | `devops.ci_variable` | 配置 | 硬删（无历史引用价值；作用域键唯一） |
| 5 | `devops.ci_secret` | 配置 | 硬删（同上；轮换走 `rotation_no+1` 的行内替换） |
| 6 | `devops.ci_run` | 聚合 | **不软删**（保留期滚动删除——`nexora.cicd.run.retention-days`） |
| 7 | `devops.ci_run_log` | append-only | 随 run 保留期删除 |

⚠️ 软引用**无外键**（照全平台约定）：`repository_id` / `pipeline_id` / `runner_server_id` 的归属
由应用层校验（`runner_server_id` 还指向 **M10** 的实体——**执行前每次校验**，`02` §3.1）。

---

## 二、DDL 定稿（=「真插一条」实测通过的那一版）

```sql
-- ── 一、ci_repository ──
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

-- ── 二、ci_pipeline ──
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

-- ── 四、ci_variable ──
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

-- ── 五、ci_secret ──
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

-- ── 六、ci_run ──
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
```

---

## 三、约束与不变式**逐条对账**（02 ↔ 库层）

> 纪律：构造器不变式与库层 CHECK 逐条对一遍，不一致必有一边错。三档：库层 / 应用层 / 测试层。

| 02 不变式 | 库层落点 | 判定 |
|---|---|---|
| repo_url https + 无空白 | `ck_ci_repository_url_shape` | ✅（实测 r03/r04 拒） |
| provider 枚举 | `ck_ci_repository_kind` | ✅（r02） |
| token 哈希形状（防存明文） | `ck_ci_repository_token_shape` + 全局唯一索引 | ✅（r05/r07） |
| 仓库名：租户内唯一、软删释放 | `uk_ci_repository_name` 部分索引 | ✅（r06/r08） |
| pipeline：仓库内唯一、软删释放 | `uk_ci_pipeline_name` 部分索引 | ✅（p07） |
| YAML 非空 ≤64KB 字节 | `ck_ci_pipeline_yaml_not_blank` / `_size`（octet_length） | ✅（p02/p03） |
| parsed/triggers 为对象 | `..._parsed_object` / `..._triggers_object` | ✅（p04） |
| revision ≥1、runner >0 | 两条 CHECK | ✅（p05/p06） |
| 变量/秘密键形状 | 两条 `_key_shape`（正则） | ✅（v05/r09） |
| 值拒换行/NUL、≤4KB | `ck_ci_variable_value_shape`（`!~ E'[\\n\\x00]'`） | ✅（v06/v07） |
| 密文前缀 `v<n>:` | `ck_ci_secret_prefix`（**正则**） | ✅（s02） |
| **作用域键唯一（NULL 去重）** | `COALESCE(pipeline_id, 0)` 表达式索引 | ✅（v02/v03/v04——**此坑的正面用例**） |
| run 五态 + 四触发 | 两条枚举 CHECK | ✅（u08） |
| **run 双向形状** | `ck_ci_run_status_shape`（五态） | ✅（u03/u04/u05 拒、u06/u07 过） |
| **同 pipeline 至多一个活跃 run** | `uk_ci_run_active` 部分唯一索引 | ✅（**u02 实测拦截**） |
| 日志 kind 四值、seq ≥1、payload 非空 | 三条 CHECK + `(run_id, seq)` 唯一 | ✅（l02/l03/l04） |
| 密码/秘密进审计或日志 | **应用层**（D105 脱敏、D111 审计口径） | 登记（`09` 用例） |
| webhook token 路由唯一 | 全局唯一索引 | ✅（r07） |

**应用层档**（库层表达不了，`09` 有集成用例）：`runner_server_id` 归属（问 M10）、
`repository_id`/`pipeline_id` 归属与同租户、secret 与 variable 的**同键冲突**（跨两表——`CI_SECRET_KEY_CONFLICT`）、
`triggers` 的语义（至少一种触发）。

---

## 四、✅「真插一条」预实测（2026-10-13，**39 项 = 11 合法 / 28 被拒，0 与预期不符**）

方法：临时 schema `m14_ddl_probe`（跑完即 DROP）——建与本文**逐字同形**的七表 + `attempt()` 辅助函数；
每个用例断言 `EXPECT_PASS → EXECUTED` / `EXPECT_FAIL → REJECTED`（捕获 SQLSTATE：23514=CHECK、23505=唯一）。

| 组 | 项数 | 关键项（全部明细见 `.wb-tmp-m14/v1400-result.txt`）|
|---|---|---|
| 仓库 | 9 | **r07 token 全局唯一**（跨租户复用被 23505 拒——webhook 路由的承重墙）；r08 软删释放名字 |
| pipeline | 7 | p04 jsonb 类型（数组拒）——jsonb 形状守卫 |
| 变量 | 7 | **v03/v04：`COALESCE` 表达式索引对 NULL 作用域的正确行为**（能建、重复拒） |
| 秘密 | 3 | s02 **明文密文前缀拒**（核心防线） |
| run | 8 | **u02 并发闸门实测拦截**（第二个活跃 run 23505）；u03/u04/u05 双向形状三条违例全拒 |
| 日志 | 4 | l02 同 run seq 唯一 |
| 跨租户 | 1 | 同键在不同租户可共存（表达式索引的租户维度） |

---

## 五、索引与保留（清单）

| 索引 | 用途 |
|---|---|
| `uk_ci_repository_name`（部分） / `uk_ci_repository_token` | 名字唯一 / **webhook 入口路由**（点查） |
| `uk_ci_pipeline_name`（部分） | 仓库内唯一 |
| `uk_ci_revision` | 修订点查（run 溯源：`pipeline_id + revision_no` 直取当时的 YAML） |
| `uk_ci_variable_key` / `uk_ci_secret_key`（COALESCE 表达式） | 注入时的键点查 + 唯一 |
| **`uk_ci_run_active`**（部分） | **并发闸门**（D107）——也是「列活跃 run」的索引 |
| `idx_ci_run_recent` | runs 列表（`tenant + created_at DESC`） |
| `uk_ci_run_log_seq` | 日志分页（`run_id + seq`） |

保留：run + log + 旧 revision 由 `CiHousekeepingTask`（D109）按 `nexora.cicd.run.retention-days`
（缺省 30）滚动删除；**判定用 `epoch` 算术**（MEMORY 3.1⑧——不用 `extract`）。

## 六、下一步

`04-api-contract.md`（~13 端点的形状与状态码）→ `05-permission-matrix`（权限点与四处注册清单）→
其余六份；随后 **M03 四处注册（开工前置）** 与实现开工。
