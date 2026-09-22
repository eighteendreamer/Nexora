/**
 * 本模块的路由路径构造器。
 *
 * ## 为什么单独一个文件
 *
 * 路径字符串被**很多**地方用到：列表行跳详情、面包屑跳祖先、子需求面板跳子项、
 * 「按项目筛选」跳项目内列表、错误态的「去模板管理」……
 * 若各写各的字面量，改一次路由（例如把 `/requirements/templates` 挪到
 * `/requirement-templates`）就会漏掉几处，而漏掉的那几处**不会编译报错**，
 * 只会在用户点击时 404。
 *
 * 集中在这里之后，`routes.tsx` 里的路由声明与这里的构造器是同一份约定的两个视图。
 * 两者仍然可能漂移（路由表是字符串，没有类型能强制它们一致），
 * 因此**新增路由时两处都要改**——这一点写在这里，而不是靠记忆。
 */

/** 需求池。 */
export const REQUIREMENT_POOL_PATH = "/requirements";

/** 模板管理。 */
export const REQUIREMENT_TEMPLATES_PATH = "/requirements/templates";

/** 需求详情。 */
export function requirementDetailPath(requirementId: number): string {
  return `/requirements/${requirementId}`;
}

/** 项目内需求列表。 */
export function projectRequirementListPath(projectId: number): string {
  return `/projects/${projectId}/requirements`;
}

/** 项目内需求树。 */
export function projectRequirementTreePath(projectId: number): string {
  return `/projects/${projectId}/requirements/tree`;
}
