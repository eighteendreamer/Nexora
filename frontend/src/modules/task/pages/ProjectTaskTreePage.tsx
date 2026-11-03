import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useProjectContext } from "@/modules/project/project-context";

import { TaskDegradationNotice } from "../components/TaskDegradationNotice";
import { TaskErrorState } from "../components/TaskErrorState";
import { TaskFormDialog } from "../components/TaskFormDialog";
import { TaskRoleGuard } from "../components/TaskRoleGuard";
import { TaskTree } from "../components/TaskTree";
import { useTaskTree } from "../hooks/use-task-tree";
import { maxTreeLevel, taskTypeLabel } from "../lib/task-format";
import { projectIssueListPath, projectTaskBoardPath } from "../lib/task-paths";
import { TASK_PERMISSIONS } from "../permissions";
import { TASK_TREE_DEPTH_HINT, TASK_TYPES } from "../types";

/**
 * 项目内任务树 `/projects/:id/tasks/tree`（`07-ui-pages.md` §4.5）。
 *
 * ## 树**不能分页**（决策 D53）
 *
 * 分页会切断父子关系。因此 `TaskTreeParams` 只有 `rootTaskId` / `taskType` /
 * `maxDepth` 三个参数，没有 `page` / `pageSize`。节点数超过阈值时**后端**
 * 降级为「只返回顶层」并追加一条 `degradations` —— 本页必须把它渲染出来，
 * 否则用户会以为「这个项目只有几个任务」。
 *
 * ## ★ 缩进用递归层级，**不用 `depth` 字段**（决策 D91）
 *
 * 后端返回的 `depth` 是**绝对层级**（根 = 0）。以某个任务为根取子树时，
 * `depth` 会从中间值开始，直接拿它当缩进会让整棵子树凭空右移。
 * `TaskTree` 内部用 `flattenTree` 返回的 `level`（相对当前渲染根），永远正确。
 *
 * `depth` 只用于**辅助信息**（这里不显示它）：它的 0-based 语义由
 * `09-test-plan.md` §3.3 在后端断言——「差 1」的 bug 会出现在后端，
 * 而它会影响库层的 `ck_task_depth_parent` 约束与 `maxDepth` 判定。
 *
 * ## 为什么**不**复用 `TaskFilterBar`
 *
 * 树接口只接受 `taskType` 一个筛选（没有状态 / 负责人 / 迭代 / 分页），
 * 而 `TaskFilterBar` 会渲染出这些控件——点了不生效的控件比没有控件更糟
 * （用户会以为「筛了但没筛干净」）。因此这里只放一个「类型」下拉。
 *
 * ## 类型筛选**立即生效**（没有「查询」按钮，也没有草稿态）
 *
 * 与任务池 / 缺陷列表不同：那两页有多个条件、还有分页，因此需要「草稿 + 查询」
 * 两段式（输入过程中不改 URL）。本页**只有一个**条件且没有分页，
 * 两段式会让用户为了筛一个类型多点一次按钮。因此选中即写入 URL。
 * 这也是**没有本地草稿状态**的原因——URL 是唯一来源，不存在「筛选栏与列表不一致」。
 *
 * ## 为什么没有「子任务」的展开/折叠控件
 *
 * `TaskTree` 自带「展开全部 / 折叠全部」；折叠是**纯前端状态，不重新请求**
 * （整棵树已经在一次请求里返回）——重新请求会让「折叠」这个纯视觉动作
 * 变成一次网络往返，且展开后会看到与折叠前不同的数据。
 */
