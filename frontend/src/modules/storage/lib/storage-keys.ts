/**
 * Nexora_Storage 的查询键。
 *
 * 与 M06–M11 同形：**一个模块一个 `all` 前缀**，
 * 写操作失效整个模块的缓存 ——
 * 逐个列出要失效的 key 是「漏一个就出现某个视图不刷新」的写法。
 */
export const storageKeys = {
  /** 本模块全部缓存的根。 */
  all: ["storage"] as const,

  /** 对象列表（含筛选条件）。 */
  objects: (filter?: Record<string, unknown>) =>
    [...storageKeys.all, "objects", filter ?? {}] as const,

  /** 单个对象的详情。 */
  object: (id: number) => [...storageKeys.all, "object", id] as const,
};
