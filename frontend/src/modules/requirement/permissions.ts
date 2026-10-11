/**
 * Nexora_Requirement 权限点常量（15 个）与需求页的角色等级判定。
 *
 * 与后端 `docs/modules/Nexora_Requirement/05-permission-matrix.md` §3.2 的 15 个权限点
 * **数量与拼写一一对应**（`09-test-plan.md` §7.2 用测试守住）。
 *
 * 前端只做**展示层显隐**（`Can` / `RequirePermission` / `RequirementRoleGuard`），
 * **真正的拦截在后端**——隐藏按钮只是体验优化，不是安全边界。
 *
 * 两级判定是 **AND 关系**（`05-permission-matrix.md` §6.1）：
 *
 * ```text
 * 权限点（横向能力）  requirement:approve      → 「你能不能用『批准』这个功能」
 * 项目角色（纵向身份）≥ MEMBER                 → 「在这个项目里你是谁」
 * ```
 *
 * 需求页还要叠第三层：**状态是否允许该动作**（后端 `allowedActions`）。
 * 三层都用上才算「按钮的显示条件完整」（`07-ui-pages.md` §7.2）。
 */

export const REQUIREMENT_PERMISSIONS = {
  /** 查看需求列表 / 详情 / 树 / 评论 / 附件 / 变更记录 / 模板。 */
  VIEW: "requirement:view",
  /** 创建需求（含从模板创建）。 */
  CREATE: "requirement:create",
  /** 修改需求基本信息、开始开发、完成、重开。 */
  UPDATE: "requirement:update",
  /** 移动需求（改父，**会批量改后代的物化路径**，风险等级「高」）。 */
  MOVE: "requirement:move",
  /** 提交 / 重新提交。与 `APPROVE` 分离是**四眼原则的权限侧体现**。 */
  SUBMIT: "requirement:submit",
  /** 开始评审（接单）。 */
  REVIEW: "requirement:review",
  /** 批准（**会消耗研发资源**，风险等级「高」）。 */
  APPROVE: "requirement:approve",
  /** 驳回。与 `APPROVE` 分开是为了让「只能驳不能批」可表达（分级审批）。 */
  REJECT: "requirement:reject",
  /** 取消（可级联取消未完成的子需求）。 */
  CANCEL: "requirement:cancel",
  /** 添加评论。 */
  COMMENT: "requirement:comment",
  /** 删除评论（**含他人评论**）。与 `COMMENT` 分开，否则每个能评论的人都能删别人的评论。 */
  COMMENT_DELETE: "requirement:comment:delete",
  /** 登记 / 更新附件元数据。 */
  ATTACHMENT: "requirement:attachment",
  /** 删除附件。 */
  ATTACHMENT_DELETE: "requirement:attachment:delete",
  /** 写需求级自定义字段取值。 */
  CUSTOM_FIELD_MANAGE: "requirement:custom-field:manage",
  /** 需求模板的增删改（租户级配置，与项目角色无关）。 */
  TEMPLATE_MANAGE: "requirement:template:manage",
} as const;

/** 本模块权限点取值。 */
export type RequirementPermission =
  (typeof REQUIREMENT_PERMISSIONS)[keyof typeof REQUIREMENT_PERMISSIONS];

/**
 * 需求页所需的**最低项目角色**。
 *
 * 需求的项目角色与 M06 的项目角色是**同一套值**（后端 `RequirementAccessGuard`
 * 调的是 M06 的 `ProjectQueryFacade.projectRoleOf`），因此等级顺序必须一致：
 * 后端顺序：`VIEWER(1) < MEMBER(2) < OWNER(3)`。
 *
 * ✅ **已按 `07-ui-pages.md` §5.3 的<u>首选方案</u>上提**（2026-10-11，
 * `ROADMAP.md` §5.5 的 **TD-3**）—— 来源是
 * `@/app/permissions/role-levels.ts`（平台级），**不再**依赖 M06 的前端目录。
 *
 * ⚠️ 交付 M07 时这里写的是「备选方案 ①：从 `@/modules/project/permissions` 导入」，
 * 因为当时的硬约束是「不改其它模块的文件」。该约束在 P1 交付后已解除，
 * 四次登记（M07 / M08 / M09 / `ROADMAP` §5.5）到此结清。
 *
 * 改名成 `REQUIREMENT_ROLE_LEVELS` 只是**本模块的别名**，值仍是同一套
 * （调用方按模块语境读更清楚），⚠️ **不是**第二份实现。
 */
