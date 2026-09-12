# Nexora_Tenant 数据库设计

> 依据：实施文档 §11（核心表）、§36（数据库分区）、§56（数据隔离）
> 目标库：PostgreSQL 18
> Schema：`core`　状态：设计稿

---

## 1. 迁移文件与版本号段

### 1.1 归属

依据 §4.1「每个模块必须自持数据库」，本模块的迁移脚本放在模块自己的资源目录：

```
Nexora_Tenant/src/main/resources/db/migration/tenant/
    V100__tenant_core_tables.sql
    V101__tenant_default_settings.sql
```

### 1.2 版本号段约定

Flyway 要求版本号全局唯一，因此**每个模块占用一个号段**，避免多模块并行开发时冲突：

| 号段 | 归属 |
|---|---|
| V1–V99 | 平台级（`Nexora_App`，如已建立的 8 个 Schema） |
| V100–V199 | `Nexora_Tenant` |
| V200–V299 | `Nexora_Organization` |
| V300–V399 | `Nexora_IAM` |
| … | 依 §47 开发顺序顺延 |

`Nexora_App` 的 `spring.flyway.locations` 需显式列出各模块目录：

```yaml
spring:
  flyway:
    locations:
      - classpath:db/migration/platform
      - classpath:db/migration/tenant
```

> 现存 `V1__init_schemas.sql` 位于 `classpath:db/migration` 根目录，
> 编码阶段需一并迁移到 `db/migration/platform/` 并同步 `locations` 配置。

---

## 2. 通用约定

| 约定 | 规则 |
|---|---|
| 主键 | `bigserial`，对应 Java `long` |
| 时间 | 一律 `timestamptz`，Java `Instant`（§44：全链路 UTC） |
| 命名 | 表名单数、蛇形；索引 `idx_` / 唯一约束 `uk_` / 外键 `fk_` / 检查 `ck_` |
| 审计字段 | 所有表带 `created_at` / `created_by` / `updated_at` / `updated_by` |
| 租户字段 | 除 `tenant` 表自身外，本模块所有表必须带 `tenant_id`（§56） |
| 逻辑删除 | 仅 `tenant_member` 使用状态位软删除；其余表不做逻辑删除 |
| 枚举存储 | 存字符串 + `CHECK` 约束，不使用 PostgreSQL enum 类型（改枚举值需 DDL 变更） |
| JSON | 使用 `jsonb`（可索引、可查询） |

---

## 3. 表设计

### 3.1 `core.tenant`

租户主表。**本表不带 `tenant_id`**——它自身就是租户的定义。

```sql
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

COMMENT ON TABLE  core.tenant IS '租户主表（§11）';
COMMENT ON COLUMN core.tenant.code IS '租户编码，全局唯一且不可变，格式 ^[a-z][a-z0-9-]{2,31}$';
COMMENT ON COLUMN core.tenant.expired_at IS '到期时间，NULL 表示不过期；与 status 正交，不自动改变状态';
COMMENT ON COLUMN core.tenant.version IS '乐观锁版本，状态流转使用';
```

**设计说明**

- `code` 加数据库级格式约束，与值对象 `TenantCode` 形成双重防线；
  即使绕过领域层直连数据库写入，也无法产生非法编码。
- `version` 用于乐观锁：`UPDATE ... WHERE id = ? AND version = ?`，
  防止并发状态流转导致状态覆盖。

### 3.2 `core.tenant_member`

租户成员关系。

```sql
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

CREATE INDEX idx_tenant_member_user ON core.tenant_member (user_id)
    WHERE status = 'ACTIVE';
CREATE INDEX idx_tenant_member_tenant_type ON core.tenant_member (tenant_id, member_type)
    WHERE status = 'ACTIVE';

COMMENT ON TABLE  core.tenant_member IS '租户成员关系（§11）';
COMMENT ON COLUMN core.tenant_member.user_id IS
    '用户标识，来自 Nexora_IAM。仅存标识，不建跨模块外键（§4.2 禁止跨模块 Entity 引用）';
COMMENT ON COLUMN core.tenant_member.status IS 'ACTIVE/REMOVED，移除为软删除以保留归属历史';
```

**设计说明**

- `uk_tenant_member` 为**全量唯一**（非部分索引）：一个用户在一个租户内只有一条记录，
  移除后重新加入时**复用该行**（状态改回 `ACTIVE`、刷新 `joined_at`），避免历史行无限膨胀。
- 不建到 IAM 用户表的外键：跨模块外键会把两个模块的数据库变更耦合成一次原子 DDL，
  违反 §4.2。
- `idx_tenant_member_user` 支撑「当前用户属于哪些租户」这一高频查询（租户切换列表）。

### 3.3 `core.tenant_setting`

租户级配置。

```sql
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

COMMENT ON TABLE  core.tenant_setting IS
    '租户级配置（§11）。是「平台默认值」之上的租户覆盖层，读取顺序见 01-module-design §7';
COMMENT ON COLUMN core.tenant_setting.setting_value IS
    '配置值统一以文本存储，由 value_type 决定解析方式；禁止存放 Secrets（§57）';
```

**设计说明**

- `setting_key` 约束要求**至少一段点分**（如 `tenant.profile.timezone`），
  强制命名空间化，避免出现 `timeout` 这种含义不明的键。
- `setting_value` 用 `text` 而非 `jsonb`：配置值形态简单（标量为主），
  用 `jsonb` 会让读取方每次都要解一层；复杂结构用 `value_type = JSON` 显式声明。
- **禁止在本表存放 Secrets**（SSH 凭据、数据库密码、API Token）。
  §57 要求统一走 Secret Service 加密存储，本表只放非敏感配置。

