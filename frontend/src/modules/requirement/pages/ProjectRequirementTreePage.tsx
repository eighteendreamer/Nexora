import { useState } from "react";
import { Link } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { Button } from "@/components/ui/button";
import { useProjectContext } from "@/modules/project/project-context";

import { RequirementDegradationNotice } from "../components/RequirementDegradationNotice";
import { RequirementErrorState } from "../components/RequirementErrorState";
import { RequirementFormDialog } from "../components/RequirementFormDialog";
import { RequirementRoleGuard } from "../components/RequirementRoleGuard";
import { RequirementSkeleton } from "../components/RequirementSkeleton";
import { RequirementTree } from "../components/RequirementTree";
import { useRequirementTree } from "../hooks/use-requirement-tree";
import {
  collectAllTreeIds,
  countTreeNodes,
  isVisibleScopeTruncated,
} from "../lib/requirement-format";
import { projectRequirementListPath } from "../lib/requirement-paths";
import { REQUIREMENT_PERMISSIONS } from "../permissions";
import { REQUIREMENT_TREE_DEPTH_HINT, type RequirementTreeNode } from "../types";

/**
 * 项目内需求树 `/projects/:id/requirements/tree`（`07-ui-pages.md` §4.5）。
 *
 * ## 展开 / 折叠是纯前端状态，不重新请求
 *
 * 树接口**不分页**（分页会切断父子关系），整棵树在一次请求里返回，因此
 * 「展开 / 折叠」只是过滤一段连续区间。重新请求会让这个纯视觉动作变成一次
 * 数据刷新——展开后看到的内容可能和折叠前不同（有人刚好改了状态），
 * 而用户会以为是自己看错了。
 *
 * ## 树太大时后端会降级，界面必须说清
 *
 * 节点数超过 `requirement.tree.node-limit` 时后端**强制 `maxDepth = 0`**，
 * 只返回顶层节点并追加一条 `VISIBLE_SCOPE_TRUNCATED`。这不是错误，
 * 但也不能静默：用户会以为「这个项目只有几个需求」。因此这里照常渲染降级提示，
 * 并给出「逐层展开」的指引。
 *
 * ## 不做拖拽（决策 D100）
 *
 * 拖拽的即时反馈与 `move` 的高危确认（会批量改后代）在体验上冲突，
 * 且深层树上拖错父节点的影响面很大。移动的入口在需求详情页的「移动需求」按钮，
 * 本页只提供「添加子需求」。
 *
 * ## 树里没有负责人列（与文档的差异，已核对后端 DTO）
 *
 * `RequirementTreeNodeResponse` 不含负责人字段（树是一次性拉全部节点，
 * 逐节点取姓名会放大请求量）。这里不显示该列，并在下方说明
 * 「负责人请在列表视图查看」——比显示一列 `—` 诚实。
 */
