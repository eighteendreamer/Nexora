-- V1200：Nexora_Monitor（M12）核心表 —— 聚合桶 / 探测 / 告警
--
-- 依据：实施文档 §22（服务器与应用监控）/ §34（页面）/ §42（展示档位）/ §59（监控数据生命周期），
--      以及 `docs/modules/Nexora_Monitor/03-database-design.md`（本迁移的权威来源）。
--
-- ## schema 归属：observability（**与 M13 Log 共用**）
--
-- 读 `V1__init_schemas.sql` 的注释（权威来源，不猜）：
--     COMMENT ON SCHEMA observability IS '监控指标、告警、日志（M12、M13）';
--
-- ⚠️ 因此**表名自带模块前缀**（metric_ / probe_ / alert_）——
--    否则将来 M13 的「日志规则」与本模块的「告警规则」会在同一个 schema 里撞名。
--
-- ⚠️ 本模块**不**建在 infra —— 虽然它读 `infra.server_metric_sample`，
--    但「读别人的表」不构成「属于那个 schema」（`00-scope` §5.3）。
--
-- ## 为什么是「新增迁移」而不是改别的
--
-- ⚠️ 修改已应用的迁移会破坏 Flyway 校验和，应用启动直接失败（`ROADMAP.md` §5.2.1 第 2 条）。
--
-- ## ⚠️⚠️ 一处与设计稿 03 §3.1 原稿**刻意不同**（2026-10-11 更正）
--
-- `ck_rollup_empty_bucket` 原稿写成**双向等值**：
--     (sample_count = 0) = (value_avg IS NULL AND ...)
-- 它与**同一份文档 §3.4 的表**、`02` §6.1、`09` 用例 309/310 **直接矛盾** ——
-- 它会禁掉「**采了 3 次但一次也没读到**」这个**合法**状态，而那是
-- 「**采不到**」与「**心跳没跑**」唯一的区别（本模块最重要的一条：未知 ≠ 否）。
-- → 本迁移写成**单向**：`sample_count > 0 OR 三个值全 NULL`。
--   详见 `03-database-design.md` §3.1（已回写）与 `00-scope.md` §9.2。
--
-- ## ⚠️ 三条「库层写不出来 / 只能靠领域层」的规则（如实登记，不是遗漏）
--
-- 1. `alert_rule.channels` 的**「无重复」**：PG **不允许**在 CHECK 里写子查询
--    （实测报 `cannot use subquery in check constraint`）→ 库层只守「非空」，
--    去重由 `AlertRule` 构造器 + 守卫测试守。
-- 2. `metric_rollup.dimension` 与 `metric_kind` 的**「该有维度就有」**：
--    `''` 是合法值，库层拦不住 → 由 `MetricRollup` 的构造器守。
-- 3. `alert.consecutive_breaches` 的**「是否曾经离开过某个状态」**：
--    它是一条**持久证据**，不是一个可由当前状态推出的量 → 由领域层读写。

-- ============================================================
-- 一、metric_rollup（聚合桶，三档合一）
-- ============================================================
--
-- ⚠️ 为什么不拆三张表（M5 / H1 / D1）：三档的**列完全相同**，差别只在
--    `granularity` 与**保留期**。拆三张会让「同一列的定义」有**三份**。
--    保留期不同 → 清理语句按 `granularity` 分别执行（**一个 DELETE 的三次调用**）。
--
-- ⚠️ 本模块**不重复保留 raw** —— raw 就是 M10 的 7 天表（`00-scope` D6）。
--    否则同一份原始数据存两份，而两份的清理策略会漂移。

