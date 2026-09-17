-- Nexora_System 自定义字段、自定义状态、自定义标签
-- 依据：实施文档 §14（M04 System）、§30（配置与租户规则）
-- 设计：docs/modules/Nexora_System/03-database-design.md §6
--
-- 这三组都是**纯租户级**扩展：每个租户的业务字段、状态、标签各不相同。
-- M04 只提供机制，**不校验业务语义**——校验 user/department 类型的取值需要跨模块查询，
-- 会让 M04 依赖 M01–M03，模块边界彻底破裂。

CREATE TABLE core.sys_custom_field_definition (
    id            bigserial     PRIMARY KEY,
    tenant_id     bigint        NOT NULL,
    entity_type   varchar(64)   NOT NULL,
    code          varchar(64)   NOT NULL,
    label         varchar(64)   NOT NULL,
    field_type    varchar(32)   NOT NULL,
    required      boolean       NOT NULL DEFAULT false,
    default_value varchar(1024),
    options       jsonb,
    validation    jsonb,
    sort_order    int           NOT NULL DEFAULT 0,
    enabled       boolean       NOT NULL DEFAULT true,
    created_at    timestamptz   NOT NULL DEFAULT now(),
    created_by    varchar(64),
    updated_at    timestamptz   NOT NULL DEFAULT now(),
    updated_by    varchar(64),
    CONSTRAINT uk_sys_custom_field UNIQUE (tenant_id, entity_type, code),
    -- 12 种字段类型（实施文档 §14）。用 CHECK 而非枚举表：
    -- 类型集合是代码契约的一部分，新增类型必然伴随代码改动
    CONSTRAINT ck_sys_custom_field_type CHECK (field_type IN (
        'string', 'text', 'number', 'decimal', 'boolean', 'date', 'datetime',
        'select', 'multi_select', 'user', 'department', 'project', 'server')),
    CONSTRAINT ck_sys_custom_field_code_format CHECK (code ~ '^[a-z][a-z0-9_]{1,63}$')
);

CREATE INDEX idx_sys_custom_field_entity
    ON core.sys_custom_field_definition (tenant_id, entity_type, sort_order);

COMMENT ON TABLE core.sys_custom_field_definition IS
    '自定义字段定义（实施文档 §14）。只提供机制，不校验业务语义';
COMMENT ON COLUMN core.sys_custom_field_definition.entity_type IS
    '挂载的业务对象类型（如 project / server），由业务模块约定。'
    'M04 不感知哪个模块在用——那需要了解所有业务模型';

CREATE TABLE core.sys_custom_field_value (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    entity_type varchar(64)  NOT NULL,
    entity_id   bigint       NOT NULL,
    field_id    bigint       NOT NULL,
    field_value varchar(4096),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    -- ON DELETE CASCADE 是刻意的：删字段定义会连带删掉所有取值。
    -- 这是「删定义丢数据」的真实风险，因此删除必须二次确认，
    -- 并由 CustomFieldDefinitionChangedEvent 让 M05 留痕、界面提示影响行数
    CONSTRAINT fk_sys_custom_field_value_def
        FOREIGN KEY (field_id) REFERENCES core.sys_custom_field_definition (id)
        ON DELETE CASCADE,
    CONSTRAINT uk_sys_custom_field_value UNIQUE (entity_type, entity_id, field_id)
);

CREATE INDEX idx_sys_custom_field_value_entity
    ON core.sys_custom_field_value (tenant_id, entity_type, entity_id);

COMMENT ON TABLE core.sys_custom_field_value IS
    '自定义字段取值。值统一字符串存储，按 field_type 解析';

CREATE TABLE core.sys_custom_status (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    entity_type varchar(64)  NOT NULL,
    code        varchar(64)  NOT NULL,
    label       varchar(64)  NOT NULL,
    color       varchar(16),
    is_initial  boolean      NOT NULL DEFAULT false,
    is_final    boolean      NOT NULL DEFAULT false,
    sort_order  int          NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    CONSTRAINT uk_sys_custom_status UNIQUE (tenant_id, entity_type, code)
);

COMMENT ON TABLE core.sys_custom_status IS
    '自定义状态（实施文档 §14）。第一阶段只存定义，不做流转引擎（决策 D17）——'
    '流转引擎需要每个业务对象自己的合法性规则，放进通用模块会变成业务逻辑的垃圾场';

CREATE TABLE core.sys_custom_tag (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    entity_type varchar(64)  NOT NULL,
    code        varchar(64)  NOT NULL,
    label       varchar(64)  NOT NULL,
    color       varchar(16),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    CONSTRAINT uk_sys_custom_tag UNIQUE (tenant_id, entity_type, code)
);

COMMENT ON TABLE core.sys_custom_tag IS '自定义标签（实施文档 §14）';
