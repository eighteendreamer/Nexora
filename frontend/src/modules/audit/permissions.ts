/**
 * Nexora_Audit 权限点常量（4 个）。
 *
 * 与后端 `docs/modules/Nexora_Audit/05-permission-matrix.md` §2 一一对应。
 *
 * 前端只做**展示层显隐**（`Can` / `RequirePermission`），
 * **真正的拦截在后端**——隐藏按钮只是体验优化，不是安全边界。
 *
 * 四个权限点的风险层级差别很大，界面文案应据此区分：
 * `view` 中（含操作人 / IP / 行为轨迹）、`export` 高（可离线分析的人员行为档案）、
 * `platform:view` 高（可看全部租户）、`archive:manage` 极高（唯一能删除审计的入口）。
 */
export const AUDIT_PERMISSIONS = {
  LOG_VIEW: "audit:log:view",
  LOG_EXPORT: "audit:log:export",
  PLATFORM_VIEW: "audit:platform:view",
  ARCHIVE_MANAGE: "audit:archive:manage",
} as const;

export type AuditPermission = (typeof AUDIT_PERMISSIONS)[keyof typeof AUDIT_PERMISSIONS];
