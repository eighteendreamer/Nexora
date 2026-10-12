/**
 * Nexora_Monitor 的权限点常量。
 *
 * 与后端 `@RequiresPermission` 的值**逐字一致**（`05-permission-matrix.md` §一），共 **4 个**。
 *
 * ## ⚠️⚠️ 两个写权限点是**高危**，而它们的危险不在「改数据」
 *
 * | 权限点 | 危险在哪 |
 * |---|---|
 * | `monitor:probe:manage` | ⚠️ 它让平台**出站请求用户给的地址**（SSRF 面），且探测本身是**对目标的一次访问**（可能被目标方视为扫描） |
 * | `monitor:rule:manage` | ⚠️ 改一条规则会**静默改变告警行为** —— 「以为它在盯着」而实际没有，是**最坏的一类错误** |
 *
 * ## ⚠️ 4 个里只有 1 个是「读」
 *
 * `monitor:view` 是唯一的读权限点；其余 3 个都是写或动作。
 *
 * ## ⚠️⚠️ 本模块**没有**「登录用户天然可用」的端点
 *
 * 与 M20 的收件箱**刻意不同**：收件箱是「**我自己的**通知」，
 * 而监控数据是「**租户的**服务器状态」—— 租户**有理由**决定谁能看
 * （`04-api-contract` §1.1）。
 * 因此本模块的**每一个**端点都要权限点，`RequirePermission` 包在每一页上。
 *
 * ## ⚠️ 前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒。
 */
export const MONITOR_PERMISSIONS = {
  /** 查看总览 / 指标 / 探测项 / 告警 / 规则。 */
  VIEW: "monitor:view",
  /** 探测项的增改 + 立即探测一次（⚠️ 高危：会让平台出站请求）。 */
  PROBE_MANAGE: "monitor:probe:manage",
  /** 告警规则的增改（⚠️ 高危：会静默改变告警行为）。 */
  RULE_MANAGE: "monitor:rule:manage",
  /** 确认 / 静默告警。 */
  ALERT_HANDLE: "monitor:alert:handle",
} as const;

export type MonitorPermission = (typeof MONITOR_PERMISSIONS)[keyof typeof MONITOR_PERMISSIONS];
