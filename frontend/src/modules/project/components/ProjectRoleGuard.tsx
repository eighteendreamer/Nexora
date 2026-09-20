import type { ReactNode } from "react";

import { PROJECT_ROLE_TOOLTIP, roleAtLeast } from "../permissions";

/**
 * 项目角色守卫（**组件，不是路由守卫**）。
 *
 * 判的是**纵向身份**（项目角色），与 `Can` 判的**横向能力**（权限点）是 AND 关系，
 * 因此两者可以嵌套：
 *
 * ```tsx
 * <Can permission={PROJECT_PERMISSIONS.ARCHIVE}>
 *   <ProjectRoleGuard atLeast="OWNER" role={myRole}>
 *     {(allowed) => <Button disabled={!allowed}>归档项目</Button>}
 *   </ProjectRoleGuard>
 * </Can>
 * ```
 *
 * **`children` 是渲染函数**（接收 `allowed`），因为两类不足的处理方式不同
 * （`07-ui-pages.md` §5.3、决策 D122）：
 *
 * | 要求 | 不足时 | 为什么 |
 * |---|---|---|
 * | `≥ OWNER` | **渲染禁用 + Tooltip「需项目负责人」** | 能一句话解释清楚，禁用比消失更可解释 |
 * | `≥ MEMBER` | **不渲染** | 「为什么我不是成员却能看到这个项目」要解释治理者规则，太长 |
 *
 * `≥ OWNER` 的禁用是**由本组件强制**的（用 `fieldset[disabled]` 包住 children）：
 * 如果只把 `allowed = false` 交给调用方，某个调用点忘记接就会渲染出一个可点的按钮——
 * 而这类遗漏不会被类型系统发现。用 `display: contents` 让 fieldset 不参与布局，
 * 因此表格单元格与 flex 行里的排版不受影响。
 */
export interface ProjectRoleGuardProps {
  /** 要求的最低项目角色。 */
  atLeast: "OWNER" | "MEMBER";
  /** 当前用户的真实项目角色；`null` 表示不是成员。 */
  role: string | null;
  /** 渲染函数；参数表示角色是否达标。 */
  children: (allowed: boolean) => ReactNode;
}

export function ProjectRoleGuard({ atLeast, role, children }: ProjectRoleGuardProps) {
  const allowed = roleAtLeast(role, atLeast);

  if (!allowed && atLeast === "MEMBER") {
    // ≥ MEMBER：不足时**不渲染**（决策 D122）
    return null;
  }

  if (!allowed) {
    // ≥ OWNER：渲染禁用 + Tooltip。fieldset 的 disabled 会传导到内部所有表单控件，
    // 因此调用方即使忘了用 allowed，也点不动。
    return (
      <fieldset disabled className="contents" title={PROJECT_ROLE_TOOLTIP}>
        {children(false)}
      </fieldset>
    );
  }

  return <>{children(true)}</>;
}
