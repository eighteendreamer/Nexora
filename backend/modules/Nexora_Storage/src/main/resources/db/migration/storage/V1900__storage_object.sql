-- Nexora_Storage　M19　对象存储的元数据表
-- 依据：docs/modules/Nexora_Storage/03-database-design.md §三
--
-- ⚠️ schema = platform（依据 V1__init_schemas.sql 的注释：
--    "通知、对象存储、计费、AI、插件（M19-M23）"）
-- ⚠️ 本脚本**只做加法**：不 DROP、不改任何已应用的迁移。
-- ⚠️ 全部 IF NOT EXISTS：本地重建库时会重跑。
--
-- ⚠️⚠️ 本 DDL 已在本机 PG 18.6 上**真插一条**验证过（5 种插入，2026-10-06）：
--    合法 PENDING 成功 / READY 缺 etag 被拒 / 跨租户前缀被拒 /
--    合法 READY 成功 / 小文件带 upload_id 被拒 → 最终行数 2。
--    另单独验过 9 条表达式（含复现 M10 的 LIKE 陷阱 'v1:AAAA' LIKE 'v%:' → false）。

CREATE TABLE IF NOT EXISTS platform.storage_object (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,

    -- 对象的键。⚠️ 形状固定，见 02-domain-model §4.1：
    --   t{tenantId}/{yyyy}/{MM}/{26 位 ULID}
    object_key      varchar(512) NOT NULL,

    -- PENDING / READY / FAILED / DELETED（02-domain-model §三）
    status          varchar(16)  NOT NULL,

    -- 预分配时客户端申报的大小，仅用于决定走单次还是分片
    declared_size   bigint,
    -- 核实后从 provider 拿到的真实大小（PENDING 时为 NULL）
    size            bigint,
    content_type    varchar(255),
    -- provider 返回的 ETag。⚠️ 含引号，分片上传带 -N 后缀
    etag            varchar(64),
    -- 仅分片上传时有值（provider 的会话 id）
    upload_id       varchar(256),

    created_by      varchar(64)  NOT NULL,
    created_at      timestamptz  NOT NULL,
    verified_at     timestamptz,
    deleted_at      timestamptz,
    -- 到期删除（00-scope D9）。NULL = 不过期
    expires_at      timestamptz,

    version         bigint       NOT NULL DEFAULT 0,

    -- ── 约定 1（M10 建立、M11 沿用）：复合外键的目标 ────────────────
    -- ⚠️ 本模块暂无子表，但**必须留着**：它是将来加子表的唯一途径
    --    （没有它，加子表时要改已应用的迁移 —— 那是禁止的）。
    CONSTRAINT uk_storage_object_tenant_id UNIQUE (tenant_id, id),

    -- 租户内键唯一（同一租户不会签发出两个相同的键）
    CONSTRAINT uk_storage_object_key UNIQUE (tenant_id, object_key),

    CONSTRAINT ck_storage_object_tenant_positive CHECK (tenant_id > 0),

    -- ⚠️ 形状：t{tenantId}/{yyyy}/{MM}/{ULID}
    --    ULID 用 Crockford Base32（**不含 I / L / O / U**）
    --    ⚠️ 用 ~ 而不是 LIKE（M10 的 V1000 用 LIKE 写错过，见 03 §二 约定 4）
    --    ⚠️ {26} 的重复次数上限是 255（PG 的 RE_DUP_MAX），26 安全
    CONSTRAINT ck_storage_object_key_shape
        CHECK (object_key ~ '^t[1-9][0-9]*/[0-9]{4}/[0-9]{2}/[0-9A-HJKMNP-TV-Z]{26}$'),

    -- ⚠️⚠️ 前缀里的租户**必须等于** tenant_id —— 这是租户隔离的**库层**保证。
    --    应用层那一条是 01-module-design D5 的第 2 条；两条都要有。
    --    ⚠️ split_part 是 immutable，**可以**用在 CHECK 里（已实测）。
    CONSTRAINT ck_storage_object_key_tenant
        CHECK (split_part(object_key, '/', 1) = 't' || tenant_id),

    CONSTRAINT ck_storage_object_status
        CHECK (status IN ('PENDING', 'READY', 'FAILED', 'DELETED')),

    -- ⚠️ 形状不变式（02-domain-model 不变式 2）：
    --    READY ⟺ 有大小 且 有 etag 且 核实过
    --    ⚠️ 写成**双向等值** —— 「READY 但没有 etag」与「有 etag 但没 READY」都不合法
    CONSTRAINT ck_storage_object_ready_shape
        CHECK ((status = 'READY')
               = (size IS NOT NULL AND size > 0
                  AND etag IS NOT NULL AND verified_at IS NOT NULL)),

    -- 形状不变式 3：DELETED ⟺ 有删除时刻
    CONSTRAINT ck_storage_object_deleted_shape
        CHECK ((status = 'DELETED') = (deleted_at IS NOT NULL)),

    -- 形状不变式 5：小文件**不得**有 upload_id
    -- ⚠️ 方向是单向的：declared_size 小 ⟹ 不能是分片（大文件可以有也可以没有）
    CONSTRAINT ck_storage_object_multipart_shape
        CHECK (declared_size IS NULL OR declared_size > 8388608 OR upload_id IS NULL),

    -- 大小上限与 provider 一致（S3 单对象 5 GiB）
    CONSTRAINT ck_storage_object_size_range
        CHECK (size IS NULL OR (size > 0 AND size <= 5368709120)),
    CONSTRAINT ck_storage_object_declared_range
        CHECK (declared_size IS NULL OR (declared_size > 0 AND declared_size <= 5368709120)),

    CONSTRAINT ck_storage_object_etag_shape
        CHECK (etag IS NULL OR etag ~ '^[A-Za-z0-9"-]{1,64}$'),

    -- 到期时刻必须在创建之后
    CONSTRAINT ck_storage_object_expires_after_created
        CHECK (expires_at IS NULL OR expires_at > created_at),

    -- 键里不允许 `..`（形状正则已排除，这里是**第二道**，防正则被改坏）
    CONSTRAINT ck_storage_object_key_no_dotdot
        CHECK (object_key !~ '\.\.')
);

