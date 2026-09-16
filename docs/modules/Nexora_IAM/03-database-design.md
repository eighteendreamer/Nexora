# Nexora_IAM 数据库设计

> 依据：实施文档 §13（M03 核心表）、§36（数据库分区）、§56（数据隔离）、§57（安全）
> 目标库：PostgreSQL 18
> Schema：`core`（V1 已建立，覆盖 M01–M05）　状态：设计稿

---

## 1. 迁移文件与版本号段

```
Nexora_IAM/src/main/resources/db/migration/iam/
    V300__iam_core_tables.sql
```

| 号段 | 归属 |
|---|---|
| V100–V199 | `Nexora_Tenant` |
| V200–V299 | `Nexora_Organization` |
| **V300–V399** | **`Nexora_IAM`** |
| V400–V499 | `Nexora_System` |

`Nexora_App` 的 `spring.flyway.locations` 为 `classpath:db/migration`，递归扫描子目录，
模块脚本放自己的 jar 内即可被发现（M01/M02 已实测）。

---

## 2. 通用约定

| 约定 | 规则 |
|---|---|
| 主键 | 业务表用 `bigserial`（Java `long`）；`iam_permission` 用**业务编码作主键** |
| 时间 | 一律 `timestamptz`，Java `Instant` |
| 命名 | 表名单数、蛇形；索引 `idx_` / 唯一 `uk_` / 外键 `fk_` / 检查 `ck_` |
| 审计字段 | 所有表带 `created_at` / `created_by` / `updated_at` / `updated_by` |
| 隔离字段 | 租户级表带 `tenant_id`；**平台级元数据表不带**（见下） |
| 逻辑删除 | 不使用逻辑删除，用 `status` 表达停用 |
| 枚举存储 | 存字符串 + `CHECK` 约束 |
| 密码 | **只存散列**，列名 `password_hash`，禁止任何明文列 |

### 2.1 哪些表不带 `tenant_id`（关键决策）

| 表 | 带 `tenant_id` | 理由 |
|---|---|---|
| `iam_user` / `iam_role` / `iam_user_role` / `iam_role_permission` / `iam_role_menu` / `iam_role_inheritance` | 是 | 租户私有数据 |
| **`iam_permission`** | **否** | 权限点是**代码契约的一部分**，随发布更新，不由租户定义 |
| **`iam_menu`** | **否** | 菜单是平台级元数据；「角色能看见哪些菜单」才带租户 |

> 这一取舍必须评审确认：若将来允许租户自定义权限点或菜单，需要改为带 `tenant_id`，
> 那会带来「同码不同义」的治理成本，本稿刻意不做。

---

## 3. 表设计

### 3.1 `core.iam_user`

```sql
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
    CONSTRAINT ck_iam_user_username_format
        CHECK (username ~ '^[a-zA-Z][a-zA-Z0-9_.-]{3,31}$'),
    CONSTRAINT ck_iam_user_display_name_not_blank CHECK (btrim(display_name) <> ''),
    CONSTRAINT ck_iam_user_failed_attempts CHECK (failed_attempts >= 0)
);

CREATE INDEX idx_iam_user_tenant_status ON core.iam_user (tenant_id, status);

COMMENT ON TABLE  core.iam_user IS '用户账号（实施文档 §13）。账号是租户级的，可跨企业';
COMMENT ON COLUMN core.iam_user.password_hash IS
    '密码散列（BCrypt，含算法标识）。永不存明文；禁止进入日志与审计';
COMMENT ON COLUMN core.iam_user.locked_until IS
    '锁定到期时间。到期后判定时自动解除，不依赖定时任务，避免僵死状态';
```

**设计说明**

- `uk_iam_user_username` 是 `(tenant_id, username)`：不同租户可有同名账号
- `failed_attempts` + `locked_until` 支撑 §2.4 的登录失败锁定
- **无 `organization_id`**：账号跨企业，企业归属由 `iam_user_role` 的 `scope_id` 表达

### 3.2 `core.iam_role`

```sql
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
```

### 3.3 `core.iam_permission`（平台级，无 `tenant_id`）

```sql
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
    '权限编码，受控三级扩展：资源:动作 或 资源:子资源:动作，如 project:create、organization:department:manage';
COMMENT ON COLUMN core.iam_permission.high_risk IS
    '高危权限（实施文档 §15）。授予与使用均需二次确认并留审计';
```