export {
  PROJECT_ROLE_LEVELS as REQUIREMENT_ROLE_LEVELS,
  roleAtLeast,
  roleAtLeastOrGovernor,
} from "@/app/permissions/role-levels";

/**
 * 「需项目成员」的提示文案（`≥ MEMBER` 不足时**不渲染**按钮，此文案用于
 * 「有权限点但角色不足」时对用户解释「为什么按钮在但点不动」）。
 *
 * 与 M06 的 `PROJECT_ROLE_TOOLTIP` 措辞不同：M06 只解释 `≥ OWNER` 一种情况
 * （`≥ MEMBER` 直接不渲染，用户看不到按钮，也就不需要文案）；
 * M07 的流转按钮是「有权限点、角色不足 → 渲染禁用」，因此需要这一条。
 */
export const REQUIREMENT_ROLE_TOOLTIP = "需要项目成员角色（当前你不是该项目成员，或角色为观察者）";

/** 「治理者」提示文案：数据范围为全部的调用方在后端被视作隐式 `OWNER`。 */
export const REQUIREMENT_GOVERNOR_NOTICE =
  "你正以管理员身份（治理者）操作。你的操作会被记录在审计中。";

/**
 * 权限点 → 按钮文案（用于「缺权限点」时的 Tooltip）。
 *
 * `07-ui-pages.md` §7.2 的分界：**缺权限点 → 渲染禁用 + Tooltip「需要权限『XXX』，请联系管理员」**。
 * 文案里必须出现权限点编码：M03 的拒绝响应也带编码（`10-open-questions.md` Q23），
 * 用户拿着编码去找管理员时两边的说法才对得上。
 */
export const REQUIREMENT_PERMISSION_LABELS: Record<string, string> = {
  [REQUIREMENT_PERMISSIONS.VIEW]: "查看需求",
  [REQUIREMENT_PERMISSIONS.CREATE]: "创建需求",
  [REQUIREMENT_PERMISSIONS.UPDATE]: "修改需求",
  [REQUIREMENT_PERMISSIONS.MOVE]: "移动需求",
  [REQUIREMENT_PERMISSIONS.SUBMIT]: "提交需求",
  [REQUIREMENT_PERMISSIONS.REVIEW]: "开始评审",
  [REQUIREMENT_PERMISSIONS.APPROVE]: "批准需求",
  [REQUIREMENT_PERMISSIONS.REJECT]: "驳回需求",
  [REQUIREMENT_PERMISSIONS.CANCEL]: "取消需求",
  [REQUIREMENT_PERMISSIONS.COMMENT]: "添加评论",
  [REQUIREMENT_PERMISSIONS.COMMENT_DELETE]: "删除评论",
  [REQUIREMENT_PERMISSIONS.ATTACHMENT]: "添加附件",
  [REQUIREMENT_PERMISSIONS.ATTACHMENT_DELETE]: "删除附件",
  [REQUIREMENT_PERMISSIONS.CUSTOM_FIELD_MANAGE]: "写自定义字段",
  [REQUIREMENT_PERMISSIONS.TEMPLATE_MANAGE]: "管理需求模板",
};

/**
 * 「缺权限点」的统一提示文案。
 *
 * @param permission 缺失的权限点
 * @returns 可读提示（含权限点编码）
 */
export function describeMissingPermission(permission: string): string {
  const label = REQUIREMENT_PERMISSION_LABELS[permission] ?? permission;
  return `需要权限「${label}」（${permission}），请联系管理员开通`;
}
