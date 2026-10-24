import { AlertCircle, Info, RefreshCw } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";

import { useUnfinishedChildren } from "../hooks/use-requirement-tree";
import { useRequirementWorkflow } from "../hooks/use-requirement-workflow";
import {
  describeRequirementError,
  isChildrenNotDone,
  isSelfReviewForbidden,
  isStatusTransitionInvalid,
} from "../lib/requirement-format";
import {
  isRequirementSimpleAction,
  orderAllowedActions,
  REQUIREMENT_ACTION_META,
} from "../lib/requirement-status-flow";
import { describeMissingPermission, REQUIREMENT_GOVERNOR_NOTICE } from "../permissions";
import type { RequirementAction, RequirementDetail } from "../types";

import { RequirementCancelDialog } from "./RequirementCancelDialog";
import { RequirementRejectDialog } from "./RequirementRejectDialog";
import { RequirementRoleGuard } from "./RequirementRoleGuard";
import { RequirementStatusBadge } from "./RequirementStatusBadge";

/**
 * 需求的状态流转按钮组（**本页最重要的组件**）。
 *
 * ## 按钮的显示完全由后端的 `allowedActions` 决定
 *
 * 前端**不判断状态**（`05-ui-pages.md` §11.3：前端自己维护状态机会造成两套状态机）。
 * 后端 `RequirementStatusPolicy` 的注释写得很直白：「前端直接用它渲染按钮」。
 * 因此即使前端算错了显隐，最坏结果只是一次 409，而不是把状态改坏。
 *
 * ## 四层条件的 AND（`07-ui-pages.md` §7.2）
 *
 * | 层 | 不满足时 | 为什么这样处理 |
 * |---|---|---|
 * | ① `allowedActions` 含该动作 | **不渲染** | 解释它需要描述整个状态机，太长 |
 * | ② 权限点（`Can`） | **渲染为禁用 + Tooltip**「需要权限『批准需求』（requirement:approve）」 | 能一句话解释，且让用户知道**去找谁**（文案里带权限点编码） |
 * | ③ 项目角色 ≥ `MEMBER`（`RequirementRoleGuard`） | **渲染为禁用 + Tooltip**「需要项目成员角色」 | 与 M06 的「不渲染」刻意不同：用户已经能看到这条需求了，按钮全部消失会让他以为「没有任何可做的操作」 |
 * | ④ 项目已归档 | **渲染为禁用 + Tooltip**「项目已归档」 | 能一句话解释 |
 *
 * ②③④ 的差异只是「为什么不能点」，因此统一汇总成 `disabledReason` 放进 `title`。
 *
 * ## 四眼原则（决策 D99 的一个真实缺口）
 *
 * 决策 D99 要求后端在详情响应里补一个 `canReview` 字段，让前端能在**点击前**
 * 禁用「批准 / 驳回」。**该字段目前不存在**（详情 DTO 只有 `allowedActions` /
 * `myRole` / `asGovernor`），因此「点击前禁用」在当前契约下**无法实现**。
 *
 * 本组件的处理（不假装能做到）：
 *
 * 1. 按钮照常可点；
 * 2. 收到 403 `REQUIREMENT_SELF_REVIEW_FORBIDDEN` 时给出**专门解释**，
 *    而不是通用错误提示——这是最容易被误认为 Bug 的一处；
 * 3. 按钮组下方**常驻**一句说明，让用户提前知道这条规则存在。
 *
 * ## 为什么没有 `RequirementStatusConfirmDialog`
 *
 * `07-ui-pages.md` §5.2 列了它（用于重开与删除模板）。但仓库里**已经有**
 * `@/components/dialog/confirm-dialog`，它的能力（标题 / 描述 / 破坏性样式 /
 * 提交中 / 错误）完全覆盖这两个场景。再包一层「只是转发」的组件会多一个
 * 需要同步维护的空壳，因此这里**直接用共享的 `ConfirmDialog`**。
 * 删除模板处同理。
 */
