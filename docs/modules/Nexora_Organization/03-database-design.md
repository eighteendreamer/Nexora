# Nexora_Organization 数据库设计

> 依据：实施文档 §12（核心表）、§36（数据库分区）、§56（数据隔离）
> 目标库：PostgreSQL 18
> Schema：`core`　状态：设计稿

---

## 1. 迁移文件与版本号段

依据 §4.1「每个模块必须自持数据库」，迁移脚本放在模块自己的资源目录：

```
Nexora_Organization/src/main/resources/db/migration/organization/
    V200__organization_core_tables.sql
```

版本号段约定（延续 `03-database-design.md` 的规则，见 Nexora_Tenant 同名文档）：

| 号段 | 归属 |
|---|---|
| V1–V99 | 平台级（`Nexora_App`） |
| V100–V199 | `Nexora_Tenant` |
| **V200–V299** | **`Nexora_Organization`** |
| V300–V399 | `Nexora_IAM` |

`Nexora_App` 的 `spring.flyway.locations` 使用 `classpath:db/migration`，
Flyway 会递归扫描子目录，因此模块脚本放自己的 jar 内即可被发现（M01 已实测验证）。

---

## 2. 通用约定

| 约定 | 规则 |
|---|---|
| 主键 | `bigserial`，对应 Java `long` |
| 时间 | 一律 `timestamptz`，Java `Instant`；仅「日期」语义的字段用 `date` |
| 命名 | 表名单数、蛇形；索引 `idx_` / 唯一 `uk_` / 外键 `fk_` / 检查 `ck_` |
| 审计字段 | 所有表带 `created_at` / `created_by` / `updated_at` / `updated_by` |
| 隔离字段 | **所有表必须同时带 `tenant_id` 与 `organization_id`**（见下） |
| 逻辑删除 | 不使用逻辑删除，用 `status` 表达停用/离职 |
| 枚举存储 | 存字符串 + `CHECK` 约束 |

### 2.1 双层隔离的落地

本模块的表需要两层隔离：`tenant_id`（租户间）与 `organization_id`（同租户内企业间）。

**例外**：`organization` 表自身不带 `organization_id`（它就是企业定义），
只带 `tenant_id`。

> 这一点必须在评审时确认：只做 `tenant_id` 隔离会让同一租户下
> A 企业的部门出现在 B 企业的部门树里，而这类越权不会报错，只会静默串数据。

---

## 3. 表设计

### 3.1 `core.organization`

```sql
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
```

**设计说明**

- 唯一约束是 `(tenant_id, code)` 而非全局 `code`：不同租户可以使用相同编码
- `logo_url` 只存引用不存文件：§57 要求文件走统一存储，数据库不承载二进制

### 3.2 `core.department`

```sql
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
```

**设计说明**

- `path` 与 `parent_id` 冗余存储，由 `DepartmentTreeService` 保证一致。
  这是**读多写少**场景下的刻意取舍：查子树是高频操作（人员选择器、权限数据范围），
  移动部门是低频操作。
- `parent_id` 不加级联删除：删部门是危险操作，必须由业务层决定子树如何处置
  （一并停用 / 迁移到上级），不能交给数据库静默级联。

### 3.3 `core.team`

```sql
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
```

### 3.4 `core.position`

```sql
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
```

### 3.5 `core.employee`

```sql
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
```

**设计说明**

- `ck_employee_resigned_at` 把「状态与离职日期必须同时存在」写进数据库约束。
  这类「两个字段必须同进同退」的规则很容易在业务代码里漏掉，落到库上是最可靠的兜底。
- `uk_employee_no` 是 `(tenant_id, employee_no)`：不同租户可有相同工号。

### 3.6 `core.employee_department`

```sql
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
```

**设计说明**

- `uk_emp_dept_primary` 是**部分唯一索引**：只对 `is_primary = true` 的行生效，
  从而在数据库层面保证「一名员工最多一个主部门」。
  这类「每组的唯一标记」用部分唯一索引表达比业务层校验可靠得多——
  并发设置主部门时业务层校验会失效，数据库约束不会。

### 3.7 `core.employee_team`

```sql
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
```

### 3.8 `core.organization_invitation`

> **本表超出 §12 列举的核心表清单**。§12 的业务列表含「邀请加入企业」，
> 但核心表清单未列出对应表。邀请是有状态、有有效期、需防重放的流程，
> 没有持久化就无法实现。此处补充该表，并在评审时确认。

```sql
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
```

---

## 4. 表关系

```
core.organization  1 ──── n  core.department        （parent_id 自关联成树）
        │                 ├── core.team
        │                 ├── core.position
        │                 └── core.employee ──┬── n core.employee_department ──► department
        │                                     └── n core.employee_team       ──► team
        └───────────── n  core.organization_invitation ──► employee（可空）
```

所有子表通过 `ON DELETE CASCADE` 关联 `organization`。
**但业务上不提供删除企业**——停用是终态操作，级联仅作为数据清理的兜底。

---

## 5. 索引与查询场景对照

| 查询场景 | 使用索引 |
|---|---|
| 按编码查企业 | `uk_organization_code` |
| 企业列表按状态筛选 | `idx_organization_tenant_status` |
| 查某部门的直接下级 | `idx_department_tree` |
| 查某部门的整棵子树 | `idx_department_path`（前缀匹配） |
| 查员工所在部门 | `uk_emp_dept` |
| 查部门下的员工 | `uk_emp_dept`（反向）+ `fk_emp_dept_department` |
| 按账号查员工 | `idx_employee_user` |
| 员工列表按状态筛选 | `idx_employee_org_status` |
| 查待处理的邀请 | `idx_invitation_pending` |

---

## 6. 数据初始化

**创建租户时不预置任何组织数据**，由 M01 的 `TenantCreatedEvent` 触发创建
一个同名企业（编码取租户编码）。

> 与 M01 的教训一致：**不要在创建时把「看起来该有的」数据全部写入**。
> M01 曾因「创建租户时写入默认配置」导致配置来源无法区分、
> 平台默认值无法传导，最终改为读取时动态解析（见
> `Nexora_Tenant/03-database-design.md` 第 6 节）。
> 本模块只创建企业这一条**必要**记录，部门/团队/岗位/员工一律不预置——
> 空的组织结构是正常初始状态，不是缺陷。

---

## 7. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D17 | 邀请表是否引入 | 引入（§12 业务需要但未列核心表） | 不引入，邀请逻辑放 M03 IAM |
| D18 | 部门 path 与 parent_id 是否冗余 | 冗余，读多写少 | 只留 parent_id，查询用递归 CTE |
| D19 | 是否使用逻辑删除 | 不用，用 status | 加 `deleted` 位 |
| D20 | 主部门唯一性实现 | 部分唯一索引 | 业务层校验 |
| D21 | 员工工号是否可复用 | 不可复用 | 允许复用 |
| D22 | 是否给 employee 加 `organization_id` | 加（双层隔离） | 通过部门间接归属 |
