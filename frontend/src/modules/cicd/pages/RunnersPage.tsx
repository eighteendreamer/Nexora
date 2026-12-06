/**
 * 执行器（`/ci/runners`）—— **纯只读**（`07-ui-pages.md` §八）。
 *
 * ## ⚠️ 这里是 M10 的**投影**，不是「服务器管理」
 *
 * 执行器 = M10 里的一台服务器（流水线在它上面跑）。本页**没有任何写动作** ——
 * 「在这里加服务器」是**职责边界之外**的事（服务器归 M10）。加一个按钮就等于
 * 在 CI 模块里长出第二套服务器写入路径（`MEMORY.md` 1.8 的「同一规则第二实现」）。
 *
 * ## ⚠️ 两种「空」要分得开（§八 的表格）
 *
 * | 状态 | 页面 |
 * |---|---|
 * | `degradations` 含 M10 不可用 | 降级提示条（文案来自后端 `hint`）+「未取得执行器（见上方说明）」 |
 * | `degradations` 空 + 列表空 | 「M10 里还没有服务器 —— 先到『服务器』模块添加」 |
 *
 * ⚠️ 第二种空是**可行动的信息**：用户知道该去哪个模块做什么。
 */
import { RefreshCw } from "lucide-react";

import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

import { useRunners } from "../hooks/use-cicd";
import { describeUsedBy } from "../lib/ci-display";
import { describeCiError, describeRunnersDegradation } from "../lib/ci-error-messages";
import type { Runner } from "../types";

export function RunnersPage() {
  const runners = useRunners();

  const records = runners.data?.data ?? [];
  const degradationText = describeRunnersDegradation(runners.data?.degradations);

  const columns: DataTableColumn<Runner>[] = [
    {
      key: "name",
      header: "服务器",
      cell: (runner) => <span className="font-medium">{runner.name}</span>,
    },
    {
      key: "online",
      header: "在线",
      cell: (runner) =>
        runner.online ? <Badge>在线</Badge> : <Badge variant="secondary">离线</Badge>,
    },
    {
      key: "usedBy",
      header: "被流水线引用",
      cell: (runner) => {
        const text = describeUsedBy(runner.usedByPipelines);
        return runner.usedByPipelines.length === 0 ? (
          <span className="text-muted-foreground text-xs">{text}</span>
        ) : (
          <span
            className="text-xs"
            title={runner.usedByPipelines.map((item) => item.name).join("、")}
          >
            {text}
          </span>
        );
      },
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">执行器</h1>
        <Button size="sm" variant="outline" onClick={() => void runners.refetch()}>
          <RefreshCw className="mr-1 size-3.5" />
          刷新
        </Button>
      </div>

      {degradationText !== null ? (
        <Alert variant="destructive">
          <AlertTitle>未取得执行器列表</AlertTitle>
          <AlertDescription>{degradationText}</AlertDescription>
        </Alert>
      ) : null}

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(runner) => runner.serverId}
        loading={runners.isLoading}
        error={runners.isError ? { message: describeCiError(runners.error) } : null}
        emptyText={degradationText === null ? "暂无执行器" : "未取得执行器"}
        onRetry={() => void runners.refetch()}
      />
    </div>
  );
}
