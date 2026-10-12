/**
 * Nexora_Log 的权限点常量。
 *
 * 与后端 `@RequiresPermission` 的值**逐字一致**（`05-permission-matrix.md` §一），共 **3 个**。
 *
 * ## ⚠️⚠️ 两个写权限点都是**高危**，而它们的危险不在「改数据」
 *
 * | 权限点 | 危险在哪 |
 * |---|---|
 * | `log:source:manage` | ⚠️ 它决定**平台去目标机读什么** —— 新的读取面（`/etc/shadow` 也是「合法路径」） |
 * | `log:rule:manage` | ⚠️ 改一条规则会**静默改变告警行为** —— 「以为它在盯着」而实际没有 |
 *
 * ## ⚠️ 与 `monitor:` **刻意分成两个域**
 *
 * 「谁能看指标」（`monitor:view`）与「**谁能看日志正文**」（`log:view`）是两个能力 ——
 * 日志正文的敏感面更大（可能含业务数据），租户可能只想给其一。
 *
 * ## ⚠️ 前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒。
 */
export const LOG_PERMISSIONS = {
  /** 查看日志（检索）与源 / 规则列表。 */
  VIEW: "log:view",
  /** 日志源的增改 + 立即采集（⚠️ 高危：决定平台去目标机读什么）。 */
  SOURCE_MANAGE: "log:source:manage",
  /** 日志规则的增改（⚠️ 高危：会静默改变告警行为）。 */
  RULE_MANAGE: "log:rule:manage",
} as const;

export type LogPermission = (typeof LOG_PERMISSIONS)[keyof typeof LOG_PERMISSIONS];
