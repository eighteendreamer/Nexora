# Nexora_Audit 数据库设计

> 依据：实施文档 §15（M05 Audit）、§36（数据库总体分区）、§38（Elasticsearch 边界）、
> §56（数据隔离）、§57（Secrets）、§60（日志生命周期）
> 目标库：PostgreSQL 18
> Schema：`core`（V1 已建立且注释已覆盖 M01–M05）　状态：设计稿

---

## 1. 迁移文件与版本号段

```
Nexora_Audit/src/main/resources/db/migration/audit/
    V500__audit_log_partitioned.sql       审计主表（按月 RANGE 分区）+ 初始分区 + 索引 + 约束
    V501__audit_archive_batch.sql         归档批次表 + 状态机约束
```

| 号段 | 归属 |
|---|---|
| V100–V199 | `Nexora_Tenant` |
| V200–V299 | `Nexora_Organization` |
| V300–V399 | `Nexora_IAM` |
| V400–V499 | `Nexora_System` |
| **V500–V599** | **`Nexora_Audit`**（本模块） |

**拆两个脚本而不是一个**：主表是「高频写入 + 分区 DDL + 敏感值约束」，归档批次是「低频流程表」。
两者**上线风险与回滚代价完全不同**（主表一旦建错要重建分区，批次表建错直接 drop 重来），
拆开后单个脚本的失败面更小——与 M04 拆 4 个脚本同一理由。

### 1.1 Schema 归属说明

`V1__init_schemas.sql` 同时建立了 `core` 与 `audit` 两个 schema：

```sql
CREATE SCHEMA IF NOT EXISTS core;   COMMENT ON SCHEMA core  IS '租户、组织人员、IAM、系统、审计（M01-M05）';
CREATE SCHEMA IF NOT EXISTS audit;  COMMENT ON SCHEMA audit IS '审计日志归档与检索（M05）';
```

**本模块的表落在 `core`**（决策 D2，理由见 `01-module-design.md` §4.2）：

| 理由 | 说明 |
|---|---|
| 与 M01–M04 一致 | 既有模块的迁移脚本全部落在 `core`，M05 单独一个 schema 会造成两套命名习惯 |
| `core` 注释已含审计 | 无需改任何**已应用**的迁移脚本（硬约束：不改已应用迁移） |
| 模块边界靠表名前缀 | M05 的逻辑边界是 `audit_*` 前缀，§36 也明确「逻辑模块边界必须先建立」 |
| `audit` schema 保留 | 作为「归档批次将来独立存放」的预留位，已建且无表，不删（删了要改已应用迁移） |

---

## 2. 通用约定（**与 M01–M04 的差异必须被看见**）

| 约定 | M01–M04 | **M05（本模块）** | 差异理由 |
|---|---|---|---|
| 主键 | `bigserial` | `bigserial`，但**主键为 `(id, occurred_at)`** | 分区表要求唯一约束包含分区键 |
| 时间 | `timestamptz` | `timestamptz` | 一致 |
| 审计字段 | `created_at` / `created_by` / `updated_at` / `updated_by` | **只有 `occurred_at` / `created_at`** | **不可变表带 `updated_*` 自相矛盾**（§4.3） |
| 逻辑删除 | 不用，用 `enabled` | **不用，也不提供删除** | 审计不可删 |
| 租户隔离 | `tenant_id bigint NOT NULL` | `tenant_id bigint NOT NULL DEFAULT 0` | `0` = 平台级（沿用 M03 角色 scope / M04 两级配置的约定） |
| 索引命名 | `idx_` / `uk_` / `fk_` / `ck_` | 同 | 一致 |
| 跨模块外键 | 一律不建 | 同（本模块**没有任何外键**） | §4.2 |
| 分区 | 未使用 | **按月 RANGE 分区** | §36 + 数据量特征 |

### 2.1 为什么 `audit_log` 没有 `created_by` / `updated_by`

`created_by` 在其它模块存的是「谁创建的这条记录」。
在审计表里，这个信息**已经在 `operator_id` 列**（谁做了这个动作），再存一份是冗余；
而 `updated_by` 需要「记录被更新」这个前提，审计记录**从不更新**。

> **如果评审时有人提议「为了和其它表一致，把四个审计字段补上」**：
> 补上 `updated_at` 等于在表结构层面承认「审计可以被更新」，
> 而这与「不可变」这一核心标准直接冲突。**表结构是最强的文档**，
> 它比任何注释都更能阻止后来的修改。

### 2.2 为什么 `tenant_id` 有 `DEFAULT 0` 而其它模块没有

其它模块的写入路径必然带租户上下文（`TenantContext.requireId()`），
漏带就该报错。审计不同：**登录失败、权限拒绝发生在租户解析之前**（`02-domain-model.md` §5.1），
`tenant_id` 确实可能没有。给 `DEFAULT 0` 让「无租户上下文」成为一个**合法的落库结果**（平台级），
而不是一个插入失败。

