/**
 * M22 的权限点（与后端 `@RequiresPermission` 逐字一致）。
 *
 * ⚠️⚠️ `invoke`（发数据 + 花钱）与 `sql:execute`（真的读库）**必须分开** ——
 * 合并 = 「让 AI 生成一条 select * from 员工表，然后自己点执行」，
 * 只读白名单挡得住写操作，挡不住 PII 被读出来（`05` §1.1）。
 */
export const AI_PERMISSIONS = {
  VIEW: "ai:view",
  MANAGE: "ai:manage",
  INVOKE: "ai:invoke",
  SQL_EXECUTE: "ai:sql:execute",
} as const;
