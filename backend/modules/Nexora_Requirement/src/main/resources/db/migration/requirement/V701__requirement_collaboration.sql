-- Nexora_Requirement 协作痕迹表（评论 + 附件 + 变更记录）
-- 依据：docs/modules/Nexora_Requirement/03-database-design.md §4（V701）
--
-- ⚠️ Schema 归属：按决策 D43 使用 project schema，**待 O-14 确认**
--    （依据与边界说明见 V700 的头部注释）。

-- ── 需求评论 ──────────────────────────────────────────────────────
--
-- **软删除**（deleted_at）：讨论的上下文会因删除而断裂——「@张三 这个方案我不同意」
-- 被物理删除后，后面「同意张三」的回复会变得莫名其妙；且审计里记了
-- requirement.comment.delete，物理删除会让审计指向一个不存在的 id
-- （02-domain-model.md §4.2，决策 D30）。
--
-- **只支持一级回复**：parent_comment_id 只能指向「顶层评论」（parent_comment_id IS NULL 的行）。
-- 库层无法表达「父的父必须为 NULL」（CHECK 看不到另一行）→ 应用层校验；
-- 查询时用 COALESCE(parent_comment_id, id) 分组，让「顶层评论 + 它的所有回复」自然相邻。
CREATE TABLE project.requirement_comment (
    id                bigserial     PRIMARY KEY,
    tenant_id         bigint        NOT NULL,
    requirement_id    bigint        NOT NULL,
    content           varchar(4000) NOT NULL,
    parent_comment_id bigint,
    created_at        timestamptz   NOT NULL DEFAULT now(),
    created_by        varchar(64),
    deleted_at        timestamptz,
    deleted_by        varchar(64),

    CONSTRAINT fk_requirement_comment_requirement
        FOREIGN KEY (requirement_id) REFERENCES project.requirement (id) ON DELETE CASCADE,

    -- 删除顶层评论会连带删除它的回复：软删除只改 deleted_at，不触发 CASCADE；
    -- CASCADE 只在运维直连库物理删除时生效
    CONSTRAINT fk_requirement_comment_parent
        FOREIGN KEY (parent_comment_id) REFERENCES project.requirement_comment (id)
        ON DELETE CASCADE,

    CONSTRAINT ck_requirement_comment_content_not_blank
        CHECK (length(btrim(content)) > 0),

    CONSTRAINT ck_requirement_comment_deleted_consistency
        CHECK ((deleted_at IS NULL) = (deleted_by IS NULL))
);

CREATE INDEX idx_requirement_comment_req
    ON project.requirement_comment (tenant_id, requirement_id, created_at);

-- ── 需求附件 ──────────────────────────────────────────────────────
--
-- **只存元数据 + 外部对象键**，不存文件内容（M19 Storage 未交付）。
--
-- storage_key **不允许是 URL**（字符集不含 ':'）：预签名 URL 带签名，
-- 写进库就等于把访问凭据持久化（§57）。这与 M06 的 project_doc_link.url
-- **方向相反**（那里用 CHECK 要求它是 https:// URL）——因为 M06 的链接**是**
-- 用户提供的可点击 URL，M07 的键**是**对象存储的内部标识（02-domain-model.md §5.2）。
CREATE TABLE project.requirement_attachment (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    requirement_id bigint       NOT NULL,
    file_name      varchar(256) NOT NULL,
    file_size      bigint       NOT NULL,
    content_type   varchar(128),
    storage_key    varchar(512) NOT NULL,
    upload_status  varchar(16)  NOT NULL DEFAULT 'PENDING',
    created_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     varchar(64),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    updated_by     varchar(64),

    CONSTRAINT fk_requirement_attachment_requirement
        FOREIGN KEY (requirement_id) REFERENCES project.requirement (id) ON DELETE CASCADE,

    -- 100MB 是库层兜底（绝对上限）；实际上限由配置项
    -- requirement.attachment.max-size-bytes 控制（默认 20MB，更严）
    CONSTRAINT ck_requirement_attachment_size
        CHECK (file_size > 0 AND file_size <= 104857600),

    -- file_name 是**用户提供的**（可能恶意）：不允许路径分隔符与 '..'
    CONSTRAINT ck_requirement_attachment_name_no_path
        CHECK (file_name !~ '[/\\]' AND file_name !~ '\.\.'),

    CONSTRAINT ck_requirement_attachment_name_not_blank
        CHECK (length(btrim(file_name)) > 0),

    -- storage_key 是**后端生成的**，但仍要防「生成逻辑被改坏」：
    -- 只允许安全字符集（**不含 ':'** → 不可能是 URL）
    CONSTRAINT ck_requirement_attachment_key_format
        CHECK (storage_key ~ '^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$'),

    -- 正则允许了 '.'，因此 a/../b 能通过；拆成第二条 CHECK 拒绝连续的点
    -- （PostgreSQL 正则不支持 lookahead，无法在一条里表达「不含 ..」）
    CONSTRAINT ck_requirement_attachment_key_no_dotdot
        CHECK (storage_key !~ '\.\.'),

    CONSTRAINT ck_requirement_attachment_status
        CHECK (upload_status IN ('PENDING', 'READY', 'FAILED'))
);