**代价**：新代码忘了带 `tenant_id` 会静默落成平台级记录，而不是报错。
**缓解**：仓储实现**显式写 `tenant_id`**（不依赖 DB 默认值），
且 `AuditLogQuery` 的构造器强制 `tenantId`（值对象不变式），
让「忘了带租户」在应用层就失败（`02-domain-model.md` §8）。

---

## 3. 审计主表（V500）

### 3.1 建表 DDL

```sql
-- 审计主表：按月 RANGE 分区。
-- 依据 §15（M05 业务范围）、§36（数据库总体分区）、§57（禁止写审计明文）。
CREATE TABLE core.audit_log (
    id            bigserial    NOT NULL,
    occurred_at   timestamptz  NOT NULL,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    tenant_id     bigint       NOT NULL DEFAULT 0,
    actor_type    varchar(16)  NOT NULL,
    operator_id   varchar(64),
    action        varchar(128) NOT NULL,
    resource_type varchar(64),
    resource_id   varchar(128),
    result        varchar(16)  NOT NULL,
    high_risk     boolean      NOT NULL DEFAULT false,
    detail        varchar(2000),
    truncated     boolean      NOT NULL DEFAULT false,
    redacted      boolean      NOT NULL DEFAULT false,
    client_ip     inet,
    user_agent    varchar(512),
    trace_id      varchar(64),

    -- 分区表要求：主键必须包含分区键
    CONSTRAINT pk_audit_log PRIMARY KEY (id, occurred_at),

    CONSTRAINT ck_audit_log_action_format
        CHECK (action = 'unknown.invalid'
               OR action ~ '^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*){1,4}$'),

    CONSTRAINT ck_audit_log_result
        CHECK (result IN ('SUCCEEDED', 'FAILED', 'DENIED')),

    CONSTRAINT ck_audit_log_actor_type
        CHECK (actor_type IN ('USER', 'SYSTEM', 'AGENT', 'ANONYMOUS')),

    -- ANONYMOUS 与 SYSTEM 允许无操作人；USER / AGENT 必须有
    CONSTRAINT ck_audit_log_operator_required
        CHECK (operator_id IS NOT NULL OR actor_type IN ('ANONYMOUS', 'SYSTEM')),

    CONSTRAINT ck_audit_log_tenant_not_negative
        CHECK (tenant_id >= 0),

    -- 时间一致性：只拦「明显错乱」（1970 / 2999 年）。
    -- ⚠️ 5 分钟级偏差**不在这里拒绝** —— 它由应用层改写 + WARN（见下方小节与 V510）
    CONSTRAINT ck_audit_log_time_order
        CHECK (occurred_at <= created_at + interval '24 hours'),

    -- **本表最重要的约束**：detail 不得包含键值形态的敏感值（§57）
    CONSTRAINT ck_audit_log_detail_no_secret
        CHECK (detail IS NULL
               OR detail !~* '\m(password|passwd|pwd|secret|token|api[_-]?key|apikey|credential)\s*[:=]\s*\S+'),

    CONSTRAINT ck_audit_log_user_agent_length
        CHECK (user_agent IS NULL OR length(user_agent) <= 512)
)
PARTITION BY RANGE (occurred_at);
```

### 3.2 约束逐条说明

#### `pk_audit_log (id, occurred_at)` —— 分区表的硬要求

PostgreSQL 要求分区表的**唯一约束必须包含全部分区键**。因此主键是复合的，
`02-domain-model.md` §8 的 `findById(tenantId, id, occurredAt)` 必须同时给 `occurred_at`
才能裁剪到单个分区——**这不是设计选择，是分区表的物理约束**，
把它写进仓储签名，让调用方无法绕过。

#### `ck_audit_log_detail_no_secret` —— 把安全约定变成库会拒绝的硬约束

与 M04 的 `ck_sys_config_sensitive_not_plaintext`（强制 `vault://` 前缀）**同一思路**：
把「禁止明文」从评审约定变成**数据库会拒绝**的约束。

| 项 | 说明 |
|---|---|
| 正则锚定「键值形态」 | `password=xxx` 命中；`重置了用户密码` **不命中**（避免大面积误伤，见 `02-domain-model.md` §7.1.2） |
| `\m` 是 PostgreSQL 的词首锚点 | 避免 `mytoken=xxx` 里的 `token` 被误判 |
| 命中后的行为 | 应用层已脱敏，走到这里说明应用层漏网 → **插入失败 → 降级日志 + 告警**（`01-module-design.md` §4.5） |
| 为什么不写成「必须含 `***REDACTED***`」 | 大多数 detail 本来就不含敏感值，强制标记会污染全部记录 |

