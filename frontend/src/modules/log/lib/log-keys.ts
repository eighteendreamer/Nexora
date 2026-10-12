/**
 * Nexora_Log 的查询 key。
 *
 * ⚠️ **集中在一处**（与 M09–M12 同一约定）：key 散落在各页会让「失效重取」变成**猜**，
 * 而猜错的表现是「改了数据但列表没更新」—— **不报错**。
 */

export const logKeys = {
  /** 全部 key 的前缀（失效整模块用）。 */
  all: ["log"] as const,

  /** 上限（端点 9 —— 长时间不变，可久缓存）。 */
  limits: () => [...logKeys.all, "limits"] as const,

  /** 源列表（⚠️ 参数进 key —— 否则切服务器 / 翻页会拿到上一份）。 */
  sources: (serverId: number | null, page: number, pageSize: number) =>
    [...logKeys.all, "sources", serverId ?? "", page, pageSize] as const,

  /** 规则列表。 */
  rules: (page: number, pageSize: number) => [...logKeys.all, "rules", page, pageSize] as const,

  /** 检索（⚠️ **全部参数进 key** —— 否则改关键字不会重查）。 */
  search: (params: Record<string, unknown>) => [...logKeys.all, "search", params] as const,
};
