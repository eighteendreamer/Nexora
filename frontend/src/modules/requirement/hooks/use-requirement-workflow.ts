/**
 * 需求状态流转的 TanStack Query 封装（**9 个动作**）。
 *
 * ## 这个文件不实现状态机
 *
 * 状态机只有一份实现，在后端的 `RequirementStatusPolicy`
 * （`05-permission-matrix.md` §11.3：「前端自己维护状态机会造成两套状态机」）。
 * 前端只做两件事：
 *
 * 1. 把后端给的动作名映射成一次 HTTP 调用（路径与请求体）；
 * 2. 成功后让「列表 / 详情 / 树」的缓存失效。
 *
 * **按钮该不该出现**由 `allowedActions`（后端）决定，本文件**不判断状态**——
 * 因此即使前端算错了按钮的显隐，最坏结果也只是收到一次 409
 * `REQUIREMENT_STATUS_TRANSITION_INVALID`，而不是「状态被改坏」。
 *
 * ## 为什么 9 个动作用一个 `useMutation`
 *
 * | 方案 | 后果 |
 * |---|---|
 * | 9 个 `useMutation` | 按钮组要同时读 9 个 `isPending` / 9 个 `error`；任一动作失败时，其它 8 个的错误也要一起判空 |
 * | **一个 `useMutation` + 判别联合的 `vars`（本方案）** | 一个 `isPending`、一个 `error`，且 `variables.action` 直接给出「正在跑哪个动作」，按钮的 loading 态不需要额外状态 |
 *
 * 代价是 `mutationFn` 里有一个 `switch`——但它正是「动作名 → HTTP 调用」的
 * 唯一映射处，比散在 9 个 hook 里更容易核对完整性（`default` 分支用
 * `never` 收口，新增动作时**编译期就会报错**，而不是静默什么都不做）。
 */
import { useMutation, useQueryClient } from "@tanstack/react-query";

import { requirementApi } from "../api";
import type { RequirementSimpleAction } from "../lib/requirement-status-flow";
import type { RequirementAction, RequirementCancelResult, RequirementDetail } from "../types";

import { invalidateRequirementViews, requirementKeys } from "./use-requirements";

export type { RequirementSimpleAction };

/** 流转请求的入参（判别联合：`action` 决定还需要哪些字段）。 */
export type RequirementWorkflowVars =
  | { action: RequirementSimpleAction }
  | { action: "reopen" }
  | { action: "approve" }
  | { action: "reject"; rejectReason: string }
  | { action: "cancel"; cancelReason: string; cascadeCancel: boolean };

/** 执行一次流转调用。 */
async function runWorkflow(
  requirementId: number,
  version: number,
  vars: RequirementWorkflowVars,
): Promise<RequirementDetail | RequirementCancelResult> {
  switch (vars.action) {
    case "submit":
      return requirementApi.submit(requirementId, version);
    case "start-review":
      return requirementApi.startReview(requirementId, version);
    case "resubmit":
      return requirementApi.resubmit(requirementId, version);
    case "start":
      return requirementApi.start(requirementId, version);
    case "complete":
      return requirementApi.complete(requirementId, version);
    case "reopen":
      return requirementApi.reopen(requirementId, { version, confirmed: true });
    case "approve":
      return requirementApi.approve(requirementId, {
        version,
        confirmed: false,
        // 常规批准一律传 asGovernor: false（后端仅在「创建者离职的治理者自批例外通道」才要求 asGovernor=true + confirmed=true）
        asGovernor: false,
      });
    case "reject":
      return requirementApi.reject(requirementId, {
        rejectReason: vars.rejectReason,
        version,
      });
    case "cancel":
      return requirementApi.cancel(requirementId, {
        cancelReason: vars.cancelReason,
        cascadeCancel: vars.cascadeCancel,
        version,
        confirmed: true,
      });
    default: {
      // 穷尽性检查：新增动作而忘记在 `switch` 里处理时，这里编译期报错。
      const exhaustive: never = vars;
      throw new Error(`未处理的流转动作：${JSON.stringify(exhaustive)}`);
    }
  }
}

/** 流转动作的返回值里是否含详情（`cancel` 返回的是取消结果）。 */
function isDetail(
  result: RequirementDetail | RequirementCancelResult,
): result is RequirementDetail {
  return "allowedActions" in result;
}

