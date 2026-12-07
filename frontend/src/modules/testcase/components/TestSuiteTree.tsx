/**
 * 测试套件树（含新建 / 重命名 / 删除）。
 *
 * ## 树的数据是**一次请求**拿到的
 *
 * 后端 `GET /test-projects/{id}/test-suites/tree` 一次返回整棵树（含 `children` 嵌套）。
 * 前端**不做**「按需展开时再拉子节点」——契约里没有「按父查子」的端点，
 * 而且套件树通常只有几十个节点（超过 200 个套件的测试项目本身就该拆分）。
 *
 * ## ⚠️ 「未分组」**不是**树里的一个节点
 *
 * 它没有 id、不能重命名、不能移动。把它伪装成节点会让点击时需要一个
 * 「这个节点其实不是套件」的特判。因此它单独渲染在树的**上方**，
 * 作为一个「筛选按钮」而不是节点。
 *
 * ## ⚠️ 删除必须先拿影响预览，且预览失败时**禁用确认**
 *
 * 删除套件会把其下用例退回「未分组」且**不可撤销**。
 * 对照那些「降级显示空列表 + 提示条」的场景，它们的后果是**可恢复的**（列表不全），
 * 而删除**不可逆**（`01-module-design.md` §9 的降级底线）。
 * 因此本组件在预览失败时把确认按钮**置灰**，而不是「当作 0 个用例直接删」。
 */
import { useState } from "react";
import { ChevronDown, ChevronRight, Move, Pencil, Plus, Trash2 } from "lucide-react";

import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { usePermission } from "@/app/permissions/permission-context";
import { useQueryClient } from "@tanstack/react-query";

import { testCaseApi } from "../api";
import { TestSuiteMoveDialog } from "./TestSuiteMoveDialog";
import { useDeletionImpact, useSuiteTree } from "../hooks/use-test-projects";
import { testCaseKeys } from "../hooks/use-testcase-keys";
import { TESTCASE_PERMISSIONS } from "../permissions";
import type { TestSuiteTreeNode } from "../types";

/** 当前选中的套件（`null` 表示「未分组」，`undefined` 表示「全部」）。 */
export type SuiteSelection = number | null | undefined;

/**
 * 套件树。
 *
 * @param props.testProjectId 测试项目标识
 * @param props.selected      当前选中的套件（见 {@link SuiteSelection}）
 * @param props.onSelect      选中回调
 */
