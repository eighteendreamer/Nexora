-- O-68 家族（2026-11-01）：三个「租户生命周期」权限点改名到平台级命名空间。
--
--   tenant:create   → tenant:platform:create    （POST /tenants）
--   tenant:disable  → tenant:platform:disable   （POST /tenants/{id}/enable|disable）
--   tenant:archive  → tenant:platform:archive   （POST /tenants/{id}/archive）
--
-- ⚠️⚠️ 为什么是「改名」而不是「新增一个更严的点」：
--   判据不是「有没有 platform 段」，而是**宾语是谁**。这三个动作的宾语是
--   「一个租户整体」—— 租户自己不可能对自己做（「我自己停用我自己」是订阅取消，
--   走 M21，不是租户生命周期）。旧编码落在 `TENANT_COMMON_CROSS` 的 `"tenant:"`
--   前缀下 ⇒ 每个租户所有者都持有它们 ⇒ 实测（2026-11-01）能真的建出新租户，
--   而 `TenantController#create` **一次 `TenantScopeGuard` 都没调** ——
--   创建端点没有路径 tenantId，守卫无从比对，只能靠编码归属来挡。
--
-- ⚠️⚠️ 为什么必须有这条迁移（与 V302 同一机制，不是「顺手清一下」）：
--   权限点注册是 **upsert-only** —— `PermissionRepositoryImpl.register` 只做
--   「不存在则插入 / 存在则更新」，**从不删除**目录里已经消失的编码。
--   于是「改名」在**已经跑过的库**里会留下三条旧行：
--     · 没有任何端点要求它们（`@RequiresPermission` 已全部改成新码）；
--     · 没有任何内置角色持有它们（`TENANT_COMMON_CROSS` 的前缀放大已被
--       `IamPermissionCatalog.isPlatformScoped` 过滤掉 `*:platform:*`）。
--   后果有两个，且都是静默的：
--     ① `IamPermissionCatalogTest`《每个已注册的权限点至少被一个内置角色持有》
--        会**一直红**（V302 那次实测：34 项里 3 项红，全部指向旧行）；
--     ② 角色编辑页会列出「能勾选但勾了也没用」的权限点 —— 用户以为授了权。
--
-- ⚠️ 删除顺序不能反：`iam_role_permission.permission_code` 有外键指向
--   `iam_permission(code)`，先删权限点会撞 FK。
--
-- ⚠️ 只删这三个编码，不做「删掉所有不在目录里的权限点」的通用清理：
--   那种写法在**灰度期**（新旧版本共存）会把新版本刚注册的点删掉。
--
-- ⚠️ 自定义角色若曾显式勾选过旧编码，这些勾选会一并消失。这是刻意的：
--   旧编码已无端点要求，留着只会让「勾了也没用」长期存在；
--   而新编码的归属是平台级，租户自定义角色**本来就不该**持有它。
DELETE FROM core.iam_role_permission
 WHERE permission_code IN ('tenant:create', 'tenant:disable', 'tenant:archive');

DELETE FROM core.iam_permission
 WHERE code IN ('tenant:create', 'tenant:disable', 'tenant:archive');
