/**
 * 项目角色等级比较（<strong>平台级，跨模块唯一实现</strong>）。
 *
 * ## ⚠️ 为什么它在 `app/` 而不是 `modules/project/`
 *
 * 这套比较曾长期住在 `@/modules/project/permissions.ts`，而被 M07（需求）、
 * M08（任务）**从别的模块的目录**导入 —— 这是 `ROADMAP.md` §5.5 的
 * **TD-3**，也是它被登记的**第四次**：
 *
 * | 谁 | 在哪登记 | 内容 |
 * |---|---|---|
 * | M07 | `modules/requirement/permissions.ts` | 「建议上提，但本次硬约束是不改其它模块的文件」 |
 * | M08 | `modules/task/permissions.ts` | 「第二次」+ 触发条件「下一次允许改其它模块文件的交付」 |
 * | M09 | `modules/testcase/…` | 复用 M06 的 `ProjectRoleGuard`，因此**没有**再加一份 |
 * | `ROADMAP` §5.5 | TD-3 | 「建议 P1 收尾时上提」 |
 *
 * ⚠️ **四次登记是症状，不是解决方案**（`ROADMAP` 原话）。
 * 未上提的真实代价：**M06 的 `permissions.ts` 一旦重命名导出，两个模块同时编译失败**。
 *
 * 现在 P1（M01–M11）已交付、P2 第一批（M19/M20）也已交付 ——
 * 「不改其它模块的文件」这条硬约束的最自然解除时点已到（`ROADMAP` §5.5）。
 *
 * ## 与后端的关系
 *
 * **等级顺序必须与后端 `ProjectRole` 枚举同序**（`07-ui-pages.md` §8 对齐点 2）：
 * 顺序不一致会出现「前端显示按钮、后端拒绝」，而这类错位**很难排查**。
 * 后端顺序：`VIEWER(1) < MEMBER(2) < OWNER(3)`。
 */

/**
 * 项目角色等级。
 *
 * ⚠️ **必须与后端 `ProjectRole` 枚举同序**：`VIEWER(1) < MEMBER(2) < OWNER(3)`。
 */
export const PROJECT_ROLE_LEVELS = {
  VIEWER: 1,
  MEMBER: 2,
  OWNER: 3,
} as const;

/** 项目角色名（`VIEWER` / `MEMBER` / `OWNER`）。 */
export type ProjectRoleName = keyof typeof PROJECT_ROLE_LEVELS;

/**
 * 判断实际角色是否达到要求的最低角色。
 *
 * `actualRole` 为 `null`（不是项目成员）时**恒为 false** ——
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
  required: ProjectRoleName,
): boolean {
  if (actualRole === null || actualRole === undefined) {
    return false;
  }
  const actual = PROJECT_ROLE_LEVELS[actualRole as ProjectRoleName];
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
 * `RequirementRoleGuard` / `TaskRoleGuard` 与各页面直接比较角色的地方都走它，
 * 避免某个调用点忘记带上 `governor` 而悄悄退回旧行为
 * （缺陷 O-25 的根因就是「某处传的是 `roleAtLeast`」）。
 *
 * @param actualRole 当前用户在项目里的真实角色，`null` 表示不是成员
 * @param required   要求的最低角色
 * @param governor   当前用户是否因数据范围为 `ALL` 而等同 `OWNER`
 */
export function roleAtLeastOrGovernor(
  actualRole: string | null | undefined,
  required: ProjectRoleName,
  governor: boolean,
): boolean {
  return governor || roleAtLeast(actualRole, required);
}
