-- Nexora_Audit 审计主表（按月 RANGE 分区）
-- 依据：实施文档 §15（M05 Audit）、§36（数据库总体分区）、§57（Secrets 禁止明文）
-- 设计：docs/modules/Nexora_Audit/03-database-design.md §3
--
-- 本表与 M01–M04 的**刻意差异**（评审时必须被看见，勿在某次重构里「补上」）：
--   1. **没有 updated_at / updated_by** —— 不可变表带更新字段自相矛盾（§2.1）。
--      补上它等于在表结构层面承认「审计可以被更新」，与「不可改」这一核心标准直接冲突。
--   2. **没有 created_by** —— 「谁做的」已经在 operator_id 列，再存一份是冗余。
--   3. 主键是 (id, occurred_at) —— PostgreSQL 要求分区表的唯一约束必须包含全部分区键。
--   4. **不建任何外键** —— 审计必须在被审计对象消失后仍然存在（§5.1）：
--      ON DELETE CASCADE 会让审计随租户消失，ON DELETE RESTRICT 会让租户删不掉。
--
-- **只增不改**：本表没有任何 UPDATE / DELETE 的代码路径（仓储只有 append）。
-- 清理只能通过归档（DETACH PARTITION），不是行级 DELETE。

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

    -- 分区表硬要求：唯一约束必须包含分区键
    CONSTRAINT pk_audit_log PRIMARY KEY (id, occurred_at),

    -- action 形态：模块.实体.动作（至少两段）。应用层非法时归一为 unknown.invalid，
    -- 库层再兜一次，避免某条新写入路径绕过值对象校验
    CONSTRAINT ck_audit_log_action_format
        CHECK (action = 'unknown.invalid'
               OR action ~ '^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*){1,4}$'),

    CONSTRAINT ck_audit_log_result
        CHECK (result IN ('SUCCEEDED', 'FAILED', 'DENIED')),

    CONSTRAINT ck_audit_log_actor_type
        CHECK (actor_type IN ('USER', 'SYSTEM', 'AGENT', 'ANONYMOUS')),

    -- USER / AGENT 必须有操作人；SYSTEM（启动初始化器、定时任务）与 ANONYMOUS（登录失败）
    -- 允许为空——**不编造操作人**
    CONSTRAINT ck_audit_log_operator_required
        CHECK (operator_id IS NOT NULL OR actor_type IN ('ANONYMOUS', 'SYSTEM')),

    CONSTRAINT ck_audit_log_tenant_not_negative
        CHECK (tenant_id >= 0),

    -- 时间一致性：occurred_at 来自应用节点时钟，created_at 来自数据库 now()，
    -- 两者是**不同机器的时钟**。若写成 occurred_at <= created_at，时钟快几秒的节点会全部写入失败
    -- ——一个不影响正确性的时钟偏差，变成了审计整体不可用
    CONSTRAINT ck_audit_log_time_order
        CHECK (occurred_at <= created_at + interval '5 minutes'),

    -- **本表最重要的约束**：detail 不得包含键值形态的敏感值（§57）。
    -- 与 M04 的 ck_sys_config_sensitive_not_plaintext 同一思路：
    -- 把「禁止明文」从评审约定变成**数据库会拒绝**的硬约束。
    -- 刻意锚定「键值形态」而非裸关键词：'重置了用户密码' 不命中（避免大面积误伤，
    -- 过度脱敏会让 detail 退化成 ***，记录仍在但信息量为零）。
    -- 命中说明应用层（L1 脱敏）漏网 → 插入失败 → 降级日志 + 告警
    CONSTRAINT ck_audit_log_detail_no_secret
        CHECK (detail IS NULL
               OR detail !~* '\m(password|passwd|pwd|secret|token|api[_-]?key|apikey|credential)\s*[:=]\s*\S+'),

    CONSTRAINT ck_audit_log_user_agent_length
        CHECK (user_agent IS NULL OR length(user_agent) <= 512)
)
PARTITION BY RANGE (occurred_at);

-- 初始分区：建表当月与后续两个月（迁移执行时点由运维确认）。
-- 真正的兜底是下面的 DEFAULT 分区与启动时的幂等预建（AuditPartitionMaintainer）：
-- 即使这几个硬编码月份已过期，也**不会丢数据**。
CREATE TABLE core.audit_log_2026_09 PARTITION OF core.audit_log
    FOR VALUES FROM ('2026-09-01 00:00:00+00') TO ('2026-10-01 00:00:00+00');