> **这条约束不能放宽来「避免误伤」**。它的作用是**兜底**：
> 应用层（L1 脱敏）已经处理了绝大多数情况，L3 只在 L1 失效时才被触发。
> 如果 L3 经常触发，正确做法是**去修 L1 或去修上游模块**，而不是放宽 L3。

#### `ck_audit_log_time_order` —— 为什么是 24 小时（原 5 分钟）

`occurred_at` 来自应用节点时钟，`created_at` 来自数据库 `now()`。
两者是**不同机器的时钟**，多节点部署时出现秒级偏差是正常的。
若写成 `occurred_at <= created_at`，时钟快几秒的应用节点会**全部写入失败**——
一个不影响正确性的时钟偏差，变成了审计整体不可用。

**✅ 已拍板（O-11 / Q9，2026-11-03）：窗口从 5 分钟放宽到 24 小时。**

原 5 分钟的问题不是「够不够」，而是**失败后果错位**：该 `CHECK` 一失败就是
「INSERT 失败 → 降级 → 丢一条审计」，而 M05 的第一标准是「不丢」。
用「丢一条审计」去惩罚一个不影响正确性的时钟偏差，代价与收益不成比例。

现在两个窗口分工明确：

| 层 | 窗口 | 命中后的行为 |
|---|---|---|
| 应用层（`02-domain-model.md` §6.2） | **5 分钟** | 改写为 `now()` + WARN + 指标 —— **不拒绝** |
| 库层（本约束，`V510`） | **24 小时** | 拒绝插入（只拦 1970 / 2999 这类明显错乱） |

⚠️ 关系必须是「应用层窗口 ≪ 库层窗口」：从「归一完成」到「真正 INSERT」之间
还有连接池排队与慢 SQL，若两个窗口相等，已归一的数据仍可能被库层拒绝。

⚠️ 迁移是**只放宽不收紧**（`V510`）—— 收紧会在 `ADD CONSTRAINT` 时因存量数据
不满足而直接失败，这一点决定了两个方向的成本不对称。

#### `ck_audit_log_operator_required` —— `SYSTEM` 也允许无操作人

| `actor_type` | `operator_id` 可空 | 场景 |
|---|---|---|
| `USER` | ❌ | 有登录态，必须有操作人 |
| `AGENT` | ❌ | 有 Agent 标识 |
| `SYSTEM` | ✅ | 启动初始化器、定时任务——**没有「人」**，不应编造一个 |
| `ANONYMOUS` | ✅ | 登录失败、权限拒绝 |

### 3.3 分区定义与预建

```sql
-- 初始分区：建表当月与下月（迁移执行时点由运维确认，见 §8）
CREATE TABLE core.audit_log_2026_09 PARTITION OF core.audit_log
    FOR VALUES FROM ('2026-09-01 00:00:00+00') TO ('2026-10-01 00:00:00+00');

CREATE TABLE core.audit_log_2026_10 PARTITION OF core.audit_log
    FOR VALUES FROM ('2026-10-01 00:00:00+00') TO ('2026-11-01 00:00:00+00');

-- DEFAULT 分区：忘记预建分区时不丢数据（**不丢 > 整齐**）
CREATE TABLE core.audit_log_default PARTITION OF core.audit_log DEFAULT;
```

| 项 | 决策 | 理由 |
|---|---|---|
| 粒度 | 按月 | 3 年 = 36 个分区，裁剪高效；按天 3 年 = 1095 个分区，规划开销显著上升 |
| 是否建 `DEFAULT` 分区 | **建** | 忘建分区时数据仍能落库（写入成功、位置不对），优于「插入失败 → 降级日志 → 丢记录」 |
| `DEFAULT` 分区的代价 | 非空即告警 | 它有数据说明运维失误，必须发现并搬运；否则 `DEFAULT` 会无限增长且无法归档 |
| 预建方式 | 启动时幂等预建未来 3 个月 | `CREATE TABLE IF NOT EXISTS ... PARTITION OF`，与 M03/M04 启动初始化同思路 |
| 切换阈值 | 单分区 > 2000 万行 → 改按天 | **已查证：项目未规定，且无可查证的量级数据** → 见 [10-open-questions.md](10-open-questions.md) Q5；给出触发条件而不是提前按天分区 |

**为什么 `DEFAULT` 分区是「不丢」优先于「整齐」的体现**：

| 方案 | 忘建分区时 | 运维能否发现 |
|---|---|---|
| 无 `DEFAULT` | **插入失败 → 审计丢失** | 只能靠日志与指标 |
| 有 `DEFAULT` | 数据落在 `DEFAULT`，不丢 | `DEFAULT` 非空即告警，且能 `SELECT count(*)` 看到丢了多少 |

审计的第一标准是「不丢」（`01-module-design.md` §1），因此选后者。

### 3.4 索引（**只建 3 个**）

