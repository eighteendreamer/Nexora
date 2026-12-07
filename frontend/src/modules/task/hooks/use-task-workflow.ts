/**
 * 任务状态流转的 TanStack Query 封装（**7 个动作**）。
 *
 * ## 这个文件不实现状态机
 *
 * 状态机只有一份实现，在后端的 `TaskStatusPolicy`（`05-permission-matrix.md`
 * §11.3：「前端自己维护状态机会造成两套状态机」）。前端只做三件事：
 *
 * 1. 把后端给的动作名映射成一次 HTTP 调用（路径与请求体）；
 * 2. 成功后把响应的字段**合并**进缓存的详情；
 * 3. 让「列表 / 看板 / 树」的缓存失效。
 *
 * **按钮该不该出现**由 `allowedActions`（后端）决定，本文件**不判断状态**——
 * 因此即使前端算错了按钮的显隐，最坏结果也只是收到一次 409
 * `TASK_STATUS_TRANSITION_INVALID`，而不是「状态被改坏」。
 *
 * ## 为什么 7 个动作用一个 `useMutation`
 *
 * | 方案 | 后果 |
 * |---|---|
 * | 7 个 `useMutation` | 按钮组要同时读 7 个 `isPending` / 7 个 `error`；任一动作失败时，其它 6 个的错误也要一起判空 |
 * | **一个 `useMutation` + 判别联合的 `vars`（本方案）** | 一个 `isPending`、一个 `error`，且 `variables.action` 直接给出「正在跑哪个动作」，按钮的 loading 态不需要额外状态 |
 *
 * 代价是 `mutationFn` 里有一个 `switch`——但它正是「动作名 → HTTP 调用」的
 * 唯一映射处，比散在 7 个 hook 里更容易核对完整性（`default` 分支用 `never`
 * 收口，新增动作时**编译期就会报错**，而不是静默什么都不做）。
 *
 * ## ⚠️ 关键差异：流转响应**不是完整详情**
 *
 * 契约 §4.2 说流转返回「完整详情」，但 `TaskTransitionController` 实际返回的是
 * `TaskTransitionResponse`——只有 `id` / `status` / `version` / 四个时间戳 /
 * `allowedActions`。因此这里**合并**而不是整体替换：整体替换会把 `title` /
 * `description` / `labels` / `children` 等字段抹掉。
 *
 * ## 三个动作需要一次后台刷新（响应里缺字段）
 *
 * | 动作 | 响应里缺什么 | 处理 |
 * |---|---|---|
 * | `cancel` | `cancelledReason` | 合并后**标记详情过期**，后台重新拉一次 |
 * | `reopen` | `reopenReason` | 同上 |
 * | `verify` | `verifiedByEmployeeId` | 同上 |
 * | `start` / `submit-review` / `complete` / `request-changes` | 无（详情里的这些字段不受影响） | 只合并，不刷新 |
 *
 * 「合并 + 后台刷新」而不是「只刷新」：前者让按钮组与状态徽标**立刻**更新
 * （决策 D89 的意图），后者会让用户盯着一个没反应的按钮等一次往返。
 * 也不是「只合并」——那样「取消理由」会显示成「（未记录）」，
 * 而用户明明刚填了理由。
 */
import { useMutation, useQueryClient } from "@tanstack/react-query";

import type { ApiEnvelope } from "@/lib/api-client";

import { taskApi } from "../api";
import type { TaskSimpleAction } from "../lib/task-status-flow";
import type { TaskAction, TaskDetail, TaskTransitionResult } from "../types";

import { invalidateTaskViews, taskKeys } from "./use-tasks";

export type { TaskSimpleAction };

/** 流转请求的入参（判别联合：`action` 决定还需要哪些字段）。 */
export type TaskWorkflowVars =
  | { action: TaskSimpleAction }
  | { action: "request-changes"; reason: string }
  | { action: "reopen"; reason: string }
  | { action: "cancel"; reason: string };

/**
 * 响应里缺字段、需要一次后台刷新的动作。
 *
 * 抽成常量而不是在 `if` 里写字面量：新增动作时「它是否需要刷新」是一个
 * 必须回答的问题，放在这里能被一眼看到。
 */
const REFRESH_AFTER = new Set<TaskAction>(["cancel", "reopen", "verify"]);

/** 执行一次流转调用。 */
async function runWorkflow(
  taskId: number,
  version: number,
  vars: TaskWorkflowVars,
): Promise<{ result: TaskTransitionResult; action: TaskAction }> {
  switch (vars.action) {
    case "start":
      return { result: await taskApi.start(taskId, { version }), action: "start" };
    case "submit-review":
      return { result: await taskApi.submitReview(taskId, { version }), action: "submit-review" };
    case "complete":
      return { result: await taskApi.complete(taskId, { version }), action: "complete" };
    case "verify":
      return { result: await taskApi.verify(taskId, { version }), action: "verify" };
    case "request-changes":
      return {
        result: await taskApi.requestChanges(taskId, { reason: vars.reason, version }),
        action: "request-changes",
      };
    case "reopen":
      return {
        result: await taskApi.reopen(taskId, { reason: vars.reason, version }),
        action: "reopen",
      };
    case "cancel":
      // `confirmed: true` 是**必须的**：漏传会让后端返回 428
      // `CONFIRMATION_REQUIRED`（Core 的 `CommandSupport.requireConfirmed`）。
      // 走到这里说明用户已经在对话框里确认过了。
      return {
        result: await taskApi.cancel(taskId, { reason: vars.reason, version, confirmed: true }),
        action: "cancel",
      };
    default: {
      // 穷尽性检查：新增动作而忘记在 `switch` 里处理时，这里编译期报错。
      const exhaustive: never = vars;
      throw new Error(`未处理的流转动作：${JSON.stringify(exhaustive)}`);
    }
  }
}

