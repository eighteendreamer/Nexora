/**
 * 变量（`/ci/variables`）—— `07-ui-pages.md` §九。
 *
 * ## ⚠️ 变量是**明文**（与秘密刻意不同）
 *
 * 列表**含 `value`**（端点 18 —— 变量本就非秘密，页面要显示它才能核对）。
 * 秘密页则**没有任何值字段** —— 两者在**权限**上共用 `ci:secret:manage`，
 * 但在**可见性**与**二次确认**上刻意分开（权限相同 ≠ 语义相同 —— `MEMORY.md` 1.8）。
 *
 * ## ⚠️ 端点是 **upsert**（新建 / 更新同一个）
 *
 * 「同名同作用域将**覆盖旧值**」必须写在提交按钮旁 —— 否则用户以为自己在「新建第二条」，
 * 实际把旧值改掉了（`04` 端点 19 的语义）。
 *
 * ⚠️ 因此**编辑态键名与作用域禁用**：改键名 = 删旧建新 ——
 * 在 upsert 语义下「改了键名」会留下一条旧的（悄悄没删）。
 */
import { Plus, RefreshCw } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import {
  CI_PAGE_SIZE,
  useDeleteVariable,
  usePipelineOptions,
  useSaveVariable,
  useVariables,
} from "../hooks/use-cicd";
import { formatCiTime, formatRelativeTime, formatScope } from "../lib/ci-display";
import { describeCiError } from "../lib/ci-error-messages";
import { CI_PERMISSIONS } from "../permissions";
import type { Variable } from "../types";

/** 租户级作用域的哨兵（Radix Select 不接受空串作为 value）。 */
const TENANT_SCOPE = "__tenant__";

/** 表单态。 */
interface VariableForm {
  key: string;
  /** null = 租户级。 */
  pipelineId: number | null;
  value: string;
}

function emptyForm(): VariableForm {
  return { key: "", pipelineId: null, value: "" };
}