```sql
-- 列表页默认排序（最热路径）
CREATE INDEX idx_audit_log_tenant_time
    ON core.audit_log (tenant_id, occurred_at DESC);

-- 「某人做过什么」（合规取证第一问）
CREATE INDEX idx_audit_log_operator_time
    ON core.audit_log (tenant_id, operator_id, occurred_at DESC);

-- 「某类操作发生过几次」（安全分析：爆破检测、权限拒绝统计）
CREATE INDEX idx_audit_log_action_time
    ON core.audit_log (tenant_id, action, occurred_at DESC);
```

**只有 3 个索引是刻意的**：审计表「写入是常态、查询是例外」，
**每个索引都是写放大**。这与 M01–M04 的表相反——那里查询多、写入少，索引可以多。

| 不建的索引 | 替代方案 |
|---|---|
| `(resource_id)` | 走 `idx_audit_log_tenant_time` + 过滤。资源维度查询天然带时间范围（「这台服务器上周被谁重启过」） |
| `(trace_id)` | 单次排障用（低频）。若实测慢，补**部分索引** `WHERE trace_id IS NOT NULL` |
| `(high_risk)` | 高危操作量小，走 `action` 索引或直接过滤。若实测慢，补部分索引 `WHERE high_risk` |
| 全表 `GIN` 全文检索 | §38 明确「大规模审计检索」优先用 Elasticsearch → **第二阶段引入 ES 只读副本**（§9） |
| `(client_ip)` | 无此查询场景。IP 是「看详情时顺带看」，不是过滤主维度 |

**索引自动应用到所有分区**（PostgreSQL 11+）：在父表上建索引，已有与未来的分区都会自动创建。
因此 `DEFAULT` 分区与启动预建的新分区**不需要单独建索引**。

### 3.5 表与列注释

```sql
COMMENT ON TABLE core.audit_log IS
    '审计记录（实施文档 §15）。**只增不改**：无 updated_at、无 DELETE 接口、仓储无写以外方法。'
    '按月 RANGE 分区，归档通过 DETACH PARTITION 而非行删除';

COMMENT ON COLUMN core.audit_log.occurred_at IS
    '事件发生时间（来自 AuditEvent.occurredAt），分区键与检索排序键。'
    '与 created_at 的区别：跨进程/降级场景下两者可能相差数秒到数分钟，'
    '合并会导致与业务日志对齐时时间戳错位';

COMMENT ON COLUMN core.audit_log.created_at IS
    '落库时间（数据库 now()）。与 occurred_at 刻意分开，用于识别写入延迟';

COMMENT ON COLUMN core.audit_log.tenant_id IS
    '租户标识。0 = 平台级（平台管理员操作，或租户上下文无法解析的登录失败/权限拒绝）。'
    '**读取隔离靠服务端上下文，接口不接受客户端传 tenantId**';

COMMENT ON COLUMN core.audit_log.actor_type IS
    '操作主体类型：USER（人）/ SYSTEM（系统内部，如启动初始化器）/ '
    'AGENT（Agent 通道，实施文档 §40）/ ANONYMOUS（未登录，如登录失败）';

COMMENT ON COLUMN core.audit_log.operator_id IS
    '操作人标识。ANONYMOUS 与 SYSTEM 允许为空——**不编造操作人**。'
    '现有 CommandSupport.audit 硬编码传 null，由 M05 从运行期上下文补全';

COMMENT ON COLUMN core.audit_log.result IS
    '结果三态：SUCCEEDED / FAILED / DENIED。'
    'DENIED 只来自 PermissionDeniedEvent 订阅——拒绝发生在拦截器，没有命令服务调用点';

COMMENT ON COLUMN core.audit_log.detail IS
    '说明文本，**已脱敏 + 已截断（≤2000）**。'
    '约束 ck_audit_log_detail_no_secret 在库层兜底禁止键值形态的敏感值（§57）';

COMMENT ON COLUMN core.audit_log.redacted IS
    '是否发生过敏感值替换。该列的比例是安全指标：'
    '比例上升说明有上游模块在往审计里塞敏感值，应去修上游而不是放宽脱敏规则';

COMMENT ON COLUMN core.audit_log.client_ip IS
    '客户端 IP。为空表示**非 HTTP 触发**（定时任务、Agent 回调、事件订阅者），这是正常情况。'
    '来源：可信代理白名单内的 X-Forwarded-For，否则用 RemoteAddr——直接信任 XFF 等于让客户端伪造来源 IP';

COMMENT ON COLUMN core.audit_log.trace_id IS
    '链路标识（TraceContext）。用于与业务日志关联核对——'
    '审计与业务事务独立提交，traceId 是事后对齐两者的唯一线索';
```

---

## 4. 归档批次表（V501）

