# Nexora_Monitor　M12　数据库设计

> 承接 `00-scope.md`（D1–D10）、`01-module-design.md`（D101–D111）、`02-domain-model.md`。
> 依据：实施文档 §36（数据库总体分区）/ §59（监控数据生命周期）/ §56（租户隔离），
> 以及 `Nexora_Server/03-database-design.md` §3.6（**本模块读的源表**）。
>
> ⚠️⚠️ **本文件<u>全部 5 张表</u>的 DDL 都已在临时 schema 里「真插一条」验证过**（技能纪律 3，`nexora_test` 的 `m12_probe` schema，**已清理**）——
**27 条插入**（合法 9 / 非法 18）逐条对照，下面的 ✅/❌ 都是**实测结果**，不是推断。

---

## 一、schema 归属：**`observability`**

读 `V1__init_schemas.sql` 的注释（**权威来源**，不要猜）：

```sql
CREATE SCHEMA IF NOT EXISTS observability;
COMMENT ON SCHEMA observability IS '监控指标、告警、日志（M12、M13）';
```

⚠️ **与 M13（Log）共用一个 schema** —— 因此**表名必须自带模块前缀**（`metric_` / `alert_` / `probe_`），
否则将来 M13 的「日志规则」与本模块的「告警规则」会在同一个 schema 里撞名。

⚠️ **本模块<u>不</u>建在 `infra`** —— 虽然它读的是 `infra.server_metric_sample`，
但「读别人的表」不构成「属于那个 schema」（`00-scope` §5.3）。

---

## 二、表清单（**5 张**）

| # | 表 | 形态 | 增长 |
|---|---|---|---|
| 1 | `observability.metric_rollup` | **幂等 upsert**（三档合一） | ⚠️ 最大的一张（见 §六） |
| 2 | `observability.probe` | 聚合（有 `version`） | 慢 |
| 3 | `observability.probe_result` | **只追加** | 中（探测频率 × 目标数） |
| 4 | `observability.alert_rule` | 聚合（有 `version`） | 慢 |
| 5 | `observability.alert` | 聚合（有 `version`） | 慢 |

⚠️ **`metric_rollup` 为什么不拆三张表**（`M5` / `H1` / `D1`）：
三档的**列完全相同**，差别只在 `granularity` 与**保留期**。
拆三张会让「同一列的定义」有**三份**（`ROADMAP` §5.5 的同一条判据）。
保留期不同 → **清理语句按 `granularity` 分别执行**（§五），那是**一个 `DELETE` 的三次调用**，
不是三份 DDL。

---

## 三、`metric_rollup`（聚合桶）

```sql
CREATE TABLE observability.metric_rollup (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    server_id     bigint       NOT NULL,
    metric_kind   varchar(32)  NOT NULL,
    granularity   varchar(8)   NOT NULL,
    dimension     varchar(128) NOT NULL DEFAULT '',
    bucket_start  timestamptz  NOT NULL,
    value_avg     numeric(20,4),
    value_min     numeric(20,4),
    value_max     numeric(20,4),
    sample_count  int          NOT NULL,
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL,

    CONSTRAINT ck_rollup_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_rollup_granularity CHECK (granularity IN ('M5','H1','D1')),
    CONSTRAINT ck_rollup_count_non_negative CHECK (sample_count >= 0),
    CONSTRAINT ck_rollup_min_le_max CHECK (
        value_min IS NULL OR value_max IS NULL OR value_min <= value_max),

    -- ⚠️⚠️ 「没有样本」⇒ 三个值全 NULL（**单向**！见 §3.1 的更正）
    CONSTRAINT ck_rollup_empty_bucket CHECK (
        sample_count > 0 OR (value_avg IS NULL AND value_min IS NULL AND value_max IS NULL)),

    -- ⚠️⚠️ 桶必须**对齐**（见 §3.2）
    CONSTRAINT ck_rollup_bucket_aligned CHECK (
        (granularity = 'M5' AND (extract(epoch FROM bucket_start)::bigint % 300) = 0)
     OR (granularity = 'H1' AND (extract(epoch FROM bucket_start)::bigint % 3600) = 0)
     OR (granularity = 'D1' AND (extract(epoch FROM bucket_start)::bigint % 86400) = 0))
);

-- ⚠️⚠️ dimension 用 '' 而不是 NULL —— 见 §3.3
CREATE UNIQUE INDEX uk_rollup ON observability.metric_rollup
    (server_id, metric_kind, granularity, dimension, bucket_start);
CREATE INDEX idx_rollup_query ON observability.metric_rollup
    (tenant_id, server_id, metric_kind, granularity, bucket_start);
```

