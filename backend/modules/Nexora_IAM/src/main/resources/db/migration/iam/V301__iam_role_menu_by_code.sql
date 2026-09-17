-- 角色-菜单关联改为按 menu_code 建立（菜单目录迁至 M04）
-- 依据：docs/modules/Nexora_System/01-module-design.md §2.1（决策 D1）、
--       docs/modules/Nexora_System/02-domain-model.md §2.1
-- 设计：docs/modules/Nexora_IAM/03-database-design.md
--
-- 为什么做这次迁移：
--   菜单是**平台元数据**，不是权限数据，权威来源已迁到 M04 的 core.sys_menu。
--   iam_role_menu 原先按 menu_id 关联，一旦菜单被重建（id 变化）已有角色配置就会
--   静默失效——某个角色凭空少一个菜单，而改的人完全不知道。
--   改用 menu_code 后，菜单结构变化不再打断角色配置。
--
-- 为什么新增脚本而不是改 V300：
--   已应用的迁移不能修改，否则 Flyway 的 checksum 校验会失败，所有已迁移过的环境都会起不来。
--
-- 为什么不建 menu_code -> core.sys_menu(code) 的外键：
--   跨模块外键会让两个模块的迁移互相牵制（M04 改菜单表要先停 M03），
--   也会让「菜单被删除」变成「角色配置级联丢失」。一致性由写入时经
--   MenuCatalogFacade 校验编码存在来保证（见 RoleCommandService#replaceMenus）。

-- 1. 加列并回填：menu_code 取自 iam_menu.code
ALTER TABLE core.iam_role_menu
    ADD COLUMN menu_code varchar(96);

UPDATE core.iam_role_menu rm
SET menu_code = m.code
FROM core.iam_menu m
WHERE m.id = rm.menu_id;

-- 回填必须无遗漏：menu_id 有外键指向 iam_menu，join 不到即数据已损坏。
-- 这里靠 NOT NULL 快速失败而不是静默删除行——删掉的是别人配好的角色可见性，
-- 悄悄丢数据比迁移报错难排查得多。
ALTER TABLE core.iam_role_menu
    ALTER COLUMN menu_code SET NOT NULL;

-- 2. 卸掉 menu_id：外键与唯一约束必须先于列删除
ALTER TABLE core.iam_role_menu
    DROP CONSTRAINT fk_iam_role_menu_menu;

ALTER TABLE core.iam_role_menu
    DROP CONSTRAINT uk_iam_role_menu;

ALTER TABLE core.iam_role_menu
    DROP COLUMN menu_id;

-- 3. 唯一性改按编码建立（同时承担「按角色查编码」的索引职责）
ALTER TABLE core.iam_role_menu
    ADD CONSTRAINT uk_iam_role_menu UNIQUE (tenant_id, role_id, menu_code);

COMMENT ON TABLE core.iam_role_menu IS
    '角色-菜单可见性（实施文档 §13 菜单权限）。按 menu_code 关联，菜单目录的权威来源是 M04 的 core.sys_menu';
COMMENT ON COLUMN core.iam_role_menu.menu_code IS
    '菜单编码。跨模块引用的稳定标识，刻意不建外键：菜单重建或删除不应打断已有角色配置';

-- 4. 菜单结构已由 M04 的 core.sys_menu 承载，本模块不再保留一份
DROP TABLE core.iam_menu;
