-- Nexora_Organization 核心表
-- 依据：实施文档 §12（核心表）、§36（数据库分区）、§56（数据隔离）
-- 设计：docs/modules/Nexora_Organization/03-database-design.md
--
-- 版本号段约定：每个模块占用 100 个版本号，Organization 模块使用 V200–V299，
-- 避免多模块并行开发时版本号冲突。
--
-- 双层隔离：本模块所有表必须同时带 tenant_id 与 organization_id。
-- 例外是 organization 表自身——它就是企业定义，只带 tenant_id。
-- 只做 tenant_id 隔离会让同一租户下 A 企业的部门出现在 B 企业的部门树里，
-- 而这类越权不会报错，只会静默串数据。

CREATE TABLE core.organization (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    code         varchar(32)  NOT NULL,
    name         varchar(64)  NOT NULL,
    short_name   varchar(64),
    logo_url     varchar(512),
    industry     varchar(64),
    scale        varchar(32),
    status       varchar(16)  NOT NULL,
    version      bigint       NOT NULL DEFAULT 0,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   varchar(64),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    updated_by   varchar(64),
    CONSTRAINT uk_organization_code UNIQUE (tenant_id, code),
    CONSTRAINT ck_organization_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_organization_code_format CHECK (code ~ '^[a-z][a-z0-9-]{1,31}$'),
    CONSTRAINT ck_organization_name_not_blank CHECK (btrim(name) <> '')
);

CREATE INDEX idx_organization_tenant_status ON core.organization (tenant_id, status);

COMMENT ON TABLE  core.organization IS
    '企业（实施文档 §12）。一个租户可有多个企业，创建租户时自动建同名企业';
COMMENT ON COLUMN core.organization.logo_url IS
    'Logo 对象地址；文件本体由 M19 Storage 承载，本表只存引用';


CREATE TABLE core.department (
    id                 bigserial    PRIMARY KEY,
    tenant_id          bigint       NOT NULL,
    organization_id    bigint       NOT NULL,
    parent_id          bigint,
    path               varchar(512) NOT NULL,
    level              int          NOT NULL,
    code               varchar(32)  NOT NULL,
    name               varchar(64)  NOT NULL,
    leader_employee_id bigint,
    sort_order         int          NOT NULL DEFAULT 0,
    status             varchar(16)  NOT NULL,
    version            bigint       NOT NULL DEFAULT 0,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    created_by         varchar(64),
    updated_at         timestamptz  NOT NULL DEFAULT now(),
    updated_by         varchar(64),
    CONSTRAINT fk_department_organization
        FOREIGN KEY (organization_id) REFERENCES core.organization (id) ON DELETE CASCADE,
    CONSTRAINT fk_department_parent
        FOREIGN KEY (parent_id) REFERENCES core.department (id),
    CONSTRAINT uk_department_code UNIQUE (tenant_id, organization_id, code),
    CONSTRAINT ck_department_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_department_level CHECK (level >= 1),
    CONSTRAINT ck_department_path_format CHECK (path ~ '^/(\d+/)+$'),
    CONSTRAINT ck_department_name_not_blank CHECK (btrim(name) <> '')
);

CREATE INDEX idx_department_tree ON core.department (tenant_id, organization_id, parent_id);
CREATE INDEX idx_department_path ON core.department (tenant_id, organization_id, path);
CREATE INDEX idx_department_leader ON core.department (tenant_id, leader_employee_id)
    WHERE leader_employee_id IS NOT NULL;

COMMENT ON TABLE  core.department IS '部门树（实施文档 §12）';
COMMENT ON COLUMN core.department.path IS
    '物化路径，形如 /1/5/12/。使「查子树」变成一次前缀匹配，避免每次递归。'
    '与 parent_id 必须强一致，不一致会导致查子树静默少数据';
COMMENT ON COLUMN core.department.parent_id IS
    '上级部门；根部门为空。刻意不加 ON DELETE CASCADE——删除部门需业务层显式处理子树';


CREATE TABLE core.team (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    organization_id bigint       NOT NULL,
    code            varchar(32)  NOT NULL,
    name            varchar(64)  NOT NULL,
    description     varchar(512),
    status          varchar(16)  NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    created_by      varchar(64),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    updated_by      varchar(64),
    CONSTRAINT fk_team_organization
        FOREIGN KEY (organization_id) REFERENCES core.organization (id) ON DELETE CASCADE,
    CONSTRAINT uk_team_code UNIQUE (tenant_id, organization_id, code),
    CONSTRAINT ck_team_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_team_name_not_blank CHECK (btrim(name) <> '')
);

COMMENT ON TABLE core.team IS '团队（实施文档 §12）。扁平结构，不构成树';


CREATE TABLE core.position (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    organization_id bigint       NOT NULL,
    code            varchar(32)  NOT NULL,
    name            varchar(64)  NOT NULL,
    level           int,
    description     varchar(512),
    status          varchar(16)  NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    created_by      varchar(64),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    updated_by      varchar(64),
    CONSTRAINT fk_position_organization
        FOREIGN KEY (organization_id) REFERENCES core.organization (id) ON DELETE CASCADE,
    CONSTRAINT uk_position_code UNIQUE (tenant_id, organization_id, code),
    CONSTRAINT ck_position_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_position_name_not_blank CHECK (btrim(name) <> '')
);

COMMENT ON TABLE core.position IS
    '岗位（实施文档 §12）。岗位是 HR 概念，与 M03 IAM 的权限角色是两回事，不建立强制映射';


