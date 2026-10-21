-- =============================================================
-- Nexora_AI（M22）核心表
-- 依据：docs/modules/Nexora_AI/02-domain-model.md + 03-database-design.md
-- 版本段：2200–2299（M21 占 2100–2199、M23 占 2300–2399）
-- Schema：platform（V1__init_schemas.sql 注释：「通知、对象存储、计费、AI、插件（M19-M23）」）
--
-- ⚠️ 4 张表 / 5 条库层闸门（每条都在 03 的「真插一条」里验过）
-- ⚠️ 本模块**没有** conversation / message 表（00 §二 #4：§32 第一句否掉独立聊天窗口）
-- =============================================================

-- ─────────────────────────────────────────────────────────────
-- 1. Provider（平台级：tenant_id 恒 0）
-- ⚠️ api_key 存**密文**（Core 的 SecretCipher 产出，形如 v1:base64(...)）
-- ⚠️ 响应体永不返回它（连掩码都不给 —— 01 D2205）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE platform.ai_provider (
    id                   BIGSERIAL    PRIMARY KEY,
    tenant_id            BIGINT       NOT NULL DEFAULT 0,
    code                 VARCHAR(32)  NOT NULL,
    kind                 VARCHAR(32)  NOT NULL,
    base_url             VARCHAR(500) NOT NULL,
    model                VARCHAR(100) NOT NULL,
    encrypted_api_key    VARCHAR(1024),
    timeout_seconds      INT          NOT NULL DEFAULT 30,
    max_output_tokens    INT          NOT NULL DEFAULT 2048,
    supports_json_schema BOOLEAN      NOT NULL DEFAULT FALSE,
    enabled              BOOLEAN      NOT NULL DEFAULT TRUE,
    version              BIGINT       NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uk_ai_provider_code UNIQUE (code),
    -- 闸门 ①：code 形状（与领域层 ProviderCode 同源）
    CONSTRAINT ck_ai_provider_code CHECK (code ~ '^[a-z][a-z0-9-]{1,31}$'),
    CONSTRAINT ck_ai_provider_kind CHECK (kind IN ('OPENAI_COMPATIBLE')),
    -- 闸门 ②：base_url 必须是 http(s) 且**不以 / 结尾**（拼 /chat/completions 会出 //）
    CONSTRAINT ck_ai_provider_base_url
        CHECK (base_url ~ '^https?://' AND base_url !~ '/$'),
    CONSTRAINT ck_ai_provider_timeout CHECK (timeout_seconds BETWEEN 1 AND 120),
    CONSTRAINT ck_ai_provider_max_tokens CHECK (max_output_tokens BETWEEN 1 AND 32768),
    -- 平台级：tenant_id 只能是 0（01 D2212）
    CONSTRAINT ck_ai_provider_platform CHECK (tenant_id = 0)
);