CREATE TABLE observability.metric_rollup (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    server_id     bigint       NOT NULL,
    metric_kind   varchar(32)  NOT NULL,
    granularity   varchar(8)   NOT NULL,
    -- ⚠️ NOT NULL DEFAULT '' —— 见下面的唯一索引
    dimension     varchar(128) NOT NULL DEFAULT '',
    bucket_start  timestamptz  NOT NULL,
    value_avg     numeric(20,4),
    value_min     numeric(20,4),
    value_max     numeric(20,4),
    sample_count  int          NOT NULL,
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL,

    CONSTRAINT ck_rollup_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_rollup_server_positive CHECK (server_id > 0),
    CONSTRAINT ck_rollup_granularity CHECK (granularity IN ('M5','H1','D1')),
    CONSTRAINT ck_rollup_count_non_negative CHECK (sample_count >= 0),
    CONSTRAINT ck_rollup_min_le_max CHECK (
        value_min IS NULL OR value_max IS NULL OR value_min <= value_max),

    -- ⚠️⚠️ **单向**：「没有样本」⇒ 三个值全 NULL。
    --    反向（值全 NULL ⇒ 没有样本）是**错的** —— 见文件头的更正说明。
    CONSTRAINT ck_rollup_empty_bucket CHECK (
        sample_count > 0 OR (value_avg IS NULL AND value_min IS NULL AND value_max IS NULL)),

    -- ⚠️⚠️ 桶必须**对齐**。判定一律用 **epoch 取模**，**不要用 extract(minute/hour …)**：
    --    PG 把 date_part 标成 IMMUTABLE（实测 provolatile='i'）→ CHECK **不会**拒绝它，
    --    但它的结果**依赖会话时区**（实测同一时刻 UTC→5 / Kolkata→35 / Kathmandu→50，
    --    而 epoch % 300 恒为 0）→ 于是**同一行「从一个连接插得进去、从另一个连接插不进去」**，
    --    而两边都不报「约束有问题」。
    CONSTRAINT ck_rollup_bucket_aligned CHECK (
        (granularity = 'M5' AND (extract(epoch FROM bucket_start)::bigint % 300) = 0)
     OR (granularity = 'H1' AND (extract(epoch FROM bucket_start)::bigint % 3600) = 0)
     OR (granularity = 'D1' AND (extract(epoch FROM bucket_start)::bigint % 86400) = 0))
);

-- ⚠️⚠️ dimension 用 '' 而不是 NULL —— PG 的唯一索引里**两个 NULL 互不相等**，
--    用 NULL 表示「无维度」会让**去重完全失效**：同一个桶能插无数行，
--    而界面上只表现为「曲线在那里略密」。
CREATE UNIQUE INDEX uk_rollup ON observability.metric_rollup
    (server_id, metric_kind, granularity, dimension, bucket_start);

-- 查询路径：按 (租户, 服务器, 指标, 档位, 时间) 取序列。
CREATE INDEX idx_rollup_query ON observability.metric_rollup
    (tenant_id, server_id, metric_kind, granularity, bucket_start);

-- 清理路径：按 (档位, 桶起点) 删旧数据（保留期不同，见 §59）。
CREATE INDEX idx_rollup_retention ON observability.metric_rollup
    (granularity, bucket_start);

-- ============================================================
-- 二、probe（探测项）
-- ============================================================

CREATE TABLE observability.probe (
    id                bigserial    PRIMARY KEY,
    tenant_id         bigint       NOT NULL,
    -- ⚠️ 可空：HTTP 探测的对象是**一个服务**（可能在 LB 后面），TCP/PORT 是**一台服务器**。
    server_id         bigint,
    kind              varchar(8)   NOT NULL,
    target            varchar(512) NOT NULL,
    interval_seconds  int          NOT NULL,
    timeout_millis    int          NOT NULL,
    failure_threshold int          NOT NULL,
    enabled           boolean      NOT NULL DEFAULT true,
    version           bigint       NOT NULL DEFAULT 0,
    created_by        varchar(64),
    created_at        timestamptz  NOT NULL,
    updated_by        varchar(64),
    updated_at        timestamptz  NOT NULL,

    CONSTRAINT ck_probe_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_probe_kind CHECK (kind IN ('HTTP','TCP','PORT')),
    CONSTRAINT ck_probe_interval CHECK (interval_seconds BETWEEN 10 AND 3600),
    -- ⚠️ 超时必须**短于**间隔 —— 否则上一轮还没结束下一轮就开始
    --    （与 M10 心跳用 fixedDelay 而非 fixedRate 是同一条理由）。
    CONSTRAINT ck_probe_timeout_lt_interval CHECK (timeout_millis < interval_seconds * 1000),
    CONSTRAINT ck_probe_timeout_positive CHECK (timeout_millis > 0),
    CONSTRAINT ck_probe_threshold CHECK (failure_threshold BETWEEN 1 AND 10),
    -- ⚠️ TCP/PORT 必须有 serverId；HTTP 可以没有。
    CONSTRAINT ck_probe_server_required CHECK (kind = 'HTTP' OR server_id IS NOT NULL),
    CONSTRAINT ck_probe_server_positive CHECK (server_id IS NULL OR server_id > 0)
);

