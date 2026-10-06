-- Nexora_TestCase 协作痕迹与关联
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §6
--
-- 四张表都是「按用例挂载」的从属数据：
--   test_case_tag         用例 ↔ M06 项目标签（中间表）
--   test_case_link        用例的**外部链接**（URL），不是需求/任务关联
--   test_case_attachment  附件元数据（本阶段只登记，不做文件上传）
--   test_case_change_log  变更记录（只追加、不可变）


-- ────────────────────────────────────────────────────────────
-- 1. 用例 ↔ 项目标签（中间表，**不是独立聚合**）
-- ────────────────────────────────────────────────────────────
-- 标签**定义**在 M06 的 project.project_label，本表**只存 label_id 引用**。
-- **跨模块不建外键**：M06 删标签时本表会出现孤儿行，
-- 靠**运维巡检** + **界面降级显示** 处理（02-domain-model.md §9.3）。
-- 与 M08 的 task_label 逐字同形。
CREATE TABLE project.test_case_tag (
    tenant_id    bigint      NOT NULL,
    test_case_id bigint      NOT NULL,
    label_id     bigint      NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    created_by   varchar(64),

    -- 主键是复合的，**不是代理键**（与 M08 的 task_label 同）：
    -- 「同一用例同一个标签只能有一行」**就是这个表的主键**，
    -- 加一个 id 只会多一个需要维护的唯一约束
    CONSTRAINT pk_test_case_tag
        PRIMARY KEY (test_case_id, label_id),

    CONSTRAINT fk_test_case_tag_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id) ON DELETE CASCADE,

    CONSTRAINT ck_test_case_tag_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_test_case_tag_label_positive
        CHECK (label_id > 0)
);

-- ★ 反查「这个标签下有哪些用例」+ 孤儿行巡检都走它
CREATE INDEX idx_test_case_tag_by_label
    ON project.test_case_tag (tenant_id, label_id);

COMMENT ON TABLE project.test_case_tag IS
    '用例 ↔ M06 项目标签中间表。label_id 是跨模块引用，**不建外键**，'
    '标签被删后本表可能留孤儿行（靠巡检 + 界面降级）';


-- ────────────────────────────────────────────────────────────
-- 2. 用例的外部链接
-- ────────────────────────────────────────────────────────────
-- ⚠️ **本表的语义是「用例的外部链接」，不是「需求/Issue 关联」**：
--    需求关联 = test_case.requirement_id（单值可空外键）
--    任务关联 = test_case.task_id（单值可空外键）
--    本表 = 指向外部的 URL（脑图 / 设计稿 / 外部平台的用例页）
CREATE TABLE project.test_case_link (
    id           bigserial     PRIMARY KEY,
    tenant_id    bigint        NOT NULL,
    test_case_id bigint        NOT NULL,
    title        varchar(256)  NOT NULL,
    url          varchar(2048) NOT NULL,
    sort_order   integer       NOT NULL DEFAULT 0,
    created_at   timestamptz   NOT NULL DEFAULT now(),
    created_by   varchar(64),

    CONSTRAINT fk_test_case_link_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id) ON DELETE CASCADE,

    CONSTRAINT ck_test_case_link_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_test_case_link_title_not_blank
        CHECK (btrim(title) <> ''),

    -- ⚠️ **这条 CHECK 是安全边界，不是格式洁癖**：
    --    url 列若接受任意字符串，javascript: 与 data: 这类 scheme
    --    会被前端渲染成可点链接 → 一个存储型 XSS 的入口。
    --    只接受 http/https（**不校验可达性**——那是运行期的事）。
    --    **前端仍必须做同样的校验**（库层拒绝会变成 500，前端拒绝是 400 + 可读提示）
    CONSTRAINT ck_test_case_link_url_scheme
        CHECK (url ~ '^https?://')
);

CREATE INDEX idx_test_case_link_by_case
    ON project.test_case_link (test_case_id, sort_order);

COMMENT ON TABLE project.test_case_link IS
    '用例的外部链接（URL）。**不是需求/任务关联**——那两项是 test_case 的两个单值外键';


