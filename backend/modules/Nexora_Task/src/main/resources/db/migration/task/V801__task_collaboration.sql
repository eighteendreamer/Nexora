-- Nexora_Task 协作痕迹表（评论 + 附件 + 变更记录）
-- 依据：docs/modules/Nexora_Task/03-database-design.md §4（V801）
--
-- ⚠️ Schema 归属：project schema（同 V800，§0）。
-- ⚠️ 同 schema 不构成跨模块读表的许可（同 V800）。

-- ── 任务评论 ──────────────────────────────────────────────────────
--
-- **软删除**（deleted_at）：讨论的上下文会因删除而断裂；且审计里记了
-- task.comment.delete，物理删除会让审计指向一个不存在的 id
-- （02-domain-model.md §4.2，与 M07 的 requirement_comment 同源）。
--
-- **只支持一级回复**：parent_comment_id 只能指向「顶层评论」（parent_comment_id IS NULL 的行）。
-- 库层无法表达「父的父必须为 NULL」（CHECK 看不到另一行）→ 应用层校验；
-- 查询时用 COALESCE(parent_comment_id, id) 分组，让「顶层评论 + 它的所有回复」自然相邻。
CREATE TABLE project.task_comment (
    id                bigserial     PRIMARY KEY,
    tenant_id         bigint        NOT NULL,
    task_id           bigint        NOT NULL,
    content           varchar(4000) NOT NULL,
    parent_comment_id bigint,
    created_at        timestamptz   NOT NULL DEFAULT now(),
    created_by        varchar(64),
    deleted_at        timestamptz,
    deleted_by        varchar(64),

    CONSTRAINT fk_task_comment_task
        FOREIGN KEY (task_id) REFERENCES project.task (id) ON DELETE CASCADE,

    CONSTRAINT fk_task_comment_parent
        FOREIGN KEY (parent_comment_id) REFERENCES project.task_comment (id)
        ON DELETE CASCADE,

    CONSTRAINT ck_task_comment_content_not_blank
        CHECK (length(btrim(content)) > 0),

    CONSTRAINT ck_task_comment_deleted_consistency
        CHECK ((deleted_at IS NULL) = (deleted_by IS NULL)),

    -- 回复不能指向自己（M08 新增；M07 的 requirement_comment 没有）
    CONSTRAINT ck_task_comment_self_parent
        CHECK (parent_comment_id IS NULL OR parent_comment_id <> id)
);

CREATE INDEX idx_task_comment_task
    ON project.task_comment (tenant_id, task_id, created_at);

-- ── 任务附件 ──────────────────────────────────────────────────────
--
-- **只存元数据 + 外部对象键**，不存文件内容（M19 Storage 未交付）。
-- 形状与 M07 的 requirement_attachment **逐字相同**（02-domain-model.md §5）。
--
-- storage_key **不允许是 URL**（字符集不含 ':'）：预签名 URL 带签名，
-- 写进库就等于把访问凭据持久化（实施文档 §57）。这与 M06 的 project_doc_link.url
-- **方向相反**——因为那里的链接**是**用户提供的可点击 URL，
-- 这里的键**是**对象存储的内部标识。
CREATE TABLE project.task_attachment (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    task_id       bigint       NOT NULL,
    file_name     varchar(256) NOT NULL,
    file_size     bigint       NOT NULL,
    content_type  varchar(128),
    storage_key   varchar(512) NOT NULL,
    upload_status varchar(16)  NOT NULL DEFAULT 'PENDING',
    created_at    timestamptz  NOT NULL DEFAULT now(),
    created_by    varchar(64),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    updated_by    varchar(64),

    CONSTRAINT fk_task_attachment_task
        FOREIGN KEY (task_id) REFERENCES project.task (id) ON DELETE CASCADE,

    -- 100MB 是库层兜底（绝对上限）；实际上限由配置项
    -- nexora.task.attachment.max-size-bytes 控制（默认 20MB，更严）
    CONSTRAINT ck_task_attachment_size
        CHECK (file_size > 0 AND file_size <= 104857600),

    -- file_name 是**用户提供的**（可能恶意）：不允许路径分隔符与 '..'
    CONSTRAINT ck_task_attachment_name_no_path
        CHECK (file_name !~ '[/\\]' AND file_name !~ '\.\.'),

    CONSTRAINT ck_task_attachment_name_not_blank
        CHECK (length(btrim(file_name)) > 0),

    -- storage_key 是**后端生成的**，但仍要防「生成逻辑被改坏」：
    -- 只允许安全字符集（**不含 ':'** → 不可能是 URL）
    --
    -- ⚠️ 这里**不能**写成 {0,510}：PostgreSQL 正则引擎的重复次数上限是 255
    --    （源码 RE_DUP_MAX），超出会报
    --    「invalid regular expression: invalid repetition count(s)」——
    --    而这是一个**只在写入时**才暴露的运行时错误（建表本身成功）。
    --    用 * 表达「任意多个」，长度上界由下一条独立 CHECK 承担
    --    （M07 的 V701 用了 {0,510}，同一个缺陷；那里已应用，
    --      用 V703 先 DROP 再 ADD 补救）。
    CONSTRAINT ck_task_attachment_key_format
        CHECK (storage_key ~ '^[A-Za-z0-9][A-Za-z0-9/_.-]*$'),

    -- 长度上界：等价于原正则 ^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$
    -- 的闭区间上界（首字符 1 + 后续最多 510 = 511）。
    -- **不能只靠列类型 varchar(512)**：那会放宽到 512，与原意不符。
    CONSTRAINT ck_task_attachment_key_length
        CHECK (length(storage_key) <= 511),

    -- 正则允许了 '.'，因此 a/../b 能通过；拆成第二条 CHECK 拒绝连续的点
    -- （PostgreSQL 正则不支持 lookahead，无法在一条里表达「不含 ..」）
    CONSTRAINT ck_task_attachment_key_no_dotdot
        CHECK (storage_key !~ '\.\.'),

    CONSTRAINT ck_task_attachment_status
        CHECK (upload_status IN ('PENDING', 'READY', 'FAILED'))
);

