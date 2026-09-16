# Nexora_System 数据库设计

> 依据：实施文档 §14（M04 System）、§30（配置与租户规则）、§36（数据库分区）、§57（安全）
> 目标库：PostgreSQL 18
> Schema：`core`（V1 已建立，覆盖 M01–M05）　状态：设计稿

---

## 1. 迁移文件与版本号段

```
Nexora_System/src/main/resources/db/migration/system/
    V400__system_menu_and_module.sql        菜单目录 + 模块注册
    V401__system_config_and_flag.sql        系统参数 + Feature Flag
    V402__system_dictionary_and_i18n.sql    字典 + 国际化 + 主题 + 文件配置
    V403__system_custom_fields.sql          自定义字段 + 状态 + 标签
```

拆四个脚本而不是一个：菜单/模块是平台元数据，参数/开关是两级配置，字典/国际化/主题是展示配置，
自定义字段是租户扩展。它们**上线节奏不同、回滚风险不同**，拆开后单个脚本的失败面更小。

| 号段 | 归属 |
|---|---|
| V100–V199 | `Nexora_Tenant` |
| V200–V299 | `Nexora_Organization` |
| V300–V399 | `Nexora_IAM` |
| **V400–V499** | **`Nexora_System`** |
| V500–V599 | `Nexora_Audit` |

---

## 2. 通用约定

| 约定 | 规则 |
|---|---|
| 主键 | 业务表 `bigserial`；`sys_config` / `sys_feature_flag` 用**复合主键**（见下） |
| 时间 | 一律 `timestamptz`，Java `Instant` |
| 命名 | 索引 `idx_` / 唯一 `uk_` / 外键 `fk_` / 检查 `ck_` |
| 审计字段 | 所有表带 `created_at` / `created_by` / `updated_at` / `updated_by` |
| 两级配置 | `tenant_id = 0` 表示**平台默认**（与 M03 内置角色模板同一约定） |
| 逻辑删除 | 不使用；用 `enabled` 表达停用 |
| 敏感值 | `sensitive = true` 的配置**禁止明文落库**（§7） |

### 2.1 哪些表不带 `tenant_id`

| 表 | 带 `tenant_id` | 理由 |
|---|---|---|
| `sys_menu` / `sys_module` | **否** | 平台元数据：菜单与模块是代码契约的一部分 |
| `sys_config` / `sys_feature_flag` / `sys_theme` / `sys_file_config` / `sys_i18n_message` | 是（`0` = 平台默认） | 两级配置 |
| `sys_dictionary_type` | 是（`0` = 平台内置） | 两级 |
| `sys_dictionary_item` | 是 | 两级（跟随类型） |
| `sys_custom_*` | 是 | 纯租户级 |

---

## 3. 菜单与模块（V400）

### 3.1 `core.sys_menu`

```sql
CREATE TABLE core.sys_menu (
    id              bigserial    PRIMARY KEY,
    parent_id       bigint,
    code            varchar(96)  NOT NULL,
    name            varchar(64)  NOT NULL,
    type            varchar(16)  NOT NULL,
    path            varchar(255),
    icon            varchar(64),
    i18n_key        varchar(128),
    permission_code varchar(96),
    sort_order      int          NOT NULL DEFAULT 0,
    visible         boolean      NOT NULL DEFAULT true,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    created_by      varchar(64),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    updated_by      varchar(64),
    CONSTRAINT fk_sys_menu_parent
        FOREIGN KEY (parent_id) REFERENCES core.sys_menu (id),
    CONSTRAINT uk_sys_menu_code UNIQUE (code),
    CONSTRAINT ck_sys_menu_type CHECK (type IN ('DIRECTORY', 'MENU', 'BUTTON')),
    CONSTRAINT ck_sys_menu_permission_required
        CHECK (type = 'DIRECTORY' OR permission_code IS NOT NULL),
    CONSTRAINT ck_sys_menu_code_format
        CHECK (code ~ '^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*)*$')
);

CREATE INDEX idx_sys_menu_parent ON core.sys_menu (parent_id);
CREATE INDEX idx_sys_menu_permission ON core.sys_menu (permission_code);

COMMENT ON TABLE core.sys_menu IS
    '菜单目录（实施文档 §14）。平台级元数据，从 M03 迁入——菜单是平台元数据而非权限数据';
COMMENT ON COLUMN core.sys_menu.code IS
    '菜单编码。**跨模块引用的稳定标识**：M03 的 iam_role_menu 按它关联，'
    '因此菜单结构变化（重建、换 id）不会打断已有角色配置';
COMMENT ON COLUMN core.sys_menu.permission_code IS
    '绑定的权限点。**不建外键**：权限点归 M03 的 iam_permission，跨模块外键会让'
    '两个模块的迁移互相牵制；一致性由 M03 的 MenuCatalogChangedEvent 与应用层校验保证';
```

