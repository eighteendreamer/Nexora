-- Nexora_Report（M18）核心表
-- 依据：docs/modules/Nexora_Report/02-domain-model.md（3 聚合）
-- 版本段：1800–1899（M17 占 1700–1799、M19 占 1900–1999）
-- Schema：data（V1__init_schemas.sql：'数据集、报表、Dashboard（M18）'）

-- ─────────────────────────────────────────────────────────────
-- 1. 数据集（一条只读 SQL + 参数定义 + 列快照）
-- ⚠️ connection_id 是 M17 的 id，**不建跨模块外键**（AGENTS.md：模块自持数据库对象）
-- ⚠️ validated_at 与 columns_snapshot **必须成对**（未校验就没有列快照）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE data.dataset (
    id                BIGSERIAL    PRIMARY KEY,
    tenant_id         BIGINT       NOT NULL,
    name              VARCHAR(64)  NOT NULL,
    description       VARCHAR(200),
    connection_id     BIGINT       NOT NULL,
    sql_text          TEXT         NOT NULL,
    parameters        JSONB,
    columns_snapshot  JSONB,
    validated_at      TIMESTAMPTZ,
    version           BIGINT       NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at        TIMESTAMPTZ,

    -- 名称形状：非空（trim 后）、无首尾空白（规范形态）、无控制字符
    CONSTRAINT ck_report_dataset_name_shape CHECK (
        btrim(name) <> '' AND btrim(name) = name AND name !~ '[[:cntrl:]]'
    ),
    -- SQL 形状：非空、≤ 20000、无 NUL（⚠️ chr(0) 在 PG 的 text 里存不进去，
    -- 这条是**防御性**的：真正的 NUL 拒绝在应用层（值对象））
    CONSTRAINT ck_report_dataset_sql_shape CHECK (
        btrim(sql_text) <> '' AND char_length(sql_text) <= 20000
    ),
    -- 参数：null 或数组，最多 20 个
    CONSTRAINT ck_report_dataset_parameters CHECK (
        parameters IS NULL
        OR (jsonb_typeof(parameters) = 'array' AND jsonb_array_length(parameters) <= 20)
    ),
    -- 列快照：null 或非空数组（校验过就至少有 1 列）
    CONSTRAINT ck_report_dataset_columns CHECK (
        columns_snapshot IS NULL
        OR (jsonb_typeof(columns_snapshot) = 'array'
            AND jsonb_array_length(columns_snapshot) >= 1)
    ),
    -- ⚠️ 双向：有校验时刻 ⟺ 有列快照
    CONSTRAINT ck_report_dataset_validated_shape CHECK (
        (validated_at IS NOT NULL AND columns_snapshot IS NOT NULL)
        OR (validated_at IS NULL AND columns_snapshot IS NULL)
    )
);

-- 名字唯一（⚠️ 软删后释放 → 部分唯一索引）
CREATE UNIQUE INDEX uk_report_dataset_name
    ON data.dataset (tenant_id, name)
    WHERE deleted_at IS NULL;

-- 列表（租户 + 时间倒序）
CREATE INDEX idx_report_dataset_list
    ON data.dataset (tenant_id, created_at DESC)
    WHERE deleted_at IS NULL;

COMMENT ON TABLE data.dataset IS
    '数据集：只读 SQL + 参数定义 + 列快照；⚠️ connection_id 指向 M17，不建 FK';
COMMENT ON COLUMN data.dataset.columns_snapshot IS
    '校验通过后的列元数据（name/typeName/kind）；⚠️ 改 SQL 或换连接时**必须清空**';

