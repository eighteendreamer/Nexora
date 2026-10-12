-- V1300：Nexora_Log（M13）核心表 —— 日志源 / 增量游标 / 日志规则 / 告警历史
--
-- 依据：实施文档 §23（业务与技术）/ §60（日志生命周期）/ §38（ES 边界），
--      以及 `docs/modules/Nexora_Log/` 的 `00-scope` / `01-module-design` / `02-domain-model`
--      （本迁移的权威来源）。
--
-- ## schema 归属：observability（**与 M12 共用**）
--
-- 读 `V1__init_schemas.sql` 的权威注释（不猜）：
--     COMMENT ON SCHEMA observability IS '监控指标、告警、日志（M12、M13）';
--
-- ⚠️ 因此表名**必须带 `log_` 前缀** —— `V1200` 的文件头早已预警：
--    「否则将来 M13 的『日志规则』与本模块的『告警规则』会在同一个 schema 里撞名」
--    （本模块的 `log_rule` vs M12 的 `alert_rule`；`log_alert` vs `alert`）。
--
-- ## ⚠️ 与 V1200 同约定：表间用**软引用**（不建外键）
--
-- 理由与 V1200 相同：引用可能跨模块（`server_id` 指向 M10 的表），
-- 而同 schema 内的一致性由应用的「先插入父行」保证 + 集成测试断言。
-- ⚠️ 本模块**没有删除路径**（源只停用不删除，`02` §3.2 不变式 5）→ 不会产生孤儿行。
--
-- ## ⚠️ 本迁移**只建 4 张表** —— 日志正文**不在这里**
--
-- 日志行存在 **Loki**（对象存储后端），本模块的 PG 只存「配置 + 游标 + 规则 + 告警历史」——
-- 这四张表都是**低频小表**，因此**没有分区、没有 `deleteOlderThan`**（对照：V1200 的三张观测表）。
--
-- ## ⚠️ 不许出现「美元符紧跟左花括号」
--
-- Flyway 会把它当占位符（`MEMORY.md` 3.1）——本文件用不到，写下备忘。
--

-- ============================================================
-- 一、log_source（日志源）
-- ============================================================

CREATE TABLE observability.log_source (
    id               bigserial    PRIMARY KEY,
    tenant_id        bigint       NOT NULL,
    server_id        bigint       NOT NULL,
    -- ⚠️ 同一**服务器内**唯一（不是租户内）——「web-01 的 nginx 日志」与
    --    「web-02 的 nginx 日志」同名是正常的。
    name             varchar(64)  NOT NULL,
    kind             varchar(16)  NOT NULL,
    -- ⚠️ 三个「按 kind 恰好有一个」的配置列（见下面的形状约束）
    unit_name        varchar(128),
    log_path         varchar(512),
    container_name   varchar(128),
    interval_seconds int          NOT NULL,
    enabled          boolean      NOT NULL DEFAULT true,
    version          bigint       NOT NULL DEFAULT 0,
    created_by       varchar(64),
    created_at       timestamptz  NOT NULL,
    updated_by       varchar(64),
    updated_at       timestamptz  NOT NULL,

    CONSTRAINT ck_log_source_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_log_source_server_positive CHECK (server_id > 0),
    CONSTRAINT ck_log_source_kind CHECK (kind IN ('SYSTEMD', 'FILE', 'DOCKER')),
    -- ⚠️ 下限 30 秒防「SSH 风暴」（01 D108 的反压）；上限防「一天一次」失去意义。
    CONSTRAINT ck_log_source_interval CHECK (interval_seconds BETWEEN 30 AND 3600),

    -- ⚠️⚠️ 三列**恰好一个**（02 §3.2 不变式 1 的库层落点）。
    --    两个都填或都不填会让「这个源到底读什么」**没有唯一答案**——而它**不报错**，
    --    只表现为「采回来的东西不对」。
    CONSTRAINT ck_log_source_shape CHECK (
        (kind = 'SYSTEMD' AND unit_name IS NOT NULL AND log_path IS NULL AND container_name IS NULL)
     OR (kind = 'FILE'    AND log_path  IS NOT NULL AND unit_name IS NULL AND container_name IS NULL)
     OR (kind = 'DOCKER'  AND container_name IS NOT NULL AND unit_name IS NULL AND log_path IS NULL)),

    -- ⚠️ 值对象的字符集在库层**再挡一道**（02 §3.3；应用层是主判，这里是防绕过）。
    --    ⚠️ `~` 用的正则**不含引号/反引号/美元符**：转义是命令构造器的职责（01 D103），
    --    这里只管「什么样的字符能成为源配置」。
    CONSTRAINT ck_log_source_unit_charset CHECK (
        unit_name IS NULL OR unit_name ~ '^[A-Za-z0-9@_.-]{1,128}$'),
    CONSTRAINT ck_log_source_container_charset CHECK (
        container_name IS NULL OR container_name ~ '^[A-Za-z0-9][A-Za-z0-9_.-]{0,127}$'),
    -- ⚠️ 路径：绝对路径 + **无控制字符**（换行能把一条命令变成两条 —— 01 D103 第 3 条）。
    --    ⚠️ 空格与中文**允许**（真实路径会有；01 D103 已论证单引号包裹能处理）。
    CONSTRAINT ck_log_source_path_shape CHECK (
        log_path IS NULL
        OR (log_path LIKE '/%' AND log_path !~ '[[:cntrl:]]' AND length(log_path) <= 512))
);