export interface RequirementActionBarProps {
  requirement: RequirementDetail;
  /** 项目是否已归档；未知时传 `undefined`（需求池路径下拿不到 M06 的项目上下文）。 */
  archived?: boolean;
  /** 重新拉取详情（状态流转失败后刷新用）。 */
  onRefresh: () => void;
  /** 是否正在重新拉取。 */
  refreshing?: boolean;
}

/**
 * **评审类动作**（四眼原则只约束这两个）——决策 D99。
 *
 * ⚠️ 用 `Set` + 常量而不是在 JSX 里内联 `action === "approve" || action === "reject"`：
 * 状态机将来若新增评审类动作（如「二审」），这里加一处即可，不需要在禁用逻辑里再找一遍。
 */
const REVIEW_ACTIONS: ReadonlySet<RequirementAction> = new Set<RequirementAction>([
  "approve",
  "reject",
]);

export function RequirementActionBar({
  requirement,
  archived,
  onRefresh,
  refreshing = false,
}: RequirementActionBarProps) {
  const { can } = usePermission();
  const [dialogAction, setDialogAction] = useState<RequirementAction | null>(null);
  const [showUnfinished, setShowUnfinished] = useState(false);

  const workflow = useRequirementWorkflow(
    requirement.id,
    requirement.version,
    requirement.asGovernor,
    {
      onFailed: (error) => {
        // 409「状态不允许」：通常是别人先操作了 → 立刻刷新，让按钮组与状态徽标跟上。
        // 不做静默刷新：错误提示里会写明「已为你刷新最新状态」。
        if (isStatusTransitionInvalid(error)) {
          onRefresh();
        }
        // 409「还有子需求未完成」：展开未完成列表，而不是只给一句「不行」。
        if (isChildrenNotDone(error)) {
          setShowUnfinished(true);
        }
      },
    },
  );

  const unfinished = useUnfinishedChildren(requirement.id, showUnfinished);

  const actions = orderAllowedActions(requirement.allowedActions);

  const handleClick = (action: RequirementAction) => {
    workflow.reset();
    setShowUnfinished(false);

    if (isRequirementSimpleAction(action)) {
      workflow.runSimple(action);
      return;
    }
    // 其余四个动作都要额外入参或二次确认，统一走对话框
    setDialogAction(action);
  };

  const disabledReasonFor = (action: RequirementAction): string | undefined => {
    if (archived === true) {
      return "项目已归档，不能写需求。如需继续推进，请先让项目负责人恢复归档。";
    }
    if (!can(REQUIREMENT_ACTION_META[action].permission)) {
      return describeMissingPermission(REQUIREMENT_ACTION_META[action].permission);
    }
    // ⚠️ 四眼原则（决策 D99）：`canReview` 由**后端**算好（前端拿不到「当前用户的员工 id」）。
    //    只影响评审类动作 —— 其余动作不受创建者身份限制。
    if (!requirement.canReview && REVIEW_ACTIONS.has(action)) {
      return "不能评审自己创建的需求（四眼原则）。请让其他有评审权限的人处理。";
    }
    return undefined;
  };

  const error = workflow.error;
  const selfReviewBlocked = isSelfReviewForbidden(error);

  return (
    <section className="space-y-3" aria-label="状态流转">
      {requirement.asGovernor ? (
        <Alert>
          <Info />
          <AlertTitle>你正以管理员身份（治理者）操作</AlertTitle>
          <AlertDescription>{REQUIREMENT_GOVERNOR_NOTICE}</AlertDescription>
        </Alert>
      ) : null}

      {actions.length === 0 ? (
        <p className="text-sm text-muted-foreground">
          当前状态（{requirement.status}）下没有可执行的操作。
          {requirement.status === "CANCELLED"
            ? "需求已取消，这是终态。"
            : "如需继续推进，请先让有权限的人执行上一步流转。"}
        </p>
      ) : (
        <div className="flex flex-wrap items-center gap-2">
          {actions.map((action) => {
            const meta = REQUIREMENT_ACTION_META[action];
            const disabledReason = disabledReasonFor(action);
            const running = workflow.runningAction === action;

            return (
              <RequirementRoleGuardForAction
                key={action}
                requirement={requirement}
                action={action}
                disabledReason={disabledReason}
                running={running}
                pending={workflow.isPending}
                onClick={() => handleClick(action)}
                meta={meta}
              />
            );
          })}

          <Button
            variant="ghost"
            size="sm"
            className="ml-auto"
            disabled={refreshing}
            title="重新拉取需求详情（状态、可执行操作、版本号都会更新）"
            onClick={onRefresh}
          >
            <RefreshCw />
            {refreshing ? "刷新中…" : "刷新"}
          </Button>
        </div>
      )}

      {/*
        四眼原则的常驻说明：D99 的 `canReview` 字段后端尚未返回，
        因此无法在点击前禁用，只能把规则写在这里 + 失败时给出专门解释。
      */}
      <p className="text-xs text-muted-foreground">
        批准与驳回不能由需求的创建者本人执行（四眼原则）。 若你正是创建者，这两个按钮会
        <b>提前禁用</b>并说明原因（依据后端返回的
        <code>canReview</code>，决策 D99）。
      </p>

      {error !== null && error !== undefined ? (
        <Alert variant="destructive">
          <AlertCircle />
          <AlertTitle>{selfReviewBlocked ? "不能评审自己创建的需求" : "操作未完成"}</AlertTitle>
          <AlertDescription className="space-y-2">
            <p>{describeRequirementError(error)}</p>

            {selfReviewBlocked ? (
              <p className="text-xs opacity-80">
                这是四眼原则的要求（提交与批准必须由不同的人完成），不是权限配置问题。
                请让其他有「批准需求 / 驳回需求」权限的同事处理。
              </p>
            ) : null}

            {isStatusTransitionInvalid(error) ? (
              <p className="text-xs opacity-80">
                已为你刷新最新状态，请确认当前状态后再操作。
                {refreshing ? "（刷新中…）" : null}
              </p>
            ) : null}
          </AlertDescription>
        </Alert>
      ) : null}

      {showUnfinished ? (
        <Alert variant="destructive">
          <AlertCircle />
          <AlertTitle>还有子需求未完成或未取消</AlertTitle>
          <AlertDescription className="space-y-2">
            {unfinished.isLoading ? (
              <p className="text-xs opacity-80">正在获取未完成的子需求…</p>
            ) : unfinished.isError ? (
              <p className="text-xs opacity-80">
                未能获取未完成子需求的列表（不影响你手工检查「子需求」标签）。
              </p>
            ) : (unfinished.data ?? []).length === 0 ? (
              <p className="text-xs opacity-80">
                未查询到未完成的子需求——可能是刚刚有人处理了，请刷新后重试。
              </p>
            ) : (
              <ul className="space-y-1">
                {(unfinished.data ?? []).map((child) => (
                  <li key={child.id} className="flex items-center gap-2 text-xs">
                    <a className="font-mono hover:underline" href={`/requirements/${child.id}`}>
                      {child.code}
                    </a>
                    <span className="truncate" title={child.title}>
                      {child.title}
                    </span>
                    <RequirementStatusBadge status={child.status} />
                  </li>
                ))}
              </ul>
            )}
            <p className="text-xs opacity-80">
              处理方式：先完成或取消这些子需求；或者改用「取消」并勾选「同时取消未完成的子需求」。
            </p>
          </AlertDescription>
        </Alert>
      ) : null}

      <RequirementRejectDialog
        open={dialogAction === "reject"}
        onOpenChange={(open) => setDialogAction(open ? "reject" : null)}
        requirement={requirement}
        submitting={workflow.isPending && workflow.runningAction === "reject"}
        error={workflow.runningAction === "reject" ? error : null}
        onConfirm={(rejectReason) => workflow.reject(rejectReason)}
      />

      <RequirementCancelDialog
        open={dialogAction === "cancel"}
        onOpenChange={(open) => setDialogAction(open ? "cancel" : null)}
        requirement={requirement}
        submitting={workflow.isPending && workflow.runningAction === "cancel"}
        error={workflow.runningAction === "cancel" ? error : null}
        onConfirm={(cancelReason, cascadeCancel) => workflow.cancel(cancelReason, cascadeCancel)}
      />

      {/* 重开：二次确认（`07-ui-pages.md` §6.3 第 1 项） */}
      <ConfirmDialog
        open={dialogAction === "reopen"}
        onOpenChange={(open) => setDialogAction(open ? "reopen" : null)}
        title="重开需求"
        description={`重开会把「${requirement.code}」从「已完成」退回「开发中」，它会重新出现在进行中的需求里。历史与评论不受影响。`}
        confirmText="确认重开"
        submitting={workflow.isPending && workflow.runningAction === "reopen"}
        error={workflow.runningAction === "reopen" ? error : null}
        onConfirm={() => workflow.reopen()}
      />

      {/* 批准：**不是**破坏性操作，但会消耗研发资源，因此给一次二次确认 */}
      <ConfirmDialog
        open={dialogAction === "approve"}
        onOpenChange={(open) => setDialogAction(open ? "approve" : null)}
        title="批准需求"
        description={`批准后「${requirement.code}」可以开始开发。${
          requirement.asGovernor ? "你正以管理员身份操作，本次批准会被记入审计。" : ""
        }`}
        confirmText="确认批准"
        submitting={workflow.isPending && workflow.runningAction === "approve"}
        error={workflow.runningAction === "approve" ? error : null}
        onConfirm={() => workflow.approve()}
      />
    </section>
  );
}