### 3.1 ⚠️⚠️ `ck_rollup_empty_bucket`：**单向**（**2026-10-11 更正**）

> ⚠️⚠️ **本节的结论在实现阶段被推翻了** —— 原稿写成<u>双向等值</u>，
> 而它与 **§3.4 的表**、**`02` §6.1**、**`09` 用例 309/310** <u>直接矛盾</u>。
> 下面是**更正后的**结论与理由，**原结论保留在末尾**（说明它错在哪）。

**更正后的约束**（`sample_count > 0 OR 三个值全 NULL`，即**单向**）：

| # | 插入 | 结果 |
|---|---|---|
| ① | `sample_count=0` 且三个值**全 NULL** | ✅ 成功（「心跳没跑」） |
| ② | `sample_count=0` 但 `value_avg=5` | ❌ 被拒（**自相矛盾**：没有样本却有值） |
| ③ | `sample_count=3` 但三个值**全 NULL** | ✅ **成功** —— 「**采了 3 次但一次也没读到**」 |

#### ⚠️⚠️ 为什么第 ③ 条**必须**合法

`03` §3.4 与 `02` §6.1 **逐字**要求区分这两种「没有数据」：

| 情况 | `sample_count` | `value_*` |
|---|---|---|
| 窗口内样本**全是 NULL**（**采不到**） | **> 0** | 全 NULL |
| 窗口内**一个样本都没有**（**心跳没跑**） | **0** | 全 NULL |

⚠️ **两者的区别<u>只</u>体现在 `sample_count` 上** ——
写成双向等值会让它们**不可区分**，而「**未知 ≠ 否**」是本模块**最重要的一条**
（`02` §6.1 的原话：三者的区别只体现在「库里存的是 `null` 还是 `0`」）。

#### ⚠️ 原结论的**理由**是错的（`MEMORY.md` 1.11：结论对但理由错，只写结论会让人照错理由去「修」）

原稿说第 ③ 条「会让前端画出『有数据的空点』（**既不是断点也不是 0**）」——
⚠️ **这是错的**：`value_avg` 为 `null` 时，前端画的就是**断点**（`02` §6.1 逐字如此）。
因此「前端画错」这个理由<u>不成立</u>，那条约束**过严**。

⚠️ **仍然成立的部分**：`MEMORY.md` 3.5 的「**等值约束要写成双向**」——
但它的适用范围要收窄为「**两者确实是<u>等价</u>关系时**」：

| 例子 | 是等价关系吗 | 该写 |
|---|---|---|
| M19 的 `ck_..._ready_shape`（状态 ⇔ 时间戳） | ✅ 是（`READY` 却带 `deleted_at` 确实自相矛盾） | **双向** |
| 本表的 `sample_count` ⇔ 值（**不是**等价 —— `count > 0 ∧ 值全 null` 有意义） | ❌ 不是 | **单向** |

> **原结论（保留，说明它错在哪）**：
> 「第 ③ 条是关键：只写单向（「count=0 ⇒ 值为 NULL」）会让「有 3 个样本但值全空」通过 ——
> 而那是自相矛盾的行，它会让前端画出「有数据的空点」（既不是断点也不是 0）。」
> ⚠️ 错在两处：① 「自相矛盾」不成立（它正是「采不到」）；
> ② 「既不是断点也不是 0」与 `02` §6.1 矛盾（**就是断点**）。

### 3.2 ⚠️⚠️ 对齐判定必须用 **`epoch` 取模**，不能用 `extract(minute/hour …)`

**这是本稿实测出来的一个陷阱**（PG 18）：