-- ⚠️ 同一服务器内源名唯一（02 §3.2 不变式 4）。
CREATE UNIQUE INDEX uk_log_source_name
    ON observability.log_source (tenant_id, server_id, name);

-- 调度查询：「某服务器上有哪些启用的源」。⚠️ 部分索引（只覆盖 enabled 行）。
CREATE INDEX idx_log_source_enabled
    ON observability.log_source (server_id) WHERE enabled;

-- ============================================================
-- 二、log_source_cursor（增量游标与失败状态 —— **独立写路径**）
-- ============================================================

-- ⚠️⚠️ 刻意**不做 log_source 的字段**（02 §4.2）：游标每轮采集都写，
-- 若挂在源行上会**每轮推高乐观锁** → 用户正在编辑该源时频繁 409「而什么都没做错」。
CREATE TABLE observability.log_source_cursor (
    source_id            bigint      PRIMARY KEY,
    tenant_id            bigint      NOT NULL,
    -- ⚠️ 冗余存 server_id：采集轮的驱动查询是「按服务器批量取有哪些到期源」。
    server_id            bigint      NOT NULL,
    -- ⚠️ 冗余存 kind：解析游标形态时不必回查源表。
    kind                 varchar(16) NOT NULL,
    -- ⚠️ 用 `text` 而不是 varchar(n)：`__CURSOR` 是**不透明**串，长度没有承诺。
    --    空串 = 「从未成功采集过」（不是 NULL —— 少一档语义、少一类判断）。
    cursor               text        NOT NULL DEFAULT '',
    last_success_at      timestamptz,
    consecutive_failures int         NOT NULL DEFAULT 0,
    last_failure_kind    varchar(32),
    updated_at           timestamptz NOT NULL,

    CONSTRAINT ck_log_cursor_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_log_cursor_server_positive CHECK (server_id > 0),
    CONSTRAINT ck_log_cursor_kind CHECK (kind IN ('SYSTEMD', 'FILE', 'DOCKER')),
    CONSTRAINT ck_log_cursor_failures CHECK (consecutive_failures >= 0),
    -- ⚠️ 失败形状**双向**（与 `ck_probe_result_shape` 同一条判据）：
    --    「有失败次数却没有失败原因」与「没有失败却带着原因」都自相矛盾。
    CONSTRAINT ck_log_cursor_failure_shape CHECK (
        (consecutive_failures = 0 AND last_failure_kind IS NULL)
     OR (consecutive_failures > 0 AND last_failure_kind IS NOT NULL))
);

CREATE INDEX idx_log_cursor_server
    ON observability.log_source_cursor (tenant_id, server_id);

-- ============================================================
-- 三、log_rule（日志规则）
-- ============================================================