CREATE INDEX idx_requirement_attachment_req
    ON project.requirement_attachment (tenant_id, requirement_id, created_at);

-- 「处理中的附件」（运维巡检：超过 24 小时仍 PENDING 的附件）
CREATE INDEX idx_requirement_attachment_pending
    ON project.requirement_attachment (tenant_id, created_at)
    WHERE upload_status = 'PENDING';

-- ── 需求变更记录 ──────────────────────────────────────────────────
--
-- **只追加、不可变**（02-domain-model.md §6.2）：仓储接口不提供 update / delete，
-- 用接口形状强制不可变（与 M05 的审计表同一做法）。
--
-- **没有 created_at / updated_at 标准审计字段**：本表用 changed_at 作为唯一时间戳
-- （与 M05 的 audit_log 同理——「不可变表无 updated_*」这条例外在这里第二次适用）。
--
-- old_value / new_value 的内容禁令（01-module-design.md §4.6.2）：
--   ✗ 需求正文（可能几千字，写进 varchar(512) 会被截断，截断后的「旧值」比没有更误导）
--   ✗ 自定义字段的值（脱敏只认键值形态，认不出「一段看起来正常的敏感信息」）
--   ✓ 状态名、优先级 code、负责人员工 id、截止日期、标题
CREATE TABLE project.requirement_change_log (
    id                   bigserial   PRIMARY KEY,
    tenant_id            bigint      NOT NULL,
    requirement_id       bigint      NOT NULL,
    change_type          varchar(16) NOT NULL,
    field_name           varchar(64),
    old_value            varchar(512),
    new_value            varchar(512),
    operator_id          varchar(64) NOT NULL,
    operator_employee_id bigint,
    as_role              varchar(16) NOT NULL,
    changed_at           timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT fk_requirement_change_log_requirement
        FOREIGN KEY (requirement_id) REFERENCES project.requirement (id) ON DELETE CASCADE,

    CONSTRAINT ck_requirement_change_log_type
        CHECK (change_type IN ('FIELD', 'STATUS', 'HIERARCHY', 'LINK')),

    -- FIELD 类型必须有 field_name；其它类型必须没有（双向蕴含）
    CONSTRAINT ck_requirement_change_log_field
        CHECK ((change_type = 'FIELD') = (field_name IS NOT NULL)),

    CONSTRAINT ck_requirement_change_log_as_role
        CHECK (as_role IN ('OWNER', 'MEMBER', 'VIEWER', 'GOVERNOR', 'SYSTEM')),

    CONSTRAINT ck_requirement_change_log_operator_not_blank
        CHECK (length(btrim(operator_id)) > 0)
);

-- 变更记录列表（按时间倒序，最新的在前）
CREATE INDEX idx_requirement_change_log_req
    ON project.requirement_change_log (tenant_id, requirement_id, changed_at DESC);