/** 流转 hook 的返回值。 */
export interface RequirementWorkflow {
  /** 正在执行的动作；空闲时为 `null`（用于按钮的 loading 态）。 */
  runningAction: RequirementAction | null;
  /** 最近一次触发的动作（包含失败后保留，用于弹窗内归属错误展示）。 */
  lastAction: RequirementAction | null;
  /** 是否有流转正在进行。 */
  isPending: boolean;
  /** 最近一次失败。 */
  error: unknown;
  /** 清空错误（关闭对话框或重试前调用）。 */
  reset: () => void;
  /** 执行不需要额外入参的动作。 */
  runSimple: (action: RequirementSimpleAction) => void;
  /** 批准（治理者标记由 hook 内部带上）。 */
  approve: () => void;
  /** 重开（二次确认由调用方在对话框里做，到这里表示已确认）。 */
  reopen: () => void;
  /** 驳回（必填理由由对话框保证非空）。 */
  reject: (rejectReason: string) => void;
  /** 取消（必填理由 + 级联开关由对话框保证）。 */
  cancel: (cancelReason: string, cascadeCancel: boolean) => void;
}

/**
 * 流转失败后的回调（由调用方按错误码决定做什么）。
 *
 * 存在的理由：两处失败需要**页面级**的后续动作，而它们都不该写在 hook 里
 * （hook 不知道页面上有没有「未完成子需求」面板，也不知道详情怎么刷新）：
 *
 * | 错误码 | 后续动作 |
 * |---|---|
 * | `REQUIREMENT_STATUS_TRANSITION_INVALID` | 刷新详情（通常是「别人先操作了」，刷新后按钮组会更新） |
 * | `REQUIREMENT_CHILDREN_NOT_DONE` | 展开「未完成的子需求」列表 |
 *
 * 用回调而不是 `useEffect` 观察 `error`：effect 需要把 `error` 放进依赖，
 * 而 React Query 的 `error` 在重试与 reset 之间会变化多次，
 * 很容易写出「刷新两次」或「触发一次多余的请求」这类问题。
 */
export interface RequirementWorkflowHandlers {
  /** 流转成功后调用（用于关闭对话框）。 */
  onSucceeded?: (action: RequirementAction) => void;
  /** 流转失败后调用（含 4xx / 5xx 与网络错误）。 */
  onFailed?: (error: unknown) => void;
}

/**
 * 需求状态流转。
 *
 * @param requirementId 需求标识
 * @param version       当前详情的乐观锁版本（**必须来自详情响应**，不要自己维护）
 * @param asGovernor    是否以治理者身份操作（来自详情响应）
 * @param handlers      失败后的页面级回调（可选）
 */
export function useRequirementWorkflow(
  requirementId: number,
  version: number,
  _asGovernor: boolean,
  handlers?: RequirementWorkflowHandlers,
): RequirementWorkflow {
  const queryClient = useQueryClient();

  const mutation = useMutation({
    mutationFn: (vars: RequirementWorkflowVars) => runWorkflow(requirementId, version, vars),
    onSuccess: (result, vars) => {
      if (isDetail(result)) {
        // 六个动作直接返回详情：**原地写入缓存**，界面立刻更新，不需要一次额外的往返。
        // 保留上一次的 `degradations`——写操作不会改变降级状态，
        // 用空数组覆盖会让已经显示的降级提示突然消失（用户会以为依赖恢复了）。
        queryClient.setQueryData(requirementKeys.detail(requirementId), (previous: unknown) => {
          if (previous === undefined) {
            return undefined;
          }
          const cached = previous as { data: RequirementDetail; degradations: unknown[] };
          return { data: result, degradations: cached.degradations };
        });
      }
      // 列表与树里的状态徽标一定会变（这是流转的本质），因此无条件失效。
      invalidateRequirementViews(queryClient, requirementId);
      handlers?.onSucceeded?.(vars.action);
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
    approve: () => mutation.mutate({ action: "approve" }),
    reopen: () => mutation.mutate({ action: "reopen" }),
    reject: (rejectReason) => mutation.mutate({ action: "reject", rejectReason }),
    cancel: (cancelReason, cascadeCancel) =>
      mutation.mutate({ action: "cancel", cancelReason, cascadeCancel }),
  };
}