export function ProjectRequirementTreePage() {
  const { project, myRole, governor, archived } = useProjectContext();

  const [expanded, setExpanded] = useState<ReadonlySet<number>>(() => new Set<number>());
  /** 顶层的「新建需求」（空态入口）。 */
  const [createOpen, setCreateOpen] = useState(false);
  /** 行内「添加子需求」的父节点。 */
  const [addChildParent, setAddChildParent] = useState<RequirementTreeNode | null>(null);

  const tree = useRequirementTree(project.id);

  const nodes = tree.data?.data.items ?? [];
  const degradations = tree.data?.degradations;
  const truncated = isVisibleScopeTruncated(degradations);
  /** 已加载的节点数（含未展开的子节点——它们已经在响应里了）。 */
  const loadedCount = countTreeNodes(nodes);

  const archivedReason = "项目已归档，不能新建需求。如需继续推进，请先让项目负责人恢复归档。";

  const toggle = (nodeId: number) => {
    setExpanded((previous) => {
      const next = new Set(previous);
      if (next.has(nodeId)) {
        next.delete(nodeId);
      } else {
        next.add(nodeId);
      }
      return next;
    });
  };

  const createButton = (label: string) => (
    <Can permission={REQUIREMENT_PERMISSIONS.CREATE}>
      <RequirementRoleGuard atLeast="MEMBER" role={myRole} asGovernor={governor}>
        {() => (
          <Button
            disabled={archived}
            title={archived ? archivedReason : undefined}
            onClick={() => setCreateOpen(true)}
          >
            {label}
          </Button>
        )}
      </RequirementRoleGuard>
    </Can>
  );

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="space-y-1">
          <nav className="text-sm text-muted-foreground" aria-label="面包屑">
            <Link to={`/projects/${project.id}/overview`} className="hover:underline">
              {project.name}
            </Link>
            <span className="mx-1">/</span>
            <Link to={projectRequirementListPath(project.id)} className="hover:underline">
              需求
            </Link>
            <span className="mx-1">/</span>
            <span className="text-foreground">树视图</span>
          </nav>
          <h1 className="text-xl font-semibold tracking-tight">需求树</h1>
          <p className="text-sm text-muted-foreground">
            按层级看这个项目的需求拆解：{REQUIREMENT_TREE_DEPTH_HINT}。
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button variant="outline" size="sm" asChild>
            <Link to={projectRequirementListPath(project.id)}>列表视图</Link>
          </Button>
          <Button
            variant="outline"
            size="sm"
            disabled={nodes.length === 0}
            onClick={() => setExpanded(new Set(collectAllTreeIds(nodes)))}
          >
            展开全部
          </Button>
          <Button
            variant="outline"
            size="sm"
            disabled={expanded.size === 0}
            onClick={() => setExpanded(new Set<number>())}
          >
            折叠全部
          </Button>
        </div>
      </div>

      {/* O-67：本页的截断是 `TREE_TRUNCATED`（节点数超限），文案自带「逐层展开」的指引，
          因此**不需要** `scopeHint` —— 之前那句「请逐层展开查看」是给
          `VISIBLE_SCOPE_TRUNCATED` 打的补丁，而那个 impact 在本页根本不发生。 */}
      <RequirementDegradationNotice degradations={degradations} />

      {tree.isPending ? (
        <RequirementSkeleton variant="tree" />
      ) : tree.isError ? (
        <RequirementErrorState
          error={tree.error}
          onRetry={() => void tree.refetch()}
          retrying={tree.isFetching}
          hint="需求树一次性返回整个项目，节点过多时后端会降级为只返回顶层（不是错误）。"
        />
      ) : nodes.length === 0 ? (
        <div className="flex flex-col items-center gap-2 rounded-lg border border-dashed px-4 py-12 text-center">
          <p className="text-sm font-medium">这个项目还没有需求</p>
          <p className="max-w-md text-xs text-muted-foreground">
            从「史诗 → 需求 → 子需求」三层把工作拆开，父子关系会体现在这棵树上。
          </p>
          {createButton("创建第一个需求")}
        </div>
      ) : (
        <>
          <RequirementTree
            nodes={nodes}
            expanded={expanded}
            onToggle={toggle}
            onAddChild={setAddChildParent}
            addChildDisabledReason={() => (archived ? archivedReason : null)}
          />

          <p className="text-xs text-muted-foreground">
            共 {loadedCount.toLocaleString("zh-CN")} 个已加载节点
            {tree.data === undefined ? "" : `（接口报告 ${tree.data.data.total} 个）`}
            。展开 / 折叠不会重新请求：整棵树已经在一次响应里返回。
          </p>
        </>
      )}

      <p className="text-xs text-muted-foreground">
        树里不显示负责人：需求树响应不含该字段（逐节点解析姓名会让一次请求放大成 N 次）， 请在
        <Link to={projectRequirementListPath(project.id)}>列表视图</Link>查看负责人与截止日期。
        改变层级（移动需求）请在需求详情页操作——它会连带改动全部后代，需要二次确认。
      </p>

      {truncated ? (
        <p className="text-xs text-muted-foreground">
          当前只返回了顶层节点，因此「添加子需求」的可用性以后端判定为准：层级上限为
          {REQUIREMENT_TREE_DEPTH_HINT}，超出时后端会返回可读的错误说明。
        </p>
      ) : null}

      <RequirementFormDialog
        open={createOpen || addChildParent !== null}
        onOpenChange={(open) => {
          if (!open) {
            setCreateOpen(false);
            setAddChildParent(null);
          }
        }}
        defaults={{ projectId: project.id, parentId: addChildParent?.id ?? null }}
        fallbackOrganizationId={project.organizationId}
      />
    </div>
  );
}