CREATE TABLE core.audit_log_2026_10 PARTITION OF core.audit_log
    FOR VALUES FROM ('2026-10-01 00:00:00+00') TO ('2026-11-01 00:00:00+00');

CREATE TABLE core.audit_log_2026_11 PARTITION OF core.audit_log
    FOR VALUES FROM ('2026-11-01 00:00:00+00') TO ('2026-12-01 00:00:00+00');

-- DEFAULT 分区：忘记预建分区时数据仍能落库（**不丢 > 整齐**）。
-- 相比「找不到分区直接报错 → 降级日志 → 丢记录」，这个取舍方向正确。
-- 代价：它有数据说明运维失误，必须**非空即告警**并搬运，否则会无限增长且无法归档。
CREATE TABLE core.audit_log_default PARTITION OF core.audit_log DEFAULT;

-- 只建 3 个索引（**刻意的**）：审计表「写入是常态、查询是例外」，
-- 每个索引都是写放大。这与 M01–M04 的表相反（那里查询多、写入少，索引可以多）。
-- 父表上建索引会自动应用到所有现有与未来的分区（PostgreSQL 11+）。
CREATE INDEX idx_audit_log_tenant_time
    ON core.audit_log (tenant_id, occurred_at DESC);

CREATE INDEX idx_audit_log_operator_time
    ON core.audit_log (tenant_id, operator_id, occurred_at DESC);

CREATE INDEX idx_audit_log_action_time
    ON core.audit_log (tenant_id, action, occurred_at DESC);

COMMENT ON TABLE core.audit_log IS
    '审计记录（实施文档 §15）。只增不改：无 updated_at、无 DELETE 接口、仓储无写以外方法。'
    '按月 RANGE 分区，归档通过 DETACH PARTITION 而非行删除';

COMMENT ON COLUMN core.audit_log.occurred_at IS
    '事件发生时间（来自 AuditEvent.occurredAt），分区键与检索排序键。'
    '与 created_at 刻意分开：跨进程/降级场景下两者可能相差数秒到数分钟，'
    '合并会导致与业务日志对齐时时间戳错位（表现为「审计里没有这条记录」）';

COMMENT ON COLUMN core.audit_log.created_at IS
    '落库时间（数据库 now() = 当前事务开始时间）。与 occurred_at 分开，用于识别写入延迟';

COMMENT ON COLUMN core.audit_log.tenant_id IS
    '租户标识。0 = 平台级（平台管理员操作，或租户上下文无法解析的登录失败/权限拒绝）。'
    '读取隔离靠服务端上下文，接口不接受客户端传 tenantId';

COMMENT ON COLUMN core.audit_log.actor_type IS
    '操作主体类型：USER（人）/ SYSTEM（系统内部，如启动初始化器）/ '
    'AGENT（Agent 通道，实施文档 §40）/ ANONYMOUS（未登录，如登录失败）';

COMMENT ON COLUMN core.audit_log.operator_id IS
    '操作人标识。ANONYMOUS 与 SYSTEM 允许为空——不编造操作人。'
    '现有 CommandSupport.audit 硬编码传 null，由本模块从运行期上下文补全';

COMMENT ON COLUMN core.audit_log.result IS
    '结果三态：SUCCEEDED / FAILED / DENIED。'
    'DENIED 只来自 PermissionDeniedEvent 订阅——拒绝发生在拦截器，没有命令服务调用点';

COMMENT ON COLUMN core.audit_log.detail IS
    '说明文本，已脱敏 + 已截断（≤2000）。'
    '约束 ck_audit_log_detail_no_secret 在库层兜底禁止键值形态的敏感值（§57）';

COMMENT ON COLUMN core.audit_log.redacted IS
    '是否发生过敏感值替换。该列的比例是安全指标：'
    '比例上升说明有上游模块在往审计里塞敏感值，应去修上游而不是放宽脱敏规则';

COMMENT ON COLUMN core.audit_log.client_ip IS
    '客户端 IP。为空表示**非 HTTP 触发**（定时任务、Agent 回调、事件订阅者），这是正常情况。'
    '来源：可信代理白名单内的 X-Forwarded-For，否则用 RemoteAddr'
    '——直接信任 XFF 等于让客户端伪造来源 IP，而伪造的 IP 会进审计';

COMMENT ON COLUMN core.audit_log.trace_id IS
    '链路标识（TraceContext）。用于与业务日志关联核对——'
    '审计与业务事务独立提交，traceId 是事后对齐两者的唯一线索';