**注意 `permission_code` 不建外键**：这是与 `iam_menu` 原设计的一处差异。
跨模块外键会让 M03 的权限点表变更必须等 M04 一起迁，两个模块被绑死；
而菜单绑定的权限点是否有效，在菜单保存时校验一次即可。

### 3.2 `core.sys_module`

```sql
CREATE TABLE core.sys_module (
    module_name  varchar(64)  PRIMARY KEY,
    artifact     varchar(96)  NOT NULL,
    display_name varchar(64)  NOT NULL,
    sort_order   int          NOT NULL DEFAULT 0,
    enabled      boolean      NOT NULL DEFAULT true,
    built_in     boolean      NOT NULL DEFAULT false,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   varchar(64),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    updated_by   varchar(64),
    CONSTRAINT ck_sys_module_name_format CHECK (module_name ~ '^[a-z][a-z0-9-]{1,63}$')
);

COMMENT ON TABLE core.sys_module IS
    '模块注册与启停（实施文档 §14）。只负责持久化启停状态并驱动 ModuleRegistry；'
    '各模块自己的守卫（写操作拒绝）仍归各模块';
COMMENT ON COLUMN core.sys_module.built_in IS
    '内置模块不可删除，但可停用；核心模块（core）由应用层保证不可停用';
```

---

## 4. 系统参数与 Feature Flag（V401）

### 4.1 `core.sys_config`

```sql
CREATE TABLE core.sys_config (
    tenant_id   bigint       NOT NULL,
    config_key  varchar(128) NOT NULL,
    config_value varchar(4096),
    value_type  varchar(16)  NOT NULL,
    description varchar(255),
    sensitive   boolean      NOT NULL DEFAULT false,
    editable    boolean      NOT NULL DEFAULT true,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    CONSTRAINT pk_sys_config PRIMARY KEY (tenant_id, config_key),
    CONSTRAINT ck_sys_config_key_format CHECK (config_key ~ '^[a-z][a-z0-9.]{2,127}$'),
    CONSTRAINT ck_sys_config_value_type
        CHECK (value_type IN ('STRING', 'NUMBER', 'BOOLEAN', 'JSON')),
    CONSTRAINT ck_sys_config_sensitive_not_plaintext
        CHECK (sensitive = false OR config_value IS NULL OR config_value LIKE 'vault://%')
);

COMMENT ON TABLE core.sys_config IS
    '系统参数（实施文档 §14）。tenant_id = 0 表示平台默认，租户可覆盖';
COMMENT ON COLUMN core.sys_config.config_key IS
    '点分命名空间的配置键，如 storage.upload.max-size';
COMMENT ON COLUMN core.sys_config.sensitive IS
    '敏感配置（第三方 Key / SMTP 密码）。**必须走密钥管理**：'
    '库中只存 vault:// 引用，禁止明文——约束 ck_sys_config_sensitive_not_plaintext 在库层兜底（§57）';
```

**`ck_sys_config_sensitive_not_plaintext` 是本表最重要的约束**：把「敏感值不明文落库」
从评审约定变成**数据库会拒绝的硬约束**。应用层写错时不会静默把 Key 存进库。

### 4.2 `core.sys_feature_flag`

```sql
CREATE TABLE core.sys_feature_flag (
    tenant_id   bigint      NOT NULL,
    flag_code   varchar(64) NOT NULL,
    enabled     boolean     NOT NULL DEFAULT false,
    description varchar(255),
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  varchar(64),
    CONSTRAINT pk_sys_feature_flag PRIMARY KEY (tenant_id, flag_code),
    CONSTRAINT ck_sys_feature_flag_code_format
        CHECK (flag_code ~ '^[a-z][a-z0-9._-]{2,63}$')
);

COMMENT ON TABLE core.sys_feature_flag IS
    '功能开关（实施文档 §14）。tenant_id = 0 为平台默认；'
    '**平台级 enabled = false 是硬关，租户级无法覆盖**——否则平台失去紧急关停能力';
```

---

## 5. 字典、国际化、主题、文件配置（V402）

### 5.1 字典

