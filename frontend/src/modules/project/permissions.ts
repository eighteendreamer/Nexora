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
 * **治理者例外不在这里**：治理者不是「角色」，它是数据范围为 `ALL` 时后端给出的
 * 一个独立事实（决策 D78），由 {@link roleAtLeastOrGovernor} 合并。把治理者塞进
 * 本函数会让 `roleAtLeast(null, "OWNER")` 在治理者场景下返回 `true`，
 * 从而让「我的角色」与「判定结果」两件事纠缠在一起。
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
 * 判断「实际角色达标**或**当前用户是治理者」。
 *
 * 治理者（数据范围为 `ALL`）在后端被视作本项目内的隐式 `OWNER`（决策 D78），
 * 因此界面必须用同一个事实判定——否则会出现**界面挡住后端允许的操作**，
 * 且没有任何错误信息（缺陷 O-25：租户管理员在自己有权操作的项目里点不动任何按钮）。
 *
 * **这是「治理者等同 OWNER」在前端的唯一实现**：`ProjectRoleGuard` /
 * `RequirementRoleGuard` 与各页面直接比较角色的地方都走它，
 * 避免某个调用点忘记带上 `governor` 而悄悄退回旧行为。
 *
 * @param actualRole 当前用户在项目里的真实角色，`null` 表示不是成员
 * @param required   要求的最低角色
 * @param governor   当前用户是否因数据范围为 `ALL` 而等同 `OWNER`
 */
export function roleAtLeastOrGovernor(
  actualRole: string | null | undefined,
  required: keyof typeof PROJECT_ROLE_LEVELS,
  governor: boolean,
): boolean {
  return governor || roleAtLeast(actualRole, required);
}

/**
 * 「需项目负责人」的提示文案。
 *
 * `07-ui-pages.md` §7.2 的分界：`≥ OWNER` 用「渲染禁用 + Tooltip」
 * （能一句话解释「需项目负责人」）；`≥ MEMBER` 用「不渲染」
 * （「为什么我不是成员却能看到这个项目」要解释治理者规则，太长）。
 */
export const PROJECT_ROLE_TOOLTIP = "需要项目负责人角色（当前你的角色不足或不是项目成员）";
