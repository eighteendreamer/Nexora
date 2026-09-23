import { createContext, useContext } from "react";

import type { ProjectDetail } from "./types";

/**
 * 项目详情上下文。
 *
 * `ProjectLayout` 请求一次 `GET /projects/{id}` 后通过本上下文向下提供，
 * 各个 Tab 页从这里取项目、我的角色与归档状态——**不再各自请求**。
 *
 * | 方案 | 后果 |
 * |---|---|
 * | 每个 Tab 页各自 `GET /projects/{id}` | 切 Tab 时重复请求（4 个 Tab = 4 次请求），且切换时数据重新加载会有闪烁 |
 * | **Layout 请求一次 + Context（本方案）** | 一次请求、切 Tab 无闪烁。代价是 Tab 页**不能独立存在**（必须嵌在 Layout 里）——它们本来也不该独立存在 |
 *
 * 本文件刻意**只导出非组件**（与 `app/permissions/permission-context.ts` 同一处理）：
 * 组件与 Hook 放在同一文件会触发 `react-refresh/only-export-components` 警告。
 */

export interface ProjectContextValue {
  /** 项目详情（已含成员 / 自定义字段 / 文档链接）。 */
  project: ProjectDetail;
  /**
   * 当前用户在本项目里的**真实成员角色**；不是成员时为 `null`。
   *
   * **不含「治理者」**：数据范围为 `ALL` 的调用方在后端被视作隐式 `OWNER`（决策 D78），
   * 那是 `governor`（见下）而不是成员角色。两者分开表达，界面才分得清
   * 「真的是成员」与「被治理者规则放行」。
   */
  myRole: string | null;
  /**
   * 是否因数据范围为 `ALL` 而在本项目内**等同 `OWNER`**（「治理者」，决策 D78）。
   *
   * **必须参与角色门禁**（`ProjectRoleGuard` / `roleAtLeast` 的调用点）：
   * 后端按治理者规则放行写操作，界面若只看 `myRole` 就会把按钮禁用——
   * 「界面挡住后端允许的操作」且没有任何错误信息（缺陷 O-25）。
   */
  governor: boolean;
  /** 项目是否已归档（用后端 `status` 字段判断，而不是 `archivedAt` 是否为空）。 */
  archived: boolean;
  /** 重新拉取项目详情（归档状态变化、并发冲突后刷新时用）。 */
  refresh: () => void;
  /** 是否正在重新拉取。 */
  refreshing: boolean;
}

export const ProjectContext = createContext<ProjectContextValue | null>(null);

/**
 * 读取项目上下文。
 *
 * @returns 项目上下文
 * @throws 未包裹在 `ProjectLayout` 内时抛出——这通常意味着某个 Tab 页被挂到了
 *         Layout 之外的路由下，是一个需要立刻暴露的接线错误
 */
export function useProjectContext(): ProjectContextValue {
  const context = useContext(ProjectContext);
  if (!context) {
    throw new Error("useProjectContext 必须在 ProjectLayout 内使用");
  }
  return context;
}
