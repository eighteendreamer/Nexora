-- Nexora_System 系统参数与功能开关
-- 依据：实施文档 §14（M04 System）、§30（配置与租户规则）、§57（安全）
-- 设计：docs/modules/Nexora_System/03-database-design.md §4
--
-- 两级配置：tenant_id = 0 表示**平台默认**，租户可覆盖（与 M03 内置角色模板同一约定）。
-- 平台默认值放在同一张表而不是另建平台表：同一张表 + 回落查询，
-- 比「平台表 + 租户表」两套结构更不容易写歪，也让「租户覆盖平台」的比较与回滚都在一处。

CREATE TABLE core.sys_config (
    tenant_id    bigint        NOT NULL,
    config_key   varchar(128)  NOT NULL,
    config_value varchar(4096),
    value_type   varchar(16)   NOT NULL,
    description  varchar(255),
    sensitive    boolean       NOT NULL DEFAULT false,
    editable     boolean       NOT NULL DEFAULT true,
    created_at   timestamptz   NOT NULL DEFAULT now(),
    created_by   varchar(64),
    updated_at   timestamptz   NOT NULL DEFAULT now(),
    updated_by   varchar(64),
    -- 复合主键把 tenant_id 放前导列：「取某租户的全部参数」是范围扫描；
    -- 反过来（config_key 在前）每次都要全表扫描，而配置读取是热路径
    CONSTRAINT pk_sys_config PRIMARY KEY (tenant_id, config_key),
    CONSTRAINT ck_sys_config_key_format CHECK (config_key ~ '^[a-z][a-z0-9.]{2,127}$'),
    CONSTRAINT ck_sys_config_value_type
        CHECK (value_type IN ('STRING', 'NUMBER', 'BOOLEAN', 'JSON')),
    -- 本表最重要的约束：把「敏感值不明文落库」从评审约定变成数据库会拒绝的硬约束。
    -- 应用层写错时不会静默把第三方 Key 存进库（§57）
    CONSTRAINT ck_sys_config_sensitive_not_plaintext
        CHECK (sensitive = false OR config_value IS NULL OR config_value LIKE 'vault://%')
);

COMMENT ON TABLE core.sys_config IS
    '系统参数（实施文档 §14）。tenant_id = 0 表示平台默认，租户可覆盖';
COMMENT ON COLUMN core.sys_config.config_key IS
    '点分命名空间的配置键，如 storage.upload.max-size';
COMMENT ON COLUMN core.sys_config.sensitive IS
    '敏感配置（第三方 Key / SMTP 密码）。必须走密钥管理：库中只存 vault:// 引用';
COMMENT ON COLUMN core.sys_config.editable IS
    '是否允许在管理界面修改。false 表示只能通过配置文件或环境变量注入（如数据库连接）';

CREATE TABLE core.sys_feature_flag (
    tenant_id   bigint       NOT NULL,
    flag_code   varchar(64)  NOT NULL,
    enabled     boolean      NOT NULL DEFAULT false,
    description varchar(255),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    CONSTRAINT pk_sys_feature_flag PRIMARY KEY (tenant_id, flag_code),
    CONSTRAINT ck_sys_feature_flag_code_format
        CHECK (flag_code ~ '^[a-z][a-z0-9._-]{2,63}$')
);

COMMENT ON TABLE core.sys_feature_flag IS
    '功能开关（实施文档 §14）。tenant_id = 0 为平台默认';
COMMENT ON COLUMN core.sys_feature_flag.enabled IS
    '**平台级 enabled = false 是硬关，租户级无法覆盖**——否则平台失去紧急关停能力。'
    '该语义由 FeatureFlag 领域服务实现，数据库只存状态';
