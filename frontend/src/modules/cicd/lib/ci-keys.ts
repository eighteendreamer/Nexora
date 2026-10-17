/**
 * Nexora_CICD 的查询 key。
 *
 * ⚠️ **集中在一处**（与 M09–M17 同一约定）：key 散落在各页会让「失效重取」变成**猜**，
 * 而猜错的表现是「改了数据但列表没更新」—— **不报错**。
 *
 * ⚠️ **参数一律进 key** —— 否则翻页 / 切筛选会拿到上一份（`MEMORY.md` 的「假数据」一族）。
 */
export const ciKeys = {
  /** 全部 key 的前缀（失效整模块用）。 */
  all: ["ci"] as const,

  /** 上限（端点 25 —— 长时间不变，可久缓存）。 */
  limits: () => [...ciKeys.all, "limits"] as const,

  /** 仓库列表。 */
  repositories: (page: number, pageSize: number) =>
    [...ciKeys.all, "repositories", page, pageSize] as const,

  /** 流水线列表（⚠️ 本模块自己的表 —— 与 M10 无关）。 */
  pipelines: (page: number, pageSize: number) =>
    [...ciKeys.all, "pipelines", page, pageSize] as const,

  /** 流水线详情（端点 8）。 */
  pipeline: (id: number) => [...ciKeys.all, "pipeline", id] as const,

  /** 运行列表（⚠️ 三个筛选 + 分页全进 key）。 */
  runs: (filters: Record<string, unknown>, page: number, pageSize: number) =>
    [...ciKeys.all, "runs", filters, page, pageSize] as const,

  /** 运行详情（端点 13）。 */
  run: (id: number) => [...ciKeys.all, "run", id] as const,

  /** 变量列表。 */
  variables: (pipelineId: number | null, page: number, pageSize: number) =>
    [...ciKeys.all, "variables", pipelineId ?? "", page, pageSize] as const,

  /** 秘密列表。 */
  secrets: (pipelineId: number | null, page: number, pageSize: number) =>
    [...ciKeys.all, "secrets", pipelineId ?? "", page, pageSize] as const,

  /** 执行器（M10 投影）。 */
  runners: () => [...ciKeys.all, "runners"] as const,
};
