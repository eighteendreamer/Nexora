/**
 * Nexora_Artifact 的查询 key（集中一处 —— 参数进 key）。
 *
 * ⚠️ 为什么参数必须进 key：`["artifact","artifacts"]` 不带筛选会让
 * 「切了筛选却拿到上一份缓存」—— 看起来像「后端没按条件过滤」。
 */

export const artifactKeys = {
  /** 全部（前缀 —— 用于批量失效）。 */
  all: ["artifact"] as const,

  /** 仓库列表（不分页）。 */
  repositories: () => [...artifactKeys.all, "repositories"] as const,

  /** 制品列表（筛选 + 分页）。 */
  artifacts: (filters: Record<string, unknown>, page: number, pageSize: number) =>
    [...artifactKeys.all, "artifacts", filters, page, pageSize] as const,

  /** 制品详情。 */
  artifact: (id: number) => [...artifactKeys.all, "artifacts", "detail", id] as const,

  /** 限额。 */
  limits: () => [...artifactKeys.all, "limits"] as const,
};