```sql
CREATE TABLE core.audit_archive_batch (
    id             bigserial    PRIMARY KEY,
    partition_name varchar(64)  NOT NULL,
    range_start    timestamptz  NOT NULL,
    range_end      timestamptz  NOT NULL,
    row_count      bigint,
    checksum       varchar(64),
    target_uri     varchar(512),
    status         varchar(16)  NOT NULL,
    failure_reason varchar(512),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     varchar(64),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    updated_by     varchar(64),

    CONSTRAINT ck_audit_archive_batch_status
        CHECK (status IN ('PENDING', 'EXPORTED', 'VERIFIED', 'DETACHED', 'PURGED', 'FAILED')),

    CONSTRAINT ck_audit_archive_batch_partition_format
        CHECK (partition_name ~ '^audit_log(_default)?$'
               OR partition_name ~ '^audit_log_\d{4}_\d{2}$'),

    CONSTRAINT ck_audit_archive_batch_range_order
        CHECK (range_start < range_end),

    CONSTRAINT ck_audit_archive_batch_failure_reason
        CHECK (status <> 'FAILED' OR failure_reason IS NOT NULL),

    -- 校验和必须在校验通过前就位；DETACHED 之后必须有导出目标
    CONSTRAINT ck_audit_archive_batch_verified_has_checksum
        CHECK (status IN ('PENDING', 'FAILED', 'EXPORTED')
               OR (checksum IS NOT NULL AND row_count IS NOT NULL)),

    CONSTRAINT ck_audit_archive_batch_detached_has_target
        CHECK (status IN ('PENDING', 'FAILED', 'EXPORTED', 'VERIFIED') OR target_uri IS NOT NULL)
);

-- 同一分区同时只允许一个非终态批次（部分唯一索引）
CREATE UNIQUE INDEX uk_audit_archive_batch_active
    ON core.audit_archive_batch (partition_name)
    WHERE status NOT IN ('PURGED', 'FAILED');

CREATE INDEX idx_audit_archive_batch_status
    ON core.audit_archive_batch (status, created_at DESC);

COMMENT ON TABLE core.audit_archive_batch IS
    '审计归档批次（实施文档 §36、§60）。**归档动作本身必须留痕**：'
    '一个能删审计的动作如果不被审计，整个不可变性就白做了';

COMMENT ON COLUMN core.audit_archive_batch.checksum IS
    '导出文件 SHA-256。**必须先校验再 detach**（状态机强制不跳步）——'
    '校验和比对是发现「导出文件损坏」的唯一手段，跳过它等于删了数据却不知道备份能不能用';

COMMENT ON COLUMN core.audit_archive_batch.target_uri IS
    '归档目标。第一阶段 file:///...（依赖 M19 Storage 未交付）；第二阶段 s3://...';

COMMENT ON COLUMN core.audit_archive_batch.failure_reason IS
    '失败原因。status = FAILED 时必填——失败批次不重试，重新创建批次，保留失败原因供排查';

COMMENT ON COLUMN core.audit_archive_batch.updated_at IS
    '状态推进时间。**本表是本模块唯一有 updated_* 的表**：'
    '它是流程表（有状态机），而 audit_log 是不可变记录表';
```

### 4.1 部分唯一索引的作用

```sql
CREATE UNIQUE INDEX uk_audit_archive_batch_active
    ON core.audit_archive_batch (partition_name)
    WHERE status NOT IN ('PURGED', 'FAILED');
```

**没有它会发生什么**：两个并发归档任务同时处理同一个分区，
都导出、都校验、都 detach —— 第二次 detach 报错（分区已不存在），
但**第一次的导出文件与第二次的可能互相覆盖**（同名），
而 `target_uri` 只有一个，事后无法判断哪个文件是有效的。

部分唯一索引把「同一分区只能有一个进行中的批次」变成**库层约束**，
而不是「靠运维不并发执行」的约定。

### 4.2 状态机约束在库层的表达

`ck_audit_archive_batch_verified_has_checksum` 与 `ck_audit_archive_batch_detached_has_target`
把「先校验再删」的**部分**语义推到库层：

| 约束 | 拦截什么 |
|---|---|
| `VERIFIED` 及之后必须有 `checksum` 与 `row_count` | 「没校验就 detach」——状态机跳步在应用层被拒，库层再兜一次 |
| `DETACHED` 及之后必须有 `target_uri` | 「删了但没导出目标」——数据既不在库里也不在任何地方 |

> **库层约束只能表达「某个状态必须有什么字段」，表达不了「状态只能一步步推进」**。
> 完整的跳步拦截靠应用层的状态机（`02-domain-model.md` §3.3 不变式 3）。
> 两层是互补的，不是重复：应用层拦「流程错误」，库层拦「字段缺失」。

---

## 5. 表关系

