/**
 * 归档批次 `/audit/archives`（仅平台方）。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.5 与 {@code 04-api-contract.md} §8。
 *
 * <p>四个不能省的呈现：
 * 1. **状态用时间轴可视化**（决策 D93）：状态机有 6 个状态，文字徽标表达不了进度；
 * 2. **只显示合法的下一步操作**：`PENDING → detach` 会被后端拒绝
 *    （`AUDIT_ARCHIVE_STATE_INVALID`），因此界面**不提供跳步入口**——
 *    把 4 个按钮都放出来让用户点了报错，是最糟的设计；
 * 3. **确认文案写明后果**：`purge` 是本模块**唯一能真正删除审计数据**的入口，
 *    必须二次确认并说清「数据将从数据库永久删除」；
 * 4. **失败批次不提供「重试」**（决策 D92）：后端不自动重试，
 *    重复失败只会留下半成品文件，改为提示「排查原因后重新创建批次」。
 *
 * <p>创建批次分两步：先填分区名与目标（表单），再确认后果（二次确认框）——
 * 因为 `confirmed: true` 是契约强制的字段，且创建会立刻写归档文件。
 */
import { Plus } from "lucide-react";
import { useState } from "react";
import { z } from "zod";

import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { FormDialog } from "@/components/form/form-dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import { ArchiveBatchTimeline } from "../components/ArchiveBatchTimeline";
import {
  useArchiveBatchList,
  useCreateArchiveBatch,
  useDetachArchiveBatch,
  usePurgeArchiveBatch,
  useVerifyArchiveBatch,
} from "../hooks/use-archive-batches";
import { formatDate } from "../lib/audit-query";
import { AUDIT_PAGE_SIZE, ARCHIVE_PARTITION_PATTERN, type ArchiveBatch } from "../types";

const createSchema = z.object({
  partitionName: z
    .string()
    .regex(ARCHIVE_PARTITION_PATTERN, "分区名格式为 audit_log_YYYY_MM，如 audit_log_2026_03"),
  targetUri: z.string().min(1, "请填写归档目标").max(1024, "归档目标不能超过 1024 个字符"),
});

type CreateFormValues = z.infer<typeof createSchema>;

/** 待确认的高危操作。 */
type PendingAction =
  | { kind: "create"; values: CreateFormValues }
  | { kind: "detach"; batch: ArchiveBatch }
  | { kind: "purge"; batch: ArchiveBatch };

