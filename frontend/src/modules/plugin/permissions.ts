/**
 * M23 的权限点（与后端 `@RequiresPermission` 逐字一致）。
 *
 * ⚠️ 只有 2 个点：v1 的「登记为可用」不影响运行时（`01` D2308），
 * 拆 validate / enable 出来只是让权限表变长而没有对应的危险面差异（`05` §1.1）。
 */
export const PLUGIN_PERMISSIONS = {
  VIEW: "plugin:view",
  MANAGE: "plugin:manage",
} as const;