```
core.audit_log ── 分区（按月，+ DEFAULT 分区）
       │
       │  逻辑关联（**不建外键**）：partition_name
       ▼
core.audit_archive_batch ── 状态机（PENDING → EXPORTED → VERIFIED → DETACHED → PURGED）

跨模块（**不建外键**）：
  audit_log.tenant_id      →  core.tenant.id        （租户可能已被删除，审计必须留存）
  audit_log.operator_id    →  core.iam_user.id      （弱关联，可能是 login 名或 Agent 标识）
  audit_log.resource_id    →  各业务模块的实体       （多态，无法建外键）
```

### 5.1 为什么**所有**跨模块关联都不建外键（本模块的约束比其它模块更严）

其它模块不建外键的理由是「外键会把两个模块的迁移绑死」（M04 §7）。本模块多两条更硬的理由：

| 理由 | 说明 |
|---|---|
| **审计必须在被审计对象消失后仍然存在** | 删掉一个租户后，它的审计记录**必须留下**——否则「删库跑路」就等于抹掉痕迹。建外键 + `ON DELETE CASCADE` 会让审计随租户消失；`ON DELETE RESTRICT` 会让租户**删不掉** |
| **`resource_id` 是多态的** | 同一列存 `server` / `project` / `deployment` 的 id，无法指向单一张表 |

`audit_log` 与 `audit_archive_batch` 之间的 `partition_name` 也**不建外键**：
`audit_log` 是分区表，没有「分区名」这一列（分区名是 `pg_class` 里的元数据），无法作为外键目标。
一致性由应用层（归档服务先建批次再 detach）保证。

> **`tenant_id` 不建外键是本模块最重要的一个「不建」**：
> 它是「审计记录独立于业务生命周期」这一原则的物理体现。

---

## 6. 索引与查询场景对照

| 查询场景 | 使用索引 / 机制 |
|---|---|
| 列表页（默认最近 7 天，倒序） | `idx_audit_log_tenant_time` + **分区裁剪** |
| 按操作人过滤（「某人做过什么」） | `idx_audit_log_operator_time` |
| 按动作过滤（「权限拒绝多少次」） | `idx_audit_log_action_time` |
| 高危操作视角 | `idx_audit_log_action_time` 或全分区过滤（量小） |
| 按资源过滤（「这台服务器被谁重启过」） | `idx_audit_log_tenant_time` + 过滤 `resource_id` |
| 详情页（单条） | `pk_audit_log`（必须带 `occurred_at`，否则扫全部分区） |
| 按 traceId 关联排障 | 无索引，顺序扫描（低频）；量大后补部分索引 |
| 登录日志视角 | `idx_audit_log_action_time`（`action` 前缀 `*.auth.*`） |
| 归档批次列表 | `idx_audit_archive_batch_status` |
| 统计计数（总数 / 高危数） | 与查询同索引；**必须带时间窗口** |

### 6.1 查询纪律（**比索引更重要**）

> **所有查询必须带时间范围，且窗口有上限（默认 90 天）。**
> 不带时间范围 → `AUDIT_QUERY_TIME_RANGE_REQUIRED`（400）
> 窗口超限 → `AUDIT_QUERY_TIME_RANGE_TOO_WIDE`（400）

**这不是「为了快」的优化建议，而是分区表的正确性要求**：
不带分区键的查询会扫描**所有分区**（36 个分区 × 各自的索引），单次请求可能打满 IO，
且**随着分区数增长而线性恶化**——今天能跑，明年就跑不动了。

M04 的教训是「配置读是热路径所以要缓存」，M05 的对应教训是「审计查是重路径所以要限制窗口」。
**用错误码把纪律变成契约**，而不是写在文档里靠人记（`02-domain-model.md` §7.2）。

### 6.2 复合索引为什么把 `tenant_id` 放在前导列

与 M04 的 `pk_sys_config` 同理：**租户隔离是审计查询的强制条件**，
把 `tenant_id` 放前导列，让「取某租户的审计」是**范围扫描**而非全表扫描。

反过来（`occurred_at` 在前）则每次都要扫遍所有租户的数据再过滤——
而审计表恰恰是最大的表，这个差异会被放大。

---

## 7. 数据初始化

| 表 | 初始化内容 | 方式 |
|---|---|---|
| `audit_log` | **不预置任何数据** | 审计表不该有初始数据。凭空造出来的审计记录比没有更糟——它会让「谁做的」这个问题得到错误答案 |
| `audit_log` 分区 | 预建未来 3 个月分区（幂等） | 启动时 `AuditPartitionMaintainer` |
| `audit_archive_batch` | 不预置 | — |
| 保留期配置 | **不在本模块** | 走 M04 的 `sys_config`（`audit.retention.online-days` / `archive-days`），平台默认由 M04 的启动初始化器写入（**已查证：该配置目前在 M04 中尚不存在**，是 M04 侧待办，且 M05 §12 跨模块清单漏列 → 见 [10-open-questions.md](10-open-questions.md) Q1 与 §3.4） |

