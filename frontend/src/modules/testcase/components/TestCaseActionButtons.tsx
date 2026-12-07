/**
 * 用例详情页的动作按钮组。
 *
 * ## 两个判据**都要**用（`07-ui-pages.md` §7.2）
 *
 * | 判据 | 来源 | 决定 |
 * |---|---|---|
 * | `allowedActions` | 后端按**状态机**算出 | 当前状态下**业务上允许什么** |
 * | 权限点 | `can()` | 当前用户**有没有权限点** |
 *
 * 两者**都不能省**：
 * - 只判权限 → 一条 0 步的草稿会显示「提交生效」，点下去 409
 *   （因为不满足「至少 1 步」的前置条件）
 * - 只判 `allowedActions` → 没有 `testcase:archive` 权限的人看到归档按钮
 *
 * ## 归档必须二次确认
 *
 * ⚠️ **它是唯一不可逆的状态流转**（终态，没有「取消归档」）。
 * 前端确认框**不是安全边界**——它只是让用户意识到后果；
 * 真正的拦截是后端的 `requireConfirmed`（缺 `confirmed` 返回 428）。
 * 因此 `confirmed: true` 必须**真的传上去**，而不是「前端确认过就当作已确认」。
 */
import { useState } from "react";

import { usePermission } from "@/app/permissions/permission-context";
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
  useActivateTestCase,
  useArchiveTestCase,
  useDeprecateTestCase,
} from "../hooks/use-test-case-mutations";
import { isActionAllowed } from "../lib/testcase-status-flow";
import { conflictSnapshot } from "../lib/testcase-format";
import { TESTCASE_PERMISSIONS } from "../permissions";
import type { TestCaseDetail } from "../types";

/** 需要二次确认的动作（与后端的高危清单一致）。 */
type PendingAction = "archive" | null;

/**
 * 动作按钮组。
 *
 * @param props.testCase 用例详情（含 `allowedActions` 与 `version`）
 */
export function TestCaseActionButtons({ testCase }: { testCase: TestCaseDetail }) {
  const { can } = usePermission();
  const [pending, setPending] = useState<PendingAction>(null);
  const [error, setError] = useState<string | null>(null);

  const activate = useActivateTestCase(testCase.id);
  const deprecate = useDeprecateTestCase(testCase.id);
  const archive = useArchiveTestCase(testCase.id);

  const allowed = testCase.allowedActions;
  const canActivate =
    isActionAllowed(allowed, "activate") && can(TESTCASE_PERMISSIONS.STATUS_CHANGE);
  const canDeprecate =
    isActionAllowed(allowed, "deprecate") && can(TESTCASE_PERMISSIONS.STATUS_CHANGE);
  const canArchive = isActionAllowed(allowed, "archive") && can(TESTCASE_PERMISSIONS.ARCHIVE);

  /**
   * 把写操作的失败翻译成可读提示。
   *
   * ⚠️ **版本冲突要给出服务端的最新版本号**（如果后端带回来了）——
   * 「保存失败」这四个字对用户没有任何指导意义。
   *
   * @param cause 捕获到的错误
   */
  const describeError = (cause: unknown): string => {
    const snapshot = conflictSnapshot(cause);
    if (snapshot) {
      return `用例已被他人修改（服务端当前版本 ${snapshot.version}），请刷新后重试`;
    }
    return cause instanceof Error ? cause.message : "操作失败，请稍后重试";
  };

  const run = async (action: Exclude<PendingAction, null> | "activate" | "deprecate") => {
    setError(null);
    try {
      if (action === "activate") {
        await activate.mutateAsync(testCase.version);
      } else if (action === "deprecate") {
        await deprecate.mutateAsync(testCase.version);
      } else {
        // ⚠️ confirmed 必须真的传上去——前端确认框不是安全边界
        await archive.mutateAsync({ version: testCase.version, confirmed: true });
      }
    } catch (cause) {
      setError(describeError(cause));
    } finally {
      setPending(null);
    }
  };

  const busy = activate.isPending || deprecate.isPending || archive.isPending;

  return (
    <div className="flex flex-col gap-2">
      <div className="flex flex-wrap gap-2">
        {canActivate && (
          <Button size="sm" disabled={busy} onClick={() => void run("activate")}>
            提交生效
          </Button>
        )}
        {canDeprecate && (
          <Button size="sm" variant="outline" disabled={busy} onClick={() => void run("deprecate")}>
            标记过时
          </Button>
        )}
        {canArchive && (
          <Button
            size="sm"
            variant="destructive"
            disabled={busy}
            onClick={() => setPending("archive")}
          >
            归档
          </Button>
        )}
      </div>
      {error && (
        <p className="text-sm text-destructive" role="alert">
          {error}
        </p>
      )}

      <AlertDialog open={pending === "archive"} onOpenChange={(open) => !open && setPending(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>确认归档这条用例？</AlertDialogTitle>
            <AlertDialogDescription>
              归档是<strong>不可撤销</strong>的终态操作——归档后不能再修改、
              也不能恢复到之前的状态。历史版本与变更记录会保留。
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>取消</AlertDialogCancel>
            <AlertDialogAction
              onClick={(event) => {
                event.preventDefault();
                void run("archive");
              }}
            >
              确认归档
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  );
}
