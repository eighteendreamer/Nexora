/**
 * Nexora_Tenant 权限点常量。
 *
 * 与后端 docs/modules/Nexora_Tenant/05-permission-matrix.md 一一对应。
 * 权限的判定与存储归 Nexora_IAM（M03），前端只做展示层的显隐控制——
 * **真正的拦截必须在后端**，前端隐藏按钮只是体验优化，不是安全边界。
 */
export const TENANT_PERMISSIONS = {
  VIEW: "tenant:view",
  CREATE: "tenant:create",
  UPDATE: "tenant:update",
  DISABLE: "tenant:disable",
  ARCHIVE: "tenant:archive",
  SETTING_VIEW: "tenant:setting:view",
  SETTING_UPDATE: "tenant:setting:update",
  FEATURE_VIEW: "tenant:feature:view",
  FEATURE_UPDATE: "tenant:feature:update",
  MEMBER_VIEW: "tenant:member:view",
  MEMBER_INVITE: "tenant:member:invite",
  MEMBER_MANAGE: "tenant:member:manage",
} as const;

export type TenantPermission =
  (typeof TENANT_PERMISSIONS)[keyof typeof TENANT_PERMISSIONS];
