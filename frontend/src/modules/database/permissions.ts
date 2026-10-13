/**
 * Nexora_Database 的权限点常量。
 *
 * 与后端 `@RequiresPermission` 的值**逐字一致**（`05-permission-matrix.md` §一），共 **3 个**。
 *
 * ## ⚠️⚠️ 两个权限点是高危，且「看」之一族对普通成员<u>一个都不给</u>（本项目第一例）
 *
 * | 权限点 | 危险在哪 |
 * |---|---|
 * | `database:connection:manage` | ⚠️ 决定**平台进程去连哪个 `host:port`**，且是**凭据的托管者** |
 * | `database:query:execute` | ⚠️ 能读该连接可达的**任意数据**（表数据 = 业务事实本体） |
 *
 * `TENANT_MEMBER` **连只读都不给**（`05` §2.1：表名/列名本身就是情报；
 * 成员侧栏**不出现**数据库入口——设计内）。租户要放开 = 自定义角色（权限点齐全，正向可配）。
 *
 * ## ⚠️ 前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒（403）。
 */
export const DATABASE_PERMISSIONS = {
  /** 看连接（无凭据）/ 元数据四层 / 历史 / limits / **测试连接**。 */
  VIEW: "database:connection:view",
  /** 连接与凭据的增改删（含启停）—— ⚠️ 高危。 */
  CONNECTION_MANAGE: "database:connection:manage",
  /** 执行只读 SQL —— ⚠️ 高危。 */
  QUERY_EXECUTE: "database:query:execute",
} as const;

export type DatabasePermission = (typeof DATABASE_PERMISSIONS)[keyof typeof DATABASE_PERMISSIONS];
