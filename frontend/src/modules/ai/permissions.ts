/**
 * M22 的权限点（与后端 `@RequiresPermission` 逐字一致）。
 *
 * ⚠️⚠️ `invoke`（发数据 + 花钱）与 `sql:execute`（真的读库）**必须分开** ——
 * 合并 = 「让 AI 生成一条 select * from 员工表，然后自己点执行」，
 * 只读白名单挡得住写操作，挡不住 PII 被读出来（`05` §1.1）。
 *
 * ⚠️⚠️ `MANAGE` 是**平台级**（`ai:platform:manage`，2026-10-31 由 `ai:manage` 改名）：
 * provider 的 `baseUrl` 决定**全部租户**的数据发给谁，租户角色**不持有**它 ——
 * 因此 `AiOverviewPage` 的「新建 / 编辑模型配置」按钮对租户自动隐藏（`Can` 判 false），
 * AI 设置页对租户变成**只读**。这是刻意的，不是权限漏配（`OPEN-DECISIONS.md` O-58）。
 */
export const AI_PERMISSIONS = {
  VIEW: "ai:view",
  MANAGE: "ai:platform:manage",
  INVOKE: "ai:invoke",
  SQL_EXECUTE: "ai:sql:execute",
} as const;