**为什么用编码作主键**：权限点是被**引用**的对象（角色-权限、菜单-权限、代码里的注解），
用稳定编码作主键可避免「自增 id 在不同环境不一致」导致的策略错配。

### 3.4 `core.iam_menu`（平台级，无 `tenant_id`）

```sql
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
COMMENT ON COLUMN core.iam_menu.path IS '前端路由；目录类可为空';
```

**`ck_iam_menu_permission_required`**：`MENU` / `BUTTON` 必须有权限点，否则「看不见」
就无从判定。这类约束落在库上比写在业务代码里可靠。

### 3.5 `core.iam_user_role`

```sql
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
```

**为什么数据范围在分配上**：同一个 `ORG_ADMIN` 角色，A 企业的人可能只看本部门、
B 企业的人能看全企业。范围是**分配时的上下文**，不是角色自身的属性。

### 3.6 `core.iam_role_permission`

```sql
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
```

### 3.7 `core.iam_role_menu`

```sql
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
```

### 3.8 `core.iam_role_inheritance`

```sql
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
```

---

## 4. 表关系

```
core.iam_user ──┬── n core.iam_user_role ──► iam_role ──┬── n core.iam_role_permission ──► iam_permission
                │                                        ├── n core.iam_role_menu        ──► iam_menu
                │                                        └── n core.iam_role_inheritance（自关联成 DAG）
                └── （账号与 M02 的 employee.user_id 弱关联，不建外键）

core.iam_permission ── 0..n core.iam_menu（菜单挂在权限点上，可选）
```

**跨模块关联**：`iam_user.id` 会被 M02 的 `employee.user_id` 引用，但
**不建外键**（§4.2 禁止跨模块 Entity 引用）；一致性由事件（`UserCreatedEvent`）与
应用层校验保证。

---

## 5. 索引与查询场景对照

| 查询场景 | 使用索引 |
|---|---|
| 按登录名查账号（登录） | `uk_iam_user_username` |
| 账号列表按状态筛选 | `idx_iam_user_tenant_status` |
| 按编码查角色 | `uk_iam_role_code` |
| 角色列表按作用域筛选 | `idx_iam_role_tenant_scope` |
| **取用户在某作用域下的角色**（权限判定热路径） | `idx_iam_user_role_user` + `idx_iam_user_role_scope` |
| 取角色的权限点 | `uk_iam_role_permission` |
| 查某权限点被哪些角色引用（删除前校验） | `idx_iam_role_permission_permission` |
| 展开角色继承（向上/向下） | `idx_iam_role_inheritance_child` / `_parent` |
| 菜单树组装 | `idx_iam_menu_parent` |

> **权限判定是每个请求的热路径**：`idx_iam_user_role_user` 必须命中；
> 有效权限集合进 Redis 缓存（见 `02-domain-model.md` §12），不允许每次请求全量展开。

---

## 6. 数据初始化

启动时由**权限点注册器**把各模块声明的权限点与内置角色写入：

| 表 | 初始化内容 | 方式 |
|---|---|---|
| `iam_permission` | 各模块声明的权限点（幂等 upsert） | 应用启动时扫描 + upsert |
| `iam_menu` | 平台内置菜单树 | 迁移脚本或启动同步 |
| `iam_role` | 7 个内置角色（`PLATFORM_ADMIN`、`TENANT_*`、`ORG_*`），`built_in = true` | 迁移脚本 |
| `iam_role_permission` | 内置角色的默认权限点（见 `05-permission-matrix.md`） | 迁移脚本 |
| `iam_user` / `iam_user_role` | **不预置任何账号** | — |

> 与 M01/M02 的教训一致：**不要在创建时把「看起来该有的」数据全部写入**。
> 账号必须由真实流程产生；只有「代码契约的一部分」（权限点、内置角色）才预置。

---

## 7. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D19 | 权限点/菜单是否带 `tenant_id` | 不带（平台级元数据） | 带，允许租户自定义 |
| D20 | `iam_permission` 主键 | 业务编码 | 自增 id + 唯一编码 |
| D21 | 数据范围存 JSON 字符串 | 是（`data_scope_value`） | 拆独立关联表 |
| D22 | 是否用逻辑删除 | 不用，用 `status` | 加 `deleted` 位 |
| D23 | 密码散列列长 | `varchar(128)`（BCrypt 60，留升级余量） | `varchar(255)` |
| D24 | 内置角色是否预置默认权限点 | 预置 | 不预置，由管理员配 |
