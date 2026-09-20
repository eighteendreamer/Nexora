-- Nexora_Project 标签表 + 视图表 + 文档链接表
-- 依据：实施文档 §16（M06 业务范围）、§36（数据库总体分区）、§57（Secrets）
-- 设计：docs/modules/Nexora_Project/03-database-design.md §5
--
-- **schema 归属：project**，依据决策 D42（`V1__init_schemas.sql` 已预留 project schema）。
-- **按 D42 建议，待 O-14 确认**——若评审改回 `core`，改动仅限 schema 前缀。

CREATE TABLE project.project_label (
    id          bigserial   PRIMARY KEY,
    tenant_id   bigint      NOT NULL,
    project_id  bigint      NOT NULL,
    code        varchar(64) NOT NULL,
    name        varchar(64) NOT NULL,
    color       varchar(16),
    sort_order  int         NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT fk_project_label_project
        FOREIGN KEY (project_id) REFERENCES project.project (id) ON DELETE CASCADE,

    -- 标签在**项目内**唯一（不同项目可以各有一个 high-priority）
    CONSTRAINT uk_project_label UNIQUE (tenant_id, project_id, code),

    CONSTRAINT ck_project_label_code_format
        CHECK (code ~ '^[a-z][a-z0-9_-]{1,63}$'),

    CONSTRAINT ck_project_label_color_format
        CHECK (color IS NULL OR color ~ '^#[0-9A-Fa-f]{6}$'),

    CONSTRAINT ck_project_label_name_not_blank
        CHECK (length(btrim(name)) > 0)
);

CREATE INDEX idx_project_label_project
    ON project.project_label (tenant_id, project_id, sort_order);

COMMENT ON TABLE project.project_label IS
    '项目标签（实施文档 §16）。**项目内私有、不跨项目共享**（D29，与 Plane 的主动分歧）：'
    '「同一个标签名在不同项目里含义不同」是常态，强行共享会制造歧义';

COMMENT ON COLUMN project.project_label.color IS
    '标签颜色，只接受 #RRGGBB。**库层 CHECK 与领域值对象都只认十六进制**：'
    '设计稿提到的「预定义色名」需由前端 / 应用层先归一为十六进制再写入，'
    '否则会被库层约束拒绝（这样比「存进去但没人认」要好）';

CREATE TABLE project.project_view (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    project_id  bigint       NOT NULL,
    name        varchar(128) NOT NULL,
    layout      varchar(16)  NOT NULL,
    filter_json jsonb,
    group_by    varchar(64),
    sort_spec   varchar(256),
    shared      boolean      NOT NULL DEFAULT false,
    owner_id    varchar(64)  NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT fk_project_view_project
        FOREIGN KEY (project_id) REFERENCES project.project (id) ON DELETE CASCADE,

    CONSTRAINT ck_project_view_layout
        CHECK (layout IN ('LIST', 'BOARD', 'CALENDAR', 'TIMELINE', 'TABLE')),

    CONSTRAINT ck_project_view_name_not_blank
        CHECK (length(btrim(name)) > 0),

    CONSTRAINT ck_project_view_owner_not_blank
        CHECK (length(btrim(owner_id)) > 0),

    -- 视图名在「同项目 + 同创建者」内唯一：不同人的私有视图可以重名
    CONSTRAINT uk_project_view_name UNIQUE (tenant_id, project_id, owner_id, name)
);

CREATE INDEX idx_project_view_project
    ON project.project_view (tenant_id, project_id, shared);

COMMENT ON TABLE project.project_view IS
    '项目视图定义（实施文档 §16）。**只保存视图定义，不含业务数据**：'
    '看板 / 列表里的内容是 M08 的任务与缺陷';

COMMENT ON COLUMN project.project_view.filter_json IS
    '视图筛选条件，**保持 JSON 文本形态、后端不解析**（D30）：'
    '筛选字段来自 M08 的模型，M06 解析它就等于依赖 M08。'
    '与 M04 的 options 同一思路：只负责存储与透传，解释规则是使用方的事';

COMMENT ON COLUMN project.project_view.owner_id IS
    '创建者标识（varchar，与各模块的 created_by 同一承载方式）。'
    'shared = false 时只有他能看见（他人访问返回 404，不泄露存在性）';

CREATE TABLE project.project_doc_link (
    id          bigserial     PRIMARY KEY,
    tenant_id   bigint        NOT NULL,
    project_id  bigint        NOT NULL,
    title       varchar(128)  NOT NULL,
    url         varchar(1024) NOT NULL,
    sort_order  int           NOT NULL DEFAULT 0,
    created_at  timestamptz   NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz   NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT fk_project_doc_link_project
        FOREIGN KEY (project_id) REFERENCES project.project (id) ON DELETE CASCADE,

    -- **协议白名单**：拒绝 javascript: / data: —— 存储型 XSS 的常见入口
    CONSTRAINT ck_project_doc_link_url_scheme
        CHECK (url ~* '^https?://'),

    CONSTRAINT ck_project_doc_link_title_not_blank
        CHECK (length(btrim(title)) > 0),

    CONSTRAINT ck_project_doc_link_sort_order
        CHECK (sort_order >= 0)
);

CREATE INDEX idx_project_doc_link_project
    ON project.project_doc_link (tenant_id, project_id, sort_order);

COMMENT ON TABLE project.project_doc_link IS
    '项目文档入口（实施文档 §16）。**只存外部链接、不做文档存储**（D6）：'
    '实施文档的模块清单里没有文档 / 知识库模块，M19 Storage 也未交付';

COMMENT ON COLUMN project.project_doc_link.url IS
    '外部链接，协议白名单 http / https。**库层 CHECK 兜底**（L2）：'
    '应用层值对象已在构造时校验（L1），但库层约束对「绕过应用层的新写入路径」一视同仁'
    '——约定会被遗忘，约束不会。这是本模块唯一会输出成可点击链接的数据';