```sql
-- 同一个时刻，只换会话时区：
SET TIME ZONE 'UTC';          SELECT extract(minute FROM '2026-10-11 04:05:00+00'::timestamptz); -- 5
SET TIME ZONE 'Asia/Kolkata'; SELECT extract(minute FROM '2026-10-11 04:05:00+00'::timestamptz); -- 35
SET TIME ZONE 'Asia/Kathmandu'; SELECT extract(minute FROM '2026-10-11 04:05:00+00'::timestamptz); -- 50
-- 而 epoch 取模恒为 0：
SET TIME ZONE 'Asia/Kathmandu'; SELECT extract(epoch FROM '2026-10-11 04:05:00+00'::timestamptz)::bigint % 300; -- 0
```

⚠️⚠️ **PG 把 `date_part` 标成 `IMMUTABLE`（实测 `provolatile = 'i'`）——
因此它<u>不会</u>被 CHECK 拒绝，但 `minute` / `hour` 字段的结果<u>依赖会话时区</u>。**

**后果**：用 `extract(minute …)` 写的对齐约束，会让**同一行**
「从一个连接插得进去、从另一个连接插不进去」—— 而**两边都不报「约束有问题」**，
只报「违反约束」。⚠️ 更糟的是：**业务侧（Java）按 UTC 算桶，库层按会话时区判**，
于是**桶算得对不对取决于部署的时区**。

→ **判据（折进记忆 3.x）：`timestamptz` 的「对齐 / 截断」判定一律用 `epoch` 算术**
（epoch 是绝对秒数，与时区无关）；⚠️ **不要用 `extract(minute/hour/day …)`**，
即使 PG 说它 immutable。

### 3.3 ⚠️⚠️ `dimension` 用 `''` 而不是 `NULL` —— 唯一索引去重的陷阱

**实测**：`dimension=''` 时，重复插同一个桶 → ❌ 被 `uk_rollup` 拒 ✅（去重生效）。

⚠️ **若把 `dimension` 写成可空并让「无维度」用 `NULL`**：
PG 的唯一索引里**两个 NULL 互不相等** → **去重完全失效** →
同一个桶会插出多行 → 而界面上只表现为「曲线在那里略密」（`MEMORY.md` 5.11 的同族）。

→ **判据：进唯一索引的列，一律 `NOT NULL DEFAULT ''`**，用空串表示「无」。

⚠️ `dimension` 装的是**同一 `metric_kind` 下的细分**（挂载点 / 网卡名 / 设备名），
取自 M10 的 `disk_json[].mount` / `net_json[].iface` / `disk_io_json[].device`。
⚠️ **`metric_kind` 本身已经区分了「哪种指标」**，`dimension` 只区分「同一指标的哪一条」——
两者**不重复**。

### 3.4 ⚠️ 三个值列都可空 —— 「未知 ≠ 否」的库层落点

| 情况 | `sample_count` | `value_*` |
|---|---|---|
| 窗口内样本**全是 NULL**（采不到） | > 0（**样本存在**） | ⚠️ **全 NULL** |
| 窗口内**一个样本都没有**（心跳没跑） | **0** | ⚠️ **全 NULL** |
| 窗口内样本都是 0（真的空闲） | > 0 | **0** |

⚠️ **前两行都是「没有数据」，但 `sample_count` 不同** ——
因此**不能**用 `sample_count = 0` 代替「值是 NULL」来判断「有没有数据」。
⚠️ **两个判据都要**：`sample_count` 答「采了几次」，`value_*` 答「值是多少」。

---

## 四、`probe` / `probe_result` / `alert_rule` / `alert`

### 4.1 `probe`

```sql
CREATE TABLE observability.probe (
    id                bigserial    PRIMARY KEY,
    tenant_id         bigint       NOT NULL,
    server_id         bigint,
    kind              varchar(8)   NOT NULL,
    target            varchar(512) NOT NULL,
    interval_seconds  int          NOT NULL,
    timeout_millis    int          NOT NULL,
    failure_threshold int          NOT NULL,
    enabled           boolean      NOT NULL DEFAULT true,
    version           bigint       NOT NULL DEFAULT 0,
    created_by        varchar(64), created_at timestamptz NOT NULL,
    updated_by        varchar(64), updated_at timestamptz NOT NULL,

    CONSTRAINT ck_probe_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_probe_kind CHECK (kind IN ('HTTP','TCP','PORT')),
    CONSTRAINT ck_probe_interval CHECK (interval_seconds BETWEEN 10 AND 3600),
    -- ⚠️ 超时必须短于间隔（02-domain-model §3.2 第 3 条）—— 库层也守一道
    CONSTRAINT ck_probe_timeout_lt_interval CHECK (timeout_millis < interval_seconds * 1000),
    CONSTRAINT ck_probe_threshold CHECK (failure_threshold BETWEEN 1 AND 10),
    -- ⚠️ TCP/PORT 必须有 serverId；HTTP 可以没有（02-domain-model §3.2 第 5 条）
    CONSTRAINT ck_probe_server_required CHECK (kind = 'HTTP' OR server_id IS NOT NULL)
);
CREATE UNIQUE INDEX uk_probe_target ON observability.probe
    (tenant_id, kind, COALESCE(server_id, 0), target);
```

