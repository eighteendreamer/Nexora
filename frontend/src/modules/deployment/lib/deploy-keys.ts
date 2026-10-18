/**
 * Nexora_Deployment 的查询 key（集中一处 —— 参数进 key）。
 *
 * ⚠️ 为什么参数必须进 key：`["deployment","releases"]` 不带筛选参数会让
 * 「切了筛选却拿到上一份缓存」—— 而这看起来像「后端没按条件过滤」。
 */

export const deployKeys = {
  /** 全部（前缀 —— 用于批量失效）。 */
  all: ["deployment"] as const,

  /** 环境列表（不分页）。 */
  environments: () => [...deployKeys.all, "environments"] as const,

  /** 目标列表（筛选 + 分页）。 */
  targets: (environmentId: number | null, page: number, pageSize: number) =>
    [...deployKeys.all, "targets", environmentId, page, pageSize] as const,

  /** 目标详情。 */
  target: (id: number) => [...deployKeys.all, "targets", "detail", id] as const,

  /** 发布列表（筛选 + 分页）。 */
  releases: (
    filters: { environmentId: number | null; targetId: number | null; status: string | null },
    page: number,
    pageSize: number,
  ) =>
    [
      ...deployKeys.all,
      "releases",
      filters.environmentId,
      filters.targetId,
      filters.status,
      page,
      pageSize,
    ] as const,

  /** 发布详情。 */
  release: (id: number) => [...deployKeys.all, "releases", "detail", id] as const,

  /** 部署历史。 */
  steps: (id: number) => [...deployKeys.all, "releases", "detail", id, "steps"] as const,

  /** 限额。 */
  limits: () => [...deployKeys.all, "limits"] as const,
};
