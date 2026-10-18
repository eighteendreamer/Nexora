/**
 * Nexora_Deployment 的权限点常量。
 *
 * 与后端 `@RequiresPermission` 的值**逐字一致**（`05-permission-matrix.md` §一），共 **5 个**。
 *
 * ## ⚠️⚠️ 四个写权限点都是高危，危险面各不相同
 *
 * | 权限点 | 危险在哪 |
 * |---|---|
 * | `deployment:config:manage` | ⚠️ **改环境 = 改审批策略**（`PROTECTED → NORMAL` = 关掉审批）；**改目标 = 改在目标机跑什么命令** |
 * | `deployment:release:create` | ⚠️ **发起 = 把一次变更放进队列**（受保护环境还需别人批） |
 * | `deployment:release:approve` | ⚠️ **审批 = 放行一次生产变更**（四眼：不能批自己的） |
 * | `deployment:release:operate` | ⚠️ **执行 / 取消 / 回滚 = 真的动目标机** |
 *
 * ## ⚠️ 为什么 `create` / `approve` / `operate` 三点分开
 *
 * 三点对应**三个不同的人**：发起人、审批人、执行人。合并任意两点，
 * 四眼原则（`DEPLOY_SELF_APPROVAL`）就失去意义 —— 一个点既能发起又能批，
 * 租户就无法表达「这个人只能提，不能批」。
 *
 * ## ⚠️ 前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒。
 */
export const DEPLOY_PERMISSIONS = {
  /** 看环境 / 目标 / 发布 / 部署历史（含命令原文与输出）/ 限额。 */
  VIEW: "deployment:view",
  /** 环境与目标的增改删（⚠️ 高危：改环境 = 改审批策略；改目标 = 改跑什么命令）。 */
  CONFIG_MANAGE: "deployment:config:manage",
  /** 发起发布 / 发起回滚（⚠️ 高危）。 */
  RELEASE_CREATE: "deployment:release:create",
  /** 审批 / 拒绝（⚠️ 高危；受保护环境必需，且不能自批）。 */
  RELEASE_APPROVE: "deployment:release:approve",
  /** 开始执行 / 取消（⚠️ 高危：真的动目标机）。 */
  RELEASE_OPERATE: "deployment:release:operate",
} as const;

export type DeployPermission = (typeof DEPLOY_PERMISSIONS)[keyof typeof DEPLOY_PERMISSIONS];