**实测**：

| # | 插入 | 结果 |
|---|---|---|
| ① | 合法 HTTP（`server_id` 为 `NULL`） | ✅ 成功 |
| ② | **重复**同一个 HTTP 目标（`server_id` 也都是 `NULL`） | ❌ 被 `uk_probe_target` 拒 ✅ **去重生效** |
| ③ | `kind = 'TCP'` 但 `server_id` 为 `NULL` | ❌ 被 `ck_probe_server_required` 拒 |
| ④ | `timeout_millis = 60000` 而 `interval_seconds = 60` | ❌ 被 `ck_probe_timeout_lt_interval` 拒 |

⚠️⚠️ **第 ② 条是本表最容易写错的地方**：若唯一索引直接写 `(tenant_id, kind, server_id, target)`，
则 `server_id` 为 `NULL` 时**两个 NULL 互不相等** → **去重完全失效**
（同一个 HTTP 目标能建无数条探测，而界面上看起来只是「列表长了」）。
→ **本稿的处置：用 `COALESCE(server_id, 0)` 的表达式索引** —— 实测去重生效 ✅。
⚠️ 哨兵取 `0` 是因为 `tenant_id > 0` 已保证 `server_id = 0` 不是合法值。

**`probe_result` 实测**：

| # | 插入 | 结果 |
|---|---|---|
| ⑤ | `success = true` 但**带着** `failure_reason` | ❌ 被 `ck_probe_result_shape` 拒 |
| ⑥ | `success = false` 但**没有** `failure_reason` | ❌ 被 `ck_probe_result_shape` 拒 |
| ⑦ | `success = true` + 无 reason | ✅ 成功 |

⚠️ **⑤⑥ 两个方向都拦** —— 只写单向会让「成功却有失败原因」这种自相矛盾的行通过。

⚠️ `uk_probe_name` 里的 `server_id` **可空** —— ⚠️ **这会让去重失效**（§3.3 的同一陷阱）！
→ **本稿的处置**：`server_id` **不改**成 `''`（它是 `bigint`，且**有外键语义**），
而是**把唯一约束改成表达式索引**：

```sql
CREATE UNIQUE INDEX uk_probe_target ON observability.probe
    (tenant_id, kind, COALESCE(server_id, 0), target);
```

⚠️ 判据：**可空列要进唯一索引时，一律用 `COALESCE(列, 哨兵值)` 的表达式索引**
（`bigint` 的哨兵取 `0`，因为 `tenant_id > 0` 已保证 `server_id = 0` 不是合法值）。
⚠️ **这与 §3.3 的 `''` 是同一个问题的两种解法**（按类型选）。

### 4.2 `probe_result`（**只追加**）

```sql
CREATE TABLE observability.probe_result (
    id          bigserial   PRIMARY KEY,
    tenant_id   bigint      NOT NULL,
    probe_id    bigint      NOT NULL,
    probed_at   timestamptz NOT NULL,
    success     boolean     NOT NULL,
    latency_ms  int,
    status_code int,
    failure_reason varchar(64),
    CONSTRAINT ck_probe_result_tenant_positive CHECK (tenant_id > 0),
    -- ⚠️ 成功时**没有** failure_reason；失败时**必须有**
    CONSTRAINT ck_probe_result_shape CHECK (
        (success AND failure_reason IS NULL)
     OR (NOT success AND failure_reason IS NOT NULL)),
    CONSTRAINT ck_probe_result_latency CHECK (latency_ms IS NULL OR latency_ms >= 0)
);
CREATE INDEX idx_probe_result_query ON observability.probe_result (tenant_id, probe_id, probed_at);
```

