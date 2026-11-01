\set ON_ERROR_STOP on
DROP SCHEMA IF EXISTS m18probe CASCADE;
CREATE SCHEMA m18probe;
SET search_path = m18probe, public;

-- Nexora_Report（M18）核心表
-- 依据：docs/modules/Nexora_Report/02-domain-model.md（3 聚合）
-- 版本段：1800–1899（M17 占 1700–1799、M19 占 1900–1999）
-- Schema：data（V1__init_schemas.sql：'数据集、报表、Dashboard（M18）'）

-- ─────────────────────────────────────────────────────────────
-- 1. 数据集（一条只读 SQL + 参数定义 + 列快照）
-- ⚠️ connection_id 是 M17 的 id，**不建跨模块外键**（AGENTS.md：模块自持数据库对象）
-- ⚠️ validated_at 与 columns_snapshot **必须成对**（未校验就没有列快照）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m18probe.dataset (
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
    ON m18probe.dataset (tenant_id, name)
    WHERE deleted_at IS NULL;

-- 列表（租户 + 时间倒序）
CREATE INDEX idx_report_dataset_list
    ON m18probe.dataset (tenant_id, created_at DESC)
    WHERE deleted_at IS NULL;

COMMENT ON TABLE m18probe.dataset IS
    '数据集：只读 SQL + 参数定义 + 列快照；⚠️ connection_id 指向 M17，不建 FK';
COMMENT ON COLUMN m18probe.dataset.columns_snapshot IS
    '校验通过后的列元数据（name/typeName/kind）；⚠️ 改 SQL 或换连接时**必须清空**';

-- ─────────────────────────────────────────────────────────────
-- 2. 图表（数据集 + 类型 + 维度 + 度量）
-- ⚠️ dataset_id 建 FK（同模块内）—— 跨模块才不建
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m18probe.chart (
    id           BIGSERIAL    PRIMARY KEY,
    tenant_id    BIGINT       NOT NULL,
    name         VARCHAR(64)  NOT NULL,
    description  VARCHAR(200),
    dataset_id   BIGINT       NOT NULL REFERENCES m18probe.dataset (id),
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
    ON m18probe.chart (tenant_id, name)
    WHERE deleted_at IS NULL;

-- 「这个数据集被哪些图表引用」（删数据集前的引用检查 / 页面上的 chartCount）
CREATE INDEX idx_report_chart_dataset
    ON m18probe.chart (dataset_id)
    WHERE deleted_at IS NULL;

CREATE INDEX idx_report_chart_list
    ON m18probe.chart (tenant_id, created_at DESC)
    WHERE deleted_at IS NULL;

COMMENT ON TABLE m18probe.chart IS
    '图表：数据集 + 8 种类型 + 维度（分组列）+ 度量（聚合）；⚠️ 类型与配置的搭配在应用层校验';

-- ─────────────────────────────────────────────────────────────
-- 3. 看板（名字 + 网格布局）
-- ⚠️ items 里的 chartId 不建 FK（jsonb 里的引用，DB 层表达不了）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m18probe.dashboard (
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
    ON m18probe.dashboard (tenant_id, name)
    WHERE deleted_at IS NULL;

CREATE INDEX idx_report_dashboard_list
    ON m18probe.dashboard (tenant_id, created_at DESC)
    WHERE deleted_at IS NULL;

COMMENT ON TABLE m18probe.dashboard IS
    '看板：名字 + 网格布局（12 列）；⚠️ items 里的 chartId 不建 FK，归属在应用层校验';
COMMENT ON COLUMN m18probe.dashboard.items IS
    '网格项 [{chartId,x,y,w,h}]；⚠️ x+w ≤ 12 由应用层校验（jsonb 里逐元素判断，CHECK 表达不了）';


CREATE TEMP TABLE probe(no int, name text, expected text, actual text);
DO $$
DECLARE ok boolean;
BEGIN

  BEGIN
    INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (1,'ds1',null,7,'select 1',null,null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (1, 'dataset 合法（无参数、未校验）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (1,'ds2','说明',7,'select * from t where r=:region','[{"name":"region","type":"TEXT","label":"区域","required":true}]'::jsonb,'[{"name":"region","typeName":"text","kind":"TEXT"},{"name":"amount","typeName":"numeric","kind":"NUMBER"}]'::jsonb,now());
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (2, 'dataset 合法（有参数 + 已校验）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (1,' ds3',null,7,'select 1',null,null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (3, 'dataset 名带前导空格', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (1,'ds4',null,7,'   ',null,null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (4, 'dataset SQL 空白', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (1,'ds5',null,7,repeat('a',20001),null,null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (5, 'dataset SQL 超 20000 字符', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (1,'ds6',null,7,'select 1','[{"name": "p0", "type": "TEXT"}, {"name": "p1", "type": "TEXT"}, {"name": "p2", "type": "TEXT"}, {"name": "p3", "type": "TEXT"}, {"name": "p4", "type": "TEXT"}, {"name": "p5", "type": "TEXT"}, {"name": "p6", "type": "TEXT"}, {"name": "p7", "type": "TEXT"}, {"name": "p8", "type": "TEXT"}, {"name": "p9", "type": "TEXT"}, {"name": "p10", "type": "TEXT"}, {"name": "p11", "type": "TEXT"}, {"name": "p12", "type": "TEXT"}, {"name": "p13", "type": "TEXT"}, {"name": "p14", "type": "TEXT"}, {"name": "p15", "type": "TEXT"}, {"name": "p16", "type": "TEXT"}, {"name": "p17", "type": "TEXT"}, {"name": "p18", "type": "TEXT"}, {"name": "p19", "type": "TEXT"}, {"name": "p20", "type": "TEXT"}]'::jsonb,null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (6, 'dataset 参数 21 个', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (1,'ds7',null,7,'select 1',null,null,now());
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (7, 'dataset 有校验时刻但无列快照', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (1,'ds8',null,7,'select 1',null,'[{"name":"region","typeName":"text","kind":"TEXT"},{"name":"amount","typeName":"numeric","kind":"NUMBER"}]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (8, 'dataset 有列快照但无校验时刻', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (1,'ds9',null,7,'select 1',null,'[]'::jsonb,now());
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (9, 'dataset 空列快照数组', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (1,'ds1',null,7,'select 2',null,null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (10, '同租户重名 dataset', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (2,'ds1',null,7,'select 1',null,null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (11, '跨租户同名 dataset', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-table',null,1,'TABLE',null,'[]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (12, 'chart 合法 TABLE（无维度无度量）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-kpi',null,1,'KPI',null,'[{"field":"amount","aggregate":"SUM","label":"合计"}]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (13, 'chart 合法 KPI（1 度量无维度）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-line',null,1,'LINE','["region"]'::jsonb,'[{"field":"amount","aggregate":"SUM"},{"field":"amount","aggregate":"AVG"}]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (14, 'chart 合法 LINE（1 维度 2 度量）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-pie',null,1,'PIE','["region"]'::jsonb,'[{"field":"amount","aggregate":"SUM","label":"合计"}]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (15, 'chart 合法 PIE（1 维度 1 度量）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-x',null,1,'HEATMAP','["region"]'::jsonb,'[{"field":"amount","aggregate":"SUM","label":"合计"}]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (16, 'chart 类型 HEATMAP（不在 8 种）', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-x2',null,1,'TABLE',null,'[{"field":"amount","aggregate":"SUM","label":"合计"}]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (17, 'TABLE 却带度量', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-x3',null,1,'PIE','["region","x"]'::jsonb,'[{"field":"amount","aggregate":"SUM","label":"合计"}]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (18, 'PIE 带两个维度', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-x4',null,1,'KPI','["region"]'::jsonb,'[{"field":"amount","aggregate":"SUM","label":"合计"}]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (19, 'KPI 带维度', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-x5',null,1,'LINE',null,'[{"field":"amount","aggregate":"SUM","label":"合计"}]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (20, 'LINE 无维度', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-x6',null,1,'LINE','["region"]'::jsonb,'[{"field":"a"},{"field":"b"},{"field":"c"},{"field":"d"},{"field":"e"},{"field":"f"}]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (21, 'chart 度量 6 个', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-x7',null,999,'TABLE',null,'[]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (22, 'chart 引用不存在的 dataset', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.chart(tenant_id,name,description,dataset_id,chart_type,group_by,metrics,options) VALUES (1,'c-kpi',null,1,'KPI',null,'[{"field":"amount","aggregate":"SUM","label":"合计"}]'::jsonb,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (23, '同租户重名 chart', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dashboard(tenant_id,name,description,items) VALUES (1,'d1',null,'[{"chartId":1,"x":0,"y":0,"w":6,"h":4},{"chartId":2,"x":6,"y":0,"w":6,"h":4}]'::jsonb);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (24, 'dashboard 合法（2 项布局）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m18probe.dashboard(tenant_id,name,description,items) VALUES (1,'d2',null,'[{"chartId": 0, "x": 0, "y": 0, "w": 12, "h": 1}, {"chartId": 1, "x": 0, "y": 1, "w": 12, "h": 1}, {"chartId": 2, "x": 0, "y": 2, "w": 12, "h": 1}, {"chartId": 3, "x": 0, "y": 3, "w": 12, "h": 1}, {"chartId": 4, "x": 0, "y": 4, "w": 12, "h": 1}, {"chartId": 5, "x": 0, "y": 5, "w": 12, "h": 1}, {"chartId": 6, "x": 0, "y": 6, "w": 12, "h": 1}, {"chartId": 7, "x": 0, "y": 7, "w": 12, "h": 1}, {"chartId": 8, "x": 0, "y": 8, "w": 12, "h": 1}, {"chartId": 9, "x": 0, "y": 9, "w": 12, "h": 1}, {"chartId": 10, "x": 0, "y": 10, "w": 12, "h": 1}, {"chartId": 11, "x": 0, "y": 11, "w": 12, "h": 1}, {"chartId": 12, "x": 0, "y": 12, "w": 12, "h": 1}, {"chartId": 13, "x": 0, "y": 13, "w": 12, "h": 1}, {"chartId": 14, "x": 0, "y": 14, "w": 12, "h": 1}, {"chartId": 15, "x": 0, "y": 15, "w": 12, "h": 1}, {"chartId": 16, "x": 0, "y": 16, "w": 12, "h": 1}, {"chartId": 17, "x": 0, "y": 17, "w": 12, "h": 1}, {"chartId": 18, "x": 0, "y": 18, "w": 12, "h": 1}, {"chartId": 19, "x": 0, "y": 19, "w": 12, "h": 1}, {"chartId": 20, "x": 0, "y": 20, "w": 12, "h": 1}, {"chartId": 21, "x": 0, "y": 21, "w": 12, "h": 1}, {"chartId": 22, "x": 0, "y": 22, "w": 12, "h": 1}, {"chartId": 23, "x": 0, "y": 23, "w": 12, "h": 1}, {"chartId": 24, "x": 0, "y": 24, "w": 12, "h": 1}]'::jsonb);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (25, 'dashboard 布局 25 项', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    UPDATE m18probe.dataset SET deleted_at=now() WHERE tenant_id=1 AND name='ds1'; INSERT INTO m18probe.dataset(tenant_id,name,description,connection_id,sql_text,parameters,columns_snapshot,validated_at) VALUES (1,'ds1',null,7,'select 3',null,null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (26, 'dashboard 软删后同名可重发（部分唯一索引）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
END $$;

SELECT no, name, expected, actual,
       CASE WHEN expected = actual THEN 'PASS' ELSE '*** MISMATCH ***' END AS verdict
FROM probe ORDER BY no;
SELECT count(*) AS total,
       count(*) FILTER (WHERE expected = actual) AS matched,
       count(*) FILTER (WHERE expected <> actual) AS mismatched
FROM probe;
