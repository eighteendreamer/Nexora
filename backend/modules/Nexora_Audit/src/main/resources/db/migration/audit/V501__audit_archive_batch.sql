-- Nexora_Audit 归档批次表
-- 依据：实施文档 §36（数据库总体分区）、§60（数据生命周期）
-- 设计：docs/modules/Nexora_Audit/03-database-design.md §4
--
-- 与 audit_log 的关系：逻辑关联 partition_name，**不建外键**
-- （audit_log 是分区表，分区名是 pg_class 的元数据，没有可作外键目标的列）。
-- 一致性由应用层保证（归档服务先建批次再 detach）。
--
-- **这是本模块唯一有 updated_* 的表**：它是流程表（有状态机），
-- 而 audit_log 是不可变记录表。这个差异是有意的。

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

    -- 失败批次不重试，必须保留失败原因供排查（自动重试只会重复失败 + 留下半成品文件）
    CONSTRAINT ck_audit_archive_batch_failure_reason
        CHECK (status <> 'FAILED' OR failure_reason IS NOT NULL),

    -- 「先校验再删」的部分语义下到库层：VERIFIED 及之后必须有校验和与行数。
    -- 完整的跳步拦截靠应用层状态机（库层约束表达不了「状态只能一步步推进」），两层互补
    CONSTRAINT ck_audit_archive_batch_verified_has_checksum
        CHECK (status IN ('PENDING', 'FAILED', 'EXPORTED')
               OR (checksum IS NOT NULL AND row_count IS NOT NULL)),

    -- DETACHED 及之后必须有导出目标：「删了但没导出目标」= 数据既不在库里也不在任何地方
    CONSTRAINT ck_audit_archive_batch_detached_has_target
        CHECK (status IN ('PENDING', 'FAILED', 'EXPORTED', 'VERIFIED') OR target_uri IS NOT NULL)
);

-- 同一分区同时只允许一个非终态批次。
-- 没有它：两个并发归档任务都导出、都校验、都 detach —— 第二次 detach 报错，
-- 但两次的导出文件可能互相覆盖（同名），而 target_uri 只有一个，
-- 事后无法判断哪个文件是有效的。用库层约束替代「靠运维不并发执行」的约定
CREATE UNIQUE INDEX uk_audit_archive_batch_active
    ON core.audit_archive_batch (partition_name)
    WHERE status NOT IN ('PURGED', 'FAILED');

CREATE INDEX idx_audit_archive_batch_status
    ON core.audit_archive_batch (status, created_at DESC);

COMMENT ON TABLE core.audit_archive_batch IS
    '审计归档批次（实施文档 §36）。**归档动作本身必须留痕**：'
    '一个能删审计的动作如果不被审计，整个不可变性就白做了';

COMMENT ON COLUMN core.audit_archive_batch.checksum IS
    '导出文件 SHA-256。必须先校验再 detach（状态机强制不跳步）——'
    '校验和比对是发现「导出文件损坏」的唯一手段，跳过它等于删了数据却不知道备份能不能用';

COMMENT ON COLUMN core.audit_archive_batch.target_uri IS
    '归档目标。第一阶段 file:///...（依赖 M19 Storage 未交付）；第二阶段 s3://...。'
    '服务端必须校验路径在 nexora.audit.archive-root 之内，否则是任意文件写入漏洞';

COMMENT ON COLUMN core.audit_archive_batch.failure_reason IS
    '失败原因。status = FAILED 时必填——失败批次不自动重试，重新创建批次，保留原因供排查';

COMMENT ON COLUMN core.audit_archive_batch.updated_at IS
    '状态推进时间。本表是本模块唯一有 updated_* 的表：它是流程表（有状态机），'
    '而 core.audit_log 是不可变记录表';