CREATE INDEX idx_task_attachment_task
    ON project.task_attachment (tenant_id, task_id, created_at);

-- 「处理中的附件」（运维巡检：超过 24 小时仍 PENDING 的附件）
CREATE INDEX idx_task_attachment_pending
    ON project.task_attachment (tenant_id, created_at)
    WHERE upload_status = 'PENDING';

-- ── 任务变更记录 ──────────────────────────────────────────────────
--
-- **只追加、不可变**（02-domain-model.md §7.2）：仓储接口不提供 update / delete，
-- 用接口形状强制不可变（与 M05 的审计表、M07 的 requirement_change_log 同一做法）。
--
-- **没有 created_at / updated_at 标准审计字段**：本表用 changed_at 作为唯一时间戳
-- （「不可变表无 updated_*」这条例外在这里**第三次**适用）。
--
-- old_value / new_value 的内容禁令（02-domain-model.md §7.3）：
--   ✗ 任务描述正文（可能 20000 字，写进 varchar(512) 会被截断，截断后的「旧值」比没有更误导）
--   ✗ 评论正文
--   ✗ 自定义字段的值（脱敏只认键值形态，认不出「一段看起来正常的敏感信息」）
--   ✗ 附件的 storage_key
--   ✓ 状态名、task_type、优先级 code、负责人/报告人 id、截止日期、标题、标签 id、需求 id、预估工时
CREATE TABLE project.task_change_log (
    id                   bigserial   PRIMARY KEY,
    tenant_id            bigint      NOT NULL,
    task_id              bigint      NOT NULL,
    change_type          varchar(16) NOT NULL,
    field_name           varchar(64),
    old_value            varchar(512),
    new_value            varchar(512),
    operator_id          varchar(64) NOT NULL,
    operator_employee_id bigint,
    as_role              varchar(16) NOT NULL,
    changed_at           timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT fk_task_change_log_task
        FOREIGN KEY (task_id) REFERENCES project.task (id) ON DELETE CASCADE,

    CONSTRAINT ck_task_change_log_type
        CHECK (change_type IN ('FIELD', 'STATUS', 'HIERARCHY', 'LINK')),

    -- FIELD 类型必须有 field_name；其它类型必须没有（双向蕴含）
    CONSTRAINT ck_task_change_log_field
        CHECK ((change_type = 'FIELD') = (field_name IS NOT NULL)),

    -- GOVERNOR 是治理者（数据范围 ALL 的用户在项目内被视作隐式 OWNER）
    CONSTRAINT ck_task_change_log_as_role
        CHECK (as_role IN ('OWNER', 'MEMBER', 'VIEWER', 'GOVERNOR', 'SYSTEM')),

    CONSTRAINT ck_task_change_log_operator_not_blank
        CHECK (length(btrim(operator_id)) > 0)
);

-- 变更记录列表（按时间倒序，最新的在前）
CREATE INDEX idx_task_change_log_task
    ON project.task_change_log (tenant_id, task_id, changed_at DESC);
