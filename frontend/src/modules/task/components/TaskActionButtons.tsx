import { AlertCircle, Info, RefreshCw } from "lucide-react";
import { useState } from "react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";

import { useTaskWorkflow } from "../hooks/use-task-workflow";
import {
  describeTaskError,
  explainNoActions,
  isStatusTransitionInvalid,
  isVerifySelfForbidden,
  isVersionConflict,
  isWrongTaskTypeForAction,
  shouldRefreshAfterFailure,
} from "../lib/task-format";
import {
  countUnknownActions,
  isTaskSimpleAction,
  orderAllowedActions,
  TASK_ACTION_META,
} from "../lib/task-status-flow";
import { TASK_GOVERNOR_NOTICE } from "../permissions";
import { supportsVerification, type TaskAction, type TaskDetail } from "../types";

import { TaskActionDialog } from "./TaskActionDialog";

/**
 * 任务的状态流转按钮组（**本页最重要的组件**）。
 *
 * ## 按钮的显示完全由后端的 `allowedActions` 决定
 *
 * 前端**不判断状态**（`05-permission-matrix.md` §11.3：前端自己维护状态机会造成
 * 两套状态机）。后端 `TaskStatusPolicy` 的注释写得很直白：「前端直接用它渲染按钮」。
 * 因此即使前端算错了显隐，最坏结果只是一次 409，而不是把状态改坏。
 *
 * ## `07-ui-pages.md` §4.2.1 的三条硬规则（**逐条落地**）
 *
 * | # | 规则 | 本组件的做法 |
 * |---|---|---|
 * | 1 | **只渲染 `allowedActions` 里的动作** | `orderAllowedActions(task.allowedActions)` 是唯一的动作来源 |
 * | 2 | **不渲染「禁用」的动作** | 没有 `disabled` 的动作按钮；`allowedActions` 里没有就是没有 |
 * | 3 | **不额外判断 `governor` / `myRole`** | **不包** `Can`、**不包** `TaskRoleGuard`——后端已经把两者算进 `allowedActions`，前端再判一次就是第二套真相（O-25 的反面） |
 *
 * 规则 3 是 M08 与 M07 的**一处刻意差异**：M07 的 `RequirementActionBar` 用
 * `Can` + `RequirementRoleGuard` 做了两层额外的禁用判定，因为 M07 的
 * `allowedActions` **不含**权限点与角色（它只表达状态）。M08 的
 * `allowedActions` 是**权限 ∩ 角色 ∩ 状态的交集**（`TaskStatusPolicy` 的
 * `allowedActions` 入参含 `role` 与 `permissions`），因此再判一次必然产生
 * 「后端放行、界面挡住」的 O-25 缺陷。**判定的层次不同，写法就必须不同。**
 *
 * ## `projectWritable` 只用于解释，不用于判定
 *
 * 项目归档时 `allowedActions` 已经是空数组，因此本组件不需要用
 * `projectWritable` 去禁用任何东西。它只在**按钮组已经为空**时用来回答
 * 「为什么一个按钮都没有」（`explainNoActions`）。
 *
 * ## 四眼原则（一处当前契约下的真实缺口）
 *
 * 决策 D99 要求后端在详情响应里补一个 `canVerify` 字段，让前端能在**点击前**
 * 禁用「确认修复」。**该字段目前不存在**（详情 DTO 只有 `allowedActions` /
 * `governor` / `myRole` / `assigneeActive`），因此「点击前禁用」在当前契约下
 * **无法实现**。本组件的处理（不假装能做到）：
 *
 * 1. 按钮照常可点；
 * 2. 收到 409 `TASK_VERIFY_SAME_AS_ASSIGNEE` 时给出**专门解释**，
 *    而不是通用错误提示——这是最容易被误认为 Bug 的一处；
 * 3. 当任务支持验证（Bug）时，按钮组下方**常驻**一句说明。
 *
 * ## 与 M07 的另一个差异：没有「未完成的子任务」列表
 *
 * M07 在 409 `REQUIREMENT_CHILDREN_NOT_DONE` 时会展开「哪几个子需求没完成」。
 * M08 **没有对应的错误码**——`TASK_STATUS_TRANSITION_INVALID` 的响应里
 * **不含未完成子任务的明细**（该明细在 M08 走独立读接口，契约 §14 D46）。
 * 因此这里只能如实说明「后端没有返回明细，请在『子任务』区块查看」，
 * **不假装能列出它们**。
 */
export interface TaskActionButtonsProps {
  task: TaskDetail;
  /** 重新拉取详情（流转失败后刷新用）。 */
  onRefresh: () => void;
  /** 是否正在重新拉取。 */
  refreshing?: boolean;
}

