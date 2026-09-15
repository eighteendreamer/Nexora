/**
 * Nexora_Organization 权限点常量。
 *
 * 与后端 `docs/modules/Nexora_Organization/05-permission-matrix.md` 一一对应。
 *
 * 权限的存储与判定归 Nexora_IAM（M03），前端只做展示层显隐控制——
 * **真正的拦截必须在后端**，前端隐藏按钮只是体验优化，不是安全边界。
 */
export const ORGANIZATION_PERMISSIONS = {
  VIEW: "organization:view",
  CREATE: "organization:create",
  UPDATE: "organization:update",
  DISABLE: "organization:disable",
  DEPARTMENT_VIEW: "organization:department:view",
  DEPARTMENT_MANAGE: "organization:department:manage",
  TEAM_VIEW: "organization:team:view",
  TEAM_MANAGE: "organization:team:manage",
  POSITION_VIEW: "organization:position:view",
  POSITION_MANAGE: "organization:position:manage",
  EMPLOYEE_VIEW: "organization:employee:view",
  EMPLOYEE_MANAGE: "organization:employee:manage",
  EMPLOYEE_OFFBOARD: "organization:employee:offboard",
  INVITATION_MANAGE: "organization:invitation:manage",
} as const;

export type OrganizationPermission =
  (typeof ORGANIZATION_PERMISSIONS)[keyof typeof ORGANIZATION_PERMISSIONS];
