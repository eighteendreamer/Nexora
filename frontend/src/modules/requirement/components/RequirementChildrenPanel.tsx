import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Can } from "@/app/permissions/Can";

import { useRequirementTree } from "../hooks/use-requirement-tree";
import { describeDegradations, isVisibleScopeTruncated } from "../lib/requirement-format";
import { REQUIREMENT_PERMISSIONS } from "../permissions";
import {
  REQUIREMENT_LIMITS,
  REQUIREMENT_TREE_DEPTH_HINT,
  type RequirementDetail,
  type RequirementTreeNode,
} from "../types";

import { RequirementCode } from "./RequirementCode";
import { RequirementErrorState } from "./RequirementErrorState";
import { RequirementRoleGuard } from "./RequirementRoleGuard";
import { RequirementSkeleton } from "./RequirementSkeleton";
import { RequirementStatusBadge } from "./RequirementStatusBadge";
import { RequirementTypeBadge } from "./RequirementTypeBadge";

/**
 * 详情页「子需求」标签：**直接子需求列表 + 添加子需求**。
 *
 * ## 数据来源与文档不一致（第 9 处）
 *
 * `07-ui-pages.md` §4.2 写的来源是「详情接口的 `childCount` + 列表接口」，但：
 *
 * | 文档假设 | 实际 |
 * |---|---|
 * | 详情响应有 `childCount` | **没有**（`RequirementSummaryResponse` 才有，详情 DTO 里没有该字段） |
 * | 列表接口能按父需求筛 | **不能**（`GET /requirements` 的查询参数里没有 `parentId`，后端没有这个维度） |
 *
 * 唯一能拿到「某条需求的直接子需求」的接口是**树**：
 * `GET /projects/{projectId}/requirements/tree?rootId={id}&maxDepth=1`。
 * 传 `rootId` 时后端走物化路径前缀查询，返回**以该节点为根**的子树；
 * `maxDepth=1` 让它展开到直接子节点为止（`items[0]` 就是这条需求本身，
 * `items[0].children` 就是直接子需求）。
 *
 * 顺带说明两个必须注意的返回值：
 * - `childCount` 取 `items[0].childCount`（**直接**子需求数，来自节点）；
 *   不要用响应的 `total`——它是**整棵子树**的节点数，不是子需求数。
 * - 子树节点数超过 `requirement.tree.node-limit` 时后端**降级为只返回顶层**
 *   （`maxDepth` 被强制成 0），此时 `children` 是空的而 `childCount` 不是 0。
 *   界面必须区分「真的没有子需求」与「子树太大没展开」，否则用户会以为子需求丢了。
 *
 * ## 「添加子需求」在层级已满时必须说清原因
 *
 * `depth` 的上限是 2（共 3 层：史诗 → 需求 → 子需求）。当前需求已在第 3 层时，
 * 再加子需求必然被后端拒绝（`REQUIREMENT_TREE_DEPTH_EXCEEDED`）。
 * 这里**禁用按钮并说明为什么**，而不是让用户点一次、看一次报错——
 * 「按钮灰掉且没有解释」比报错更让人困惑。上限值来自前端兜底常量
 * （`REQUIREMENT_LIMITS` 已记录这是降级），因此文案里说明「实际以服务端配置为准」。
 */
export interface RequirementChildrenPanelProps {
  requirement: RequirementDetail;
  /** 标签是否处于激活状态（非激活时不发请求）。 */
  active: boolean;
  /** 打开「添加子需求」对话框（`parentId` 预填为当前需求）。 */
  onAddChild: () => void;
}

