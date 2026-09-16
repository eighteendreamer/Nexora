-- Nexora_IAM 核心表
-- 依据：实施文档 §13（M03 IAM）、§36（数据库分区）、§56（数据隔离）、§57（安全）
-- 设计：docs/modules/Nexora_IAM/03-database-design.md
--
-- 版本号段约定：每个模块占用 100 个版本号，IAM 模块使用 V300–V399。
--
-- 隔离约定（与 M01/M02 的差异）：
--   租户级数据表（user / role / user_role / role_permission / role_menu / role_inheritance）带 tenant_id；
--   平台级元数据表（permission / menu）刻意不带 —— 它们是代码契约的一部分，随发布更新，租户不可改写。

CREATE TABLE core.iam_user (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    username        varchar(32)  NOT NULL,
    display_name    varchar(32)  NOT NULL,
    password_hash   varchar(128) NOT NULL,
    email           varchar(128),
    phone           varchar(32),
    status          varchar(16)  NOT NULL,
    failed_attempts int          NOT NULL DEFAULT 0,
    locked_until    timestamptz,
    last_login_at   timestamptz,
    version         bigint       NOT NULL DEFAULT 0,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    created_by      varchar(64),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    updated_by      varchar(64),
    CONSTRAINT uk_iam_user_username UNIQUE (tenant_id, username),
    CONSTRAINT ck_iam_user_status CHECK (status IN ('ACTIVE', 'DISABLED', 'LOCKED')),
    CONSTRAINT ck_iam_user_username_format CHECK (username ~ '^[a-zA-Z][a-zA-Z0-9_.-]{3,31}$'),
    CONSTRAINT ck_iam_user_display_name_not_blank CHECK (btrim(display_name) <> ''),
    CONSTRAINT ck_iam_user_failed_attempts CHECK (failed_attempts >= 0)
);

CREATE INDEX idx_iam_user_tenant_status ON core.iam_user (tenant_id, status);

COMMENT ON TABLE  core.iam_user IS '用户账号（实施文档 §13）。账号是租户级的，可跨企业';
COMMENT ON COLUMN core.iam_user.password_hash IS
    '密码散列（BCrypt，含算法标识）。永不存明文；禁止进入日志与审计';
COMMENT ON COLUMN core.iam_user.locked_until IS
    '锁定到期时间。到期后判定时自动解除，不依赖定时任务，避免僵死状态';

CREATE TABLE core.iam_role (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    code        varchar(32)  NOT NULL,
    name        varchar(32)  NOT NULL,
    scope       varchar(16)  NOT NULL,
    description varchar(512),
    built_in    boolean      NOT NULL DEFAULT false,
    status      varchar(16)  NOT NULL,
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    CONSTRAINT uk_iam_role_code UNIQUE (tenant_id, code),
    CONSTRAINT ck_iam_role_scope CHECK (scope IN ('PLATFORM', 'TENANT', 'ORGANIZATION')),
    CONSTRAINT ck_iam_role_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_iam_role_code_format CHECK (code ~ '^[A-Z][A-Z0-9_]{1,31}$'),
    CONSTRAINT ck_iam_role_name_not_blank CHECK (btrim(name) <> '')
);

CREATE INDEX idx_iam_role_tenant_scope ON core.iam_role (tenant_id, scope, status);

COMMENT ON TABLE  core.iam_role IS '角色（实施文档 §13）。三级作用域：平台 / 租户 / 企业';
COMMENT ON COLUMN core.iam_role.built_in IS
    '内置角色：不可删除、不可改编码与作用域，但权限点可被裁剪';
COMMENT ON COLUMN core.iam_role.tenant_id IS
    '平台级角色（PLATFORM_ADMIN）使用 0 表示平台保留，不归属任何租户';

