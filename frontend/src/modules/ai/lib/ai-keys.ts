/** M22 的查询 key（参数进 key —— 否则切换筛选拿到的是上一个筛选的缓存）。 */
import type { InvocationPurpose } from "../types";

export const aiKeys = {
  all: ["ai"] as const,
  limits: () => [...aiKeys.all, "limits"] as const,
  usage: () => [...aiKeys.all, "usage"] as const,
  providers: () => [...aiKeys.all, "providers"] as const,
  analyses: (page: number) => [...aiKeys.all, "analyses", page] as const,
  analysis: (id: number) => [...aiKeys.all, "analyses", "detail", id] as const,
  proposals: (page: number) => [...aiKeys.all, "proposals", page] as const,
  proposal: (id: number) => [...aiKeys.all, "proposals", "detail", id] as const,
  invocations: (purpose: InvocationPurpose | null, page: number) =>
    [...aiKeys.all, "invocations", purpose, page] as const,
};