### 3.4 `core.tenant_feature`

租户级 Feature Flag。

```sql
CREATE TABLE core.tenant_feature (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    feature_key varchar(64)  NOT NULL,
    enabled     boolean      NOT NULL DEFAULT false,
    config      jsonb,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    CONSTRAINT fk_tenant_feature_tenant
        FOREIGN KEY (tenant_id) REFERENCES core.tenant (id) ON DELETE CASCADE,
    CONSTRAINT uk_tenant_feature UNIQUE (tenant_id, feature_key),
    CONSTRAINT ck_tenant_feature_key_format
        CHECK (feature_key ~ '^[a-z][a-z0-9-]*$')
);

COMMENT ON TABLE  core.tenant_feature IS
    '租户级功能开关（§11）。交付后替换 Nexora_Core 中基于配置文件的默认 FeatureFlagService 实现';
COMMENT ON COLUMN core.tenant_feature.config IS '开关附加配置，如灰度比例、限额等；可为空';
```

**设计说明**

- 与 `tenant_setting` 分开建表而非合并：两者生命周期不同。
  配置项是「长期稳定参数」，开关是「随时可调整的灰度能力」，
  且开关通常需要附带 `config` 结构，合并会让表语义混杂。
- `enabled` 默认 `false`：与 M00 的 `nexora.features.default-enabled: false` 保持一致，
  未显式开启的能力一律关闭。

---

## 4. 表关系

```
core.tenant  1 ──── n  core.tenant_member
     │                        （tenant_id）
     │
     ├──────── n  core.tenant_setting
     │                （tenant_id）
     │
     └──────── n  core.tenant_feature
                      （tenant_id）
```

所有子表通过 `ON DELETE CASCADE` 关联 `tenant`。
**但业务上不提供物理删除租户**——归档是终态，`CASCADE` 仅作为数据清理的兜底手段。

---

## 5. 索引与查询场景对照

| 查询场景 | 使用索引 |
|---|---|
| 按编码查租户 | `uk_tenant_code` |
| 租户列表按状态筛选 | `idx_tenant_status` |
| 租户列表按创建时间排序 | `idx_tenant_created_at` |
| 当前用户属于哪些租户（租户切换器） | `idx_tenant_member_user` |
| 校验租户是否至少有一个 OWNER | `idx_tenant_member_tenant_type` |
| 读取某租户某配置项 | `uk_tenant_setting` |
| 读取某租户全部开关 | `uk_tenant_feature`（前缀 tenant_id） |

---

## 6. 数据初始化

### 6.1 决策：默认值不落库，读取时动态解析

**创建租户时不写入任何 `tenant_setting` / `tenant_feature` 行。**
默认值由应用层的 `TenantDefaults` 在读取时解析并合并。

> **这是编码阶段修正的设计。** 原稿写的是「创建租户时写入默认配置」，
> 但那样会让本模块的 API 契约与 UI 设计自相矛盾：
> - `04-api-contract.md` §3.4 定义了 `source` 字段区分 `TENANT` / `PLATFORM` / `CODE`
> - `07-ui-pages.md` §4.3 要求「来源为平台默认的项以次要色标注，提示未覆盖」
>
> 如果每个租户在创建时就被写入了全部默认值，那么 `source` 永远是 `TENANT`，
> 上面两处设计都失去意义。同时还会带来一个更实质的问题：
> **平台默认值变更后无法传导到未显式覆盖的租户**——
> 对安全相关的默认值（如 `database-readonly`）来说这是不可接受的。

### 6.2 解析规则

读取顺序（`04-api-contract.md` §3.4）：

```
租户覆盖（tenant_setting / tenant_feature）
  ↓ 无记录
平台默认值（M04 System 交付后接入，当前尚未实现）
  ↓ 无配置
代码默认值（TenantDefaults）
```

### 6.3 默认值清单

配置项：

| setting_key | 默认值 | value_type |
|---|---|---|
| `tenant.profile.timezone` | `Asia/Shanghai` | STRING |
| `tenant.profile.locale` | `zh-CN` | STRING |
| `tenant.security.session.timeout` | `2592000` | NUMBER |

功能开关：

| feature_key | 默认值 |
|---|---|
| `server-terminal` | false |
| `server-command` | false |
| `database-readonly` | **true** |
| `ai-ops` | false |
| `ai-sql` | false |

> `database-readonly` 默认 `true`：§27 要求第一阶段数据库查询默认只读，
> 这是安全默认值而非可选项。

### 6.4 表内数据的实际形态

因此 `tenant_setting` / `tenant_feature` 两张表**只存租户的显式覆盖**：

- 新建租户后两表均为空
- `GET /tenants/{id}/settings` 返回「代码默认值 ∪ 租户覆盖」的并集，每项带来源
- `DELETE /tenants/{id}/settings/{key}` 删除覆盖行后，该项自动回退到默认值
- 迁移脚本只负责结构，不造业务数据

### 6.5 迁移脚本

本模块只有一个结构迁移 `V100__tenant_core_tables.sql`。
原稿规划的 `V101__tenant_default_settings.sql` **不再需要**——默认值不落库。

---

## 7. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D10 | 主键类型 | `bigserial` | UUID（利于未来分库，但索引体积大） |
| D11 | 成员移除方式 | 复用行 + 状态位 | 新增行 + 部分唯一索引 |
| D12 | 配置值存储 | `text` + `value_type` | 统一 `jsonb` |
| D13 | 迁移号段 | 每模块 100 个号段 | 全局顺序编号 |
| D14 | 是否加 `deleted` 逻辑删除位 | 不加（归档即终态） | 加 |
