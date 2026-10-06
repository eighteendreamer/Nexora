-- Nexora_Server 观测数据：监听端口 + 主机指标样本
-- 依据：docs/modules/Nexora_Server/03-database-design.md §3.5 / §3.6
--
-- ⚠️ 这两张表是**观测结果**，不是业务数据：
--    - server_port         整组替换（每次采集覆盖）
--    - server_metric_sample 只追加 + **滚动 7 天**
--    它们的生命周期与 V1000 的核心表完全不同，因此单独一个脚本。
--
-- ⚠️ 与 M12 的边界（00-scope §1.3）：
--    采集在 M10、**解释**在 M12。M10 只知道「Agent 报了一个数」，
--    不知道那个数意味着什么。M12 交付后读这两张表做聚合与降维。


-- ────────────────────────────────────────────────────────────
-- 1. 监听端口（**整组替换** —— 与 M09 的 TestCaseStep 同一形态）
-- ────────────────────────────────────────────────────────────
CREATE TABLE infra.server_port (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    server_id    bigint       NOT NULL,
    port         int          NOT NULL,
    protocol     varchar(8)   NOT NULL DEFAULT 'tcp',
    bind_address varchar(64),
    process_name varchar(128),
    observed_at  timestamptz  NOT NULL,

    CONSTRAINT fk_server_port_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,

    -- ⚠️ 本约束防的是「整组替换写错成追加」：
    --    没有它的话，同一端口会出现多行，而界面上看起来
    --    只是「端口列表变长了」—— 一个不会报错的缺陷。
    CONSTRAINT uk_server_port UNIQUE (server_id, port, protocol),

    CONSTRAINT ck_server_port_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_server_port_range CHECK (port BETWEEN 1 AND 65535),
    CONSTRAINT ck_server_port_protocol CHECK (protocol IN ('tcp', 'udp'))
);

COMMENT ON TABLE infra.server_port IS
    '服务器监听端口（观测结果，整组替换）。⚠️ 唯一约束防「替换写成追加」';


-- ────────────────────────────────────────────────────────────
-- 2. 主机指标样本（只追加 + **滚动 7 天**）
-- ────────────────────────────────────────────────────────────
-- ⚠️ 本表最重要的一条设计：**采集不到就是 NULL，不是 0**。
--    若采集失败写 0，那么「CPU 0%」与「没采到」在库里**不可区分** ——
--    而 M12 画出来的曲线会把「没采到」画成「CPU 空闲」。
--    这是 02-domain-model 里「未知 ≠ 否」的同一判据，落到库层。
CREATE TABLE infra.server_metric_sample (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    server_id   bigint       NOT NULL,
    sampled_at  timestamptz  NOT NULL,

    -- 全部可空：**采不到就是 NULL**
    cpu_usage_pct    numeric(5,2),
    load1            numeric(8,2),
    load5            numeric(8,2),
    load15           numeric(8,2),
    mem_total_kb     bigint,
    mem_available_kb bigint,
    swap_total_kb    bigint,
    swap_free_kb     bigint,
    -- 每个挂载点一条 / 每个网卡一条（累计计数，M12 算速率）
    disk_json        jsonb,
    net_json         jsonb,
    uptime_seconds   bigint,

    CONSTRAINT fk_metric_server FOREIGN KEY (tenant_id, server_id)
        REFERENCES infra.server (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_metric_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_metric_cpu_range
        CHECK (cpu_usage_pct IS NULL OR cpu_usage_pct BETWEEN 0 AND 100),
    CONSTRAINT ck_metric_mem_non_negative
        CHECK ((mem_total_kb IS NULL OR mem_total_kb >= 0)
           AND (mem_available_kb IS NULL OR mem_available_kb >= 0)
           AND (swap_total_kb IS NULL OR swap_total_kb >= 0)
           AND (swap_free_kb IS NULL OR swap_free_kb >= 0)),
    CONSTRAINT ck_metric_uptime_non_negative
        CHECK (uptime_seconds IS NULL OR uptime_seconds >= 0)
);

COMMENT ON TABLE infra.server_metric_sample IS
    '主机指标样本（只追加，滚动保留 7 天）。⚠️ 采集不到写 NULL 而不是 0';

-- ⚠️ 本唯一索引防的是**心跳重试**：采集任务重试时同一 sampled_at 会插两次。
--    没有它的话，M12 的曲线会在那个时刻多一个点 ——
--    而「多了个点」在图上几乎看不出来（只是那一处略密）。
CREATE UNIQUE INDEX uk_metric_server_time
    ON infra.server_metric_sample (server_id, sampled_at);
CREATE INDEX idx_metric_tenant_time
    ON infra.server_metric_sample (tenant_id, sampled_at);

-- ⚠️ **不做分区表**：§36 说「是否最终物理拆 Schema，由实际迁移成本决定」——
--    同一精神适用于分区。7 天 × 每服务器每分钟 1 条：
--    100 台服务器 ≈ 100 万行，这个量级 PG 可轻松按索引扫。
--    量级上来后再分区（登记在 03-database-design.md §3.6）。
