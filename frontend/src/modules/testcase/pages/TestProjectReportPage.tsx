import { Link, useParams } from "react-router-dom";

import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { useQueryErrorToast } from "@/lib/use-error-toast";

import { useTestProjectReport } from "../hooks/use-test-projects";
import { formatDateTime } from "../lib/testcase-format";
import { TESTCASE_PATHS } from "../lib/testcase-paths";
import type { TestRunStatus, TestRunSummary } from "../types";

const RUN_STATUS_LABELS: Record<TestRunStatus, string> = {
  QUEUED: "排队中",
  RUNNING: "执行中",
  IN_PROGRESS: "执行中",
  COMPLETED: "已完结",
  FAILED: "执行失败",
  CANCELLED: "已取消",
  TIMED_OUT: "已超时",
};

export function TestProjectReportPage() {
  const params = useParams<{ testProjectId: string }>();
  const testProjectId = Number(params.testProjectId);
  const report = useTestProjectReport(testProjectId);

  useQueryErrorToast(report, () => "测试项目报告加载失败。");

  if (report.isPending) {
    return <p className="p-6 text-sm text-muted-foreground">加载中…</p>;
  }
  if (report.isError || !report.data) {
    return null;
  }

  const data = report.data;
  const passRate = `${Math.round(data.passRate * 100)}%`;

  return (
    <div className="flex flex-col gap-4">
      <header className="space-y-1">
        <Link
          to={TESTCASE_PATHS.testProjectDetail(testProjectId)}
          className="text-xs text-muted-foreground hover:underline"
        >
          ← 返回测试项目
        </Link>
        <h1 className="text-xl font-semibold tracking-tight">测试项目报告</h1>
        <p className="text-sm text-muted-foreground">
          汇总该测试项目下全部执行轮次的执行明细，重复执行按明细分别计数。
        </p>
      </header>

      <section className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard label="执行轮次" value={String(data.runCount)} />
        <StatCard label="总明细" value={String(data.totalCount)} />
        <StatCard label="通过率" value={passRate} tone="text-emerald-600" />
        <StatCard label="待执行" value={String(data.pendingCount)} />
      </section>

      <Card>
        <CardHeader>
          <CardTitle>执行结果汇总</CardTitle>
          <CardDescription>
            统计口径：所有轮次的用例执行明细总和，不受列表分页影响。
          </CardDescription>
        </CardHeader>
        <CardContent className="grid grid-cols-2 gap-3 sm:grid-cols-5">
          <StatCard label="通过" value={String(data.passedCount)} tone="text-emerald-600" />
          <StatCard label="失败" value={String(data.failedCount)} tone="text-destructive" />
          <StatCard label="阻塞" value={String(data.blockedCount)} tone="text-amber-600" />
          <StatCard label="跳过" value={String(data.skippedCount)} />
          <StatCard label="待执行" value={String(data.pendingCount)} />
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>最新轮次</CardTitle>
        </CardHeader>
        <CardContent>
          {data.latestRun ? (
            <RunSummary run={data.latestRun} />
          ) : (
            <p className="text-sm text-muted-foreground">暂无执行轮次</p>
          )}
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>跨轮次趋势</CardTitle>
          <CardDescription>
            按后端返回的最新在前顺序展示每轮执行结果，不由分页数据推算。
          </CardDescription>
        </CardHeader>
        <CardContent>
          {data.runs.length > 0 ? (
            <div className="space-y-3">
              {data.runs.map((run) => (
                <RunSummary key={run.id} run={run} />
              ))}
            </div>
          ) : (
            <p className="text-sm text-muted-foreground">
              暂无执行轮次，完成执行后这里会显示趋势。
            </p>
          )}
        </CardContent>
      </Card>
    </div>
  );
}

function RunSummary({ run }: { run: TestRunSummary }) {
  const passRate =
    run.totalCount === 0 ? "0%" : `${Math.round((run.passedCount / run.totalCount) * 100)}%`;
  const distribution = `通过 ${run.passedCount} · 失败 ${run.failedCount} · 阻塞 ${run.blockedCount} · 跳过 ${run.skippedCount} · 待执行 ${run.pendingCount}`;

  return (
    <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border p-3">
      <div className="min-w-0 space-y-1">
        <Link to={TESTCASE_PATHS.testRunDetail(run.id)} className="font-medium hover:underline">
          {run.name}
        </Link>
        <p className="text-xs text-muted-foreground">
          通过率：{passRate} · 结果分布：{distribution}
        </p>
        <p className="text-xs text-muted-foreground">创建时间：{formatDateTime(run.createdAt)}</p>
      </div>
      <Badge variant={run.status === "COMPLETED" ? "secondary" : "default"}>
        {RUN_STATUS_LABELS[run.status]}
      </Badge>
    </div>
  );
}

function StatCard({ label, value, tone }: { label: string; value: string; tone?: string }) {
  return (
    <div className="space-y-0.5 rounded-lg border p-3">
      <p className="text-xs text-muted-foreground">{label}</p>
      <p className={`text-lg font-semibold ${tone ?? ""}`}>{value}</p>
    </div>
  );
}
