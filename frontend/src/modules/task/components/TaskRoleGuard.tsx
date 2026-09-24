import type { ReactNode } from "react";

import { roleAtLeastOrGovernor, TASK_ROLE_TOOLTIP } from "../permissions";

/**
 * 任务页的项目角色守卫（**组件，不是路由守卫**）。
 *
 * ## 与 M07 的 `RequirementRoleGuard` 是同一形态
 *
 * props 逐字相同（`{ atLeast, role, asGovernor, children: (allowed) => ReactNode }`），
 * 理由也一样：任务详情的 `myRole` 来自**任务详情响应**
 * （`TaskDetailResponse.myRole`），而详情页挂在 `/tasks/:taskId` 下、
 * **不在 M06 的 `ProjectLayout` 内**，拿不到 `ProjectContext`。
 * 既然数据来源不同，就自建一个，但**照同一 props 形态**写，
 * 避免两套写法分叉。
 *
 * ## 多出来的 `asGovernor`
 *
 * 治理者（数据范围为 `ALL`）在后端被视作隐式 `OWNER`（决策 D78），因此这里
 * 必须把它纳入判定——否则界面会隐藏按钮，而后端其实会放行
 * （用户会认为「功能坏了」，缺陷 O-25）。
 *
 * 它有两个来源，**语义完全相同**：
 *
 * | 使用位置 | `role` / `asGovernor` 来源 |
 * |---|---|
 * | 任务详情页（`/tasks/:taskId`） | `TaskDetailResponse` 的 `myRole` / `governor` |
 * | 项目内看板 / 缺陷 / 树（`/projects/:id/*`） | M06 `ProjectContext` 的 `myRole` / `governor` |
 *
 * 两处判定收在 M06 的 `roleAtLeastOrGovernor` 里（同一规则只有一个可信实现）。
 *
 * ## ⚠️ 动作按钮**不用**本组件
 *
 * `07-ui-pages.md` §4.2.1 的规则 3：状态流转按钮**不额外判断 `governor` / `myRole`**
 * ——后端已经把两者算进 `allowedActions` 了，前端再判一次就是第二套真相。
 * 因此 `TaskActionButtons` **不包**本组件。本组件只用于那些
 * **后端没有返回 `allowedActions`** 的写操作入口
 * （新建任务、改类型、移动、分配负责人、关联、工时、自定义字段），
 * 它们的放行条件是「权限点 + 项目角色」两项，角色这一项没有别的表达处。
 *
 * 禁用是**由本组件强制**的（用 `fieldset[disabled]` 包住 children）：
 * 如果只把 `allowed = false` 交给调用方，某个调用点忘记接就会渲染出一个可点的按钮
 * ——而这类遗漏不会被类型系统发现。`display: contents` 让 fieldset 不参与布局。
 */
export interface TaskRoleGuardProps {
  /** 要求的最低项目角色。 */
  atLeast: "OWNER" | "MEMBER";
  /** 当前用户在任务所属项目里的真实角色。 */
  role: string | null;
  /** 是否以治理者身份操作（治理者等同 `OWNER`）。 */
  asGovernor?: boolean;
  /** 渲染函数；参数表示角色是否达标。 */
  children: (allowed: boolean) => ReactNode;
}

export function TaskRoleGuard({ atLeast, role, asGovernor = false, children }: TaskRoleGuardProps) {
  const allowed = roleAtLeastOrGovernor(role, atLeast, asGovernor);

  if (allowed) {
    return <>{children(true)}</>;
  }

  return (
    <fieldset disabled className="contents" title={TASK_ROLE_TOOLTIP}>
      {children(false)}
    </fieldset>
  );
}
