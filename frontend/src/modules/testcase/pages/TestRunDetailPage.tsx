/**
 * 测试执行轮次详情页（`/test-runs/:runId`）。
 *
 * 支持：
 * - 查看轮次汇总（通过 / 失败 / 阻塞 / 跳过 / 待执行）与通过率；
 * - 对单条用例标记 `PASSED / FAILED / BLOCKED / SKIPPED` 并填写实际结果；
 * - 对失败用例点击「一键提 Bug」，自动调用 `Nexora_Task` 创建缺陷并回填关联 `defectTaskId`；
 * - 完结当前执行轮次。
 */
import { useState } from "react";
import { Link, useParams } from "react-router-dom";
import { toast } from "sonner";

import { usePermission } from "@/app/permissions/permission-context";
import { Badge } from "@/components/ui/badge";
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
import { ApiError } from "@/lib/api-client";
import { useQueryErrorToast } from "@/lib/use-error-toast";
import { taskApi } from "@/modules/task/api";

import { useCompleteTestRun, useRecordTestRunItem, useTestRunDetail } from "../hooks/use-test-runs";
import { formatDateTime } from "../lib/testcase-format";
import { TESTCASE_PATHS } from "../lib/testcase-paths";
import { TESTCASE_PERMISSIONS } from "../permissions";
import type { TestRunItem, TestRunItemResult, TestRunStatus } from "../types";

const RESULT_META: Record<
  TestRunItemResult,
  { label: string; variant: "default" | "secondary" | "destructive" | "outline" }
> = {
  PENDING: { label: "待执行", variant: "outline" },
  PASSED: { label: "通过", variant: "default" },
  FAILED: { label: "失败", variant: "destructive" },
  BLOCKED: { label: "阻塞", variant: "secondary" },
  SKIPPED: { label: "跳过", variant: "outline" },
};

const RUN_STATUS_LABELS: Record<TestRunStatus, string> = {
  QUEUED: "排队中",
  RUNNING: "执行中",
  IN_PROGRESS: "执行中",
  COMPLETED: "已完结",
  FAILED: "执行失败",
  CANCELLED: "已取消",
  TIMED_OUT: "已超时",
};

const RESULT_ACTIONS: Array<{ value: TestRunItemResult; label: string }> = [
  { value: "PASSED", label: "通过" },
  { value: "FAILED", label: "失败" },
  { value: "BLOCKED", label: "阻塞" },
  { value: "SKIPPED", label: "跳过" },
];

/**
 * 测试执行轮次详情页。
 */