export function TaskActionButtons({ task, onRefresh, refreshing = false }: TaskActionButtonsProps) {
  const [dialogAction, setDialogAction] = useState<TaskAction | null>(null);

  const workflow = useTaskWorkflow(task.id, task.version, {
    onFailed: (error) => {
      // 409「状态不允许」/ 409「版本冲突」：我手上的详情已经不可信 → 立刻刷新，
      // 让按钮组与状态徽标跟上。不做静默刷新：错误提示里会写明已为你刷新。
      if (shouldRefreshAfterFailure(error)) {
        onRefresh();
      }
    },
  });

  const actions = orderAllowedActions(task.allowedActions);
  const unknownCount = countUnknownActions(task.allowedActions);

  const handleClick = (action: TaskAction) => {
    workflow.reset();

    if (isTaskSimpleAction(action)) {
      workflow.runSimple(action);
      return;
    }
    // 其余三个动作（打回 / 重开 / 取消）都要理由，统一走对话框
    setDialogAction(action);
  };

  const confirmFromDialog = (action: TaskAction, reason: string) => {
    if (action === "request-changes") {
      workflow.requestChanges(reason);
      return;
    }
    if (action === "reopen") {
      workflow.reopen(reason);
      return;
    }
    if (action === "cancel") {
      workflow.cancel(reason);
      return;
    }
    // 需要理由的三个动作之外的动作不该走到对话框；真走到了就按「无入参」提交，
    // 而不是静默什么都不做（后者会让用户以为按钮坏了）。
    if (isTaskSimpleAction(action)) {
      workflow.runSimple(action);
    }
  };

  const error = workflow.error;
  const verifyBlocked = isVerifySelfForbidden(error);
  const wrongType = isWrongTaskTypeForAction(error);
  const staleState = isStatusTransitionInvalid(error);
  const conflict = isVersionConflict(error);

  return (
    <section className="space-y-3" aria-label="状态流转">
      {task.governor ? (
        <Alert>
          <Info />
          <AlertTitle>你正以管理员身份（治理者）操作</AlertTitle>
          <AlertDescription>{TASK_GOVERNOR_NOTICE}</AlertDescription>
        </Alert>
      ) : null}

      {actions.length === 0 ? (
        <p className="text-sm text-muted-foreground">{explainNoActions(task)}</p>
      ) : (
        <div className="flex flex-wrap items-center gap-2">
          {actions.map((action) => {
            const meta = TASK_ACTION_META[action];
            const Icon = meta.icon;
            const running = workflow.runningAction === action;

            return (
              <Button
                key={action}
                variant={meta.primary ? "default" : meta.destructive ? "destructive" : "outline"}
                size="sm"
                disabled={workflow.isPending}
                title={meta.description}
                data-action={action}
                onClick={() => handleClick(action)}
              >
                <Icon />
                {running ? "处理中…" : meta.label}
              </Button>
            );
          })}

          <Button
            variant="ghost"
            size="sm"
            className="ml-auto"
            disabled={refreshing}
            title="重新拉取任务详情（状态、可执行操作、版本号都会更新）"
            onClick={onRefresh}
          >
            <RefreshCw />
            {refreshing ? "刷新中…" : "刷新"}
          </Button>
        </div>
      )}

      {/*
        四眼原则的常驻说明：D99 的 `canVerify` 字段后端尚未返回，
        因此无法在点击前禁用，只能把规则写在这里 + 失败时给出专门解释。
        只在任务支持验证（Bug）时显示——非 Bug 任务根本没有这一步，
        对它们显示这句话会让用户去找一个不存在的按钮。
      */}
      {supportsVerification(task.taskType) ? (
        <p className="text-xs text-muted-foreground">
          「确认修复」不能由负责人本人执行（四眼原则），治理者也不豁免。当前接口未返回
          「我是否可以确认修复」的标记，因此按钮不会提前禁用——若你正好是负责人，
          点击后会收到明确说明。
        </p>
      ) : null}

      {unknownCount > 0 ? (
        <p className="text-xs text-muted-foreground">
          后端还提供了 {unknownCount} 个前端不认识的动作，已忽略。这通常意味着前端版本较旧，
          请升级后再试。
        </p>
      ) : null}

      {error !== null && error !== undefined ? (
        <Alert variant="destructive">
          <AlertCircle />
          <AlertTitle>
            {verifyBlocked
              ? "不能由负责人本人确认修复"
              : wrongType
                ? "这个动作不适用于当前类型"
                : staleState
                  ? "状态已变化"
                  : conflict
                    ? "任务已被他人修改"
                    : "操作未完成"}
          </AlertTitle>
          <AlertDescription className="space-y-2">
            <p>{describeTaskError(error)}</p>

            {verifyBlocked ? (
              <p className="text-xs opacity-80">
                这是四眼原则的要求（修复与确认必须由不同的人完成），不是权限配置问题。
                请让其他有「确认修复」权限的同事处理。
              </p>
            ) : null}

            {wrongType ? (
              <p className="text-xs opacity-80">
                「确认修复」与「重新打开」只对缺陷（Bug）可用。如需改变类型，
                请用「变更类型」（高危操作，需要二次确认）。
              </p>
            ) : null}

            {staleState ? (
              <p className="text-xs opacity-80">
                已为你刷新最新状态，请确认当前状态后再操作。
                {refreshing ? "（刷新中…）" : null}
                <br />
                如果这次失败的原因是「还有未完成的子任务」，后端<strong>没有</strong>返回明细，
                请到「子任务」区块自行确认。
              </p>
            ) : null}

            {conflict ? (
              <p className="text-xs opacity-80">
                你的版本号已过期。平台在错误响应里<strong>不返回最新版本号</strong>
                ，因此只能整页重载 ——刷新后请重新确认你要执行的动作。
                {refreshing ? "（刷新中…）" : null}
              </p>
            ) : null}
          </AlertDescription>
        </Alert>
      ) : null}

      <TaskActionDialog
        action={dialogAction}
        onOpenChange={(open) => {
          if (!open) {
            setDialogAction(null);
          }
        }}
        task={task}
        submitting={workflow.isPending}
        error={dialogAction !== null && workflow.runningAction === dialogAction ? error : null}
        onConfirm={(action, reason) => {
          confirmFromDialog(action, reason);
        }}
      />
    </section>
  );
}