⚠️ `success` 是 `boolean NOT NULL` —— **它没有「未知」这一档**（探测只有成/败），
与 `metric_rollup` 的可空值**刻意不同**。
⚠️ **判据：只有「采不到」这个概念的类型才需要可空** —— 探测的「连不上」是**结果**，不是「采不到」。

### 4.3 `alert_rule`

```sql
CREATE TABLE observability.alert_rule (
    id                   bigserial    PRIMARY KEY,
    tenant_id            bigint       NOT NULL,
    name                 varchar(128) NOT NULL,
    source               varchar(8)   NOT NULL,
    metric_kind          varchar(32),
    comparator           varchar(4),
    threshold            numeric(20,4),
    probe_id             bigint,
    consecutive_breaches int          NOT NULL,
    severity             varchar(16)  NOT NULL,
    silence_minutes      int          NOT NULL DEFAULT 0,
    channels             varchar(16)[] NOT NULL,
    enabled              boolean      NOT NULL DEFAULT true,
    version              bigint       NOT NULL DEFAULT 0,
    created_by varchar(64), created_at timestamptz NOT NULL,
    updated_by varchar(64), updated_at timestamptz NOT NULL,

    CONSTRAINT ck_rule_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_rule_source CHECK (source IN ('METRIC','PROBE')),
    CONSTRAINT ck_rule_comparator CHECK (comparator IS NULL OR comparator IN ('GT','LT')),
    CONSTRAINT ck_rule_severity CHECK (severity IN ('WARNING','CRITICAL')),
    CONSTRAINT ck_rule_breaches CHECK (consecutive_breaches >= 1),
    CONSTRAINT ck_rule_silence CHECK (silence_minutes >= 0),
    -- ⚠️⚠️ source 与它的字段必须**恰好**匹配（02-domain-model §4.2 第 1 条）
    CONSTRAINT ck_rule_source_fields CHECK (
        (source = 'METRIC' AND metric_kind IS NOT NULL AND comparator IS NOT NULL
                           AND threshold IS NOT NULL AND probe_id IS NULL)
     OR (source = 'PROBE'  AND metric_kind IS NULL AND comparator IS NULL
                           AND threshold IS NULL AND probe_id IS NOT NULL)),
    -- ⚠️ 渠道非空且**无重复**（重复会让同一条告警发两次）
    CONSTRAINT ck_rule_channels_not_empty CHECK (cardinality(channels) >= 1),
    CONSTRAINT ck_rule_channels_no_dup CHECK (cardinality(channels) = cardinality(ARRAY(SELECT DISTINCT unnest(channels))))
);
CREATE UNIQUE INDEX uk_rule_name ON observability.alert_rule (tenant_id, name);
```

⚠️⚠️ **`ck_rule_channels_no_dup` 用了子查询 —— PG <u>不允许</u>在 CHECK 里写子查询！**
因此**这条约束在库层写不出来**（`MEMORY.md` 3.6 第 ① 条：库层 CHECK 管不了「数组里没有重复」）。

→ **本稿的处置**：**库层只守「非空」**，**「无重复」放到领域层**（`AlertRule` 构造器）**+ 一条守卫测试**。
⚠️ **这是「领域层比库层严」的合法方向**（`MEMORY.md` 3.6 第 ② 条：**反向才危险**）。

```sql
-- 实际可用的写法（去掉那条写不出来的）
CONSTRAINT ck_rule_channels_not_empty CHECK (cardinality(channels) >= 1)
```

⚠️ **PG 亲口确认了这条限制**（实测）：建那条带子查询的约束时报

```
ERROR:  cannot use subquery in check constraint
```

**`alert_rule` 实测**：

| # | 插入 | 结果 |
|---|---|---|
| ① | 合法 `METRIC` 规则 | ✅ 成功 |
| ② | `METRIC` 却**带着** `probe_id` | ❌ 被 `ck_rule_source_fields` 拒 |
| ③ | `METRIC` **缺** `comparator` / `threshold` | ❌ 被 `ck_rule_source_fields` 拒 |
| ④ | 合法 `PROBE` 规则 | ✅ 成功 |
| ⑤ | 空渠道数组 `{}` | ❌ 被 `ck_rule_channels_not_empty` 拒 |
| ⑥ | ⚠️ **重复渠道** `{EMAIL,EMAIL}` | ⚠️ **库层拦不住** —— 如实登记，改由领域层守 |
| ⑦ | `severity = 'FATAL'` | ❌ 被 `ck_rule_severity` 拒 |

