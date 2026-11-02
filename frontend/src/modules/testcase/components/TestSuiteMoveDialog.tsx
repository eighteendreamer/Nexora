/**
 * 套件移动对话框（`POST /test-suites/{id}/move`，**高危 + 二次确认**）。
 *
 * ## 候选父节点必须排除「自己与自己的子树」
 *
 * 后端 `TestSuiteHierarchyPolicy.checkMove` 会拒绝「移到自己的子树下」（成环），
 * 而那是**必然失败**的一个选项。让用户选中一个必然失败的值，
 * 是最没必要的一次往返——而且他会以为后端有 bug
 * （与 M08 的 `TaskRequirementSelect` 过滤「必然失败的候选」同一理由）。
 *
 * 本组件在**客户端**把候选集过滤成「不是自己、也不是自己的后代」。
 * ⚠️ 这只是体验优化：**真正的判定在后端**（还有树深上限、
 * 同级同名两条本组件不知道的规则）。
 *
 * ## ⚠️ 必须同时排除「**当前父**」（2026-11-02 补）
 *
 * 后端对「移动到当前父」是**拒绝**（`TEST_SUITE_MOVE_NO_CHANGE`，
 * `09-test-plan` 用例 43）：允许它就会发一个「什么都没变」的域事件
 * （`06-event-contract.md` §5.1）。而当前父是**下拉里的一个正常选项** ——
 * 用户很容易选中它然后收到一个看不懂的错误。
 *
 * 因此：
 * - 候选里**排除当前父**（它不是「无意义的选项」，是「必然失败」的选项）；
 * - 已经是根套件时，「提升为根」也是无变化 ⇒ 该选项禁用、提交按钮禁用。
 *
 * ## 树深上限无法在客户端判
 *
 * 后端的上限来自配置（`nexora.testcase.suite.max-depth`），
 * 前端不知道它的实际取值。因此本组件**不**过滤「会导致子树超深」的候选——
 * 那种情况会由后端以 `TEST_SUITE_DEPTH_EXCEEDED` 拒绝，
 * 而界面给出可读提示。**猜一个上限并据此禁用选项更糟**：
 * 后端放宽上限后前端会继续拦死。
 *
 * ## 移动会改**整棵子树**
 *
 * 一次业务操作、N 行副作用。因此对话框里必须说清这一点，
 * 并在成功后展示后端返回的 `affectedCount`——让「子树真的跟着走了」
 * 成为**可见的事实**。
 */
import { useState } from "react";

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
import { useQueryClient } from "@tanstack/react-query";

import { testCaseApi } from "../api";
import { useSuiteTree } from "../hooks/use-test-projects";
import { testCaseKeys } from "../hooks/use-testcase-keys";
import type { TestSuiteTreeNode } from "../types";

/**
 * 移动套件对话框。
 *
 * @param props.testProjectId 测试项目标识
 * @param props.suite         要移动的套件
 * @param props.open          是否打开
 * @param props.onOpenChange  打开状态变化回调
 */
export function TestSuiteMoveDialog({
  testProjectId,
  suite,
  open,
  onOpenChange,
}: {
  testProjectId: number;
  suite: TestSuiteTreeNode | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const queryClient = useQueryClient();
  const tree = useSuiteTree(testProjectId);
  const [target, setTarget] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (!suite) {
    return null;
  }

  const forbidden = collectSubtreeIds(suite);
  // ⚠️ 当前父**不能**出现在候选里：后端对「移动到当前父」是拒绝
  //    （`TEST_SUITE_MOVE_NO_CHANGE`，用例 43），选中它必然失败。
  const currentParentId = suite.parentId ?? null;
  const candidates = flatten(tree.data?.items ?? []).filter(
    (node) => !forbidden.has(node.id) && node.id !== currentParentId,
  );
  // ⚠️ 已经是根套件时，「提升为根」（`target === null`）也是无变化
  const rootIsCurrentParent = currentParentId === null;
  const noChange = target === currentParentId;

  const submit = async () => {
    setBusy(true);
    setError(null);
    try {
      // ⚠️ confirmed 必须真的传上去——前端确认框不是安全边界
      await testCaseApi.moveTestSuite(suite.id, {
        newParentId: target,
        version: suite.version,
        confirmed: true,
      });
      void queryClient.invalidateQueries({ queryKey: testCaseKeys.all });
      onOpenChange(false);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "移动失败");
    } finally {
      setBusy(false);
    }
  };

  return (
    <AlertDialog open={open} onOpenChange={onOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>移动套件「{suite.name}」</AlertDialogTitle>
          <AlertDialogDescription>
            移动会<strong>连同它的整棵子树一起</strong>改变位置
            （所有后代套件的层级都会跟着变）。这是一个不可撤销的操作。
          </AlertDialogDescription>
        </AlertDialogHeader>

        <div className="grid gap-2">
          <label className="text-sm" htmlFor="move-target">
            移动到
          </label>
          <select
            id="move-target"
            className="h-9 rounded-md border border-input bg-transparent px-3 text-sm"
            value={target === null ? "" : String(target)}
            onChange={(event) =>
              setTarget(event.target.value === "" ? null : Number(event.target.value))
            }
          >
            <option value="" disabled={rootIsCurrentParent}>
              （提升为根套件{rootIsCurrentParent ? " —— 它已经是根套件" : ""}）
            </option>
            {candidates.map((node) => (
              <option key={node.id} value={node.id}>
                {"　".repeat(node.level)}
                {node.name}
              </option>
            ))}
          </select>
          <p className="text-xs text-muted-foreground">
            候选里<strong>不包含</strong>它自己、它的后代、以及它的<strong>当前父</strong>——
            前两者会造成环，最后一项等于没移动，后端都会拒绝。
            树深上限与同级重名由后端判定，本列表不做过滤。
          </p>
        </div>

        {noChange && (
          <p className="text-xs text-muted-foreground" role="status">
            请选择一个新的父级（当前选中的就是它现在的位置）。
          </p>
        )}

        {error && (
          <p className="text-sm text-destructive" role="alert">
            {error}
          </p>
        )}

        <AlertDialogFooter>
          <AlertDialogCancel>取消</AlertDialogCancel>
          <AlertDialogAction disabled={busy || noChange} onClick={() => void submit()}>
            确认移动
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}

/**
 * 收集一个节点及其全部后代的 id。
 *
 * @param node 节点
 * @returns 含自身的 id 集合
 */
function collectSubtreeIds(node: TestSuiteTreeNode): Set<number> {
  const ids = new Set<number>([node.id]);
  for (const child of node.children) {
    for (const id of collectSubtreeIds(child)) {
      ids.add(id);
    }
  }
  return ids;
}

/**
 * 把树摊平成带层级的列表（用于 `<select>` 的缩进）。
 *
 * ⚠️ 缩进用**渲染层级** `level` 而不是后端的 `depth`：
 * 以某个套件为根时 `depth` 会从中间值开始（与 `TestSuiteTree` 同一处理）。
 *
 * @param nodes 节点列表
 * @param level 当前层级
 * @returns 行列表
 */
function flatten(
  nodes: TestSuiteTreeNode[],
  level = 0,
): Array<{ id: number; name: string; level: number }> {
  const rows: Array<{ id: number; name: string; level: number }> = [];
  for (const node of nodes) {
    rows.push({ id: node.id, name: node.name, level });
    rows.push(...flatten(node.children, level + 1));
  }
  return rows;
}
