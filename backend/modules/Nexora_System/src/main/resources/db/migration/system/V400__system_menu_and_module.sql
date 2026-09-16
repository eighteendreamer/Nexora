-- Nexora_System 菜单目录与模块注册
-- 依据：实施文档 §14（M04 System）、§30（配置与租户规则）
-- 设计：docs/modules/Nexora_System/03-database-design.md
--
-- 版本号段约定：每个模块占用 100 个版本号，System 模块使用 V400–V499。
--
-- 本脚本只含**平台级元数据**（无 tenant_id）：
--   菜单与模块是代码契约的一部分，随发布更新、所有租户共用一份。
--   带租户维度的配置（系统参数 / 开关 / 字典 / 自定义字段）在 V401–V403。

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
    '菜单编码。跨模块引用的稳定标识：M03 的角色-菜单关联按它建立，'
    '因此菜单结构变化（重建、换 id）不会打断已有角色配置';
COMMENT ON COLUMN core.sys_menu.permission_code IS
    '绑定的权限点。刻意**不建外键**：权限点归 M03 的 iam_permission，'
    '跨模块外键会让两个模块的迁移互相牵制；一致性由菜单保存时校验 + 事件保证';
COMMENT ON COLUMN core.sys_menu.visible IS
    '是否在侧栏显示。隐藏不等于禁止——隐藏菜单仍可路由直达（决策 D16）';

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
    '内置模块不可删除，但可停用；核心模块（core）不可停用由应用层保证';
