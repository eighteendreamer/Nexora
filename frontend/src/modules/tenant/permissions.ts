/**
 * Nexora_Tenant 权限点常量。
 *
 * 与后端 docs/modules/Nexora_Tenant/05-permission-matrix.md 一一对应。
 * 权限的判定与存储归 Nexora_IAM（M03），前端只做展示层的显隐控制——
 * **真正的拦截必须在后端**，前端隐藏按钮只是体验优化，不是安全边界。
 */
export const TENANT_PERMISSIONS = {
  VIEW: "tenant:view",
  // ⚠️ 这三个是**平台级**（O-68 家族，2026-11-01 改名）：宾语是「一个租户整体」，
  // 租户自己不可能对自己做。旧编码 `tenant:create` / `tenant:disable` / `tenant:archive`
  // 落在后端 TENANT_COMMON_CROSS 的 `"tenant:"` 前缀下 ⇒ 每个租户所有者都持有 ⇒ 能建/停用租户。
  // 改成 `tenant:platform:*` 后，租户角色的按钮自然隐藏（后端判据同时生效）。
  CREATE: "tenant:platform:create",
  UPDATE: "tenant:update",
  DISABLE: "tenant:platform:disable",
  ARCHIVE: "tenant:platform:archive",
  SETTING_VIEW: "tenant:setting:view",
  SETTING_UPDATE: "tenant:setting:update",
  FEATURE_VIEW: "tenant:feature:view",
  FEATURE_UPDATE: "tenant:feature:update",
  MEMBER_VIEW: "tenant:member:view",
  MEMBER_INVITE: "tenant:member:invite",
  MEMBER_MANAGE: "tenant:member:manage",
} as const;

export type TenantPermission = (typeof TENANT_PERMISSIONS)[keyof typeof TENANT_PERMISSIONS];
