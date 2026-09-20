/**
 * Nexora_Project 权限点常量（11 个）与项目角色等级比较。
 *
 * 与后端 `docs/modules/Nexora_Project/05-permission-matrix.md` §3.2 的 11 个权限点
 * **数量与拼写一一对应**（`09-test-plan.md` §7.2 用测试守住）。
 *
 * 前端只做**展示层显隐**（`Can` / `RequirePermission` / `ProjectRoleGuard`），
 * **真正的拦截在后端**——隐藏按钮只是体验优化，不是安全边界。
 *
 * 两级判定是 **AND 关系**（`05-permission-matrix.md` §6.1）：
 *
 * ```text
 * 权限点（横向能力）  project:archive        → 「你能不能用『归档』这个功能」
 * 项目角色（纵向身份）≥ OWNER                → 「在这个项目里你是谁」
 * ```
 *
 * 两者都要满足，因此组件可以嵌套：
 * `<Can permission={...}><ProjectRoleGuard atLeast="OWNER">…</ProjectRoleGuard></Can>`。
 */
export const PROJECT_PERMISSIONS = {
  /** 查看项目列表 / 详情 / 统计 / 自定义字段取值 / 文档链接。 */
  VIEW: "project:view",
  /** 创建项目。 */
  CREATE: "project:create",
  /** 修改项目基本信息、维护文档链接、**转移负责人**（含高危动作）。 */
  UPDATE: "project:update",
  /** 归档 / 恢复归档（高危）。 */
  ARCHIVE: "project:archive",
  /** 查看项目成员列表。**11 个权限点里唯一「读也独立」的点**（成员名单是敏感信息）。 */
  MEMBER_VIEW: "project:member:view",
  /** 添加 / 移除成员、变更成员项目角色（高危）。 */
  MEMBER_MANAGE: "project:member:manage",
  /** 迭代的增删改与状态流转。 */
  CYCLE_MANAGE: "project:cycle:manage",
  /** 里程碑的增删改与完成 / 重开。 */
  MILESTONE_MANAGE: "project:milestone:manage",
  /** 标签的增删改。 */
  LABEL_MANAGE: "project:label:manage",
  /** 项目视图（筛选配置）的增删改。 */
  VIEW_CONFIG_MANAGE: "project:view-config:manage",
  /** 写项目级自定义字段取值。 */
  CUSTOM_FIELD_MANAGE: "project:custom-field:manage",
} as const;

/** 本模块权限点取值。 */
export type ProjectPermission = (typeof PROJECT_PERMISSIONS)[keyof typeof PROJECT_PERMISSIONS];

/**
 * 项目角色等级。
 *
 * **必须与后端 `ProjectRole` 枚举同序**（`07-ui-pages.md` §8 对齐点 2）：
 * 顺序不一致会出现「前端显示按钮、后端拒绝」，而这类错位很难排查。
 * 后端顺序：`VIEWER(1) < MEMBER(2) < OWNER(3)`。
 */
export const PROJECT_ROLE_LEVELS = {
  VIEWER: 1,
  MEMBER: 2,
  OWNER: 3,
} as const;

/**
 * 判断实际角色是否达到要求的最低角色。
 *
 * `actualRole` 为 `null`（不是项目成员）时**恒为 false**——
 * 与后端 `ProjectMembershipPolicy.requireAtLeast` 对 `null` 的处理一致。
 *
 * **治理者例外不在这里**：数据范围为 `ALL` 的调用方在后端被视作隐式 `OWNER`
 * （决策 D78），但**响应里没有 `governor` 字段**，前端无从判断。
 * 因此这里只按真实角色判定，界面上会解释「按钮被隐藏但后端可能放行」。
 *
 * @param actualRole 当前用户在项目里的角色，`null` 表示不是成员
 * @param required   要求的最低角色
 */
export function roleAtLeast(
  actualRole: string | null | undefined,
  required: keyof typeof PROJECT_ROLE_LEVELS,
): boolean {
  if (actualRole === null || actualRole === undefined) {
    return false;
  }
  const actual = PROJECT_ROLE_LEVELS[actualRole as keyof typeof PROJECT_ROLE_LEVELS];
  if (actual === undefined) {
    // 不认识的角色值（后端将来新增）→ 保守判定为不足，而不是抛错
    return false;
  }
  return actual >= PROJECT_ROLE_LEVELS[required];
}

/**
 * 「需项目负责人」的提示文案。
 *
 * `07-ui-pages.md` §7.2 的分界：`≥ OWNER` 用「渲染禁用 + Tooltip」
 * （能一句话解释「需项目负责人」）；`≥ MEMBER` 用「不渲染」
 * （「为什么我不是成员却能看到这个项目」要解释治理者规则，太长）。
 */
export const PROJECT_ROLE_TOOLTIP = "需要项目负责人角色（当前你的角色不足或不是项目成员）";