> 与 M01–M04 的教训一致：**只预置「代码契约的一部分」**（这里只有分区，因为它是物理结构）。
> 保留期是配置，权威在 M04；审计记录是数据，权威在「真的发生过」。

---

## 8. 分区运维

### 8.1 启动时预建（`AuditPartitionMaintainer`）

```text
启动（ApplicationReadyEvent 之后）
  → 计算当前月与未来 3 个月的 (start, end)
  → 对每个月份执行幂等 DDL：
       CREATE TABLE IF NOT EXISTS core.audit_log_YYYY_MM
           PARTITION OF core.audit_log
           FOR VALUES FROM (...) TO (...)
  → 检查 core.audit_log_default 是否非空
       非空 → WARN 日志 + audit_default_partition_rows 指标（运维需补建并搬运）
  → 清理过期的归档批次 detached 表（按保留期）
```

| 项 | 说明 |
|---|---|
| 幂等性 | `IF NOT EXISTS` + 分区定义不变 → 重复执行安全 |
| 失败处理 | 分区预建失败**不阻断应用启动**（否则「忘建分区」会变成「服务起不来」）；但记 ERROR + 指标 + 发 `AuditWriteFailedEvent` 风格的告警 |
| 不引入调度器 | 只做启动时一次性预建 + 幂等运维脚本；**已查证：§46 未规划定时任务选型，仓库当前零定时任务**（无 `@Scheduled`/`@EnableScheduling`/Quartz）→ 见 [10-open-questions.md](10-open-questions.md) Q4 |

### 8.2 归档运维脚本（幂等）

```text
scripts/audit-archive.sh --partition audit_log_2026_03 --target /archive/audit/

1. 校验分区存在且 range_end < now() - online-days
2. 建批次（PENDING）                        → 库层唯一索引保证不并发
3. COPY (SELECT * FROM core.audit_log_2026_03) TO '<target>/audit_log_2026_03.csv'
4. 计算 SHA-256，行数比对 → 状态推进到 VERIFIED
5. ALTER TABLE core.audit_log DETACH PARTITION core.audit_log_2026_03
6. 状态推进到 DETACHED
7. （保留窗口后）DROP TABLE core.audit_log_2026_03 → 状态推进到 PURGED
任一步失败 → FAILED + failure_reason，**不自动重试**，重新创建批次
```

**每一步都写 `audit_archive_batch` 并产生一条审计记录**：
归档是唯一能删除审计的动作，它自己必须被审计（`01-module-design.md` §4.6）。

**失败不自动重试**：归档失败的原因通常是「磁盘满」「分区名写错」「校验和不一致」，
自动重试只会重复失败并可能留下多个半成品导出文件。
让人看到 `FAILED` + 原因再决定，比让脚本自己转圈安全。

### 8.3 保留期的分层（**已按 [10-open-questions.md](10-open-questions.md) 修正**）

> **修正说明**：原稿把 §60 日志的 `Archive: 180 days` 当作「**在线**保留期」的下限，
> 属**层语义误读**——§60 的 `Archive` 是「**归档层**保留 180 天」。
> 数值（180 天 / 1095 天）**未变**，被修正的只有依据表述。
> 完整理由见 `01-module-design.md` §4.6.1 与 10-open-questions §3.3。

**「在线保留期」与「归档保留期」是两个不同层的量，不可互相推导**：

| 层 | 语义（**这一列是修正的重点**） | 物理形态 | 谁读它 | 默认 | 依据 |
|---|---|---|---|---|---|
| **在线保留期**（Hot） | 记录**留在在线表里、审计接口可直接查到**的时间 | `core.audit_log` 的按月分区 | 应用（SQL） | **180 天** | **建议值**：覆盖法规 6 个月下限 + 一次半年度审计周期；量级参考 §60 归档层。**不是从 §60 推导出来的** |
| **归档保留期**（Archive） | 记录**已 detach 成文件后仍必须留存**的时间 | 导出文件 / 对象存储（第二阶段 M19） | 人（离线恢复） | **≥ 3 年（1095 天）** | **建议值**，**不得作为法定依据引用**（「等保三级 3 年」未能从一手来源核实 → Q1） |
| Detached 表保留窗口 | 已 detach 但**尚未 drop**、可 `ATTACH` 回滚的窗口 | 独立的 `audit_log_YYYY_MM` 表 | 运维 | 30 天 | 工程取值 |

**两层的物理后果不同**（这是必须分开的实务原因）：

| 层 | 到期后发生什么 | 可逆性 |
|---|---|---|
| 在线层 | 分区被 `DETACH`，在线查询**不再返回**该时间段数据 | **可逆**（30 天内 `ATTACH` 回来） |
| 归档层 | 导出文件被删除 | **不可逆**（这是本模块唯一真正销毁数据的地方） |