```sql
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
    CONSTRAINT fk_sys_dictionary_item_type
        FOREIGN KEY (type_id) REFERENCES core.sys_dictionary_type (id) ON DELETE CASCADE,
    CONSTRAINT uk_sys_dictionary_item UNIQUE (type_id, code)
);

CREATE INDEX idx_sys_dictionary_item_type ON core.sys_dictionary_item (type_id, sort_order);

COMMENT ON TABLE core.sys_dictionary_type IS
    '字典类型（实施文档 §14）。tenant_id = 0 为平台内置，租户可自定义自己的字典';
COMMENT ON COLUMN core.sys_dictionary_type.built_in IS
    '内置字典类型不可删除（可增删自己的项），避免租户删掉平台依赖的字典';
```

### 5.2 国际化、主题、文件配置

```sql
CREATE TABLE core.sys_i18n_message (
    tenant_id  bigint       NOT NULL,
    locale     varchar(16)  NOT NULL,
    msg_key    varchar(255) NOT NULL,
    message    varchar(1024) NOT NULL,
    created_at timestamptz  NOT NULL DEFAULT now(),
    created_by varchar(64),
    updated_at timestamptz  NOT NULL DEFAULT now(),
    updated_by varchar(64),
    CONSTRAINT pk_sys_i18n_message PRIMARY KEY (tenant_id, locale, msg_key)
);

COMMENT ON TABLE core.sys_i18n_message IS
    '国际化文案（实施文档 §14）。tenant_id = 0 为平台文案，租户可覆盖术语'
    '（如把「项目」改成「产品」）';

CREATE TABLE core.sys_theme (
    tenant_id  bigint       NOT NULL,
    theme_code varchar(64)  NOT NULL,
    name       varchar(64)  NOT NULL,
    variables  jsonb        NOT NULL,
    is_default boolean      NOT NULL DEFAULT false,
    created_at timestamptz  NOT NULL DEFAULT now(),
    created_by varchar(64),
    updated_at timestamptz  NOT NULL DEFAULT now(),
    updated_by varchar(64),
    CONSTRAINT pk_sys_theme PRIMARY KEY (tenant_id, theme_code),
    CONSTRAINT ck_sys_theme_variables_object CHECK (jsonb_typeof(variables) = 'object')
);

COMMENT ON TABLE core.sys_theme IS
    '主题（实施文档 §14）。**只允许预定义变量**（颜色/圆角等），不支持任意 CSS 注入';
COMMENT ON COLUMN core.sys_theme.variables IS
    '主题变量 JSON。仅允许白名单内的键，由应用层校验——任意 CSS 会带来注入风险';

CREATE TABLE core.sys_file_config (
    tenant_id    bigint       NOT NULL,
    config_key   varchar(128) NOT NULL,
    config_value varchar(1024),
    created_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   varchar(64),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    updated_by   varchar(64),
    CONSTRAINT pk_sys_file_config PRIMARY KEY (tenant_id, config_key)
);

COMMENT ON TABLE core.sys_file_config IS
    '文件配置（实施文档 §14）：上传限额、允许的扩展名、存储策略等';
```

---

## 6. 自定义字段、状态、标签（V403）

```sql
CREATE TABLE core.sys_custom_field_definition (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    entity_type  varchar(64)  NOT NULL,
    code         varchar(64)  NOT NULL,
    label        varchar(64)  NOT NULL,
    field_type   varchar(32)  NOT NULL,
    required     boolean      NOT NULL DEFAULT false,
    default_value varchar(1024),
    options      jsonb,
    validation   jsonb,
    sort_order   int          NOT NULL DEFAULT 0,
    enabled      boolean      NOT NULL DEFAULT true,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   varchar(64),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    updated_by   varchar(64),
    CONSTRAINT uk_sys_custom_field UNIQUE (tenant_id, entity_type, code),
    CONSTRAINT ck_sys_custom_field_type CHECK (field_type IN (
        'string', 'text', 'number', 'decimal', 'boolean', 'date', 'datetime',
        'select', 'multi_select', 'user', 'department', 'project', 'server')),
    CONSTRAINT ck_sys_custom_field_code_format CHECK (code ~ '^[a-z][a-z0-9_]{1,63}$')
);

CREATE INDEX idx_sys_custom_field_entity
    ON core.sys_custom_field_definition (tenant_id, entity_type, sort_order);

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
    CONSTRAINT fk_sys_custom_field_value_def
        FOREIGN KEY (field_id) REFERENCES core.sys_custom_field_definition (id)
        ON DELETE CASCADE,
    CONSTRAINT uk_sys_custom_field_value UNIQUE (entity_type, entity_id, field_id)
);

CREATE INDEX idx_sys_custom_field_value_entity
    ON core.sys_custom_field_value (tenant_id, entity_type, entity_id);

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

COMMENT ON TABLE core.sys_custom_field_definition IS
    '自定义字段定义（实施文档 §14）。**只提供机制，不校验业务语义**——'
    '校验 user/department 类型需要跨模块查询，会让 M04 依赖 M01-M03，边界破裂';
COMMENT ON TABLE core.sys_custom_field_value IS
    '自定义字段取值。值统一字符串存储，按 field_type 解析';
COMMENT ON TABLE core.sys_custom_status IS
    '自定义状态（实施文档 §14）。第一阶段只存定义，不做流转引擎';
```

