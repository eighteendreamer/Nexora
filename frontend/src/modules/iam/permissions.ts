/**
 * Nexora_IAM 权限点常量。
 *
 * 与后端 `docs/modules/Nexora_IAM/05-permission-matrix.md` 一一对应。
 * 前端只做展示层显隐控制，**真正的拦截在后端**。
 */
export const IAM_PERMISSIONS = {
  USER_VIEW: "iam:user:view",
  USER_MANAGE: "iam:user:manage",
  USER_RESET_PASSWORD: "iam:user:reset-password",
  ROLE_VIEW: "iam:role:view",
  ROLE_MANAGE: "iam:role:manage",
  ROLE_ASSIGN: "iam:role:assign",
  PLATFORM_MANAGE: "iam:platform:manage",
} as const;

export type IamPermission = (typeof IAM_PERMISSIONS)[keyof typeof IAM_PERMISSIONS];
