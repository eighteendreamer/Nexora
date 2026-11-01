-- M21 冒烟的前置诊断 / 补授权（**先跑诊断，按提示决定要不要补**）。
--
-- ⚠️⚠️ 背景（这是「新模块对老租户不生效」的根因，值得记住）：
--   `BuiltInRoleProvisioner.ensure()` 刻意「角色已存在则跳过」；
--   `refreshPlatformTemplatePermissions()` **只刷 tenant_id = 0** 的平台模板
--   （O-13 的边界：租户级裁剪必须保留，不能被启动流程覆盖）。
--   → 于是每个新模块的权限点：
--       · **平台模板（tenant 0）**：启动时自动补齐 ✅
--       · **租户级内置角色副本（tenant > 0）**：**永远不会补** ❌
--   后果：老租户的所有者进不去新模块、所有接口 403，且**不报错**。
--
-- ⚠️ 实测（2026-10-20）：本 e2e 夹具里 `iam_user_role.tenant_id = 1` 但
--   `role_id` 指向的是 **tenant 0 的平台模板**（`TENANT_OWNER` id=2）——
--   这是夹具的历史捷径，于是它**自动拿到了 billing:***（因为模板被刷新了）。
--   → 本文件在那种情况下**不需要插任何行**，诊断会告诉你 4 个点已齐。
--
-- 用法（容器内）：
--   docker exec -i bigdata-major psql -U postgres -d nexora_e2e -f - < scripts/e2e/m21_grant.sql

\set ON_ERROR_STOP on

\echo '=== ① 权限点是否已注册（应为 4 行）==='
SELECT code FROM core.iam_permission WHERE code LIKE 'billing:%' ORDER BY code;

\echo '=== ② 该租户的用户实际通过哪些角色拿到权限 ==='
SELECT ur.user_id, ur.tenant_id AS user_role_tenant, r.id AS role_id,
       r.tenant_id AS role_tenant, r.code AS role_code,
       count(rp.permission_code) FILTER (WHERE rp.permission_code LIKE 'billing:%') AS billing_points
FROM core.iam_user_role ur
JOIN core.iam_role r ON r.id = ur.role_id
LEFT JOIN core.iam_role_permission rp ON rp.role_id = r.id
WHERE ur.tenant_id = 1
GROUP BY ur.user_id, ur.tenant_id, r.id, r.tenant_id, r.code
ORDER BY ur.user_id, r.code;

\echo '=== ③ 只有「租户级内置角色副本」存在时才需要补 ==='
-- ⚠️ 如果 ② 显示 role_tenant = 0（平台模板），说明已被启动刷新覆盖，**不要**插这里：
--    往 tenant 0 的角色里插 tenant 1 的行会让同一角色被多个租户共享，
--    那是比 403 更糟的越权面。
INSERT INTO core.iam_role_permission (tenant_id, role_id, permission_code, created_by)
SELECT r.tenant_id, r.id, p.code, 'm21-e2e-grant'
FROM core.iam_role r
JOIN core.iam_permission p ON p.code LIKE 'billing:%'
WHERE r.tenant_id = 1
  AND r.code = 'TENANT_OWNER'
ON CONFLICT (tenant_id, role_id, permission_code) DO NOTHING;

\echo '=== ④ 复核：租户级角色现在有几个 billing 点（平台模板那条不在这里）==='
SELECT r.tenant_id, r.code, rp.permission_code
FROM core.iam_role r
LEFT JOIN core.iam_role_permission rp
       ON rp.role_id = r.id AND rp.permission_code LIKE 'billing:%'
WHERE r.tenant_id = 1 AND r.code = 'TENANT_OWNER'
ORDER BY rp.permission_code;
