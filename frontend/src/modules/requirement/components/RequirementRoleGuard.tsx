import type { ReactNode } from "react";

import { REQUIREMENT_ROLE_TOOLTIP, roleAtLeastOrGovernor } from "../permissions";

/**
 * 需求页的项目角色守卫（**组件，不是路由守卫**）。
 *
 * ## 为什么不能直接复用 M06 的 `ProjectRoleGuard`
 *
 * `07-ui-pages.md` §5.3 的查证结论（Q7）：M06 的 `ProjectRoleGuard` 是**纯展示组件**
 * （`role` 由 prop 传入，不从 `ProjectContext` 读），因此它本身可复用——
 * 但 M07 的 `myRole` 来自**需求详情响应**（`RequirementDetailResponse.myRole`），
 * 而需求详情页挂在 `/requirements/:id` 下、**不在 M06 的 `ProjectLayout` 内**，
 * 拿不到 `ProjectContext`。既然数据来源不同，就自建一个，但**照同一 props 形态**
 * （`{ atLeast, role, asGovernor, children: (allowed) => ReactNode }`）写，
 * 避免两套写法分叉。
 *
 * ## 多出来的 `asGovernor`
 *
 * 治理者（数据范围为 `ALL`）在后端被视作隐式 `OWNER`，因此这里必须把它纳入判定——
 * 否则界面会隐藏按钮，而后端其实会放行（用户会认为「功能坏了」，缺陷 O-25）。
 *
 * 它有两个来源，**语义完全相同**：
 *
 * | 使用位置 | `role` / `asGovernor` 来源 |
 * |---|---|
 * | 需求详情页（`/requirements/:id`） | `RequirementDetailResponse` 的 `myRole` / `asGovernor` |
 * | 项目内需求页（`/projects/:id/requirements*`） | M06 `ProjectContext` 的 `myRole` / `governor` |
 *
 * 两处判定收在 M06 的 `roleAtLeastOrGovernor` 里（同一规则只有一个可信实现）。
 *
 * ## 两类不足的处理方式不同（沿用 M06 §7.2 的判据）
 *
 * | 要求 | 不足时 | 为什么 |
 * |---|---|---|
 * | `≥ OWNER` | **渲染禁用 + Tooltip「需要项目负责人角色」** | 能一句话解释清楚 |
 * | `≥ MEMBER` | **渲染禁用 + Tooltip「需要项目成员角色」** | 与 M06 的「不渲染」**刻意不同**：M06 是「整个页面都不该看到」，而 M07 的流转按钮是**在需求详情页里**——用户已经能看到这条需求了，把按钮全部抹掉会让他以为「这条需求没有任何可做的操作」，而真实原因是角色不足。禁用 + 说明比消失更可解释 |
 *
 * 禁用是**由本组件强制**的（用 `fieldset[disabled]` 包住 children）：
 * 如果只把 `allowed = false` 交给调用方，某个调用点忘记接就会渲染出一个可点的按钮
 * ——而这类遗漏不会被类型系统发现。`display: contents` 让 fieldset 不参与布局。
 */
export interface RequirementRoleGuardProps {
  /** 要求的最低项目角色。 */
  atLeast: "OWNER" | "MEMBER";
  /** 当前用户在需求所属项目里的真实角色。 */
  role: string | null;
  /** 是否以治理者身份操作（治理者等同 `OWNER`）。 */
  asGovernor?: boolean;
  /** 渲染函数；参数表示角色是否达标。 */
  children: (allowed: boolean) => ReactNode;
}

export function RequirementRoleGuard({
  atLeast,
  role,
  asGovernor = false,
  children,
}: RequirementRoleGuardProps) {
  const allowed = roleAtLeastOrGovernor(role, atLeast, asGovernor);

  if (allowed) {
    return <>{children(true)}</>;
  }

  return (
    <fieldset disabled className="contents" title={REQUIREMENT_ROLE_TOOLTIP}>
      {children(false)}
    </fieldset>
  );
}