export function ArchiveBatchPage() {
  const [page, setPage] = useState(1);
  const [createOpen, setCreateOpen] = useState(false);
  const [pending, setPending] = useState<PendingAction | null>(null);

  const { data, isLoading, error, refetch } = useArchiveBatchList(page, AUDIT_PAGE_SIZE);
  const createBatch = useCreateArchiveBatch();
  const verifyBatch = useVerifyArchiveBatch();
  const detachBatch = useDetachArchiveBatch();
  const purgeBatch = usePurgeArchiveBatch();

  const batches = data?.records ?? [];

  const columns: DataTableColumn<ArchiveBatch>[] = [
    {
      key: "partitionName",
      header: "分区",
      className: "font-mono text-xs",
      cell: (row) => row.partitionName,
    },
    {
      key: "range",
      header: "时间范围",
      className: "text-xs",
      cell: (row) => `${formatDate(row.rangeStart)} ~ ${formatDate(row.rangeEnd)}`,
    },
    {
      key: "rowCount",
      header: "行数",
      headClassName: "w-28",
      className: "text-right font-mono text-xs",
      cell: (row) => (row.rowCount === null ? "—" : row.rowCount.toLocaleString("zh-CN")),
    },
    {
      key: "status",
      header: "状态",
      headClassName: "w-72",
      cell: (row) => <ArchiveBatchTimeline status={row.status} />,
    },
    {
      key: "artifact",
      header: "归档文件",
      className: "text-xs",
      cell: (row) => (
        <div className="space-y-0.5">
          <p className="font-mono text-xs break-all">{row.targetUri ?? "—"}</p>
          {row.checksum ? (
            <p className="font-mono text-xs text-muted-foreground" title={row.checksum}>
              SHA-256 {row.checksum.slice(0, 16)}…
            </p>
          ) : null}
          {row.failureReason ? (
            <p className="text-xs">失败原因：{row.failureReason}（请排查原因后重新创建批次）</p>
          ) : null}
        </div>
      ),
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-28 text-right",
      className: "text-right",
      cell: (row) => {
        // 只显示状态机允许的下一步：跳步会被后端拒绝，界面不该提供入口
        if (row.status === "EXPORTED") {
          return (
            <Button
              variant="outline"
              size="sm"
              disabled={verifyBatch.isPending && verifyBatch.variables === row.id}
              onClick={() => verifyBatch.mutate(row.id)}
            >
              校验
            </Button>
          );
        }
        if (row.status === "VERIFIED") {
          return (
            <Button
              variant="outline"
              size="sm"
              onClick={() => setPending({ kind: "detach", batch: row })}
            >
              分离
            </Button>
          );
        }
        if (row.status === "DETACHED") {
          return (
            <Button
              variant="destructive"
              size="sm"
              onClick={() => setPending({ kind: "purge", batch: row })}
            >
              清除
            </Button>
          );
        }
        if (row.status === "PENDING") {
          return (
            <Button
              variant="outline"
              size="sm"
              disabled
              title="批次尚未完成导出（后端要求先到「已导出」才能校验），请刷新后重试"
            >
              校验
            </Button>
          );
        }
        return (
          <span className="text-xs text-muted-foreground">
            {row.status === "FAILED" ? "流程已终止" : "终态，无后续操作"}
          </span>
        );
      },
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-start justify-between gap-4">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">归档批次</h1>
          <p className="text-sm text-muted-foreground">
            仅平台方可见；归档是本模块唯一能真正删除审计数据的动作
          </p>
        </div>
        <Button onClick={() => setCreateOpen(true)}>
          <Plus />
          创建归档批次
        </Button>
      </div>

      <Alert>
        <AlertTitle>归档会把已超出在线保留期的审计数据导出到归档文件，并从在线表中分离</AlertTitle>
        <AlertDescription>
          归档后的数据仍可通过归档文件恢复，但不再出现在审计查询中。
          「清除」是最后一步，会把分区表从数据库永久删除，仅归档文件可恢复——
          本模块没有别的删除审计的入口，因此每一步都需要二次确认并全程留痕。
        </AlertDescription>
      </Alert>

      <DataTable
        columns={columns}
        rows={batches}
        rowKey={(row) => row.id}
        loading={isLoading}
        error={error}
        emptyText="还没有归档批次。当审计数据超出在线保留期后，可由平台方创建归档批次。"
        onRetry={() => void refetch()}
        pagination={{
          page,
          pageSize: data?.pageSize ?? AUDIT_PAGE_SIZE,
          total: data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      {createOpen ? (
        <FormDialog<CreateFormValues>
          open
          onOpenChange={(open) => {
            if (!open) {
              createBatch.reset();
              setCreateOpen(false);
            }
          }}
          title="创建归档批次"
          description="创建后会立即把该分区导出到目标路径。分区名与目标都会记入审计。"
          schema={createSchema}
          defaultValues={{ partitionName: "", targetUri: "" }}
          submitText="下一步"
          submitting={false}
          error={null}
          onSubmit={(values) => {
            setCreateOpen(false);
            setPending({ kind: "create", values });
          }}
        >
          {(form) => (
            <>
              <div className="space-y-2">
                <Label htmlFor="archive-partition">分区名</Label>
                <Input
                  id="archive-partition"
                  className="font-mono text-xs"
                  placeholder="audit_log_2026_03"
                  {...form.register("partitionName")}
                />
                {form.formState.errors.partitionName ? (
                  <p className="text-xs text-destructive">
                    {form.formState.errors.partitionName.message}
                  </p>
                ) : null}
              </div>
              <div className="space-y-2">
                <Label htmlFor="archive-target">归档目标</Label>
                <Input
                  id="archive-target"
                  className="font-mono text-xs"
                  placeholder="file:///archive/audit/"
                  {...form.register("targetUri")}
                />
                {form.formState.errors.targetUri ? (
                  <p className="text-xs text-destructive">
                    {form.formState.errors.targetUri.message}
                  </p>
                ) : null}
                <p className="text-xs text-muted-foreground">
                  目标由你给出而不是服务端拼：归档目标与部署环境相关，写死在代码里会让
                  「测试环境归档到生产目录」成为可能。服务端会校验路径在归档根目录内。
                </p>
              </div>
            </>
          )}
        </FormDialog>
      ) : null}

      <ConfirmDialog
        open={pending !== null}
        onOpenChange={(open) => {
          if (!open) {
            createBatch.reset();
            detachBatch.reset();
            purgeBatch.reset();
            setPending(null);
          }
        }}
        title={
          pending?.kind === "purge"
            ? "清除归档分区（不可逆）"
            : pending?.kind === "detach"
              ? "分离归档分区"
              : "创建归档批次"
        }
        description={
          pending?.kind === "purge"
            ? `「${pending.batch.partitionName}」的数据将从数据库永久删除，仅归档文件（${
                pending.batch.targetUri ?? "—"
              }）可恢复。这是本模块唯一能真正删除审计数据的操作，且不可撤销。`
            : pending?.kind === "detach"
              ? `分离后「${pending.batch.partitionName}」的数据不再出现在审计查询中，但数据仍在数据库中，30 天内可重新挂载。`
              : pending?.kind === "create"
                ? `将立即导出分区「${pending.values.partitionName}」到 ${pending.values.targetUri}，并把该分区标记为已导出。该操作会产生审计记录。`
                : ""
        }
        destructive={pending?.kind === "purge"}
        confirmText={
          pending?.kind === "purge"
            ? "确认清除"
            : pending?.kind === "detach"
              ? "确认分离"
              : "确认创建"
        }
        submitting={createBatch.isPending || detachBatch.isPending || purgeBatch.isPending}
        error={createBatch.error ?? detachBatch.error ?? purgeBatch.error}
        onConfirm={() => {
          if (pending?.kind === "create") {
            createBatch.mutate(
              { ...pending.values, confirmed: true },
              { onSuccess: () => setPending(null) },
            );
            return;
          }
          if (pending?.kind === "detach") {
            detachBatch.mutate(pending.batch.id, { onSuccess: () => setPending(null) });
            return;
          }
          if (pending?.kind === "purge") {
            purgeBatch.mutate(
              { batchId: pending.batch.id, confirmed: true },
              { onSuccess: () => setPending(null) },
            );
          }
        }}
      />
    </div>
  );
}