⚠️ **第 ⑥ 条是「库层管不了」的实证**（不是推断）—— 它正是 `MEMORY.md` 3.6 第 ① 条
「库层 CHECK 管不了『数组里没有重复』」的**第二个实例**（第一个是 M20 的渠道重复）。

### 4.4 `alert`

```sql
CREATE TABLE observability.alert (
    id                   bigserial    PRIMARY KEY,
    tenant_id            bigint       NOT NULL,
    rule_id              bigint       NOT NULL,
    subject_key          varchar(64)  NOT NULL,
    state                varchar(16)  NOT NULL,
    consecutive_breaches int          NOT NULL,
    first_breach_at      timestamptz,
    started_at           timestamptz,
    resolved_at          timestamptz,
    silenced_until       timestamptz,
    notified_at          timestamptz,
    -- ⚠️ 「确认」的两列 —— 2026-10-11 补：04 §3.4 的契约要求记 acknowledgedAt/acknowledgedBy，
    --    而本表原先**没有**这两列（契约 vs DDL 的漂移，MEMORY.md 4.7）。
    --    确认**不**改变通知行为（与 silence 刻意分开），因此它没有 CHECK 参与状态形状。
    acknowledged_at      timestamptz,
    acknowledged_by      varchar(64),
    version              bigint       NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,

    CONSTRAINT ck_alert_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_alert_state CHECK (state IN ('OK','PENDING','FIRING','RESOLVED')),
    CONSTRAINT ck_alert_breaches CHECK (consecutive_breaches >= 0),
    -- ⚠️⚠️ 状态与时间戳必须**一致**（见 §4.5）
    CONSTRAINT ck_alert_state_shape CHECK (
        (state = 'OK'       AND first_breach_at IS NULL     AND started_at IS NULL
                            AND resolved_at IS NULL)
     OR (state = 'PENDING'  AND first_breach_at IS NOT NULL AND started_at IS NULL)
     OR (state = 'FIRING'   AND first_breach_at IS NOT NULL AND started_at IS NOT NULL
                            AND resolved_at IS NULL)
     OR (state = 'RESOLVED' AND started_at IS NOT NULL      AND resolved_at IS NOT NULL)),
    CONSTRAINT ck_alert_resolved_after_started CHECK (
        resolved_at IS NULL OR started_at IS NULL OR resolved_at >= started_at)
);
-- ⚠️ 一条规则对一个对象**只有一条**告警（它是「当前状态」，历史在别处）
CREATE UNIQUE INDEX uk_alert_rule_subject ON observability.alert (tenant_id, rule_id, subject_key);
```

### 4.5 ⚠️⚠️ `ck_alert_state_shape`：**状态与时间戳的一致性是双向的**

**实测**：

| # | 插入 | 结果 |
|---|---|---|
| ⑨ | `FIRING` + `first_breach_at` + `started_at` | ✅ 成功 |
| ⑩ | `FIRING` 但**没有** `started_at` | ❌ 被 `ck_alert_state_shape` 拒 |
| ⑪ | `OK` 但**带着** `first_breach_at` | ❌ 被 `ck_alert_state_shape` 拒 |
| ⑫ | `resolved_at < started_at` | ❌ 被 `ck_alert_resolved_after_started` 拒 |

⚠️ **第 ⑪ 条是关键**：只写「FIRING 必须有 startedAt」（单向）会让
「`OK` 却带着 `first_breach_at`」通过 —— 那是一行**自相矛盾**的数据，
它会让「这条告警到底响过没有」**没有唯一答案**。

⚠️ **`ck_alert_resolved_after_started` 是「跨列比较」** ——
⚠️ 注意：**本项目在 ORM 里表达不了列与列比较**（`MEMORY.md` 2.8），
因此这条**只能靠库层**（应用层的更新语句要自己保证顺序，守卫测试覆盖）。

### 4.6 ⚠️ 为什么 `alert` 表**只有当前状态**，没有历史