export function RequirementChildrenPanel({
  requirement,
  active,
  onAddChild,
}: RequirementChildrenPanelProps) {
  const projectId = requirement.projectId;
  const tree = useRequirementTree(
    projectId ?? 0,
    { rootId: requirement.id, maxDepth: 1 },
    active && projectId !== null,
  );

  /** 当前需求在树里的节点（`items[0]`）；项目不可见时为空。 */
  const rootNode: RequirementTreeNode | null = tree.data?.data.items[0] ?? null;
  const children = rootNode?.children ?? [];
  const childCount = rootNode?.childCount ?? 0;
  const degradations = tree.data?.degradations;
  const truncated = isVisibleScopeTruncated(degradations);

  /** 再加一层就会超出层级上限（`depth` 从 0 起）。 */
  const depthExhausted = requirement.depth + 1 > REQUIREMENT_LIMITS.TREE_MAX_DEPTH;
  /** 子需求数已达上限（前端兜底值，只作提示）。 */
  const countExhausted = childCount >= REQUIREMENT_LIMITS.CHILDREN_MAX_COUNT;

  const addDisabledReason = depthExhausted
    ? `${REQUIREMENT_TREE_DEPTH_HINT}，这条需求已在第 ${requirement.depth + 1} 层，不能再挂子需求。`
    : countExhausted
      ? `子需求数已达上限（${REQUIREMENT_LIMITS.CHILDREN_MAX_COUNT} 个）。`
      : null;

  if (projectId === null) {
    return (
      <Alert variant="destructive">
        <AlertTitle>这条需求没有关联项目</AlertTitle>
        <AlertDescription>
          子需求只能挂在同一个项目下，因此没有项目就无法列出或新增子需求。
        </AlertDescription>
      </Alert>
    );
  }

  if (tree.isPending) {
    return <RequirementSkeleton variant="list" rows={3} />;
  }

  if (tree.isError) {
    return (
      <RequirementErrorState
        error={tree.error}
        onRetry={() => void tree.refetch()}
        retrying={tree.isFetching}
        hint="子需求通过需求树接口读取。重试只重新读取这一块，不会影响页面上的其它标签。"
      />
    );
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">
          共 <span className="font-medium text-foreground">{childCount}</span> 个直接子需求
          {childCount > children.length && !truncated ? `（当前只列出 ${children.length} 个）` : ""}
        </p>

        <Can permission={REQUIREMENT_PERMISSIONS.CREATE}>
          <RequirementRoleGuard
            atLeast="MEMBER"
            role={requirement.myRole}
            asGovernor={requirement.asGovernor}
          >
            {() => (
              <Button
                size="sm"
                disabled={addDisabledReason !== null}
                title={addDisabledReason ?? undefined}
                onClick={onAddChild}
              >
                添加子需求
              </Button>
            )}
          </RequirementRoleGuard>
        </Can>
      </div>

      {addDisabledReason !== null ? (
        <p className="text-xs text-muted-foreground">{addDisabledReason}</p>
      ) : null}

      {truncated ? (
        <Alert>
          <AlertTitle>子树过大，子需求没有展开</AlertTitle>
          <AlertDescription>
            这条需求的子树节点数超过了服务端的保护阈值，接口只返回了顶层节点。
            上面的数量来自节点自身的统计，因此仍然是准确的；要查看具体内容请到
            「项目需求树」里逐层展开。
            {describeDegradations(degradations) === null
              ? null
              : `（${describeDegradations(degradations)}）`}
          </AlertDescription>
        </Alert>
      ) : null}

      {children.length === 0 && !truncated ? (
        // 这里刻意**不用** `RequirementEmptyState`：它的主操作是「新建需求」
        // （顶层需求），而本区块的主操作是「添加子需求」——语义不同，
        // 复用会让用户点出一个父级为空的对话框。
        <p className="rounded-lg border border-dashed px-3 py-6 text-center text-xs text-muted-foreground">
          还没有子需求。把一条需求拆成更小的子需求，可以让「谁能做、做到哪一步」更清楚。
        </p>
      ) : null}

      {children.length > 0 ? (
        <ul className="divide-y rounded-lg border">
          {children.map((child) => (
            <li key={child.id} className="flex flex-wrap items-center gap-2 px-3 py-2 text-sm">
              <RequirementCode id={child.id} code={child.code} />
              <span className="min-w-0 flex-1 truncate" title={child.title}>
                {child.title}
              </span>
              <RequirementTypeBadge requirementType={child.requirementType} />
              <RequirementStatusBadge status={child.status} />
              <span className="text-xs text-muted-foreground">{child.childCount} 个子需求</span>
            </li>
          ))}
        </ul>
      ) : null}
    </div>
  );
}