-- ─────────────────────────────────────────────────────────────
-- 2. 调用记录（租户级、append-only）
-- ⚠️ 只存 request_digest（SHA-256），**不存 prompt 原文**（01 D2206）
-- ⚠️ 日上限靠 (tenant_id, created_at) 计数（01 D2207）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE platform.ai_invocation (
    id                BIGSERIAL    PRIMARY KEY,
    tenant_id         BIGINT       NOT NULL,
    provider_id       BIGINT       NOT NULL,
    provider_code     VARCHAR(32)  NOT NULL,
    model             VARCHAR(100) NOT NULL,
    purpose           VARCHAR(32)  NOT NULL,
    status            VARCHAR(16)  NOT NULL,
    prompt_tokens     INT          NOT NULL DEFAULT 0,
    completion_tokens INT          NOT NULL DEFAULT 0,
    tokens_estimated  BOOLEAN      NOT NULL DEFAULT FALSE,
    latency_ms        INT          NOT NULL DEFAULT 0,
    error_code        VARCHAR(64),
    request_digest    CHAR(64)     NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_ai_invocation_purpose
        CHECK (purpose IN ('OPS_ANALYSIS', 'SQL_GENERATION', 'REPORT_DRAFT')),
    -- ⚠️ 只有 2 态、**没有 PENDING**：调用是同步的，记录在拿到结果后才落库
    --    （写 PENDING 再改 = 把「不可变事实」变成可变表 —— 02 §3.1）
    CONSTRAINT ck_ai_invocation_status CHECK (status IN ('SUCCEEDED', 'FAILED')),
    CONSTRAINT ck_ai_invocation_tokens CHECK (prompt_tokens >= 0 AND completion_tokens >= 0),
    CONSTRAINT ck_ai_invocation_latency CHECK (latency_ms >= 0),
    -- 闸门 ③：digest 必须是 64 位小写 hex
    CONSTRAINT ck_ai_invocation_digest CHECK (request_digest ~ '^[0-9a-f]{64}$'),
    -- 成功就必须没有 error_code；失败必须有（防止「失败但没原因」）
    CONSTRAINT ck_ai_invocation_error
        CHECK ((status = 'FAILED') = (error_code IS NOT NULL))
);

CREATE INDEX idx_ai_invocation_tenant_time
    ON platform.ai_invocation (tenant_id, created_at DESC);

-- ─────────────────────────────────────────────────────────────
-- 3. 分析结论（AI Ops 的产出；⚠️ 每一行都是**成功**的结论 —— 02 §3.2）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE platform.ai_analysis (
    id            BIGSERIAL    PRIMARY KEY,
    tenant_id     BIGINT       NOT NULL,
    subject       VARCHAR(200) NOT NULL,
    summary       TEXT         NOT NULL,
    findings      JSONB        NOT NULL,
    invocation_id BIGINT       NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

    -- 闸门 ④：findings 必须是非空数组（空结论 = 模型没给出东西）
    CONSTRAINT ck_ai_analysis_findings
        CHECK (jsonb_typeof(findings) = 'array' AND jsonb_array_length(findings) > 0),
    CONSTRAINT ck_ai_analysis_subject CHECK (length(btrim(subject)) > 0),
    CONSTRAINT ck_ai_analysis_summary CHECK (length(btrim(summary)) > 0)
);

CREATE INDEX idx_ai_analysis_tenant_time
    ON platform.ai_analysis (tenant_id, created_at DESC);

-- ─────────────────────────────────────────────────────────────
-- 4. SQL 提案（NL → SQL 的产物；唯一有演进的状态机）
-- ⚠️ connection_id 是 M17 的 id，**不建跨模块外键**
-- ─────────────────────────────────────────────────────────────
CREATE TABLE platform.ai_sql_proposal (
    id                 BIGSERIAL    PRIMARY KEY,
    tenant_id          BIGINT       NOT NULL,
    connection_id      BIGINT       NOT NULL,
    natural_language   VARCHAR(2000) NOT NULL,
    generated_sql      TEXT         NOT NULL,
    validation_passed  BOOLEAN      NOT NULL,
    validation_message VARCHAR(500),
    status             VARCHAR(16)  NOT NULL,
    executed_rows      INT,
    invocation_id      BIGINT       NOT NULL,
    version            BIGINT       NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_ai_proposal_status
        CHECK (status IN ('PROPOSED', 'EXECUTED', 'REJECTED', 'FAILED')),
    -- 闸门 ⑤：执行过就必须有行数；未执行就必须没有
    CONSTRAINT ck_ai_proposal_rows
        CHECK ((status = 'EXECUTED') = (executed_rows IS NOT NULL)),
    -- 校验不通过必须有原因（人能看懂的那句话）
    CONSTRAINT ck_ai_proposal_validation
        CHECK (validation_passed OR validation_message IS NOT NULL)
);

CREATE INDEX idx_ai_sql_proposal_tenant_time
    ON platform.ai_sql_proposal (tenant_id, created_at DESC);