export function TestSuiteTree({
  testProjectId,
  selected,
  onSelect,
}: {
  testProjectId: number;
  selected: SuiteSelection;
  onSelect: (selection: SuiteSelection) => void;
}) {
  const { can } = usePermission();
  const queryClient = useQueryClient();
  const { data, isPending, isError } = useSuiteTree(testProjectId);

  const [collapsed, setCollapsed] = useState<Set<number>>(new Set());
  const [creatingUnder, setCreatingUnder] = useState<number | null | undefined>(undefined);
  const [renaming, setRenaming] = useState<TestSuiteTreeNode | null>(null);
  const [deleting, setDeleting] = useState<TestSuiteTreeNode | null>(null);
  const [moving, setMoving] = useState<TestSuiteTreeNode | null>(null);
  const [draftName, setDraftName] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const impact = useDeletionImpact(deleting?.id ?? 0, deleting !== null);

  const canCreate = can(TESTCASE_PERMISSIONS.SUITE_CREATE);
  const canUpdate = can(TESTCASE_PERMISSIONS.SUITE_UPDATE);
  const canDelete = can(TESTCASE_PERMISSIONS.SUITE_DELETE);

  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: testCaseKeys.all });
  };

  const toggle = (id: number) => {
    setCollapsed((current) => {
      const next = new Set(current);
      if (next.has(id)) {
        next.delete(id);
      } else {
        next.add(id);
      }
      return next;
    });
  };

  const submitCreate = async () => {
    if (creatingUnder === undefined || draftName.trim() === "") {
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await testCaseApi.createTestSuite(testProjectId, {
        parentId: creatingUnder,
        name: draftName.trim(),
      });
      setCreatingUnder(undefined);
      setDraftName("");
      refresh();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "创建失败");
    } finally {
      setBusy(false);
    }
  };

  const submitRename = async () => {
    if (!renaming || draftName.trim() === "") {
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await testCaseApi.updateTestSuite(renaming.id, {
        name: draftName.trim(),
        version: renaming.version,
      });
      setRenaming(null);
      setDraftName("");
      refresh();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "重命名失败");
    } finally {
      setBusy(false);
    }
  };

  const submitDelete = async () => {
    if (!deleting) {
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await testCaseApi.deleteTestSuite(deleting.id, deleting.version, true);
      setDeleting(null);
      if (selected === deleting.id) {
        onSelect(undefined);
      }
      refresh();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "删除失败");
    } finally {
      setBusy(false);
    }
  };

  if (isPending) {
    return <p className="text-sm text-muted-foreground">加载套件树…</p>;
  }
  if (isError || !data) {
    return (
      <p className="text-sm text-destructive" role="alert">
        套件树加载失败。
      </p>
    );
  }

  return (
    <div className="flex flex-col gap-2">
      <div className="flex flex-wrap gap-1">
        <Button
          variant={selected === undefined ? "secondary" : "ghost"}
          size="sm"
          onClick={() => onSelect(undefined)}
        >
          全部（{data.totalSuites} 个套件）
        </Button>
        <Button
          variant={selected === null ? "secondary" : "ghost"}
          size="sm"
          onClick={() => onSelect(null)}
        >
          未分组（{data.ungroupedCount}）
        </Button>
        {canCreate && (
          <Button
            variant="ghost"
            size="sm"
            onClick={() => {
              setDraftName("");
              setError(null);
              setCreatingUnder(null);
            }}
          >
            <Plus className="mr-1 size-4" />
            新建根套件
          </Button>
        )}
      </div>

      {data.items.length === 0 ? (
        <p className="text-xs text-muted-foreground">暂无套件</p>
      ) : (
        <ul className="flex flex-col gap-0.5">
          {flatten(data.items, collapsed).map((row) => (
            <li key={row.node.id} className="flex items-center gap-1">
              <span style={{ width: `${row.level * 16}px` }} aria-hidden />
              {row.hasChildren ? (
                <Button
                  variant="ghost"
                  size="icon-sm"
                  title={collapsed.has(row.node.id) ? "展开" : "折叠"}
                  onClick={() => toggle(row.node.id)}
                >
                  {collapsed.has(row.node.id) ? <ChevronRight /> : <ChevronDown />}
                </Button>
              ) : (
                <span className="w-7" aria-hidden />
              )}

              <button
                type="button"
                className={
                  "flex-1 truncate rounded px-1 text-left text-sm hover:bg-muted" +
                  (selected === row.node.id ? " bg-muted font-medium" : "")
                }
                title={row.node.name}
                onClick={() => onSelect(row.node.id)}
              >
                {row.node.name}
                <span className="ml-2 text-xs text-muted-foreground">{row.node.caseCount}</span>
              </button>

              {canCreate && (
                <Button
                  variant="ghost"
                  size="icon-sm"
                  title="在此套件下新建子套件"
                  onClick={() => {
                    setDraftName("");
                    setError(null);
                    setCreatingUnder(row.node.id);
                  }}
                >
                  <Plus />
                </Button>
              )}
              {canUpdate && (
                <Button
                  variant="ghost"
                  size="icon-sm"
                  title="重命名"
                  onClick={() => {
                    setRenaming(row.node);
                    setDraftName(row.node.name);
                  }}
                >
                  <Pencil />
                </Button>
              )}
              {canUpdate && (
                <Button
                  variant="ghost"
                  size="icon-sm"
                  title="移动套件（含整棵子树）"
                  onClick={() => setMoving(row.node)}
                >
                  <Move />
                </Button>
              )}
              {canDelete && (
                <Button
                  variant="ghost"
                  size="icon-sm"
                  title="删除套件"
                  onClick={() => setDeleting(row.node)}
                >
                  <Trash2 />
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}

      {error && (
        <p className="text-xs text-destructive" role="alert">
          {error}
        </p>
      )}

      {/* 新建 / 重命名共用一个对话框 */}
      <Dialog
        open={creatingUnder !== undefined || renaming !== null}
        onOpenChange={(open) => {
          if (!open) {
            setCreatingUnder(undefined);
            setRenaming(null);
            setError(null);
          }
        }}
      >
        <DialogContent>
          <DialogHeader>
            <DialogTitle>{renaming ? "重命名套件" : "新建套件"}</DialogTitle>
          </DialogHeader>
          <div className="grid gap-2">
            <Label htmlFor="suite-name">套件名称</Label>
            <Input
              id="suite-name"
              value={draftName}
              onChange={(event) => setDraftName(event.target.value)}
            />
          </div>
          {error ? (
            <p className="text-sm text-destructive" role="alert">
              {error}
            </p>
          ) : null}
          <DialogFooter>
            <Button
              disabled={busy || draftName.trim() === ""}
              onClick={() => void (renaming ? submitRename() : submitCreate())}
            >
              {renaming ? "保存" : "创建"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <TestSuiteMoveDialog
        testProjectId={testProjectId}
        suite={moving}
        open={moving !== null}
        onOpenChange={(open) => !open && setMoving(null)}
      />

      {/* 删除确认：**先看影响预览** */}
      <AlertDialog open={deleting !== null} onOpenChange={(open) => !open && setDeleting(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>确认删除套件「{deleting?.name}」？</AlertDialogTitle>
            <AlertDialogDescription>
              {impact.isPending && "正在计算影响范围…"}
              {impact.isError && (
                <span className="text-destructive">
                  影响范围暂时算不出来，因此<strong>不能确认删除</strong>。
                  删除套件会把其下的用例退回「未分组」且不可撤销——
                  在不知道影响多少条用例时执行它是不负责任的。
                </span>
              )}
              {impact.data && (
                <>
                  会一并删除 <strong>{impact.data.subtreeSuiteCount}</strong> 个子套件；
                  <strong>{impact.data.caseCount}</strong> 条用例会被退回「未分组」 （
                  <strong>不会</strong>被删除）； 这些用例共有{" "}
                  <strong>{impact.data.attachmentCount}</strong> 个附件。
                </>
              )}
            </AlertDialogDescription>
          </AlertDialogHeader>
          {error ? (
            <p className="text-sm text-destructive" role="alert">
              {error}
            </p>
          ) : null}
          <AlertDialogFooter>
            <AlertDialogCancel>取消</AlertDialogCancel>
            <AlertDialogAction
              disabled={busy || !impact.data}
              onClick={(event) => {
                event.preventDefault();
                void submitDelete();
              }}
            >
              确认删除
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  );
}

/**
 * 把树摊平成带层级的行列表（折叠的子树不产出）。
 *
 * ⚠️ 缩进用**渲染层级** `level` 而不是后端的 `depth`：以某个套件为根时
 * `depth` 会从中间值开始，直接用它会让整棵子树右移
 * （与 M08 的 `TaskTree` 同一处理）。
 *
 * @param nodes     节点列表
 * @param collapsed 已折叠的节点 id
 * @param level     当前层级
 * @returns 行列表
 */
function flatten(
  nodes: TestSuiteTreeNode[],
  collapsed: Set<number>,
  level = 0,
): Array<{ node: TestSuiteTreeNode; level: number; hasChildren: boolean }> {
  const rows: Array<{ node: TestSuiteTreeNode; level: number; hasChildren: boolean }> = [];
  for (const node of nodes) {
    const hasChildren = node.children.length > 0;
    rows.push({ node, level, hasChildren });
    if (hasChildren && !collapsed.has(node.id)) {
      rows.push(...flatten(node.children, collapsed, level + 1));
    }
  }
  return rows;
}
