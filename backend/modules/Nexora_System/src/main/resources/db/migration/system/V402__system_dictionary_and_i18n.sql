-- Nexora_System 字典、国际化、主题、文件配置
-- 依据：实施文档 §14（M04 System）、§30（配置与租户规则）
-- 设计：docs/modules/Nexora_System/03-database-design.md §5
--
-- 四张表都是两级配置：tenant_id = 0 表示平台内置/默认，租户可覆盖或自定义。

CREATE TABLE core.sys_dictionary_type (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    code        varchar(64)  NOT NULL,
    name        varchar(64)  NOT NULL,
    description varchar(255),
    built_in    boolean      NOT NULL DEFAULT false,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    CONSTRAINT uk_sys_dictionary_type UNIQUE (tenant_id, code),
    CONSTRAINT ck_sys_dictionary_code_format CHECK (code ~ '^[A-Z][A-Z0-9_]{1,63}$')
);

COMMENT ON TABLE core.sys_dictionary_type IS
    '字典类型（实施文档 §14）。tenant_id = 0 为平台内置，租户可自定义自己的字典';
COMMENT ON COLUMN core.sys_dictionary_type.built_in IS
    '内置字典类型不可删除（可增删自己的项），避免租户删掉平台依赖的字典';

CREATE TABLE core.sys_dictionary_item (
    id         bigserial    PRIMARY KEY,
    tenant_id  bigint       NOT NULL,
    type_id    bigint       NOT NULL,
    code       varchar(64)  NOT NULL,
    label      varchar(64)  NOT NULL,
    value      varchar(255) NOT NULL,
    sort_order int          NOT NULL DEFAULT 0,
    enabled    boolean      NOT NULL DEFAULT true,
    created_at timestamptz  NOT NULL DEFAULT now(),
    created_by varchar(64),
    updated_at timestamptz  NOT NULL DEFAULT now(),
    updated_by varchar(64),
    -- 随类型级联删除：字典项脱离类型没有意义
    CONSTRAINT fk_sys_dictionary_item_type
        FOREIGN KEY (type_id) REFERENCES core.sys_dictionary_type (id) ON DELETE CASCADE,
    CONSTRAINT uk_sys_dictionary_item UNIQUE (type_id, code)
);

CREATE INDEX idx_sys_dictionary_item_type ON core.sys_dictionary_item (type_id, sort_order);

COMMENT ON TABLE core.sys_dictionary_item IS
    '字典项。各模块的枚举展示统一走字典，避免每个模块各自硬编码下拉项';

CREATE TABLE core.sys_i18n_message (
    tenant_id  bigint        NOT NULL,
    locale     varchar(16)   NOT NULL,
    msg_key    varchar(255)  NOT NULL,
    message    varchar(1024) NOT NULL,
    created_at timestamptz   NOT NULL DEFAULT now(),
    created_by varchar(64),
    updated_at timestamptz   NOT NULL DEFAULT now(),
    updated_by varchar(64),
    CONSTRAINT pk_sys_i18n_message PRIMARY KEY (tenant_id, locale, msg_key)
);

COMMENT ON TABLE core.sys_i18n_message IS
    '国际化文案（实施文档 §14）。tenant_id = 0 为平台文案，租户可覆盖术语'
    '（如把「项目」改成「产品」）';

CREATE TABLE core.sys_theme (
    tenant_id  bigint      NOT NULL,
    theme_code varchar(64) NOT NULL,
    name       varchar(64) NOT NULL,
    variables  jsonb       NOT NULL,
    is_default boolean     NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by varchar(64),
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by varchar(64),
    CONSTRAINT pk_sys_theme PRIMARY KEY (tenant_id, theme_code),
    CONSTRAINT ck_sys_theme_variables_object CHECK (jsonb_typeof(variables) = 'object')
);

COMMENT ON TABLE core.sys_theme IS
    '主题（实施文档 §14）。只允许预定义变量（颜色 / 圆角等），不支持任意 CSS 注入';
COMMENT ON COLUMN core.sys_theme.variables IS
    '主题变量 JSON。仅允许白名单内的键，由应用层校验——任意 CSS 会带来注入风险，'
    '且会让主题变成不可控的黑盒';

CREATE TABLE core.sys_file_config (
    tenant_id    bigint        NOT NULL,
    config_key   varchar(128)  NOT NULL,
    config_value varchar(1024),
    created_at   timestamptz   NOT NULL DEFAULT now(),
    created_by   varchar(64),
    updated_at   timestamptz   NOT NULL DEFAULT now(),
    updated_by   varchar(64),
    CONSTRAINT pk_sys_file_config PRIMARY KEY (tenant_id, config_key)
);

COMMENT ON TABLE core.sys_file_config IS
    '文件配置（实施文档 §14）：上传限额、允许的扩展名、存储策略等。'
    '存储策略通常平台级，上传限额可租户级';
