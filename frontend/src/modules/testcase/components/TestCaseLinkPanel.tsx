/**
 * 用例的跨模块关联面板（需求 / 任务）。
 *
 * ## 候选集必须排除两类「必然失败」的选项
 *
 * 后端 `RequirementFacadeAdapter.requireLinkable` / `TaskFacadeAdapter.requireLinkable`
 * 有三条硬校验：
 *
 * | 校验 | 排除什么 | 错误码 |
 * |---|---|---|
 * | 目标存在 | 已删除的目标 | `*_NOT_FOUND` |
 * | **同项目** | 跨项目的目标 | `TEST_CASE_LINK_PROJECT_MISMATCH` |
 * | **可写** | 已结束 / 已归档的目标 | `TEST_CASE_LINK_TARGET_NOT_WRITABLE` |
 *
 * 因此候选集在**客户端**先过滤掉后两类：
 * 跨项目由「只查本项目的列表」解决，只读由状态过滤解决
 * （与 M08 的 `TaskRequirementSelect` 同一做法）。
 *
 * **让用户选中一个必然失败的值，是最没必要的一次往返**——而且他会以为后端有 bug。
 * ⚠️ 这只是体验优化：**真正的判定在后端**（同项目的比对用的是目标的
 * `projectId` 快照，与用例的 `projectId` 比较）。
 *
 * ## ⚠️ `present` 必须显式传 `true`
 *
 * 后端用 `present` 区分「请求体里没有这个字段」与「显式传了 `null`」：
 * - 只改任务关联时，**不要**调需求的关联方法
 * - 解除关联 = `present: true` + `xxxId: null`
 *
 * 本组件每个区块**只调自己那一个**端点，因此不会误清空另一列。
 *
 * ## 关联的「存在性」在客户端无法完全验证
 *
 * 目标是**跨模块**的（M07 / M08），它们的可见性与 M09 不同：
 * 一条在需求列表里看得到的需求，可能因为**项目可见性**而不可关联。
 * 那种情况由后端拒绝并给出可读提示，本组件如实展示错误。
 */
import { useState } from "react";
import { Link } from "react-router-dom";

import { Button } from "@/components/ui/button";
import { useErrorToast } from "@/lib/use-error-toast";
import { useProjectRequirementList } from "@/modules/requirement/hooks/use-requirements";
import { isReadOnlyRequirementStatus } from "@/modules/requirement/types";
import { useProjectTaskList } from "@/modules/task/hooks/use-tasks";
import { isReadOnlyTaskStatus } from "@/modules/task/types";

import { useLinkRequirement, useLinkTask } from "../hooks/use-test-case-mutations";
import { conflictSnapshot } from "../lib/testcase-format";

/**
 * 关联面板。
 *
 * @param props.testCaseId 用例标识
 * @param props.projectId  用例所属项目（候选集来自它）
 * @param props.version    乐观锁版本
 * @param props.requirementId 当前关联的需求，可为 `null`
 * @param props.requirementTitle 需求标题（详情响应里内联），可为 `null`
 * @param props.taskId     当前关联的任务，可为 `null`
 * @param props.taskTitle  任务标题，可为 `null`
 * @param props.disabled   是否只读
 */
