import { useState } from "react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { ApiError } from "@/lib/api-client";

import { useMoveRequirement } from "../hooks/use-requirement-mutations";
import { useRequirementTree } from "../hooks/use-requirement-tree";
import {
  describeRequirementError,
  findTreeNode,
  isConcurrentModification,
} from "../lib/requirement-format";
import { REQUIREMENT_LIMITS, REQUIREMENT_TREE_DEPTH_HINT, type RequirementDetail } from "../types";

import { RequirementParentPicker } from "./RequirementParentPicker";

/**
 * 移动需求对话框（**选新父 + 二次确认**）。
 *
 * ## 为什么单独一个对话框，而不是并入 `RequirementActionBar`
 *
 * `move` **不在 `allowedActions` 里**（`allowedActions` 只表达状态流转的 9 个动作），
 * 它是独立的 `POST /requirements/{id}/move`。因此它不能像 `submit` / `approve` 那样
 * 由「状态 + 权限」推导出按钮，必须由调用方（详情页）显式提供入口。
 *
 * ## 二次确认的内容必须包含「影响面」
 *
 * 移动会**批量改写后代的物化路径**（`path`），后端在响应里返回
 * `affectedDescendants`。因此确认步骤要写清「这是一次子树级别的改动」——
 * 只说「确定移动吗」会让用户以为只是改了一个字段。这也是「树视图不做拖拽」的
 * 理由（决策 D100）：拖拽的即时反馈与高危确认在体验上冲突。
 *
 * ## 树深超限在提交前就提示，但不阻止提交
 *
 * `depth` 是**目标父的深度 + 1**，超过 `REQUIREMENT_LIMITS.TREE_MAX_DEPTH` 时后端
 * 返回 409 `REQUIREMENT_TREE_DEPTH_EXCEEDED`。这里提前算出目标深度并给出提示，
 * 但**不禁用按钮**：上限来自租户配置，前端硬编码的值可能与后端不一致
 * （`types.ts` 的 `REQUIREMENT_LIMITS` 已记录这是降级），
 * 禁用会让「后端其实允许」的情况变成前端拦死。
 *
 * ## 并发冲突（决策 D106）：保留选择，刷新后由用户再次确认
 *
 * 版本不匹配时后端返回 409 `REQUIREMENT_CONCURRENT_MODIFICATION`。
 * 本对话框**不自动重试**：后端不允许跳过版本检查，自动重试等于绕过乐观锁
 * （会把用户的选择强加到别人刚改过的树上）。做法是——保留已选的新父、
 * 提示冲突、提供「刷新最新数据」；刷新后 `requirement.version` 变成最新值，
 * 用户再点一次「确认移动」即可。
 */
export interface RequirementMoveDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 当前需求详情（提供 `id` / `projectId` / `parentId` / `depth` / `version`）。 */
  requirement: RequirementDetail;
  /** 刷新需求详情（并发冲突时用；来自详情页的 `refresh`）。 */
  onRefresh?: () => void;
  /** 是否正在刷新详情。 */
  refreshing?: boolean;
  /** 移动成功后的回调（调用方据此如实反馈 `affectedDescendants`）。 */
  onMoved?: (affectedDescendants: number) => void;
}