> **文档里必须写清这一点**：把两层混为一谈，会让「在线查不到某个月的审计」被当成
> 「数据已被销毁」——而实际它还在归档文件里。这个误解在审计场景下会直接变成合规质疑
> （`07-ui-pages.md` §4.5 要求界面同样说清）。

**租户级保留期的局限（**已查证：项目未规定处置方式** → 见 [10-open-questions.md](10-open-questions.md) Q14）**：租户级配置只影响**查询可见窗口**，
不影响物理归档（分区是按月的物理结构，无法按租户切开）。完整说明见 `02-domain-model.md` §7.4。

**工程落地（第一阶段）**：在线保留期与归档保留期都**不在本模块硬编码**，
走配置项 `audit.retention.online-days` / `audit.retention.archive-days`
（权威在 M04 两级配置，见 §7 与 `01-module-design.md` §4.6）。

---

## 9. Elasticsearch 的定位（§38，第二阶段）

| 阶段 | 检索能力 | 权威 |
|---|---|---|
| 第一阶段 | PostgreSQL 分区表 + 3 个索引 + 强制时间窗口；导出走流式 CSV | PostgreSQL |
| 第二阶段 | ES 作为**只读检索副本**：`detail` 全文、跨字段模糊、聚合分析、超长窗口 | **仍是 PostgreSQL** |

**ES 永远不做写入权威**：

| 标准 | PostgreSQL | ES |
|---|---|---|
| 不丢 | ✅ 事务 + WAL | ❌ 无事务，刷新间隔内崩溃会丢 |
| 不改 | ✅ 无写以外方法 + 无 `updated_*` 列 | ❌ 文档可被更新/覆盖 |
| 不串 | ✅ `WHERE tenant_id` 强制 | ⚠️ 靠查询构造，易漏 |

把权威放在 ES 上，等于把「不丢、不改」两条标准交给一个最终一致的系统。
ES 只承担「检索」，数据由 `audit_log` 单向同步（写入后发事件 → 索引），
**索引可随时从 PostgreSQL 重建**——这是「ES 是副本」的可验证标准。

---

## 10. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D34 | 审计表的 Schema | `core`（与 M01–M04 一致） | `audit`（§36 建议，需改已应用迁移注释） |
| D35 | 分区粒度 | 按月 | 按天（3 年 1095 分区，规划开销大） |
| D36 | 是否建 `DEFAULT` 分区 | **建**（不丢 > 整齐）+ 非空告警 | 不建（忘建分区即丢记录） |
| D37 | 索引数量 | 只 3 个（写放大优先） | 按查询维度全建（写入显著变慢） |
| D38 | 是否建 `resource_id` / `trace_id` / `high_risk` 索引 | 不建，量级上来再补部分索引 | 一开始就建 |
| D39 | 敏感值约束是否下到库层 | 下（`ck_audit_log_detail_no_secret`） | 仅应用层（上游漏了就漏了） |
| D40 | 敏感值正则是否锚定键值形态 | 锚定（避免误伤「重置了用户密码」） | 裸关键词（detail 退化成 `***`） |
| D41 | `occurred_at <= created_at` 是否允许时钟偏差 | **✅ 已拍板（O-11/Q9）：库层 24 小时**，5 分钟降级为应用层改写 + WARN（`V510`） | 严格 `<=`（时钟快的节点全部写入失败） |
| D42 | `audit_log` 是否带 `updated_*` | **不带**（不可变表带更新字段自相矛盾） | 带（为「与其它表一致」，否决） |
| D43 | `tenant_id` 是否建外键 | **不建**（审计必须独立于被审计对象生命周期） | 建（删租户时审计会随 CASCADE 消失，或租户删不掉） |
| D44 | 归档批次是否允许同分区并发 | 不允许（部分唯一索引强制） | 允许（导出文件互相覆盖） |
| D45 | 归档失败是否自动重试 | 不自动重试，保留 `FAILED` + 原因 | 自动重试（重复失败 + 半成品文件） |
| D46 | Detached 表的可回滚窗口 | 30 天 | 0 天（detach 后立刻 drop） |
| D47 | 保留期数字 | Hot 180 天 / Archive 1095 天（**已查证：项目未规定**，为建议值 → [10-open-questions.md](10-open-questions.md) Q1） | 沿用 §60 日志的 7/30/180（审计太短） |
| D48 | 是否第一阶段引入 ES | 不引入（PG 唯一权威） | 引入（多一个一致性问题） |
| D49 | 分区预建失败是否阻断启动 | 不阻断（否则忘建分区变成服务起不来） | 阻断 |
| D50 | 归档导出目标 | 第一阶段本地/挂载路径（`file://`） | 等 M19 交付再做（保留期无法落地） |