export function ProjectTaskTreePage() {
  const { project, myRole, governor, archived } = useProjectContext();
  const [searchParams, setSearchParams] = useSearchParams();
  const applied = parseTreeSearch(new URLSearchParams(searchParams.toString()));

  const [createOpen, setCreateOpen] = useState(false);

  const query = useTaskTree(project.id, {
    taskType: applied.taskType === "" ? undefined : applied.taskType,
  });

  const nodes = query.data?.data.items ?? [];
  const total = query.data?.data.total ?? 0;
  const degradations = query.data?.degradations;
  const deepest = maxTreeLevel(nodes);

  const applyType = (taskType: string) => {
    setSearchParams(buildTreeSearch(taskType), { replace: true });
  };

  const archivedReason = "项目已归档，不能新建任务。如需继续推进，请先让项目负责人恢复归档。";

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="space-y-1">
          <nav className="text-sm text-muted-foreground" aria-label="面包屑">
            <Link to={`/projects/${project.id}/overview`} className="hover:underline">
              {project.name}
            </Link>
            <span className="mx-1">/</span>
            <span className="text-foreground">任务树</span>
          </nav>
          <h1 className="text-xl font-semibold tracking-tight">任务树</h1>
          <p className="text-sm text-muted-foreground">
            按父子层级展示这个项目的全部任务。{TASK_TREE_DEPTH_HINT}；超出上限时后端会拒绝
            并给出可读原因。
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button variant="outline" size="sm" asChild>
            <Link to={projectTaskBoardPath(project.id)}>看板</Link>
          </Button>
          <Button variant="outline" size="sm" asChild>
            <Link to={projectIssueListPath(project.id)}>缺陷列表</Link>
          </Button>

          <Can permission={TASK_PERMISSIONS.CREATE}>
            <TaskRoleGuard atLeast="MEMBER" role={myRole} asGovernor={governor}>
              {() => (
                <Button
                  disabled={archived}
                  title={archived ? archivedReason : undefined}
                  onClick={() => setCreateOpen(true)}
                >
                  新建任务
                </Button>
              )}
            </TaskRoleGuard>
          </Can>
        </div>
      </div>

      {archived ? (
        <p className="text-xs text-muted-foreground">
          项目已归档：任务树仍可查看，但不能新建任务或流转。归档横幅在上方（由 M06
          的项目容器渲染）。
        </p>
      ) : null}

      {/*
        树的降级是<strong>本页必须显示</strong>的一条：节点数超过阈值时后端只返回顶层，
        不显示降级提示会让用户以为「这个项目只有几个任务」。
      */}
      <TaskDegradationNotice
        degradations={degradations}
        scopeHint="任务树不分页；节点过多时后端只返回顶层节点，请用「类型」收窄。"
      />

      <div className="flex flex-wrap items-end gap-3 rounded-lg border p-3">
        <div className="flex items-center gap-1.5">
          <Label htmlFor="task-tree-type" className="shrink-0 text-xs text-muted-foreground">类型</Label>
          <Select
            value={applied.taskType === "" ? ALL_TYPES : applied.taskType}
            onValueChange={(next) => {
              applyType(next === ALL_TYPES ? "" : next);
            }}
          >
            <SelectTrigger id="task-tree-type" className="w-40">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL_TYPES}>全部类型</SelectItem>
              {TASK_TYPES.map((taskType) => (
                <SelectItem key={taskType} value={taskType}>
                  {taskTypeLabel(taskType)}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <p className="text-xs text-muted-foreground">只能选一个类型（后端只接受单值）</p>
        </div>

        <span className="ml-auto text-sm text-muted-foreground">
          共 {total.toLocaleString("zh-CN")} 个节点
          {deepest < 0 ? "" : ` · 最深 ${deepest + 1} 层`}
          {applied.taskType === "" ? "" : ` · 已按「${taskTypeLabel(applied.taskType)}」筛选`}
        </span>
      </div>

      {query.isError ? (
        <TaskErrorState
          error={query.error}
          onRetry={() => void query.refetch()}
          retrying={query.isFetching}
          hint="筛选条件仍然保留在地址栏里，重试不会丢失它们。"
        />
      ) : (
        <TaskTree
          nodes={nodes}
          loading={query.isLoading}
          error={null}
          onRetry={() => void query.refetch()}
          emptyText={
            applied.taskType === ""
              ? "这个项目还没有任务。用右上角的「新建任务」创建第一条。"
              : "没有符合这个类型的任务。"
          }
        />
      )}

      <TaskFormDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        defaults={{ projectId: project.id }}
      />
    </div>
  );
}

/** 「全部类型」的哨兵值（`SelectItem` 不接受空字符串 value）。 */
const ALL_TYPES = "__all__";

/** 任务树筛选条件的 URL 形态（只有类型，没有分页）。 */
interface TreeSearch {
  taskType: string;
}

/**
 * 把查询串解析成类型筛选。
 *
 * 只接受 `TASK_TYPES` 里的值：URL 是可编辑的（也是可分享的），
 * 一个不认识的值会让后端返回空树，而用户无从知道原因。
 */
function parseTreeSearch(params: URLSearchParams): TreeSearch {
  const raw = (params.get("type") ?? "").split(",")[0]?.trim() ?? "";
  return { taskType: (TASK_TYPES as readonly string[]).includes(raw) ? raw : "" };
}

/** 把类型筛选写回查询串（空值不写，保持可分享链接干净）。 */
function buildTreeSearch(taskType: string): URLSearchParams {
  const params = new URLSearchParams();
  if (taskType !== "") {
    params.set("type", taskType);
  }
  return params;
}