/** 流转 hook 的返回值。 */
export interface TaskWorkflow {
  /** 正在执行的动作；空闲时为 `null`（用于按钮的 loading 态）。 */
  runningAction: TaskAction | null;
  /** 最近一次触发的动作（包含失败后保留，用于弹窗内归属错误展示）。 */
  lastAction: TaskAction | null;
  /** 是否有流转正在进行。 */
  isPending: boolean;
  /** 最近一次失败。 */
  error: unknown;
  /** 清空错误（关闭对话框或重试前调用）。 */
  reset: () => void;
  /** 执行不需要额外入参的动作（`start` / `submit-review` / `complete` / `verify`）。 */
  runSimple: (action: TaskSimpleAction) => void;
  /** 打回（必填理由由对话框保证非空）。 */
  requestChanges: (reason: string) => void;
  /** 重新打开（二次确认由对话框做，必填理由由对话框保证非空）。 */
  reopen: (reason: string) => void;
  /** 取消（二次确认 + 必填理由由对话框保证；`confirmed` 由 hook 带上）。 */
  cancel: (reason: string) => void;
}

/**
 * 流转失败后的回调（由调用方按错误码决定做什么）。
 *
 * 存在的理由：两处失败需要**页面级**的后续动作，而它们都不该写在 hook 里
 * （hook 不知道页面上有没有「子任务」区块，也不知道详情怎么刷新）：
 *
 * | 错误码 | 后续动作 |
 * |---|---|
 * | `TASK_STATUS_TRANSITION_INVALID` | 刷新详情（通常是「别人先操作了」，刷新后按钮组会更新） |
 * | `TASK_VERSION_CONFLICT` | 刷新详情（O-16 之后响应里带了最新版本号，但状态流转是相对当前状态计算的，盲目重放不安全，因此仍以刷新为准） |
 *
 * 用回调而不是 `useEffect` 观察 `error`：effect 需要把 `error` 放进依赖，
 * 而 React Query 的 `error` 在重试与 reset 之间会变化多次，
 * 很容易写出「刷新两次」或「触发一次多余的请求」这类问题。
 */
export interface TaskWorkflowHandlers {
  /** 流转成功后调用（用于关闭对话框）。 */
  onSucceeded?: (action: TaskAction) => void;
  /** 流转失败后调用（含 4xx / 5xx 与网络错误）。 */
  onFailed?: (error: unknown) => void;
}

/**
 * 任务状态流转。
 *
 * @param taskId  任务标识
 * @param version 当前详情的乐观锁版本（**必须来自详情响应**，不要自己维护）
 * @param handlers 失败后的页面级回调（可选）
 */
export function useTaskWorkflow(
  taskId: number,
  version: number,
  handlers?: TaskWorkflowHandlers,
): TaskWorkflow {
  const queryClient = useQueryClient();

  const mutation = useMutation({
    mutationFn: (vars: TaskWorkflowVars) => runWorkflow(taskId, version, vars),
    onSuccess: ({ result, action }) => {
      // 原地合并到信封缓存的 `.data`：界面立刻更新，同时保留 `degradations` 与 `traceId`。
      queryClient.setQueryData<ApiEnvelope<TaskDetail>>(taskKeys.detail(taskId), (previous) => {
        if (previous === undefined || previous.data === undefined) {
          return previous;
        }
        return {
          ...previous,
          data: {
            ...previous.data,
            status: result.status,
            version: result.version,
            completedAt: result.completedAt,
            cancelledAt: result.cancelledAt,
            reopenedAt: result.reopenedAt,
            verifiedAt: result.verifiedAt,
            allowedActions: result.allowedActions,
          },
        };
      });

      // 三个动作的响应缺字段（理由 / 验证人），因此再让详情过期一次，
      // 由 React Query 在后台重新拉取。用户不会看到空白——合并后的数据仍在。
      if (REFRESH_AFTER.has(action)) {
        void queryClient.invalidateQueries({ queryKey: taskKeys.detail(taskId) });
      }

      // 列表 / 看板 / 树里的状态一定会变（这是流转的本质），因此无条件失效。
      // **不含详情**：详情已由上面的合并更新；三个缺字段的动作另行单独失效。
      invalidateTaskViews(queryClient);
      handlers?.onSucceeded?.(action);
    },
    onError: (error) => {
      handlers?.onFailed?.(error);
    },
  });

  return {
    runningAction: mutation.isPending ? mutation.variables.action : null,
    lastAction: mutation.variables?.action ?? null,
    isPending: mutation.isPending,
    error: mutation.error,
    reset: () => mutation.reset(),
    runSimple: (action) => mutation.mutate({ action }),
    requestChanges: (reason) => mutation.mutate({ action: "request-changes", reason }),
    reopen: (reason) => mutation.mutate({ action: "reopen", reason }),
    cancel: (reason) => mutation.mutate({ action: "cancel", reason }),
  };
}