export function VariablesPage() {
  const [page, setPage] = useState(1);
  const [scopeFilter, setScopeFilter] = useState<number | null>(null);
  const variables = useVariables(scopeFilter, page);
  const pipelines = usePipelineOptions();
  const saveVariable = useSaveVariable();
  const deleteVariable = useDeleteVariable();

  const [dialogOpen, setDialogOpen] = useState(false);
  /** 编辑中的变量（null = 新建）。 */
  const [editing, setEditing] = useState<Variable | null>(null);
  const [form, setForm] = useState<VariableForm>(emptyForm());
  const [deleteTarget, setDeleteTarget] = useState<Variable | null>(null);

  const records = variables.data?.records ?? [];
  const total = variables.data?.total ?? 0;
  const pipelineRecords = pipelines.data?.data?.records ?? [];

  /** 作用域 → 显示名（pipelineId → 流水线名）。 */
  function scopeLabel(pipelineId: number | null): string {
    if (pipelineId === null) {
      return formatScope(null);
    }
    const found = pipelineRecords.find((pipeline) => pipeline.id === pipelineId);
    return formatScope(pipelineId, found?.name ?? null);
  }

  async function submit() {
    await saveVariable.mutateAsync({
      key: form.key.trim(),
      pipelineId: form.pipelineId,
      value: form.value,
    });
    setDialogOpen(false);
    setEditing(null);
    setForm(emptyForm());
  }

  const submitDisabled = form.key.trim() === "" || form.value === "";

  const columns: DataTableColumn<Variable>[] = [
    {
      key: "key",
      header: "键名",
      cell: (variable) => <code className="font-mono text-xs">{variable.key}</code>,
    },
    {
      key: "scope",
      header: "作用域",
      cell: (variable) => <span className="text-xs">{scopeLabel(variable.pipelineId)}</span>,
    },
    {
      key: "value",
      header: "值（明文）",
      cell: (variable) => (
        <code className="block max-w-[320px] truncate font-mono text-xs" title={variable.value}>
          {variable.value}
        </code>
      ),
    },
    {
      key: "updatedAt",
      header: "更新于",
      cell: (variable) => (
        <span className="text-xs" title={formatCiTime(variable.updatedAt)}>
          {formatRelativeTime(variable.updatedAt)}
        </span>
      ),
    },
    {
      key: "actions",
      header: "操作",
      cell: (variable) => (
        <Can permission={CI_PERMISSIONS.SECRET_MANAGE}>
          <div className="flex gap-2">
            <Button
              size="sm"
              variant="outline"
              onClick={() => {
                setEditing(variable);
                setForm({
                  key: variable.key,
                  pipelineId: variable.pipelineId,
                  value: variable.value,
                });
                setDialogOpen(true);
              }}
            >
              编辑
            </Button>
            <Button size="sm" variant="outline" onClick={() => setDeleteTarget(variable)}>
              删除
            </Button>
          </div>
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">变量</h1>
          <p className="text-muted-foreground text-xs">
            变量是明文 —— 脚本用 $NX_VAR_&lt;键&gt; 读取。要放凭据请用「秘密」。
          </p>
        </div>
        <div className="flex gap-2">
          <Button size="sm" variant="outline" onClick={() => void variables.refetch()}>
            <RefreshCw className="mr-1 size-3.5" />
            刷新
          </Button>
          <Can permission={CI_PERMISSIONS.SECRET_MANAGE}>
            <Button
              size="sm"
              onClick={() => {
                setEditing(null);
                setForm(emptyForm());
                setDialogOpen(true);
              }}
            >
              <Plus className="mr-1 size-3.5" />
              新建变量
            </Button>
          </Can>
        </div>
      </div>

      {/* 作用域筛选（⚠️ 服务端参数） */}
      <div className="w-64 space-y-1">
        <span className="text-muted-foreground text-xs">作用域</span>
        <Select
          value={scopeFilter === null ? TENANT_SCOPE : String(scopeFilter)}
          onValueChange={(value) => {
            setScopeFilter(value === TENANT_SCOPE ? null : Number(value));
            setPage(1);
          }}
        >
          <SelectTrigger aria-label="按作用域筛选">
            <SelectValue placeholder="全部作用域" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={TENANT_SCOPE}>全部作用域</SelectItem>
            {pipelineRecords.map((pipeline) => (
              <SelectItem key={pipeline.id} value={String(pipeline.id)}>
                {pipeline.name}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(variable) => variable.id}
        loading={variables.isLoading}
        error={variables.isError ? { message: describeCiError(variables.error) } : null}
        emptyText="还没有变量 —— 用右上角「新建变量」添加（脚本用 $NX_VAR_<键> 读）。"
        onRetry={() => void variables.refetch()}
        pagination={{ page, pageSize: CI_PAGE_SIZE, total, onPageChange: setPage }}
      />

      {/* 新建 / 编辑（端点 19 = upsert） */}
      <Dialog
        open={dialogOpen}
        onOpenChange={(next) => {
          setDialogOpen(next);
          if (!next) {
            setEditing(null);
            setForm(emptyForm());
          }
        }}
      >
        <DialogContent className="max-w-lg">
          <DialogHeader>
            <DialogTitle>{editing === null ? "新建变量" : `编辑变量：${editing.key}`}</DialogTitle>
            <DialogDescription>
              键名形如 ABC_1（大写字母开头，只含大写字母 / 数字 / 下划线）。
            </DialogDescription>
          </DialogHeader>

          <div className="space-y-3">
            <div className="space-y-1">
              <Label htmlFor="variable-key">键名</Label>
              <Input
                id="variable-key"
                placeholder="BRANCH"
                disabled={editing !== null}
                value={form.key}
                onChange={(event) => setForm({ ...form, key: event.target.value })}
              />
              {editing === null ? null : (
                <p className="text-muted-foreground text-xs">
                  键名与作用域不可修改 —— 改名等于删旧建新，请删除后重建。
                </p>
              )}
            </div>

            <div className="space-y-1">
              <Label htmlFor="variable-scope">作用域</Label>
              <Select
                value={form.pipelineId === null ? TENANT_SCOPE : String(form.pipelineId)}
                disabled={editing !== null}
                onValueChange={(value) =>
                  setForm({ ...form, pipelineId: value === TENANT_SCOPE ? null : Number(value) })
                }
              >
                <SelectTrigger id="variable-scope">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value={TENANT_SCOPE}>租户级（所有流水线可用）</SelectItem>
                  {pipelineRecords.map((pipeline) => (
                    <SelectItem key={pipeline.id} value={String(pipeline.id)}>
                      {pipeline.name}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>

            <div className="space-y-1">
              <Label htmlFor="variable-value">值</Label>
              <Input
                id="variable-value"
                value={form.value}
                onChange={(event) => setForm({ ...form, value: event.target.value })}
              />
              <p className="text-muted-foreground text-xs">
                不能含换行或 NUL。同名同作用域将<strong>覆盖旧值</strong>。
              </p>
            </div>

            {saveVariable.isError ? (
              <p className="text-destructive text-sm">{describeCiError(saveVariable.error)}</p>
            ) : null}
          </div>

          <DialogFooter>
            <Button variant="outline" onClick={() => setDialogOpen(false)}>
              取消
            </Button>
            <Button
              disabled={submitDisabled || saveVariable.isPending}
              onClick={() => void submit()}
            >
              {saveVariable.isPending ? "保存中…" : "保存"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* 删除（⚠️ 无 428 —— 变量不是凭据） */}
      <ConfirmDialog
        open={deleteTarget !== null}
        onOpenChange={(next) => {
          if (!next) {
            setDeleteTarget(null);
          }
        }}
        title="删除这个变量？"
        description="使用它的脚本会拿不到值 —— 先改流水线再删。"
        destructive
        confirmText="确认删除"
        submitting={deleteVariable.isPending}
        error={deleteVariable.error}
        onConfirm={() => {
          if (deleteTarget === null) {
            return;
          }
          void deleteVariable.mutateAsync(deleteTarget.id).then(() => setDeleteTarget(null));
        }}
      />
    </div>
  );
}