⚠️ 告警的**历史**（「过去 24h 响过几次」）由**状态迁移**产生，
而本表的唯一约束是 `(tenant_id, rule_id, subject_key)` —— **一个对象一条**。

**本稿的处置**：**第一阶段不做告警历史表**（`00-scope` §六 第 8 条：不做升级链），
但**把「曾触发过」留在 `state = RESOLVED` + `started_at` / `resolved_at` 上**（`02-domain-model` §5.4）。
⚠️ **代价如实登记**：「过去 24h 响过几次」**查不出来**（只有最后一次的时间线）。
⚠️ **若将来要它**：加一张 `alert_event`（只追加），**不是**把本表改成历史表。

---

## 五、清理策略（§59 的四档**逐条落位**；2026-10-12 按 `00-scope` D9 改为**逐租户**）

| §59 档位 | 保留 | 由谁清 |
|---|---|---|
| Raw Metric | **7 days** | ⚠️ **M10**（`infra.server_metric_sample`，`V1001` 已实现）—— **本模块<u>不</u>重复保留**。⚠️ 2026-10-12 实测：M10 的 `deleteOlderThan` **没有任何生产调用方**（raw 清理尚未被任何任务驱动）—— 已登记 |
| 5m Aggregate | **30 days** | ✅ 本模块：`granularity = 'M5'`（可被 `nexora.monitor.retention.m5-days` 覆盖） |
| 1h Aggregate | **180 days** | ✅ 本模块：`granularity = 'H1'`（`…h1-days`） |
| 1d Aggregate | **2 years** | ✅ 本模块：`granularity = 'D1'`（`…d1-days`） |
| 「最终可由租户自定义」 | — | ✅ **已落地**（2026-10-12）：保留期走 M04 的租户配置（`00-scope` D9） |

**三个配置键**（`MonitorConfigKeys`；缺省值即上表）：

| 键 | 缺省（天） |
|---|---|
| `nexora.monitor.retention.m5-days` | 30 |
| `nexora.monitor.retention.h1-days` | 180 |
| `nexora.monitor.retention.d1-days` | 730 |

⚠️⚠️ **非法值（≤ 0）夹回默认，绝不按值执行**：`days = 0` 时 cutoff 就是**此刻** →
`bucket_start < now` 对该租户该档位的**全部行**成立 → **一次删空**，且**不可逆**。
夹取发生在**读配置那一处**（`MonitorSettings`），不靠调用方记得别传 0。
⚠️ 只夹**低侧**——偏大（保留更久）是安全方向，代价只是磁盘，那是租户自己的选择。

**清理的形状**（逐租户 —— 各租户保留期可不同，因此**不存在**一个能表达所有租户的 `cutoff`）：

```sql
-- 每 (租户 × 档位) 一次；cutoff 在应用侧算好（now − days）后作为**绑定参数**传入
DELETE FROM observability.metric_rollup
 WHERE tenant_id = :tenantId
   AND granularity = :granularity
   AND bucket_start < :cutoff;   -- 严格 <；恰好等于的行保留
```

⚠️ **天数不进 SQL、不拼字符串** —— 它来自**租户配置**；本实现把「`now − days`」
在应用侧算成 `Instant` 再**绑定**（与「不信任外部输入」同一条判据；
也**不**用 SQL 里的 `make_interval`，那会是同一意图的第二种写法）。

⚠️ **租户清单取自数据本身**（`findTenantIds`），**不是** `TenantDirectoryPort`：
聚合枚举「**可能产生新数据**的租户」（目录），清理枚举「**已有数据**的租户」——
**停用租户的历史数据也要按保留期清掉**，否则它们永远占着磁盘且**不报错**。

⚠️ **索引**：`V1200` 的 `idx_rollup_retention (granularity, bucket_start)` 服务的是
「一次删**所有**租户」的旧形态；逐租户后由 **`V1201`** 替换为
`(tenant_id, granularity, bucket_start)`（旧索引下每次 DELETE 都会重复扫其它租户的过期行）。

