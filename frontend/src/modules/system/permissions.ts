/**
 * Nexora_System 权限点常量（10 个）。
 *
 * 与后端 `docs/modules/Nexora_System/05-permission-matrix.md` 一一对应。
 *
 * 前端只做**展示层显隐**（`Can` / `RequirePermission`），
 * **真正的拦截在后端**——隐藏按钮只是体验优化，不是安全边界。
 */
export const SYSTEM_PERMISSIONS = {
  MENU_VIEW: "system:menu:view",
  MENU_MANAGE: "system:menu:manage",
  MODULE_VIEW: "system:module:view",
  MODULE_MANAGE: "system:module:manage",
  CONFIG_VIEW: "system:config:view",
  CONFIG_MANAGE: "system:config:manage",
  DICTIONARY_VIEW: "system:dictionary:view",
  DICTIONARY_MANAGE: "system:dictionary:manage",
  CUSTOM_FIELD_VIEW: "system:custom-field:view",
  CUSTOM_FIELD_MANAGE: "system:custom-field:manage",
} as const;

export type SystemPermission = (typeof SYSTEM_PERMISSIONS)[keyof typeof SYSTEM_PERMISSIONS];