-- ⚠️⚠️ 用 COALESCE(server_id, 0) 的**表达式索引**，不是 (…, server_id, …)：
--    server_id 可空，而 PG 里**两个 NULL 互不相等** → 直接写会让去重**完全失效**
--    （同一个 HTTP 目标能建无数条探测，而界面上看起来只是「列表长了」）。
--    哨兵取 0 是因为 tenant_id > 0 已保证 server_id = 0 不是合法值。
CREATE UNIQUE INDEX uk_probe_target ON observability.probe
    (tenant_id, kind, COALESCE(server_id, 0), target);

-- 调度路径：跨租户按 id 游标扫「已启用」的探测项。
CREATE INDEX idx_probe_schedule ON observability.probe (id) WHERE enabled;

-- ============================================================
-- 三、probe_result（探测记录，**只追加**）
-- ============================================================

CREATE TABLE observability.probe_result (
    id             bigserial   PRIMARY KEY,
    tenant_id      bigint      NOT NULL,
    probe_id       bigint      NOT NULL,
    probed_at      timestamptz NOT NULL,
    -- ⚠️ boolean NOT NULL —— 它**没有**「未知」这一档（探测只有成/败）。
    --    与 metric_rollup 的可空值**刻意不同**：只有「采不到」这个概念的类型才需要可空。
    success        boolean     NOT NULL,
    latency_ms     int,
    status_code    int,
    failure_reason varchar(64),

    CONSTRAINT ck_probe_result_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_probe_result_probe_positive CHECK (probe_id > 0),
    -- ⚠️⚠️ **双向**：成功 ⇔ 没有失败原因。
    --    只写单向会让「成功却有失败原因」这种自相矛盾的行通过。
    CONSTRAINT ck_probe_result_shape CHECK (
        (success AND failure_reason IS NULL)
     OR (NOT success AND failure_reason IS NOT NULL)),
    CONSTRAINT ck_probe_result_latency CHECK (latency_ms IS NULL OR latency_ms >= 0)
);

CREATE INDEX idx_probe_result_query ON observability.probe_result
    (tenant_id, probe_id, probed_at DESC);

-- ============================================================
-- 四、alert_rule（告警规则）
-- ============================================================

CREATE TABLE observability.alert_rule (
    id                   bigserial     PRIMARY KEY,
    tenant_id            bigint        NOT NULL,
    name                 varchar(128)  NOT NULL,
    source               varchar(8)    NOT NULL,
    metric_kind          varchar(32),
    comparator           varchar(4),
    threshold            numeric(20,4),
    probe_id             bigint,
    consecutive_breaches int           NOT NULL,
    severity             varchar(16)   NOT NULL,
    silence_minutes      int           NOT NULL DEFAULT 0,
    -- ⚠️ 裸字符串数组，**不是**本模块的枚举 —— 取值是 M20 的渠道名。
    --    本模块**不** import M20 的 domain 类型（AGENTS.md 模块边界），
    --    也**不自造**一份渠道封闭集（那会是同一规则的**第二份实现**）。
    channels             varchar(16)[] NOT NULL,
    enabled              boolean       NOT NULL DEFAULT true,
    version              bigint        NOT NULL DEFAULT 0,
    created_by           varchar(64),
    created_at           timestamptz   NOT NULL,
    updated_by           varchar(64),
    updated_at           timestamptz   NOT NULL,

    CONSTRAINT ck_rule_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_rule_source CHECK (source IN ('METRIC','PROBE')),
    CONSTRAINT ck_rule_comparator CHECK (comparator IS NULL OR comparator IN ('GT','LT')),
    CONSTRAINT ck_rule_severity CHECK (severity IN ('WARNING','CRITICAL')),
    CONSTRAINT ck_rule_breaches CHECK (consecutive_breaches >= 1),
    CONSTRAINT ck_rule_silence CHECK (silence_minutes >= 0),
    -- ⚠️⚠️ source 与它的条件字段必须**恰好**匹配。
    --    两者都填或都不填会让「这条规则到底在判什么」**没有唯一答案** ——
    --    而它**不报错**，只表现为「告警有时响有时不响」。
    CONSTRAINT ck_rule_source_fields CHECK (
        (source = 'METRIC' AND metric_kind IS NOT NULL AND comparator IS NOT NULL
                           AND threshold IS NOT NULL AND probe_id IS NULL)
     OR (source = 'PROBE'  AND metric_kind IS NULL AND comparator IS NULL
                           AND threshold IS NULL AND probe_id IS NOT NULL)),
    -- ⚠️ 库层**只守「非空」** —— 「无重复」写不出来（见文件头第 1 条）。
    --    重复渠道会让同一条告警**发两次**。
    CONSTRAINT ck_rule_channels_not_empty CHECK (cardinality(channels) >= 1),
    CONSTRAINT ck_rule_probe_positive CHECK (probe_id IS NULL OR probe_id > 0)
);