CREATE TABLE core.iam_permission (
    code        varchar(96)  PRIMARY KEY,
    resource    varchar(64)  NOT NULL,
    action      varchar(64)  NOT NULL,
    description varchar(255) NOT NULL,
    high_risk   boolean      NOT NULL DEFAULT false,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_iam_permission_code_format
        CHECK (code ~ '^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$')
);

CREATE INDEX idx_iam_permission_resource ON core.iam_permission (resource);

COMMENT ON TABLE  core.iam_permission IS
    '权限点注册表（实施文档 §13）。平台级元数据，由各业务模块声明、随发布更新，租户不可改写';
COMMENT ON COLUMN core.iam_permission.code IS
    '权限编码，受控三级扩展：资源:动作 或 资源:子资源:动作，如 project:create';
COMMENT ON COLUMN core.iam_permission.high_risk IS
    '高危权限（实施文档 §15）。授予与使用均需二次确认并留审计';

CREATE TABLE core.iam_menu (
    id              bigserial    PRIMARY KEY,
    parent_id       bigint,
    code            varchar(96)  NOT NULL,
    name            varchar(64)  NOT NULL,
    type            varchar(16)  NOT NULL,
    path            varchar(255),
    permission_code varchar(96),
    sort_order      int          NOT NULL DEFAULT 0,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT fk_iam_menu_parent
        FOREIGN KEY (parent_id) REFERENCES core.iam_menu (id),
    CONSTRAINT uk_iam_menu_code UNIQUE (code),
    CONSTRAINT ck_iam_menu_type CHECK (type IN ('DIRECTORY', 'MENU', 'BUTTON')),
    CONSTRAINT ck_iam_menu_permission_required
        CHECK (type = 'DIRECTORY' OR permission_code IS NOT NULL)
);

CREATE INDEX idx_iam_menu_parent ON core.iam_menu (parent_id);
CREATE INDEX idx_iam_menu_permission ON core.iam_menu (permission_code);

COMMENT ON TABLE core.iam_menu IS
    '菜单（实施文档 §13 菜单权限）。只管「谁能看见」，图标/展示配置归 M04 System';

CREATE TABLE core.iam_user_role (
    id               bigserial   PRIMARY KEY,
    tenant_id        bigint      NOT NULL,
    user_id          bigint      NOT NULL,
    role_id          bigint      NOT NULL,
    scope_type       varchar(16) NOT NULL,
    scope_id         bigint      NOT NULL,
    data_scope_type  varchar(32) NOT NULL,
    data_scope_value varchar(1024),
    granted_at       timestamptz NOT NULL DEFAULT now(),
    granted_by       varchar(64),
    created_at       timestamptz NOT NULL DEFAULT now(),
    created_by       varchar(64),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    updated_by       varchar(64),
    CONSTRAINT fk_iam_user_role_user
        FOREIGN KEY (user_id) REFERENCES core.iam_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_iam_user_role_role
        FOREIGN KEY (role_id) REFERENCES core.iam_role (id),
    CONSTRAINT uk_iam_user_role UNIQUE (tenant_id, user_id, role_id, scope_id),
    CONSTRAINT ck_iam_user_role_scope_type
        CHECK (scope_type IN ('PLATFORM', 'TENANT', 'ORGANIZATION')),
    CONSTRAINT ck_iam_user_role_data_scope
        CHECK (data_scope_type IN
            ('ALL', 'ORGANIZATION', 'DEPARTMENT_AND_SUB', 'DEPARTMENT', 'SELF', 'CUSTOM')),
    CONSTRAINT ck_iam_user_role_scope_value
        CHECK (data_scope_type NOT IN ('ORGANIZATION', 'DEPARTMENT', 'DEPARTMENT_AND_SUB')
               OR data_scope_value IS NOT NULL)
);

CREATE INDEX idx_iam_user_role_user ON core.iam_user_role (tenant_id, user_id);
CREATE INDEX idx_iam_user_role_role ON core.iam_user_role (tenant_id, role_id);
CREATE INDEX idx_iam_user_role_scope ON core.iam_user_role (tenant_id, scope_type, scope_id);