export function RequirementMoveDialog({
  open,
  onOpenChange,
  requirement,
  onRefresh,
  refreshing = false,
  onMoved,
}: RequirementMoveDialogProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>移动需求</DialogTitle>
          <DialogDescription>
            改变这条需求在树里的位置。<strong>它的所有后代会被一起移动</strong>
            （层级关系不变，但路径会整体改写）。
          </DialogDescription>
        </DialogHeader>

        {/* 只在打开时挂载：关闭即卸载，下次打开时选择状态天然是干净的，
            不必用 useEffect 去 reset（那会引入一条 lint 抑制注释）。 */}
        {open ? (
          <RequirementMoveBody
            requirement={requirement}
            onRefresh={onRefresh}
            refreshing={refreshing}
            onMoved={onMoved}
            onClose={() => onOpenChange(false)}
          />
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

/** 对话框主体：持有选择状态与移动 mutation。 */
function RequirementMoveBody({
  requirement,
  onRefresh,
  refreshing,
  onMoved,
  onClose,
}: {
  requirement: RequirementDetail;
  onRefresh?: () => void;
  refreshing: boolean;
  onMoved?: (affectedDescendants: number) => void;
  onClose: () => void;
}) {
  const [newParentId, setNewParentId] = useState<number | null>(requirement.parentId);
  const [confirming, setConfirming] = useState(false);
  const move = useMoveRequirement(requirement.id);

  // 与 RequirementParentPicker 用**同一个 query key**（`tree(projectId, undefined, undefined)`），
  // TanStack Query 会复用缓存，因此这里不会多出一次请求——只是为了拿到目标父的 `depth`
  // 好提前算出移动后的层级。
  const tree = useRequirementTree(requirement.projectId ?? 0, {}, requirement.projectId !== null);
  const treeItems = tree.data?.data.items ?? [];
  const pickedParent = newParentId === null ? null : findTreeNode(treeItems, newParentId);

  const unchanged = newParentId === requirement.parentId;
  /** 移动后的层级：目标父深度 + 1；提升为顶层时是 0。 */
  const projectedDepth = pickedParent === null ? 0 : pickedParent.depth + 1;
  const depthExceeded = projectedDepth > REQUIREMENT_LIMITS.TREE_MAX_DEPTH;

  const conflict = isConcurrentModification(move.error);

  function confirm() {
    move.mutate(
      {
        newParentId,
        // 必填且为 true：后端未提供该标志时按 false 处理并返回 400，
        // 而不是「猜成提升为根」——猜错会把一棵子树挪到根下。
        parentProvided: true,
        version: requirement.version,
        confirmed: true,
      },
      {
        onSuccess: (result) => {
          onMoved?.(result.affectedDescendants);
          onClose();
        },
      },
    );
  }

  if (confirming) {
    return (
      <div className="space-y-4">
        <dl className="space-y-2 rounded-lg border p-3 text-sm">
          <div className="flex gap-2">
            <dt className="w-20 shrink-0 text-muted-foreground">需求</dt>
            <dd>
              <span className="font-mono text-xs">{requirement.code}</span>
              <span className="ml-2">{requirement.title}</span>
            </dd>
          </div>
          <div className="flex gap-2">
            <dt className="w-20 shrink-0 text-muted-foreground">原父需求</dt>
            <dd>
              {requirement.parentId === null
                ? "无（顶层）"
                : `#${requirement.parentId}（当前第 ${requirement.depth + 1} 层）`}
            </dd>
          </div>
          <div className="flex gap-2">
            <dt className="w-20 shrink-0 text-muted-foreground">新父需求</dt>
            <dd>
              {newParentId === null ? (
                "无（提升为顶层）"
              ) : (
                <>
                  {pickedParent === null ? (
                    <span className="font-mono text-xs">#{newParentId}</span>
                  ) : (
                    <>
                      <span className="font-mono text-xs">{pickedParent.code}</span>
                      <span className="ml-2">{pickedParent.title}</span>
                    </>
                  )}
                  <span className="ml-2 text-muted-foreground">
                    移动后为第 {projectedDepth + 1} 层
                  </span>
                </>
              )}
            </dd>
          </div>
        </dl>

        {depthExceeded ? (
          <Alert variant="destructive">
            <AlertTitle>可能超出层级上限</AlertTitle>
            <AlertDescription>
              {REQUIREMENT_TREE_DEPTH_HINT}，而这次移动会让它变成第 {projectedDepth + 1} 层。
              后端会拒绝并返回「层级超限」。这里的上限是前端兜底值，实际以服务端配置为准。
            </AlertDescription>
          </Alert>
        ) : null}

        <Alert>
          <AlertTitle>这次移动会改动整棵子树</AlertTitle>
          <AlertDescription>
            该需求的后代会跟着一起移动，它们的层级与路径都会被改写。
            具体影响了几个后代，会在移动成功后如实告知。
          </AlertDescription>
        </Alert>

        <MutationError error={move.error} conflict={conflict} />

        <DialogFooter>
          <Button variant="outline" disabled={move.isPending} onClick={() => setConfirming(false)}>
            返回修改
          </Button>
          <Button disabled={move.isPending} onClick={confirm}>
            {move.isPending ? "移动中…" : "确认移动"}
          </Button>
        </DialogFooter>

        {conflict && onRefresh !== undefined ? (
          <Button variant="secondary" disabled={refreshing} onClick={onRefresh}>
            {refreshing ? "刷新中…" : "刷新最新数据（保留我的选择）"}
          </Button>
        ) : null}
      </div>
    );
  }

  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <p className="text-sm font-medium">选择新的父需求</p>
        <RequirementParentPicker
          projectId={requirement.projectId}
          // 排除自己与自己的整个子树：把自己挂到自己的后代下会形成环
          currentRequirementId={requirement.id}
          value={newParentId}
          onChange={setNewParentId}
          allowRoot
          rootLabel="无父需求（提升为顶层）"
          id="requirement-move-parent"
        />
        <p className="text-xs text-muted-foreground">
          {REQUIREMENT_TREE_DEPTH_HINT}。只列出同一项目内的需求。
        </p>
      </div>

      {requirement.projectId === null ? (
        <Alert variant="destructive">
          <AlertTitle>这条需求没有关联项目</AlertTitle>
          <AlertDescription>
            没有项目就无法列出候选父需求，因此不能移动。请先为它关联项目。
          </AlertDescription>
        </Alert>
      ) : null}

      {depthExceeded ? (
        <Alert variant="destructive">
          <AlertTitle>目标层级可能超限</AlertTitle>
          <AlertDescription>
            移到这个父需求下会变成第 {projectedDepth + 1} 层，而{REQUIREMENT_TREE_DEPTH_HINT}
            。仍可提交，后端会给出最终判定。
          </AlertDescription>
        </Alert>
      ) : null}

      <MutationError error={move.error} conflict={conflict} />

      <DialogFooter>
        <Button variant="outline" onClick={onClose}>
          取消
        </Button>
        <Button disabled={unchanged || move.isPending} onClick={() => setConfirming(true)}>
          下一步：确认移动
        </Button>
      </DialogFooter>

      {unchanged ? (
        <p className="text-xs text-muted-foreground">
          当前选择的父需求与现状相同，改选之后才能继续。
        </p>
      ) : null}
    </div>
  );
}

/** 统一的错误呈现（并发冲突单独说明，其余走错误码文案）。 */
function MutationError({ error, conflict }: { error: unknown; conflict: boolean }) {
  if (error === null || error === undefined) {
    return null;
  }

  return (
    <div className="space-y-1">
      <p className={conflict ? "text-sm" : "text-sm text-destructive"}>
        {conflict
          ? "这条需求已被他人修改，你的移动尚未生效。你的选择已保留——刷新最新数据后请再次确认。"
          : describeRequirementError(error)}
      </p>
      {error instanceof ApiError ? (
        <p className="text-xs text-muted-foreground">
          错误码 {error.code}
          {error.traceId ? ` · 追踪号 ${error.traceId}` : ""}
        </p>
      ) : null}
    </div>
  );
}
