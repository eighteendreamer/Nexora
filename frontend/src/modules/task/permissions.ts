/**
 * Nexora_Task 权限点常量（15 个）与任务页的角色等级判定。
 *
 * 与后端 `docs/modules/Nexora_Task/05-permission-matrix.md` §3.1 的 15 个权限点
 * **数量与拼写一一对应**（`05-permission-matrix.md` §12.1 用测试守住）。
 *
 * 前端只做**展示层显隐**（`Can` / `RequirePermission` / `TaskRoleGuard`），
 * **真正的拦截在后端**——隐藏按钮只是体验优化，不是安全边界。
 *
 * 三层判定是 **AND 关系**（`07-ui-pages.md` §7.1）：
 *
 * ```text
 * ① 权限点（横向能力）  task:cancel        → 「你能不能用『取消』这个功能」
 * ② 项目角色（纵向身份）≥ MEMBER + governor → 「在这个项目里你是谁」
 * ③ 状态（allowedActions）                 → 「现在这个状态允许做什么」
 * ```
 *
 * 第 ③ 层的来源是**后端的 `allowedActions`**——前端**不维护状态机副本**
 * （`01-module-design.md` §4.4.5）。因此任务详情页的动作按钮不额外判断
 * `governor` / `myRole`（`07-ui-pages.md` §4.2.1 的规则 3：后端已经把它们
 * 算进 `allowedActions` 了，前端再判一次就是第二套真相）。
 */

export const TASK_PERMISSIONS = {
  /** 查看任务列表 / 详情 / 看板 / 树 / 评论 / 附件 / 变更记录 / 工时 / 自定义字段。 */
  VIEW: "task:view",
  /** 创建任务或缺陷。 */
  CREATE: "task:create",
  /** 修改基本信息、`start`、`submit-review`、`complete`、`request-changes`、改类型。 */
  UPDATE: "task:update",
  /** 分配 / 变更 / 取消负责人。与 `UPDATE` 分离：「改标题」与「换人」是两件事。 */
  ASSIGN: "task:assign",
  /** 移动层级（改父，**会批量改后代路径**，动作风险「高」）。 */
  MOVE: "task:move",
  /** 取消任务（**终态，不可逆**，动作风险「高」）。 */
  CANCEL: "task:cancel",
  /** 重新打开（仅 Bug，会清空 `completedAt`）。 */
  REOPEN: "task:reopen",
  /** 确认修复（仅 Bug，**四眼原则**：不能由修复者本人执行）。 */
  VERIFY: "task:verify",
  /** 添加评论。 */
  COMMENT: "task:comment",
  /** 删除评论（**含他人评论**）。与 `COMMENT` 分开，否则每个能评论的人都能删别人的评论。 */
  COMMENT_DELETE: "task:comment:delete",
  /** 登记 / 更新附件元数据。 */
  ATTACHMENT: "task:attachment",
  /** 删除附件（**物理删除**元数据，动作风险「高」）。 */
  ATTACHMENT_DELETE: "task:attachment:delete",
  /** 关联 / 解除关联需求；挂 / 摘标签（**一个点管两组关联**，决策 D65）。 */
  LINK_MANAGE: "task:link:manage",
  /** 登记 / 修改 / 删除工时明细（**一个点管增删改**，决策 D66）。 */
  WORKLOG: "task:worklog",
  /** 写任务级自定义字段取值。 */
  CUSTOM_FIELD_MANAGE: "task:custom-field:manage",
} as const;

/** 本模块权限点取值。 */
export type TaskPermission = (typeof TASK_PERMISSIONS)[keyof typeof TASK_PERMISSIONS];