-- ─────────────────────────────────────────────────────────────
-- 2. 图表（数据集 + 类型 + 维度 + 度量）
-- ⚠️ dataset_id 建 FK（同模块内）—— 跨模块才不建
-- ─────────────────────────────────────────────────────────────
CREATE TABLE data.chart (
    id           BIGSERIAL    PRIMARY KEY,
    tenant_id    BIGINT       NOT NULL,
    name         VARCHAR(64)  NOT NULL,
    description  VARCHAR(200),
    dataset_id   BIGINT       NOT NULL REFERENCES data.dataset (id),
    chart_type   VARCHAR(16)  NOT NULL,
    group_by     JSONB,
    metrics      JSONB        NOT NULL,
    options      JSONB,
    version      BIGINT       NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at   TIMESTAMPTZ,

    CONSTRAINT ck_report_chart_name_shape CHECK (
        btrim(name) <> '' AND btrim(name) = name AND name !~ '[[:cntrl:]]'
    ),
    CONSTRAINT ck_report_chart_type CHECK (
        chart_type IN ('TABLE', 'LINE', 'BAR', 'AREA', 'PIE', 'FUNNEL', 'KPI', 'RANKING')
    ),
    -- 维度：null 或 0–3 个列名
    CONSTRAINT ck_report_chart_group_by CHECK (
        group_by IS NULL
        OR (jsonb_typeof(group_by) = 'array' AND jsonb_array_length(group_by) <= 3)
    ),
    -- 度量：数组，0–5 个（⚠️ 0 个只对 TABLE 合法 —— 见下面那条**逐类型**约束）
    CONSTRAINT ck_report_chart_metrics CHECK (
        jsonb_typeof(metrics) = 'array'
        AND jsonb_array_length(metrics) BETWEEN 0 AND 5
    ),
    -- ⚠️⚠️ **类型 × 载荷的搭配矩阵**（`02` §3.2 的落点）
    --    应用层也校验（那里才有可读的错误消息）；库层这条是**第二道**：
    --    它挡的是「绕过应用层直接写库」与「将来某个新入口忘了调校验」。
    --    ⚠️ 8 种类型必须**全部**出现在这里 —— 漏一种会让那种类型永远插不进去。
    CONSTRAINT ck_report_chart_type_payload CHECK (
        (chart_type = 'TABLE'
            AND COALESCE(jsonb_array_length(group_by), 0) = 0
            AND jsonb_array_length(metrics) = 0)
        OR (chart_type = 'KPI'
            AND COALESCE(jsonb_array_length(group_by), 0) = 0
            AND jsonb_array_length(metrics) = 1)
        OR (chart_type IN ('PIE', 'FUNNEL', 'RANKING')
            AND COALESCE(jsonb_array_length(group_by), 0) = 1
            AND jsonb_array_length(metrics) = 1)
        OR (chart_type IN ('LINE', 'BAR', 'AREA')
            AND COALESCE(jsonb_array_length(group_by), 0) BETWEEN 1 AND 2
            AND jsonb_array_length(metrics) BETWEEN 1 AND 5)
    )
);

CREATE UNIQUE INDEX uk_report_chart_name
    ON data.chart (tenant_id, name)
    WHERE deleted_at IS NULL;

-- 「这个数据集被哪些图表引用」（删数据集前的引用检查 / 页面上的 chartCount）
CREATE INDEX idx_report_chart_dataset
    ON data.chart (dataset_id)
    WHERE deleted_at IS NULL;

CREATE INDEX idx_report_chart_list
    ON data.chart (tenant_id, created_at DESC)
    WHERE deleted_at IS NULL;

COMMENT ON TABLE data.chart IS
    '图表：数据集 + 8 种类型 + 维度（分组列）+ 度量（聚合）；⚠️ 类型与配置的搭配在应用层校验';

-- ─────────────────────────────────────────────────────────────
-- 3. 看板（名字 + 网格布局）
-- ⚠️ items 里的 chartId 不建 FK（jsonb 里的引用，DB 层表达不了）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE data.dashboard (
    id           BIGSERIAL    PRIMARY KEY,
    tenant_id    BIGINT       NOT NULL,
    name         VARCHAR(64)  NOT NULL,
    description  VARCHAR(200),
    items        JSONB        NOT NULL DEFAULT '[]'::jsonb,
    version      BIGINT       NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at   TIMESTAMPTZ,

    CONSTRAINT ck_report_dashboard_name_shape CHECK (
        btrim(name) <> '' AND btrim(name) = name AND name !~ '[[:cntrl:]]'
    ),
    -- 布局：数组，0–24 项
    CONSTRAINT ck_report_dashboard_items CHECK (
        jsonb_typeof(items) = 'array'
        AND jsonb_array_length(items) <= 24
    )
);

CREATE UNIQUE INDEX uk_report_dashboard_name
    ON data.dashboard (tenant_id, name)
    WHERE deleted_at IS NULL;

CREATE INDEX idx_report_dashboard_list
    ON data.dashboard (tenant_id, created_at DESC)
    WHERE deleted_at IS NULL;

COMMENT ON TABLE data.dashboard IS
    '看板：名字 + 网格布局（12 列）；⚠️ items 里的 chartId 不建 FK，归属在应用层校验';
COMMENT ON COLUMN data.dashboard.items IS
    '网格项 [{chartId,x,y,w,h}]；⚠️ x+w ≤ 12 由应用层校验（jsonb 里逐元素判断，CHECK 表达不了）';