**`ON DELETE CASCADE` 是刻意的**：删字段定义会连带删掉所有取值。
这是「删定义丢数据」的真实风险，因此删除必须二次确认，并由
`CustomFieldDefinitionChangedEvent` 让 M05 留痕、界面提示影响行数。

---

## 7. 表关系

```
core.sys_menu ── 自关联（父子，构成森林）
core.sys_dictionary_type ── n core.sys_dictionary_item
core.sys_custom_field_definition ── n core.sys_custom_field_value
core.sys_config / sys_feature_flag / sys_theme / sys_file_config / sys_i18n_message
        —— 无外键，靠 (tenant_id) 区分平台默认与租户覆盖

跨模块（**不建外键**）：
  sys_menu.permission_code  →  M03 iam_permission.code
  sys_dictionary_item       →  各业务模块的枚举展示
```

**跨模块一律不建外键**：外键会把两个模块的迁移绑死（改一个必须等另一个），
而模块化的目标是「模块自持数据库对象」。一致性由事件 + 应用层校验保证。

---

## 8. 索引与查询场景对照

| 场景 | 使用索引 |
|---|---|
| 菜单树组装 | `idx_sys_menu_parent` |
| 按编码查菜单（角色关联） | `uk_sys_menu_code` |
| **读系统参数（热路径）** | `pk_sys_config` |
| **读 Feature Flag（热路径）** | `pk_sys_feature_flag` |
| 列出租户全部参数 | `pk_sys_config` 前缀（`tenant_id` 为前导列） |
| 按业务对象取自定义字段值 | `idx_sys_custom_field_value_entity` |
| 字典项按类型与排序 | `idx_sys_dictionary_item_type` |

**复合主键把 `tenant_id` 放在前导列**：这样「取某租户的全部参数」
是范围扫描而非全表扫描；反过来（`config_key` 在前）则每次都要全表。

---

## 9. 数据初始化

| 表 | 初始化内容 | 方式 |
|---|---|---|
| `sys_menu` | 平台内置菜单树 | 启动时幂等 upsert（与 M03 权限点注册同一思路） |
| `sys_module` | 全部模块的注册信息 | 启动时由 `ModuleRegistry` 同步 |
| `sys_config` / `sys_feature_flag` | **平台默认值**（`tenant_id = 0`） | 启动时幂等 upsert |
| `sys_dictionary_type` / `_item` | 平台内置字典 | 启动时幂等 upsert |
| `sys_theme` | 默认主题 | 启动时幂等 upsert |
| 租户级数据 | **不预置** | 由租户自行配置 |

> 与 M01/M02/M03 的教训一致：**只预置「代码契约的一部分」**（菜单、模块、平台默认值、
> 内置字典），其余一律不预置——凭空造出来的配置会让管理员分不清「这是系统默认还是别人设的」。

---

## 10. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D18 | 菜单绑定的权限点是否建外键 | 不建（跨模块外键绑死迁移） | 建 |
| D19 | 敏感配置的库层约束 | 加 CHECK 强制 `vault://` 前缀 | 仅应用层校验 |
| D20 | 迁移脚本是否拆分 | 拆 4 个（失败面更小） | 合成 1 个 |
| D21 | 自定义字段取值是否 `ON DELETE CASCADE` | 是（并配合二次确认与事件告警） | 保留孤儿数据 |
| D22 | 主题变量是否用 `jsonb` | 是（配白名单校验） | 拆键值表 |
| D23 | `sys_config` 是否用复合主键 | 是（`tenant_id` 前导，利于按租户范围扫描） | 自增 id + 唯一索引 |