CREATE TABLE observability.log_rule (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    -- ⚠️ 规则名**租户内**唯一（与源的「服务器内唯一」刻意不同：规则是租户级资产）。
    name            varchar(64)  NOT NULL,
    -- ⚠️ v1 规则盯**一个源**（02 §5.1；多源规则是第二阶段）。
    source_id       bigint       NOT NULL,
    condition_kind  varchar(16)  NOT NULL,
    -- ⚠️ VOLUME 时必须为 NULL（见形状约束）。
    pattern         varchar(512),
    window_seconds  int          NOT NULL,
    threshold       int          NOT NULL,
    severity        varchar(16)  NOT NULL,
    silence_minutes int          NOT NULL DEFAULT 0,
    -- ⚠️ `varchar[]` 列必须由 Core 的 StringArrayTypeHandler 处理（TD-13 上提的那一份）。
    --    ⚠️ 「数组元素不重复」库层**管不了**（MEMORY.md 3.6）——由领域层 + 守卫测试保证。
    channels        varchar(16)[] NOT NULL,
    enabled         boolean      NOT NULL DEFAULT true,
    version         bigint       NOT NULL DEFAULT 0,
    created_by      varchar(64),
    created_at      timestamptz  NOT NULL,
    updated_by      varchar(64),
    updated_at      timestamptz  NOT NULL,

    CONSTRAINT ck_log_rule_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_log_rule_source_positive CHECK (source_id > 0),
    CONSTRAINT ck_log_rule_condition_kind CHECK (condition_kind IN ('KEYWORD', 'REGEX', 'VOLUME')),
    -- ⚠️ 下限 60 秒 = 评估周期（更短没有意义，02 §5.2 不变式 4）。
    CONSTRAINT ck_log_rule_window CHECK (window_seconds BETWEEN 60 AND 3600),
    CONSTRAINT ck_log_rule_threshold CHECK (threshold BETWEEN 1 AND 100000),
    CONSTRAINT ck_log_rule_silence CHECK (silence_minutes BETWEEN 0 AND 1440),
    CONSTRAINT ck_log_rule_severity CHECK (severity IN ('WARNING', 'CRITICAL')),

    -- ⚠️⚠️ `condition_kind` 与 `pattern` **恰好匹配**（02 §5.2 不变式 1）。
    CONSTRAINT ck_log_rule_shape CHECK (
        (condition_kind = 'VOLUME' AND pattern IS NULL)
     OR (condition_kind IN ('KEYWORD', 'REGEX') AND pattern IS NOT NULL)),

    -- ⚠️ 渠道非空 —— 空渠道 = 「告警发了但没人收」，**不报错**（02 §5.2 不变式 7）。
    --    ⚠️ 用 `cardinality` 而不是「<> '{}'」：语义是「元素个数」，对 NULL 也安全。
    CONSTRAINT ck_log_rule_channels_not_empty CHECK (cardinality(channels) > 0)
);

CREATE UNIQUE INDEX uk_log_rule_name ON observability.log_rule (tenant_id, name);

-- 评估查询：「有哪些启用的规则」。
CREATE INDEX idx_log_rule_enabled ON observability.log_rule (source_id) WHERE enabled;

-- ============================================================
-- 四、log_alert（告警历史 —— 两态 + 冷却）
-- ============================================================

-- ⚠️ 与 M12 的 4 态**刻意不同**（02 §5.3 逐条论证）：日志的「恢复」= 窗口内不再命中，
-- 必然随窗口滑出而成立，不需要「连续 N 轮」；**v1 不做行级 ack**（冷却已在规则级）。
CREATE TABLE observability.log_alert (
    id               bigserial   PRIMARY KEY,
    tenant_id        bigint      NOT NULL,
    rule_id          bigint      NOT NULL,
    state            varchar(16) NOT NULL,
    -- ⚠️ 本次进入 FIRING 的时刻（**重新触发时覆写** + 清空 resolved_at —— 见形状约束）。
    fired_at         timestamptz,
    resolved_at      timestamptz,
    -- ⚠️ 上次**成功通知**的时刻（防重复通知的持久证据；02 §5.3 的通知语义）。
    last_notified_at timestamptz,
    -- 最近一次评估时窗口内的命中次数（展示用；不是历史）。
    hit_count        int         NOT NULL DEFAULT 0,
    version          bigint      NOT NULL DEFAULT 0,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,

    CONSTRAINT ck_log_alert_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_log_alert_rule_positive CHECK (rule_id > 0),
    CONSTRAINT ck_log_alert_state CHECK (state IN ('FIRING', 'RESOLVED')),
    CONSTRAINT ck_log_alert_hits CHECK (hit_count >= 0),
    -- ⚠️⚠️ 状态与时间戳必须**一致**（**双向**，照 `ck_alert_state_shape` 的判据）：
    --    FIRING 却带着 resolved_at、或 RESOLVED 没有 resolved_at，都让
    --    「这条规则现在响没响」**没有唯一答案**。
    CONSTRAINT ck_log_alert_state_shape CHECK (
        (state = 'FIRING'   AND fired_at IS NOT NULL AND resolved_at IS NULL)
     OR (state = 'RESOLVED' AND fired_at IS NOT NULL AND resolved_at IS NOT NULL)),
    -- ⚠️ 跨列比较 —— ORM 表达不了「列与列比较」，只能靠库层（02 同族的登记）。
    CONSTRAINT ck_log_alert_time_order CHECK (
        resolved_at IS NULL OR fired_at IS NULL OR resolved_at >= fired_at)
);

-- ⚠️ **一规则一条**（v1 的规则作用域 = 一个源 ⇒ 对象键就是规则本身，02 §5.1）。
CREATE UNIQUE INDEX uk_log_alert_rule ON observability.log_alert (tenant_id, rule_id);

CREATE INDEX idx_log_alert_state ON observability.log_alert (tenant_id, state);
