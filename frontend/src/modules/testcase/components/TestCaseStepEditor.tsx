/**
 * 用例步骤编辑器（`PUT /test-cases/{id}/steps`，**整体替换**）。
 *
 * ## ⚠️ 整体替换的语义必须让用户看得见
 *
 * `PUT` 的语义是「这份列表**就是**全部步骤」——**没传的步骤会被删除**。
 * 因此界面必须让用户明确意识到「删掉一行 = 保存后它就没了」，
 * 而不是「先删掉，保存时再说」。本组件在删除时**不弹确认框**
 * （那是列表内编辑的常规操作），但在保存按钮旁写明「保存会整体替换全部步骤」。
 *
 * ## ⚠️ 步骤**没有 `id`**，因此列表 key 用 `stepNo`
 *
 * 后端每次保存都会重新生成步骤行（`02-domain-model.md` §6.1.1），
 * 因此「步骤的标识」在下一次保存后就失效了。用 `stepNo` 作 key 是唯一稳定的选择
 * ——而 `stepNo` 由服务端保证连续且唯一。
 *
 * ## ⚠️ 前端**不重排序号**
 *
 * 序号由服务端的 `TestCaseStepList` 构造器按列表顺序重排。
 * 前端在这里也排一遍（用 `index + 1` 显示）只是**显示用**，
 * 提交时**不发 `stepNo`**——发了会让「序号连续」这条不变式变成可被伪造的输入。
 *
 * ## 每步的 `expectedResult` 是**必填**
 *
 * 后端 `TestCaseStep` 会拒绝空值：**没有预期结果的「步骤」是操作说明，不是测试步骤**。
 * 因此前端在提交前给出可读的 400 提示，而不是等后端拒绝。
 */
import { useState } from "react";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { useReplaceSteps } from "../hooks/use-test-case-mutations";
import { conflictSnapshot } from "../lib/testcase-format";
import type { StepInput, TestCaseStep } from "../types";

/** 编辑中的一行（`key` 用于 React 列表，不提交）。 */
interface DraftStep extends StepInput {
  key: string;
}

/**
 * 步骤编辑器。
 *
 * @param props.testCaseId 用例标识
 * @param props.version    乐观锁版本
 * @param props.steps      现有步骤
 * @param props.disabled   是否只读（容器已归档 / 无权限时）
 */
export function TestCaseStepEditor({
  testCaseId,
  version,
  steps,
  disabled = false,
}: {
  testCaseId: number;
  version: number;
  steps: TestCaseStep[];
  disabled?: boolean;
}) {
  const [draft, setDraft] = useState<DraftStep[]>(() =>
    steps.map((step, index) => ({
      key: `existing-${index}`,
      action: step.action,
      testData: step.testData,
      expectedResult: step.expectedResult,
    })),
  );
  const [error, setError] = useState<string | null>(null);
  const replace = useReplaceSteps(testCaseId);

  const update = (index: number, patch: Partial<DraftStep>) => {
    setDraft((current) =>
      current.map((row, i) => (i === index ? { ...row, ...patch } : row)),
    );
  };

  const addRow = () => {
    setDraft((current) => [
      ...current,
      {
        // 用时间戳 + 序号作 key：同一毫秒内连点两次「添加」也不会撞
        key: `new-${Date.now()}-${current.length}`,
        action: "",
        testData: null,
        expectedResult: "",
      },
    ]);
  };

  const removeRow = (index: number) => {
    setDraft((current) => current.filter((_, i) => i !== index));
  };

  const submit = async () => {
    setError(null);
    const payload: StepInput[] = draft.map((row) => ({
      action: row.action.trim(),
      testData: row.testData?.trim() === "" ? null : (row.testData ?? null),
      expectedResult: row.expectedResult.trim(),
    }));
    // 前端先给出可读提示：后端会拒绝，但「第 2 步的预期结果不能为空」
    // 比后端的一句 STEP_EXPECTED_RESULT_REQUIRED 有用得多
    const badIndex = payload.findIndex(
      (step) => step.action === "" || step.expectedResult === "",
    );
    if (badIndex >= 0) {
      setError(`第 ${badIndex + 1} 步的「操作」与「预期结果」都必须填写。`);
      return;
    }
    try {
      // ⚠️ 不发 stepNo —— 序号由服务端按列表顺序重排
      await replace.mutateAsync({ steps: payload, version });
    } catch (cause) {
      const snapshot = conflictSnapshot(cause);
      setError(
        snapshot
          ? `用例已被他人修改（服务端当前版本 ${snapshot.version}），请刷新后重试`
          : cause instanceof Error
            ? cause.message
            : "保存失败",
      );
    }
  };

  return (
    <div className="flex flex-col gap-2">
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead className="w-12">#</TableHead>
            <TableHead>操作</TableHead>
            <TableHead>测试数据</TableHead>
            <TableHead>预期结果</TableHead>
            {!disabled && <TableHead className="w-16" />}
          </TableRow>
        </TableHeader>
        <TableBody>
          {draft.map((row, index) => (
            <TableRow key={row.key}>
              <TableCell className="text-muted-foreground">{index + 1}</TableCell>
              <TableCell>
                <Input
                  aria-label={`第 ${index + 1} 步的操作`}
                  disabled={disabled}
                  value={row.action}
                  onChange={(event) => update(index, { action: event.target.value })}
                />
              </TableCell>
              <TableCell>
                <Input
                  aria-label={`第 ${index + 1} 步的测试数据`}
                  disabled={disabled}
                  value={row.testData ?? ""}
                  onChange={(event) => update(index, { testData: event.target.value })}
                />
              </TableCell>
              <TableCell>
                <Input
                  aria-label={`第 ${index + 1} 步的预期结果`}
                  disabled={disabled}
                  value={row.expectedResult}
                  onChange={(event) =>
                    update(index, { expectedResult: event.target.value })
                  }
                />
              </TableCell>
              {!disabled && (
                <TableCell>
                  <Button
                    variant="ghost"
                    size="sm"
                    aria-label={`删除第 ${index + 1} 步`}
                    onClick={() => removeRow(index)}
                  >
                    删除
                  </Button>
                </TableCell>
              )}
            </TableRow>
          ))}
        </TableBody>
      </Table>

      {draft.length === 0 && (
        <p className="text-sm text-muted-foreground">
          还没有步骤。草稿允许 0 步，但<strong>提交生效</strong>前至少要写 1 步。
        </p>
      )}

      {error && (
        <p className="text-sm text-destructive" role="alert">
          {error}
        </p>
      )}

      {!disabled && (
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" onClick={addRow}>
            添加一步
          </Button>
          <Button size="sm" disabled={replace.isPending} onClick={() => void submit()}>
            保存步骤
          </Button>
          <span className="text-xs text-muted-foreground">
            保存会<strong>整体替换</strong>全部步骤——删掉的行不会保留。
          </span>
        </div>
      )}
    </div>
  );
}
