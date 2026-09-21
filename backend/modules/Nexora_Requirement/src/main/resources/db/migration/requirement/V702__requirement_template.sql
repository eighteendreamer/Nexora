-- Nexora_Requirement 需求模板表
-- 依据：docs/modules/Nexora_Requirement/03-database-design.md §5（V702）
--
-- ⚠️ Schema 归属：按决策 D43 使用 project schema，**待 O-14 确认**
--    （依据与边界说明见 V700 的头部注释）。
--
-- 模板**不存正文模板**（决策见 01-module-design.md §4.4.1）：正文骨架是内容规范，
-- 属知识库范畴，存进来会引出「占位符怎么替换」「骨架怎么版本化」等一串没有模块承接的问题。
-- 因此本表只存**默认值组合**（类型 / 优先级 / 负责人 / 截止偏移 / 自定义字段默认值）。

CREATE TABLE project.requirement_template (
    id                        bigserial    PRIMARY KEY,
    tenant_id                 bigint       NOT NULL,
    project_id                bigint,
    name                      varchar(128) NOT NULL,
    description               varchar(2000),
    default_type              varchar(16),
    default_priority          varchar(32),
    default_owner_employee_id bigint,
    default_due_offset_days   int,
    default_custom_fields     jsonb,
    enabled                   boolean      NOT NULL DEFAULT true,
    version                   bigint       NOT NULL DEFAULT 0,
    created_at                timestamptz  NOT NULL DEFAULT now(),
    created_by                varchar(64),
    updated_at                timestamptz  NOT NULL DEFAULT now(),
    updated_by                varchar(64),

    -- project_id 可空：NULL = 租户级模板（全租户可用）；非空 = 项目级模板。
    -- **不建跨模块外键到 project.project**（跨模块关联一律不建外键，§2 的约定）——
    -- 也不建模块内外键，因为 project 表属于 M06，不是本模块的表。
    CONSTRAINT ck_requirement_template_project_positive
        CHECK (project_id IS NULL OR project_id > 0),

    CONSTRAINT ck_requirement_template_name_not_blank
        CHECK (length(btrim(name)) > 0),

    CONSTRAINT ck_requirement_template_type
        CHECK (default_type IS NULL OR default_type IN ('EPIC', 'STORY', 'SUBTASK')),

    -- 截止偏移 0–365 天。用**偏移**而不是绝对日期：绝对日期会让模板「过期」
    -- （2026 年建的模板，2027 年用它创建的需求截止日期还是 2026 年），决策 D38
    CONSTRAINT ck_requirement_template_due_offset
        CHECK (default_due_offset_days IS NULL
               OR (default_due_offset_days >= 0 AND default_due_offset_days <= 365)),

    CONSTRAINT ck_requirement_template_version_non_negative
        CHECK (version >= 0)
);

-- ⚠️ **必须是两个部分唯一索引**，不能合并成一个复合唯一约束
-- （SQL 三值逻辑陷阱：NULL 不等于 NULL，复合唯一约束对租户级模板完全失效
--   —— (1, NULL, '默认模板') 可以插入任意多条，且**不报错**。决策 D37）。
--
-- 项目级模板：同项目内名字唯一（排除 NULL）
CREATE UNIQUE INDEX uk_requirement_template_project
    ON project.requirement_template (tenant_id, project_id, name)
    WHERE project_id IS NOT NULL;

-- 租户级模板：同租户内名字唯一（只含 NULL）
CREATE UNIQUE INDEX uk_requirement_template_tenant
    ON project.requirement_template (tenant_id, name)
    WHERE project_id IS NULL;

CREATE INDEX idx_requirement_template_available
    ON project.requirement_template (tenant_id, project_id, enabled);

-- 不预置平台级模板（决策 D51）：模板的默认值引用了**租户自建**的自定义字段 id，
-- 平台无法预置（会引用到不存在的字段定义）。