COMMENT ON TABLE  core.iam_user_role IS
    '用户-角色分配（实施文档 §13）。数据范围挂在分配上，而不是角色上';
COMMENT ON COLUMN core.iam_user_role.scope_id IS
    '作用域标识：PLATFORM=0，TENANT=tenantId，ORGANIZATION=organizationId';
COMMENT ON COLUMN core.iam_user_role.data_scope_value IS
    '数据范围参数（企业 id 列表 / 部门 id 列表），JSON 数组字符串；ALL / SELF 时为空';

CREATE TABLE core.iam_role_permission (
    id              bigserial   PRIMARY KEY,
    tenant_id       bigint      NOT NULL,
    role_id         bigint      NOT NULL,
    permission_code varchar(96) NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    created_by      varchar(64),
    CONSTRAINT fk_iam_role_permission_role
        FOREIGN KEY (role_id) REFERENCES core.iam_role (id) ON DELETE CASCADE,
    CONSTRAINT fk_iam_role_permission_permission
        FOREIGN KEY (permission_code) REFERENCES core.iam_permission (code),
    CONSTRAINT uk_iam_role_permission UNIQUE (tenant_id, role_id, permission_code)
);

CREATE INDEX idx_iam_role_permission_permission
    ON core.iam_role_permission (permission_code);

COMMENT ON TABLE core.iam_role_permission IS '角色-权限（实施文档 §13）';

CREATE TABLE core.iam_role_menu (
    id         bigserial   PRIMARY KEY,
    tenant_id  bigint      NOT NULL,
    role_id    bigint      NOT NULL,
    menu_id    bigint      NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by varchar(64),
    CONSTRAINT fk_iam_role_menu_role
        FOREIGN KEY (role_id) REFERENCES core.iam_role (id) ON DELETE CASCADE,
    CONSTRAINT fk_iam_role_menu_menu
        FOREIGN KEY (menu_id) REFERENCES core.iam_menu (id) ON DELETE CASCADE,
    CONSTRAINT uk_iam_role_menu UNIQUE (tenant_id, role_id, menu_id)
);

COMMENT ON TABLE core.iam_role_menu IS '角色-菜单可见性（实施文档 §13 菜单权限）';

CREATE TABLE core.iam_role_inheritance (
    id             bigserial   PRIMARY KEY,
    tenant_id      bigint      NOT NULL,
    child_role_id  bigint      NOT NULL,
    parent_role_id bigint      NOT NULL,
    created_at     timestamptz NOT NULL DEFAULT now(),
    created_by     varchar(64),
    CONSTRAINT fk_iam_role_inheritance_child
        FOREIGN KEY (child_role_id) REFERENCES core.iam_role (id) ON DELETE CASCADE,
    CONSTRAINT fk_iam_role_inheritance_parent
        FOREIGN KEY (parent_role_id) REFERENCES core.iam_role (id) ON DELETE CASCADE,
    CONSTRAINT uk_iam_role_inheritance UNIQUE (tenant_id, child_role_id, parent_role_id),
    CONSTRAINT ck_iam_role_inheritance_no_self CHECK (child_role_id <> parent_role_id)
);

CREATE INDEX idx_iam_role_inheritance_child ON core.iam_role_inheritance (tenant_id, child_role_id);
CREATE INDEX idx_iam_role_inheritance_parent ON core.iam_role_inheritance (tenant_id, parent_role_id);

COMMENT ON TABLE core.iam_role_inheritance IS
    '角色继承（实施文档 §13 角色继承）。构成 DAG，禁止成环';
COMMENT ON COLUMN core.iam_role_inheritance.child_role_id IS
    '子角色；继承父角色的全部权限点。间接成环（A→B→A）由领域服务 RoleInheritancePolicy 校验，'
    '数据库只能防自环（ck_iam_role_inheritance_no_self）';
