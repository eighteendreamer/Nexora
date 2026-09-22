/**
 * 需求详情 TanStack Query 封装。
 *
 * **只被 `RequirementDetailPage` 使用一次**：五个标签与流转按钮组都从这一个
 * 查询结果取值，不再各自请求。理由不只是「少 4 次请求」，还有一处更隐蔽的：
 * 各自请求会**让五个标签看到五个不同的 `version`**——而 `version` 是乐观锁的
 * 依据，两个来源必然导致「在一个标签保存后，另一个标签再操作就 409」。
 *
 * ## 为什么没有像 M06 那样配一个 React Context
 *
 * M06 需要 `ProjectContext`，因为它的 Tab 是**独立路由**（`/projects/:id/members`
 * 等），每个 Tab 页是一个独立组件、拿不到 Layout 的数据。
 * M07 的五个标签是**同一个页面组件渲染的区块**（不是子路由），数据用 props
 * 直接传下去即可。加一层 Provider 只会多一个「必须包在 Provider 内」的运行时
 * 前置条件，却不会少传任何一个 prop——因此不加。
 *
 * 不可见时后端返回 404（**不区分「不存在」与「不可见」**，与 M06 的 D58 同构），
 * 由详情页转成整页的「需求不存在或你没有访问权限」。
 */
import { useQuery } from "@tanstack/react-query";

import { requirementApi } from "../api";

import { requirementKeys } from "./use-requirements";

/**
 * 需求详情。
 *
 * @param requirementId 需求标识（来自 URL；非法值时不发请求）
 */
export function useRequirementDetail(requirementId: number) {
  return useQuery({
    queryKey: requirementKeys.detail(requirementId),
    queryFn: () => requirementApi.detail(requirementId),
    enabled: Number.isFinite(requirementId) && requirementId > 0,
  });
}