CREATE UNIQUE INDEX uk_rule_name ON observability.alert_rule (tenant_id, name);

-- 求值路径：跨租户按 id 游标扫「已启用」的规则。
CREATE INDEX idx_rule_enabled ON observability.alert_rule (id) WHERE enabled;

-- ============================================================
-- 五、alert（告警，**只有当前状态**）
-- ============================================================

CREATE TABLE observability.alert (
    id                   bigserial   PRIMARY KEY,
    tenant_id            bigint      NOT NULL,
    rule_id              bigint      NOT NULL,
    -- ⚠️ 告警对象：METRIC 规则是 "server:<id>"，PROBE 规则是 "probe:<id>"。
    --    用**一个字符串**统一表达 —— 两种来源共用一个键空间，靠前缀区分。
    subject_key          varchar(64) NOT NULL,
    state                varchar(16) NOT NULL,
    -- ⚠️⚠️ **持久证据**：「曾经离开过某个状态」**不能**只看当前状态
    --    （回退型状态机里它会再次成立）→ 读它、加它、写它，**不靠状态 + 时间戳推断**。
    consecutive_breaches int         NOT NULL,
    first_breach_at      timestamptz,
    started_at           timestamptz,
    resolved_at          timestamptz,
    silenced_until       timestamptz,
    -- ⚠️ 上次**成功通知**的时刻（防重复通知的持久证据）。
    notified_at          timestamptz,
    -- ⚠️ 「确认」的两列：`04` §3.4 的契约要求记 acknowledgedAt/acknowledgedBy，
    --    而 `03` §4.4 的 DDL 原先**没有**这两列（契约 vs DDL 的漂移）。
    --    ⚠️ 确认**不**改变通知行为（与 silence 刻意分开），因此它不参与状态形状约束。
    acknowledged_at      timestamptz,
    acknowledged_by      varchar(64),
    version              bigint      NOT NULL DEFAULT 0,
    created_at           timestamptz NOT NULL,
    updated_at           timestamptz NOT NULL,

    CONSTRAINT ck_alert_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_alert_rule_positive CHECK (rule_id > 0),
    CONSTRAINT ck_alert_state CHECK (state IN ('OK','PENDING','FIRING','RESOLVED')),
    CONSTRAINT ck_alert_breaches CHECK (consecutive_breaches >= 0),
    -- ⚠️⚠️ 状态与时间戳必须**一致**（**双向**：OK 却带着 first_breach_at 也是自相矛盾的，
    --    它会让「这条告警到底响过没有」**没有唯一答案**）。
    CONSTRAINT ck_alert_state_shape CHECK (
        (state = 'OK'       AND first_breach_at IS NULL     AND started_at IS NULL
                            AND resolved_at IS NULL)
     OR (state = 'PENDING'  AND first_breach_at IS NOT NULL AND started_at IS NULL
                            AND resolved_at IS NULL)
     OR (state = 'FIRING'   AND first_breach_at IS NOT NULL AND started_at IS NOT NULL
                            AND resolved_at IS NULL)
     OR (state = 'RESOLVED' AND started_at IS NOT NULL      AND resolved_at IS NOT NULL)),
    -- ⚠️ 跨列比较 —— ORM 表达不了「列与列比较」，因此这条**只能靠库层**，
    --    应用层的更新语句要自己保证顺序（守卫测试覆盖）。
    CONSTRAINT ck_alert_resolved_after_started CHECK (
        resolved_at IS NULL OR started_at IS NULL OR resolved_at >= started_at)
);

-- ⚠️ 一条规则对一个对象**只有一条**告警（它是「当前状态」，不是历史）。
--    ⚠️ 代价如实登记：「过去 24h 响过几次」**查不出来**（只有最后一次的时间线）。
CREATE UNIQUE INDEX uk_alert_rule_subject ON observability.alert
    (tenant_id, rule_id, subject_key);

-- 列表路径：按 (租户, 状态) 过滤。
CREATE INDEX idx_alert_state ON observability.alert (tenant_id, state);
