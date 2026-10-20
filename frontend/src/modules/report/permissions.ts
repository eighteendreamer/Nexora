/**
 * M18 的权限点（与后端 `@RequiresPermission` 逐字一致）。
 *
 * ⚠️ `run`（取数）与 `view`（看定义）分开；`export`（数据外带）与 `run` 分开。
 * ⚠️ 前端守卫只是体验优化 —— 真正的拦截在后端。
 */
export const REPORT_PERMISSIONS = {
  VIEW: "report:view",
  MANAGE: "report:manage",
  RUN: "report:run",
  EXPORT: "report:export",
} as const;
