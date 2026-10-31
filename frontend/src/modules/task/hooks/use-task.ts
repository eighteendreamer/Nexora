/**
 * 任务详情 TanStack Query 封装。
 *
 * **只被 `TaskDetailPage` 使用一次**：八个区块与流转按钮组都从这一个查询结果
 * 取值，不再各自请求。理由不只是「少 7 次请求」，还有一处更隐蔽的：
 * 各自请求会**让各区块看到不同的 `version`**——而 `version` 是乐观锁的依据，
 * 两个来源必然导致「在一个区块保存后，另一个区块再操作就 409」。
 *
 * ## 为什么没有像 M06 那样配一个 React Context
 *
 * M06 需要 `ProjectContext`，因为它的 Tab 是**独立路由**（`/projects/:id/members`
 * 等），每个 Tab 页是一个独立组件、拿不到 Layout 的数据。
 * M08 的八个区块是**同一个页面组件渲染的区块**（不是子路由），数据用 props
 * 直接传下去即可。加一层 Provider 只会多一个「必须包在 Provider 内」的运行时
 * 前置条件，却不会少传任何一个 prop——因此不加。
 *
 * ## `staleTime: 0`（决策 D89）
 *
 * `allowedActions` 是**快照**（`05-permission-matrix.md` §6.6）：它与真实状态之间
 * 必然有时间差。因此详情**不得**被缓存超过一个请求——
 * 每次进页面都重新拉，避免用户对着一个过期的按钮组操作。
 *
 * ## 与 M07 一致：详情**带 `degradations`**
 *
 * M07 的 `useRequirementDetail` 返回 `{data, degradations}` 的信封；
 * M08 的 `TaskController#detail` 在第 94 轮也补上了
 * `detailQueryService.degradations()`，因此这里返回的同样是**信封**。
 *
 * ⚠️ 本注释此前写的是「M08 的 `TaskController.detail` **没有传 `degradations`**，
 * 因此这里返回**裸详情**」——那句话在 2026-10-31 核对后端源码时已不成立：
 * 后端改了、前端注释没改，于是详情**继续用 `api.get`**，
 * 把后端刚补上的降级记录在客户端第一层就丢掉了。
 * 结论：注释里关于「后端有没有传」的断言必须能指向后端源码的某一行。
 *
 * 不可见时后端返回 404（**不区分「不存在」与「不可见」**，与 M06 的 D58 同构），
 * 由详情页转成整页的「任务不存在或你没有访问权限」。
 */
import { useQuery } from "@tanstack/react-query";

import { taskApi } from "../api";

import { taskKeys } from "./use-tasks";

/**
 * 任务详情。
 *
 * @param taskId 任务标识（来自 URL；非法值时不发请求）
 */
export function useTaskDetail(taskId: number) {
  return useQuery({
    queryKey: taskKeys.detail(taskId),
    queryFn: () => taskApi.detail(taskId),
    enabled: Number.isFinite(taskId) && taskId > 0,
    // `allowedActions` 是快照，不缓存（决策 D89）。
    staleTime: 0,
  });
}