-- ────────────────────────────────────────────────────────────
-- 3. 附件元数据
-- ────────────────────────────────────────────────────────────
-- **本阶段只登记元数据，不做文件上传**（M19 Storage 未交付）。
-- 逐字照抄 M07 的 requirement_attachment 形状（02-domain-model.md §8）。
CREATE TABLE project.test_case_attachment (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    test_case_id  bigint       NOT NULL,
    file_name     varchar(256) NOT NULL,
    file_size     bigint       NOT NULL,
    content_type  varchar(128),
    storage_key   varchar(512),
    upload_status varchar(16)  NOT NULL DEFAULT 'PENDING',
    version       bigint       NOT NULL DEFAULT 0,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    created_by    varchar(64),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    updated_by    varchar(64),

    CONSTRAINT fk_test_case_attachment_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id) ON DELETE CASCADE,

    CONSTRAINT ck_test_case_attachment_tenant_positive
        CHECK (tenant_id > 0),

    CONSTRAINT ck_test_case_attachment_size_non_negative
        CHECK (file_size >= 0),

    CONSTRAINT ck_test_case_attachment_status
        CHECK (upload_status IN ('PENDING', 'READY', 'FAILED')),

    -- ⚠️ READY 必须有 storage_key
    --    （否则是「用户以为存在、实际打不开的附件」——一类不报错的静默故障）
    CONSTRAINT ck_test_case_attachment_ready_has_key
        CHECK (upload_status <> 'READY' OR storage_key IS NOT NULL),

    -- ⚠️ FAILED 必须没有 storage_key（失败就没产生文件）
    CONSTRAINT ck_test_case_attachment_failed_no_key
        CHECK (upload_status <> 'FAILED' OR storage_key IS NULL),

    CONSTRAINT ck_test_case_attachment_name_not_blank
        CHECK (btrim(file_name) <> ''),

    CONSTRAINT ck_test_case_attachment_version_non_negative
        CHECK (version >= 0)
);

CREATE INDEX idx_test_case_attachment_by_case
    ON project.test_case_attachment (test_case_id, created_at DESC);

COMMENT ON TABLE project.test_case_attachment IS
    '附件元数据（本阶段不上传文件，M19 Storage 未交付）。'
    'READY 必须有 storage_key、FAILED 必须没有——两条 CHECK 防「打不开的附件」';


-- ────────────────────────────────────────────────────────────
-- 4. 变更记录（只追加、不可变）
-- ────────────────────────────────────────────────────────────
-- **没有 updated_at / updated_by** —— 用表的形状强制不可变。
-- 逐字照抄 M07 的 requirement_change_log、M08 的 task_change_log。
--
-- ⚠️ change_type 的取值里有 VERSION —— 与 TestCaseVersionCreatedEvent 同源。
--    **注意一个与 O-41 相关的边界**：04-api-contract.md §10 **第一版就不提供
--    「按 changeType 筛选」参数**（列表只按时间倒序），
--    从而**不可能出现「契约说可选、实现拒绝」的错位**（M08 的 O-41 教训）。
--    变更记录的筛选需求没有被任何已交付模块验证过（M07/M08 都没实现），
--    而「加一个参数」是**向后兼容**的改动。
CREATE TABLE project.test_case_change_log (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    test_case_id bigint       NOT NULL,
    change_type  varchar(32)  NOT NULL,
    field_name   varchar(64),
    old_value    varchar(1000),
    new_value    varchar(1000),
    created_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   varchar(64),

    CONSTRAINT fk_test_case_change_log_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id) ON DELETE CASCADE,

    CONSTRAINT ck_test_case_change_log_type
        CHECK (change_type IN (
            'CREATED', 'UPDATED', 'STATUS', 'STEPS', 'LINK', 'TAG', 'VERSION'
        )),

    CONSTRAINT ck_test_case_change_log_tenant_positive
        CHECK (tenant_id > 0)
);

CREATE INDEX idx_test_case_change_log_by_case
    ON project.test_case_change_log (test_case_id, created_at DESC);

COMMENT ON TABLE project.test_case_change_log IS
    '用例变更记录（只追加、不可变）。第一版不支持按 changeType 筛选（避免 O-41 类错位）';