COMMENT ON TABLE platform.storage_object IS
    '对象存储的元数据（M19）。⚠️ 不记「属于哪个需求/任务/用例」—— 归属归各模块的 *_attachment 表（00-scope D3）';
COMMENT ON COLUMN platform.storage_object.object_key IS
    '对象键，形状固定 t{tenantId}/{yyyy}/{MM}/{ULID}（02-domain-model §4.1）。⚠️ 不含原文件名 —— 原名在消费方的 file_name 列';
COMMENT ON COLUMN platform.storage_object.status IS
    'PENDING（已签发未核实）/ READY / FAILED / DELETED。⚠️ PENDING→READY 只能由服务端 stat() 核实驱动（01-module-design D4）';
COMMENT ON COLUMN platform.storage_object.declared_size IS
    '预分配时客户端申报的大小，仅用于决定单次/分片；**不用于校验真实性**（那是 stat() 的事）';
COMMENT ON COLUMN platform.storage_object.etag IS
    'provider 返回的 ETag，是「字节真的在」的证据之一（02-domain-model 不变式 2）';
COMMENT ON COLUMN platform.storage_object.upload_id IS
    '分片上传的会话 id；仅 declared_size > 8 MiB 时可能有值';
COMMENT ON COLUMN platform.storage_object.expires_at IS
    '到期删除（00-scope D9）。NULL = 不过期；⚠️ 到期只标记 DELETED，真删字节由独立动作做（03 §7.2）';

-- ── 索引（逐条对应一个真实查询，见 03 §五）────────────────────────
-- ① 列表：某租户的未删除对象，按时间倒序
--    ⚠️ 部分索引（约定 3）：已删除的不进索引
CREATE INDEX IF NOT EXISTS idx_storage_object_tenant_created
    ON platform.storage_object (tenant_id, created_at DESC)
    WHERE deleted_at IS NULL;

-- ② 到期清理：扫描已到期的未删除对象
--    ⚠️ 只索引有 expires_at 的行（绝大多数行是 NULL，不该进索引）
CREATE INDEX IF NOT EXISTS idx_storage_object_expiry
    ON platform.storage_object (expires_at)
    WHERE expires_at IS NOT NULL AND deleted_at IS NULL;

-- ③ 孤儿清理：签发后长期未核实的对象
--    ⚠️ 只索引 PENDING —— 它是一个**很小**的子集（正常情况下几分钟内就转 READY）
CREATE INDEX IF NOT EXISTS idx_storage_object_orphan
    ON platform.storage_object (created_at)
    WHERE status = 'PENDING';