/**
 * 任务页所需的**最低项目角色**。
 *
 * 任务的「项目角色」与 M06 的**是同一套值**（后端 `TaskAccessGuard` 调的是
 * M06 的 `ProjectQueryFacade.projectRoleOf`），因此等级顺序必须一致：
 * 后端顺序：`VIEWER(1) < MEMBER(2) < OWNER(3)`。
 *
 * **决策的落地取舍**（与 M07 完全一致）：`07-ui-pages.md` §7.3 建议把
 * `roleAtLeast` / `PROJECT_ROLE_LEVELS` 上提到 `@/app/permissions/role-levels.ts`
 * （平台级），但上提必须改 M06 的 `permissions.ts`（改为 re-export），
 * 而本次交付的硬约束是**不改其它模块的文件**。因此这里**从 M06 导入**。
 *
 * 代价是 M08 依赖 M06 的前端目录；收益是**等级映射只有一份实现**
 * （复制一份到 M08 会立刻产生「两处各写一份、后端加角色时必然分叉」的问题）。
 *
 * **登记为跨模块待办（第二次）**：
 *   M07 交付时已登记（`modules/requirement/permissions.ts` 第 65–79 行），
 *   M08 再次确认未上提。上提目标：`@/app/permissions/role-levels.ts`。
 *   触发条件：下一次「允许改其它模块文件」的交付（或 M09 交付后一并做）。
 *   继续不上提的代价：M06 的 `permissions.ts` 被 M07/M08 依赖，
 *                     而它一旦重命名导出，两个模块**同时**编译失败。
 */
export {
  PROJECT_ROLE_LEVELS as TASK_ROLE_LEVELS,
  roleAtLeast,
  roleAtLeastOrGovernor,
} from "../project/permissions";

/**
 * 「需项目成员」的提示文案（`≥ MEMBER` 不足时**渲染禁用**，此文案用于
 * 「有权限点但角色不足」时对用户解释「为什么按钮在但点不动」）。
 *
 * 与 M06 的 `PROJECT_ROLE_TOOLTIP` 措辞不同：M06 只解释 `≥ OWNER` 一种情况
 * （`≥ MEMBER` 直接不渲染，用户看不到按钮，也就不需要文案）；
 * M08 的动作按钮与「新建任务」在角色不足时**渲染禁用**，因此需要这一条。
 */
export const TASK_ROLE_TOOLTIP = "需要项目成员角色（当前你不是该项目成员，或角色为观察者）";

/**
 * 「治理者」提示文案：数据范围为 `ALL` 的调用方在后端被视作隐式 `OWNER`（决策 D78）。
 *
 * 它**只用于显示**（`07-ui-pages.md` §4.2.1 的规则 3）：`allowedActions` 已由后端
 * 把治理者规则算进去了，前端不再用它做判定。显示它是为了让用户知道
 * 「我的操作会被记入审计」。
 */
export const TASK_GOVERNOR_NOTICE =
  "你的数据范围不受项目成员关系限制，因此项目角色不足时后端仍会放行写操作。这一点会记入审计。";

/**
 * 权限点 → 按钮文案（用于「缺权限点」时的 Tooltip）。
 *
 * `07-ui-pages.md` §7.2 的分界：**缺权限点 → 渲染禁用 + Tooltip「需要权限『XXX』，请联系管理员」**。
 * 文案里必须出现权限点编码：M03 的拒绝响应也带编码，用户拿着编码去找管理员时
 * 两边的说法才对得上。
 */
export const TASK_PERMISSION_LABELS: Record<string, string> = {
  [TASK_PERMISSIONS.VIEW]: "查看任务",
  [TASK_PERMISSIONS.CREATE]: "创建任务",
  [TASK_PERMISSIONS.UPDATE]: "修改任务",
  [TASK_PERMISSIONS.ASSIGN]: "分配负责人",
  [TASK_PERMISSIONS.MOVE]: "移动任务",
  [TASK_PERMISSIONS.CANCEL]: "取消任务",
  [TASK_PERMISSIONS.REOPEN]: "重新打开任务",
  [TASK_PERMISSIONS.VERIFY]: "确认修复",
  [TASK_PERMISSIONS.COMMENT]: "添加评论",
  [TASK_PERMISSIONS.COMMENT_DELETE]: "删除评论",
  [TASK_PERMISSIONS.ATTACHMENT]: "添加附件",
  [TASK_PERMISSIONS.ATTACHMENT_DELETE]: "删除附件",
  [TASK_PERMISSIONS.LINK_MANAGE]: "管理关联（需求 / 标签）",
  [TASK_PERMISSIONS.WORKLOG]: "登记工时",
  [TASK_PERMISSIONS.CUSTOM_FIELD_MANAGE]: "写自定义字段",
};

/**
 * 「缺权限点」的统一提示文案。
 *
 * @param permission 缺失的权限点
 * @returns 可读提示（含权限点编码）
 */
export function describeMissingPermission(permission: string): string {
  const label = TASK_PERMISSION_LABELS[permission] ?? permission;
  return `需要权限「${label}」（${permission}），请联系管理员开通`;
}