export function TestRunDetailPage() {
  const params = useParams<{ runId: string }>();
  const runId = Number(params.runId);
  const { can } = usePermission();

  const detail = useTestRunDetail(runId);
  const recordItem = useRecordTestRunItem(runId);
  const completeRun = useCompleteTestRun(runId);

  const [actualDrafts, setActualDrafts] = useState<Record<number, string>>({});
  const [filingItemId, setFilingItemId] = useState<number | null>(null);

  const canChange = can(TESTCASE_PERMISSIONS.STATUS_CHANGE);
  const canCreateBug = can("task:create");

  // 读取失败走消息提示（2026-12-17 口径）：页面上不再留红字
  useQueryErrorToast(detail, () => "测试执行轮次不存在或无权访问。");

  if (detail.isPending) {
    return <p className="p-6 text-sm text-muted-foreground">加载中…</p>;
  }
  if (detail.isError || !detail.data) {
    // 错误原因已在 toast 上（常驻），这里不渲染任何伪造的数据态
    return null;
  }

  const run = detail.data;
  const passRate = run.totalCount > 0 ? Math.round((run.passedCount / run.totalCount) * 100) : 0;
  const isCompleted = run.status !== "IN_PROGRESS" && run.status !== "RUNNING";

  const handleMarkResult = (item: TestRunItem, result: TestRunItemResult) => {
    const draft = actualDrafts[item.id];
    recordItem.mutate(
      {
        itemId: item.id,
        payload: {
          result,
          ...(draft !== undefined ? { actualResult: draft } : {}),
        },
      },
      {
        onError: (err) => {
          toast.error(err instanceof ApiError ? err.message : "记录执行结果失败");
        },
      },
    );
  };

  const handleFileBug = async (item: TestRunItem) => {
    setFilingItemId(item.id);
    try {
      const actualNote = (actualDrafts[item.id] ?? item.actualResult ?? "").trim();
      const created = await taskApi.create({
        projectId: run.projectId,
        taskType: "BUG",
        title: `[测试失败] ${item.caseCode} ${item.caseTitle}`.slice(0, 256),
        description: `来源测试执行轮次：${run.name}（#${run.id}）\n关联用例：${item.caseCode} ${item.caseTitle}${actualNote ? `\n实际结果：${actualNote}` : ""}`,
        environment: run.environment ?? undefined,
        severity: "MAJOR",
      });
      await recordItem.mutateAsync({
        itemId: item.id,
        payload: { defectTaskId: created.id },
      });
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "一键提 Bug 失败");
    } finally {
      setFilingItemId(null);
    }
  };

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <Link
              to={TESTCASE_PATHS.testProjectDetail(run.testProjectId)}
              className="text-xs text-muted-foreground hover:underline"
            >
              ← 返回测试项目
            </Link>
          </div>
          <div className="flex items-center gap-2">
            <h1 className="text-xl font-semibold tracking-tight">{run.name}</h1>
            <Badge
              variant={
                run.status === "COMPLETED"
                  ? "secondary"
                  : run.status === "FAILED"
                    ? "destructive"
                    : "default"
              }
            >
              {RUN_STATUS_LABELS[run.status]}
            </Badge>
            {run.environment ? <Badge variant="outline">{run.environment}</Badge> : null}
          </div>
          <p className="text-xs text-muted-foreground">
            创建时间：{formatDateTime(run.createdAt)}
            {run.completedAt ? ` · 完结时间：${formatDateTime(run.completedAt)}` : ""}
          </p>
        </div>

        {!isCompleted && canChange ? (
          <Button
            size="sm"
            variant="outline"
            disabled={completeRun.isPending}
            onClick={() => {
              completeRun.mutate(undefined, {
                onError: (err) => {
                  toast.error(err instanceof ApiError ? err.message : "完结轮次失败");
                },
              });
            }}
          >
            {completeRun.isPending ? "完结中…" : "完结轮次"}
          </Button>
        ) : null}
      </header>

      <section className="grid grid-cols-2 gap-3 rounded-lg border p-4 text-sm sm:grid-cols-6">
        <StatCard label="总用例" value={String(run.totalCount)} />
        <StatCard label="通过率" value={`${passRate}%`} />
        <StatCard label="通过" value={String(run.passedCount)} tone="text-emerald-600" />
        <StatCard label="失败" value={String(run.failedCount)} tone="text-destructive" />
        <StatCard label="阻塞" value={String(run.blockedCount)} tone="text-amber-600" />
        <StatCard label="待执行 / 跳过" value={`${run.pendingCount} / ${run.skippedCount}`} />
      </section>

      <section className="rounded-lg border">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead className="w-28">编码</TableHead>
              <TableHead>用例标题</TableHead>
              <TableHead className="w-24">执行结果</TableHead>
              <TableHead className="w-64">实际结果备注</TableHead>
              <TableHead className="w-36">关联缺陷</TableHead>
              <TableHead className="w-64">执行操作</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {run.items.map((item) => {
              const meta = RESULT_META[item.result];
              const actualValue = actualDrafts[item.id] ?? item.actualResult ?? "";
              return (
                <TableRow key={item.id}>
                  <TableCell className="font-mono text-xs">{item.caseCode}</TableCell>
                  <TableCell>
                    <Link
                      to={TESTCASE_PATHS.caseDetail(item.testCaseId)}
                      className="hover:underline"
                    >
                      {item.caseTitle}
                    </Link>
                  </TableCell>
                  <TableCell>
                    <Badge variant={meta.variant}>{meta.label}</Badge>
                  </TableCell>
                  <TableCell>
                    <Input
                      aria-label={`实际结果-${item.caseCode}`}
                      className="h-8 text-xs"
                      disabled={isCompleted || !canChange}
                      placeholder="记录实际表现或错误信息"
                      value={actualValue}
                      onChange={(event) =>
                        setActualDrafts((prev) => ({ ...prev, [item.id]: event.target.value }))
                      }
                    />
                  </TableCell>
                  <TableCell>
                    {item.defectTaskId ? (
                      <Link
                        to={`/tasks/${item.defectTaskId}`}
                        className="text-xs font-medium text-primary underline underline-offset-2"
                      >
                        缺陷 #{item.defectTaskId}
                      </Link>
                    ) : item.result === "FAILED" && canChange && canCreateBug ? (
                      <Button
                        size="sm"
                        variant="destructive"
                        disabled={filingItemId === item.id}
                        onClick={() => void handleFileBug(item)}
                      >
                        {filingItemId === item.id ? "创建中…" : "一键提 Bug"}
                      </Button>
                    ) : (
                      <span className="text-xs text-muted-foreground">—</span>
                    )}
                  </TableCell>
                  <TableCell>
                    {!isCompleted && canChange ? (
                      <div className="flex flex-wrap gap-1">
                        {RESULT_ACTIONS.map((action) => (
                          <Button
                            key={action.value}
                            size="sm"
                            variant={item.result === action.value ? "default" : "outline"}
                            className="h-7 px-2 text-xs"
                            disabled={recordItem.isPending}
                            onClick={() => handleMarkResult(item, action.value)}
                          >
                            {action.label}
                          </Button>
                        ))}
                      </div>
                    ) : (
                      <span className="text-xs text-muted-foreground">
                        {item.executedAt ? formatDateTime(item.executedAt) : "—"}
                      </span>
                    )}
                  </TableCell>
                </TableRow>
              );
            })}
          </TableBody>
        </Table>
      </section>
    </div>
  );
}

function StatCard({ label, value, tone }: { label: string; value: string; tone?: string }) {
  return (
    <div className="space-y-0.5">
      <p className="text-xs text-muted-foreground">{label}</p>
      <p className={`text-lg font-semibold ${tone ?? ""}`}>{value}</p>
    </div>
  );
}
