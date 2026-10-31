-- O-58（2026-10-31）：权限点 `ai:manage` 改名为 `ai:platform:manage`，只给平台管理员。
--
-- ⚠️⚠️ 为什么必须有这条迁移（不是「顺手清一下」）：
--   权限点注册是 **upsert-only** —— `PermissionRepositoryImpl.register` 只做
--   「不存在则插入 / 存在则更新」，**从不删除**目录里已经消失的编码。
--   于是「改名」在**已经跑过的库**里会留下一条 `ai:manage` 旧行：
--     · 没有任何端点要求它（`@RequiresPermission` 已全部改成新码）；
--     · 没有任何内置角色持有它（`TENANT_COMMON_CROSS` 已换成三个精确编码）。
--   后果有两个，且都是静默的：
--     ① `IamPermissionCatalogTest`《每个已注册的权限点至少被一个内置角色持有》**一直红**
--        （实测：34 项里 3 项红，全部指向这一条旧行）；
--     ② 角色编辑页会列出一个「能勾选但勾了也没用」的权限点 —— 用户以为授了权。
--
-- ⚠️ 删除顺序不能反：`iam_role_permission.permission_code` 有外键指向
--   `iam_permission(code)`，先删权限点会撞 FK。
--
-- ⚠️ 只删这一个编码，不做「删掉所有不在目录里的权限点」的通用清理：
--   那种写法在**灰度期**（新旧版本共存）会把新版本刚注册的点删掉。
DELETE FROM core.iam_role_permission WHERE permission_code = 'ai:manage';
DELETE FROM core.iam_permission WHERE code = 'ai:manage';