CREATE TABLE core.employee (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    organization_id bigint       NOT NULL,
    user_id         varchar(64),
    employee_no     varchar(32)  NOT NULL,
    name            varchar(32)  NOT NULL,
    email           varchar(128),
    phone           varchar(32),
    position_id     bigint,
    status          varchar(16)  NOT NULL,
    hired_at        date,
    resigned_at     date,
    version         bigint       NOT NULL DEFAULT 0,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    created_by      varchar(64),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    updated_by      varchar(64),
    CONSTRAINT fk_employee_organization
        FOREIGN KEY (organization_id) REFERENCES core.organization (id) ON DELETE CASCADE,
    CONSTRAINT fk_employee_position
        FOREIGN KEY (position_id) REFERENCES core.position (id),
    CONSTRAINT uk_employee_no UNIQUE (tenant_id, employee_no),
    CONSTRAINT ck_employee_status
        CHECK (status IN ('PENDING', 'ACTIVE', 'RESIGNED', 'DISABLED')),
    CONSTRAINT ck_employee_resigned_at
        CHECK ((status = 'RESIGNED') = (resigned_at IS NOT NULL)),
    CONSTRAINT ck_employee_name_not_blank CHECK (btrim(name) <> '')
);

CREATE INDEX idx_employee_org_status ON core.employee (tenant_id, organization_id, status);
CREATE INDEX idx_employee_user ON core.employee (tenant_id, user_id)
    WHERE user_id IS NOT NULL;
CREATE INDEX idx_employee_email ON core.employee (tenant_id, email)
    WHERE email IS NOT NULL;

COMMENT ON TABLE  core.employee IS '员工档案（实施文档 §12）';
COMMENT ON COLUMN core.employee.user_id IS
    '关联的账号标识，来自 Nexora_IAM。可为空——档案可先于账号存在（邀请流程）。'
    '仅存标识，不建跨模块外键（§4.2）';
COMMENT ON COLUMN core.employee.employee_no IS
    '工号，租户内唯一。离职后不可复用，保证历史可追溯';


CREATE TABLE core.employee_department (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    organization_id bigint       NOT NULL,
    employee_id     bigint       NOT NULL,
    department_id   bigint       NOT NULL,
    is_primary      boolean      NOT NULL DEFAULT false,
    joined_at       date,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    created_by      varchar(64),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    updated_by      varchar(64),
    CONSTRAINT fk_emp_dept_employee
        FOREIGN KEY (employee_id) REFERENCES core.employee (id) ON DELETE CASCADE,
    CONSTRAINT fk_emp_dept_department
        FOREIGN KEY (department_id) REFERENCES core.department (id) ON DELETE CASCADE,
    CONSTRAINT uk_emp_dept UNIQUE (tenant_id, employee_id, department_id)
);

CREATE UNIQUE INDEX uk_emp_dept_primary ON core.employee_department (tenant_id, employee_id)
    WHERE is_primary;

COMMENT ON TABLE core.employee_department IS '员工-部门关系（实施文档 §12）。一人可属多部门';


CREATE TABLE core.employee_team (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    organization_id bigint       NOT NULL,
    employee_id     bigint       NOT NULL,
    team_id         bigint       NOT NULL,
    team_role       varchar(64),
    joined_at       date,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    created_by      varchar(64),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    updated_by      varchar(64),
    CONSTRAINT fk_emp_team_employee
        FOREIGN KEY (employee_id) REFERENCES core.employee (id) ON DELETE CASCADE,
    CONSTRAINT fk_emp_team_team
        FOREIGN KEY (team_id) REFERENCES core.team (id) ON DELETE CASCADE,
    CONSTRAINT uk_emp_team UNIQUE (tenant_id, employee_id, team_id)
);

COMMENT ON TABLE core.employee_team IS '员工-团队关系（实施文档 §12）';
COMMENT ON COLUMN core.employee_team.team_role IS
    '团队内角色描述，自由文本。不是权限角色，权限仍归 M03 IAM';


CREATE TABLE core.organization_invitation (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    organization_id bigint       NOT NULL,
    employee_id     bigint,
    email           varchar(128) NOT NULL,
    token           varchar(64)  NOT NULL,
    status          varchar(16)  NOT NULL,
    expires_at      timestamptz  NOT NULL,
    accepted_at     timestamptz,
    invited_by      varchar(64)  NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    created_by      varchar(64),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    updated_by      varchar(64),
    CONSTRAINT fk_invitation_organization
        FOREIGN KEY (organization_id) REFERENCES core.organization (id) ON DELETE CASCADE,
    CONSTRAINT fk_invitation_employee
        FOREIGN KEY (employee_id) REFERENCES core.employee (id) ON DELETE SET NULL,
    CONSTRAINT uk_invitation_token UNIQUE (token),
    CONSTRAINT ck_invitation_status
        CHECK (status IN ('PENDING', 'ACCEPTED', 'EXPIRED', 'REVOKED'))
);

CREATE INDEX idx_invitation_pending ON core.organization_invitation (tenant_id, email, status)
    WHERE status = 'PENDING';

COMMENT ON TABLE  core.organization_invitation IS
    '企业邀请（§12 业务列表含「邀请加入企业」，核心表清单未列出，此处补充）';
COMMENT ON COLUMN core.organization_invitation.token IS
    '邀请令牌，全局唯一。应使用足够熵的随机值，禁止可预测的序列号';
COMMENT ON COLUMN core.organization_invitation.expires_at IS
    '过期时间。邀请必须有有效期，否则长期有效的令牌是安全隐患';