/**
 * 单个流转按钮（含 `Can` 与角色两层守卫）。
 *
 * 抽成内部组件而不是在 `map` 里内联：`RequirementRoleGuard` 的 children 是
 * **渲染函数**，嵌套在 `map` 里会让按钮的 JSX 缩进到四层以上，
 * 而这段 JSX 正是「四层条件 AND」的可读性所在——值得单独放。
 *
 * **刻意不导出**：它只服务本文件，导出会变成「看起来可以被复用」的假公共接口。
 */
interface RequirementRoleGuardForActionProps {
  requirement: RequirementDetail;
  action: RequirementAction;
  disabledReason: string | undefined;
  running: boolean;
  pending: boolean;
  onClick: () => void;
  meta: (typeof REQUIREMENT_ACTION_META)[RequirementAction];
}

function RequirementRoleGuardForAction({
  requirement,
  action,
  disabledReason,
  running,
  pending,
  onClick,
  meta,
}: RequirementRoleGuardForActionProps) {
  const Icon = meta.icon;

  return (
    <RequirementRoleGuard
      atLeast="MEMBER"
      role={requirement.myRole}
      asGovernor={requirement.asGovernor}
    >
      {() => (
        <Can
          permission={meta.permission}
          fallback={
            <Button
              variant="outline"
              size="sm"
              disabled
              title={describeMissingPermission(meta.permission)}
            >
              <Icon />
              {meta.label}
            </Button>
          }
        >
          <Button
            variant={meta.primary ? "default" : meta.destructive ? "destructive" : "outline"}
            size="sm"
            disabled={disabledReason !== undefined || pending}
            title={disabledReason ?? meta.description}
            onClick={onClick}
            data-action={action}
          >
            <Icon />
            {running ? "处理中…" : meta.label}
          </Button>
        </Can>
      )}
    </RequirementRoleGuard>
  );
}
