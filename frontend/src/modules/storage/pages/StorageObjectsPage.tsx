import { useQueryClient } from "@tanstack/react-query";
import { CheckCircle2, Copy, Download, Trash2, Upload } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { formatAbsoluteTime, formatRelativeTime } from "@/lib/time-format";

import { storageApi } from "../api";
import { FileDropzone } from "../components/FileDropzone";
import {
  STORAGE_PAGE_SIZE,
  useDeleteStorageObject,
  useStorageObjects,
  useVerifyStorageObject,
} from "../hooks/use-storage-objects";
import { storageKeys } from "../lib/storage-keys";
import { STORAGE_PERMISSIONS } from "../permissions";
import type { StorageObjectView, StorageStatus } from "../types";

const STATUS_META: Record<
  StorageStatus,
  { label: string; variant: "default" | "secondary" | "destructive" | "outline" }
> = {
  READY: { label: "可用", variant: "default" },
  PENDING: { label: "待核实", variant: "secondary" },
  FAILED: { label: "失败", variant: "destructive" },
  DELETED: { label: "已删除", variant: "outline" },
};

function formatBytes(bytes: number | null): string {
  if (bytes === null) {
    return "—";
  }
  if (bytes < 1024) {
    return `${bytes} B`;
  }
  if (bytes < 1024 * 1024) {
    return `${(bytes / 1024).toFixed(1)} KiB`;
  }
  if (bytes < 1024 * 1024 * 1024) {
    return `${(bytes / (1024 * 1024)).toFixed(2)} MiB`;
  }
  return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GiB`;
}

export function StorageObjectsPage() {
  const queryClient = useQueryClient();
  const [statusFilter, setStatusFilter] = useState<StorageStatus | "ALL">("ALL");
  const [page, setPage] = useState(1);
  const [uploadOpen, setUploadOpen] = useState(false);
  const [pendingDelete, setPendingDelete] = useState<StorageObjectView | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [downloadingId, setDownloadingId] = useState<number | null>(null);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  const objectsQuery = useStorageObjects(
    statusFilter === "ALL" ? undefined : statusFilter,
    page,
    STORAGE_PAGE_SIZE,
  );
  const verifyObject = useVerifyStorageObject();
  const deleteObject = useDeleteStorageObject();

  const records = objectsQuery.data?.records ?? [];

  const handleDownload = async (item: StorageObjectView) => {
    setActionError(null);
    setDownloadingId(item.id);
    try {
      const result = await storageApi.downloadUrl(item.id);
      window.open(result.url, "_blank", "noopener,noreferrer");
    } catch (error) {
      setActionError(error instanceof Error ? error.message : "签发下载地址失败");
    } finally {
      setDownloadingId(null);
    }
  };

  const handleCopyKey = async (key: string) => {
    if (!navigator.clipboard) {
      return;
    }
    try {
      await navigator.clipboard.writeText(key);
      setCopiedKey(key);
      window.setTimeout(() => {
        setCopiedKey((current) => (current === key ? null : current));
      }, 1500);
    } catch {
      // 浏览器禁用剪贴板时静默忽略
    }
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="text-xl font-semibold">对象存储</h1>
        <Can permission={STORAGE_PERMISSIONS.UPLOAD}>
          <Button size="sm" onClick={() => setUploadOpen(true)}>
            <Upload className="mr-1.5 size-4" />
            上传文件
          </Button>
        </Can>
      </div>

      {actionError ? (
        <Alert variant="destructive">
          <AlertDescription>{actionError}</AlertDescription>
        </Alert>
      ) : null}

      <div className="flex flex-wrap items-center gap-2">
        <Select
          value={statusFilter}
          onValueChange={(value) => {
            setStatusFilter(value as StorageStatus | "ALL");
            setPage(1);
          }}
        >
          <SelectTrigger className="w-36" aria-label="状态筛选">
            <SelectValue placeholder="状态" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="ALL">全部状态</SelectItem>
            <SelectItem value="READY">可用</SelectItem>
            <SelectItem value="PENDING">待核实</SelectItem>
            <SelectItem value="FAILED">失败</SelectItem>
          </SelectContent>
        </Select>
      </div>

      <DataTable
        columns={[
          {
            key: "id",
            header: "ID",
            cell: (row: StorageObjectView) => (
              <span className="font-mono text-xs text-muted-foreground">#{row.id}</span>
            ),
          },
          {
            key: "key",
            header: "对象键",
            cell: (row: StorageObjectView) => (
              <div className="flex items-center gap-1.5">
                <code className="max-w-[340px] truncate text-xs" title={row.key}>
                  {row.key}
                </code>
                <Button
                  type="button"
                  variant="ghost"
                  size="icon"
                  className="size-6"
                  title="复制对象键"
                  aria-label={`复制对象键 ${row.key}`}
                  onClick={() => void handleCopyKey(row.key)}
                >
                  <Copy className="size-3.5" />
                </Button>
                {copiedKey === row.key ? (
                  <span className="text-xs text-muted-foreground">已复制</span>
                ) : null}
              </div>
            ),
          },
          {
            key: "status",
            header: "状态",
            cell: (row: StorageObjectView) => {
              const meta = STATUS_META[row.status];
              return <Badge variant={meta.variant}>{meta.label}</Badge>;
            },
          },
          {
            key: "size",
            header: "大小",
            cell: (row: StorageObjectView) => (
              <span className="font-mono text-xs">{formatBytes(row.size)}</span>
            ),
          },
          {
            key: "contentType",
            header: "类型",
            cell: (row: StorageObjectView) => (
              <span className="text-xs text-muted-foreground">{row.contentType ?? "—"}</span>
            ),
          },
          {
            key: "createdAt",
            header: "创建时间",
            cell: (row: StorageObjectView) => (
              <span
                className="text-xs text-muted-foreground"
                title={formatAbsoluteTime(row.createdAt)}
              >
                {formatRelativeTime(row.createdAt)}
              </span>
            ),
          },
          {
            key: "actions",
            header: "操作",
            cell: (row: StorageObjectView) => (
              <div className="flex items-center gap-1">
                {row.status === "READY" ? (
                  <Can permission={STORAGE_PERMISSIONS.DOWNLOAD}>
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      disabled={downloadingId === row.id}
                      onClick={() => void handleDownload(row)}
                    >
                      <Download className="mr-1 size-3.5" />
                      {downloadingId === row.id ? "签发中…" : "下载"}
                    </Button>
                  </Can>
                ) : null}
                {row.status === "PENDING" ? (
                  <Can permission={STORAGE_PERMISSIONS.UPLOAD}>
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      disabled={verifyObject.isPending}
                      onClick={() => {
                        setActionError(null);
                        verifyObject.mutate(row.id, {
                          onError: (err) => {
                            setActionError(err instanceof Error ? err.message : "核实对象失败");
                          },
                        });
                      }}
                    >
                      <CheckCircle2 className="mr-1 size-3.5" />
                      核实
                    </Button>
                  </Can>
                ) : null}
                {row.status !== "DELETED" ? (
                  <Can permission={STORAGE_PERMISSIONS.DELETE}>
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      className="text-destructive hover:text-destructive"
                      onClick={() => {
                        deleteObject.reset();
                        setPendingDelete(row);
                      }}
                    >
                      <Trash2 className="mr-1 size-3.5" />
                      删除
                    </Button>
                  </Can>
                ) : null}
              </div>
            ),
          },
        ]}
        rows={records}
        rowKey={(row) => row.id}
        loading={objectsQuery.isLoading}
        error={objectsQuery.error}
        emptyText={statusFilter === "ALL" ? "暂无存储对象" : "没有符合该状态的存储对象"}
        onRetry={() => void objectsQuery.refetch()}
        pagination={{
          page,
          pageSize: STORAGE_PAGE_SIZE,
          total: objectsQuery.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      <Dialog open={uploadOpen} onOpenChange={setUploadOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>上传文件到对象存储</DialogTitle>
          </DialogHeader>
          <FileDropzone
            onUploaded={() => {
              void queryClient.invalidateQueries({ queryKey: storageKeys.all });
              setUploadOpen(false);
            }}
          />
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={pendingDelete !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingDelete(null);
            deleteObject.reset();
          }
        }}
        title="永久删除存储对象？"
        destructive
        confirmText="确认删除"
        description={
          pendingDelete ? (
            <>
              将永久删除对象 <code className="text-xs">{pendingDelete.key}</code>
              ，此操作不可逆。请确认不再有附件或制品引用该对象。
            </>
          ) : null
        }
        submitting={deleteObject.isPending}
        error={deleteObject.error}
        onConfirm={() => {
          if (!pendingDelete) {
            return;
          }
          deleteObject.mutate(
            { id: pendingDelete.id, version: pendingDelete.version },
            {
              onSuccess: () => {
                setPendingDelete(null);
              },
            },
          );
        }}
      />
    </div>
  );
}