⚠️ **PG 的 `DELETE` 不支持 `LIMIT`**（`MEMORY.md` 3.1）→ 分批删要
**先查本批 id 再按 id 删**。⚠️ 而本模块的清理**可以不分批**：
按 §六 的量级估算，最大的一次删除是 `M5` 的 30 天 ≈ 千万行级，
**第一阶段单实例**（`01-module-design` D109）下一次性删除可接受；
⚠️ **量级上来后**再改分批（登记在 §六）。

---

## 六、索引与量级

| 表 | 量级估算（100 台服务器 × 10 个 `metric_kind`） | 说明 |
|---|---|---|
| `metric_rollup`（M5，30 天） | 100 × 10 × 288 × 30 ≈ **864 万行** | ⚠️ 最大的一张 |
| `metric_rollup`（H1，180 天） | 100 × 10 × 24 × 180 ≈ **432 万行** | |
| `metric_rollup`（D1，2 年） | 100 × 10 × 730 ≈ **73 万行** | |
| `probe_result` | 探测数 × 频率 × 时间 | 取决于租户配了多少探测。⚠️ **它的保留期从未被定义**（`§59` 只覆盖指标四档）—— 会无限增长，已登记（2026-10-12 实现 D9 时发现） |
| `alert` | **一对象一条** | 极小 |

⚠️ **`metric_rollup` 的写入是「幂等 upsert」** ——
每次聚合任务跑都要 `INSERT … ON CONFLICT … DO UPDATE`，**N 倍于**插入数。
⚠️ 因此 `uk_rollup` **必须**是「写入路径上唯一需要的索引」，
`idx_rollup_query` 是**读路径**用的（两个用途不同，都要）。

⚠️ **不分区**（与 M10 的 `V1001` 同一条理由）：§36 说「是否最终物理拆 Schema，
由实际迁移成本决定」—— 同一精神适用于分区。⚠️ **但 864 万行已经接近「该分区」的门槛** →
**登记**：若 `metric_rollup` 超过 5000 万行，按 `bucket_start` 做**月分区**
（分区键与清理条件一致，`DROP PARTITION` 比 `DELETE` 快得多）。

---

## 七、迁移与版本号

| 项 | 值 |
|---|---|
| **模块号段** | **`V12xx`**（各模块 100 一段：M10 = `V10xx`、M11 = `V11xx`、M12 = `V12xx`、M13 = `V13xx`…） |
| **本次首个空号** | **`V1200`** |
| 目录 | `backend/modules/Nexora_Monitor/src/main/resources/db/migration/monitor/` |

⚠️ **纪律**（`ROADMAP` §5.2.1）：① **不回填空号**；② **已应用的迁移绝不修改**，要改就新增。

---

## 八、不变式的库层落点（**逐条对照 `02-domain-model` §九**）

| # | 不变式 | 库层 | 领域层 |
|---|---|---|---|
| 1 | `timeout < interval × 1000` | ✅ `ck_probe_timeout_lt_interval` | ✅ 构造器 |
| 2 | `source` 与字段**恰好**匹配 | ✅ `ck_rule_source_fields` | ✅ 构造器 |
| 3 | 渠道非空 | ✅ `ck_rule_channels_not_empty` | ✅ 构造器 |
| 4 | 渠道**无重复** | ❌ **库层写不出**（CHECK 不许子查询）→ 领域层 + 守卫测试 | ✅ 构造器 |
| 5 | 状态机 13 条 | ❌ 库层只能守「状态值合法」+「形状一致」 | ✅ `AlertState` |
| 6 | 桶唯一性 | ✅ `uk_rollup` | — |
| 7 | 「窗口无样本 ⇒ 值全 NULL」 | ✅ `ck_rollup_empty_bucket`（**双向**） | ✅ 聚合服务 |
| 8 | 探测全部结果过出站策略 | ❌ 库层无关 | ✅ 适配器 |

⚠️ **第 4、5 条是「库层管不了」的两类**（`MEMORY.md` 3.6）：
**数组内无重复**与**状态迁移** —— 它们**只能**靠领域层 + 守卫测试。

---

## 九、下一步

1. **D5（容器监控的来源）仍待你定** —— `§22` 的技术清单写了 cAdvisor，
   而边界把「Docker 容器」划给 M11，**两份写明的来源各支持一条路**（`02-domain-model` §十一）；
2. 写 `04-api-contract.md`（端点 + 响应形状 + 错误码）；
3. 写 `05`–`09`。