export function TestCaseLinkPanel({
  testCaseId,
  projectId,
  version,
  requirementId,
  requirementTitle,
  taskId,
  taskTitle,
  disabled = false,
}: {
  testCaseId: number;
  projectId: number;
  version: number;
  requirementId: number | null;
  requirementTitle: string | null;
  taskId: number | null;
  taskTitle: string | null;
  disabled?: boolean;
}) {
  const [failure, setFailure] = useState<unknown>(null);
  const linkRequirement = useLinkRequirement(testCaseId);
  const linkTask = useLinkTask(testCaseId);

  // 候选集：本项目的需求，排除草稿（projectId 为 null）与只读状态
  const requirements = useProjectRequirementList(projectId, { page: 1, pageSize: 50 }, !disabled);
  // ⚠️ 两个 hook 的返回**形状不同**（既有代码的不一致，不是笔误）：
  //    `useProjectRequirementList` 返回完整信封（`data.data.records`），
  //    而 `useProjectTaskList` 返回 `PageResult`（`data.records`）。
  //    这里按各自的实际形状取，**不试图统一**——统一要改 M07 或 M08 的 hook。
  const requirementCandidates = (requirements.data?.data.records ?? []).filter(
    (item) => item.projectId !== null && !isReadOnlyRequirementStatus(item.status),
  );

  // 候选集：本项目的任务，排除只读状态
  const tasks = useProjectTaskList(projectId, { page: 1, pageSize: 50 }, !disabled);
  const taskCandidates = (tasks.data?.records ?? []).filter(
    (item) => !isReadOnlyTaskStatus(item.status),
  );

  const describe = (cause: unknown): string => {
    const snapshot = conflictSnapshot(cause);
    if (snapshot) {
      return `用例已被他人修改（服务端当前版本 ${snapshot.version}），请刷新后重试`;
    }
    return cause instanceof Error ? cause.message : "操作失败";
  };

  const changeRequirement = async (next: number | null) => {
    setFailure(null);
    try {
      await linkRequirement.mutateAsync({ requirementId: next, version });
    } catch (cause) {
      setFailure(cause);
    }
  };

  const changeTask = async (next: number | null) => {
    setFailure(null);
    try {
      await linkTask.mutateAsync({ taskId: next, version });
    } catch (cause) {
      setFailure(cause);
    }
  };

  // 关联 / 解除关联失败走 toast，面板里不再内联红字
  useErrorToast(failure, failure ? describe(failure) : undefined);

  return (
    <div className="flex flex-col gap-3">
      <section className="grid gap-1">
        <span className="text-sm font-medium">关联需求</span>
        {requirementId === null ? (
          disabled ? (
            <span className="text-sm text-muted-foreground">未关联</span>
          ) : (
            <select
              aria-label="选择要关联的需求"
              className="h-9 rounded-md border border-input bg-transparent px-3 text-sm"
              value=""
              onChange={(event) =>
                event.target.value === ""
                  ? undefined
                  : void changeRequirement(Number(event.target.value))
              }
            >
              <option value="">选择需求…</option>
              {requirementCandidates.map((item) => (
                <option key={item.id} value={item.id}>
                  {item.code} {item.title}
                </option>
              ))}
            </select>
          )
        ) : (
          <div className="flex items-center gap-2 text-sm">
            <Link
              to={`/requirements/${requirementId}`}
              className="text-primary underline underline-offset-2"
            >
              #{requirementId} {requirementTitle ?? "（标题不可读）"}
            </Link>
            {!disabled && (
              <Button
                variant="outline"
                size="sm"
                disabled={linkRequirement.isPending}
                onClick={() => void changeRequirement(null)}
              >
                解除关联
              </Button>
            )}
          </div>
        )}
      </section>

      <section className="grid gap-1">
        <span className="text-sm font-medium">关联任务</span>
        {taskId === null ? (
          disabled ? (
            <span className="text-sm text-muted-foreground">未关联</span>
          ) : (
            <select
              aria-label="选择要关联的任务"
              className="h-9 rounded-md border border-input bg-transparent px-3 text-sm"
              value=""
              onChange={(event) =>
                event.target.value === "" ? undefined : void changeTask(Number(event.target.value))
              }
            >
              <option value="">选择任务…</option>
              {taskCandidates.map((item) => (
                <option key={item.id} value={item.id}>
                  {item.code} {item.title}
                </option>
              ))}
            </select>
          )
        ) : (
          <div className="flex items-center gap-2 text-sm">
            <Link to={`/tasks/${taskId}`} className="text-primary underline underline-offset-2">
              #{taskId} {taskTitle ?? "（标题不可读）"}
            </Link>
            {!disabled && (
              <Button
                variant="outline"
                size="sm"
                disabled={linkTask.isPending}
                onClick={() => void changeTask(null)}
              >
                解除关联
              </Button>
            )}
          </div>
        )}
      </section>
    </div>
  );
}
