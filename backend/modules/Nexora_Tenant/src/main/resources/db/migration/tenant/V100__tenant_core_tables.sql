-- Nexora_Tenant 核心表
-- 依据：实施文档 §11（核心表）、§36（数据库分区）、§56（数据隔离）
-- 设计：docs/modules/Nexora_Tenant/03-database-design.md
--
-- 版本号段约定：每个模块占用 100 个版本号，Tenant 模块使用 V100–V199，
-- 避免多模块并行开发时版本号冲突。

CREATE TABLE core.tenant (
    id          bigserial    PRIMARY KEY,
    code        varchar(32)  NOT NULL,
    name        varchar(64)  NOT NULL,
    status      varchar(16)  NOT NULL,
    expired_at  timestamptz,
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    CONSTRAINT uk_tenant_code UNIQUE (code),
    CONSTRAINT ck_tenant_status CHECK (status IN ('ACTIVE', 'DISABLED', 'ARCHIVED')),
    CONSTRAINT ck_tenant_code_format CHECK (code ~ '^[a-z][a-z0-9-]{2,31}$'),
    CONSTRAINT ck_tenant_name_not_blank CHECK (btrim(name) <> '')
);

CREATE INDEX idx_tenant_status ON core.tenant (status);
CREATE INDEX idx_tenant_created_at ON core.tenant (created_at DESC);

COMMENT ON TABLE core.tenant IS '租户主表（实施文档 §11）。本表不带 tenant_id，它自身即租户的定义';
COMMENT ON COLUMN core.tenant.code IS '租户编码，全局唯一且不可变，格式 ^[a-z][a-z0-9-]{2,31}$';
COMMENT ON COLUMN core.tenant.expired_at IS '到期时间，NULL 表示不过期；与 status 正交，不自动改变状态';
COMMENT ON COLUMN core.tenant.version IS '乐观锁版本，状态流转使用';


CREATE TABLE core.tenant_member (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    user_id     varchar(64)  NOT NULL,
    member_type varchar(16)  NOT NULL,
    status      varchar(16)  NOT NULL,
    joined_at   timestamptz  NOT NULL DEFAULT now(),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    CONSTRAINT fk_tenant_member_tenant
        FOREIGN KEY (tenant_id) REFERENCES core.tenant (id) ON DELETE CASCADE,
    CONSTRAINT uk_tenant_member UNIQUE (tenant_id, user_id),
    CONSTRAINT ck_tenant_member_type CHECK (member_type IN ('OWNER', 'ADMIN', 'MEMBER')),
    CONSTRAINT ck_tenant_member_status CHECK (status IN ('ACTIVE', 'REMOVED'))
);

CREATE INDEX idx_tenant_member_user ON core.tenant_member (user_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_tenant_member_tenant_type
    ON core.tenant_member (tenant_id, member_type) WHERE status = 'ACTIVE';

COMMENT ON TABLE core.tenant_member IS '租户成员关系（实施文档 §11）';
COMMENT ON COLUMN core.tenant_member.user_id IS
    '用户标识，来自 Nexora_IAM。仅存标识，不建跨模块外键（§4.2 禁止跨模块 Entity 引用）';
COMMENT ON COLUMN core.tenant_member.status IS 'ACTIVE/REMOVED，移除为软删除以保留归属历史';


CREATE TABLE core.tenant_setting (
    id            bigserial     PRIMARY KEY,
    tenant_id     bigint        NOT NULL,
    setting_key   varchar(128)  NOT NULL,
    setting_value text,
    value_type    varchar(16)   NOT NULL,
    created_at    timestamptz   NOT NULL DEFAULT now(),
    created_by    varchar(64),
    updated_at    timestamptz   NOT NULL DEFAULT now(),
    updated_by    varchar(64),
    CONSTRAINT fk_tenant_setting_tenant
        FOREIGN KEY (tenant_id) REFERENCES core.tenant (id) ON DELETE CASCADE,
    CONSTRAINT uk_tenant_setting UNIQUE (tenant_id, setting_key),
    CONSTRAINT ck_tenant_setting_key_format
        CHECK (setting_key ~ '^[a-z][a-z0-9]*(\.[a-z][a-z0-9]*)+$'),
    CONSTRAINT ck_tenant_setting_value_type
        CHECK (value_type IN ('STRING', 'NUMBER', 'BOOLEAN', 'JSON'))
);

COMMENT ON TABLE core.tenant_setting IS
    '租户级配置（实施文档 §11）。是平台默认值之上的租户覆盖层';
COMMENT ON COLUMN core.tenant_setting.setting_value IS
    '配置值统一以文本存储，由 value_type 决定解析方式；禁止存放 Secrets（§57）';


CREATE TABLE core.tenant_feature (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    feature_key varchar(64)  NOT NULL,
    enabled     boolean      NOT NULL DEFAULT false,
    -- 刻意用 text 而非 jsonb：JDBC 写 String 到 jsonb 列会因类型不匹配失败，
    -- 常规解法是全局设置 stringtype=unspecified，但那会影响所有 String 参数的
    -- 类型推断、掩盖其它模块的真实类型错误。此处代价可接受——config 是不透明
    -- 的开关附加配置，结构合法性由消费方保证，后续确需 jsonb 查询能力时再迁移。
    config      text,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    CONSTRAINT fk_tenant_feature_tenant
        FOREIGN KEY (tenant_id) REFERENCES core.tenant (id) ON DELETE CASCADE,
    CONSTRAINT uk_tenant_feature UNIQUE (tenant_id, feature_key),
    CONSTRAINT ck_tenant_feature_key_format CHECK (feature_key ~ '^[a-z][a-z0-9-]*$')
);

COMMENT ON TABLE core.tenant_feature IS
    '租户级功能开关（实施文档 §11）。交付后替换 Nexora_Core 中基于配置文件的默认实现';
COMMENT ON COLUMN core.tenant_feature.config IS '开关附加配置，如灰度比例、限额等；可为空';
