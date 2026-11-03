/**
 * 秘密（`/ci/secrets`）—— `07-ui-pages.md` §十。
 *
 * ## ⚠️⚠️ 本页**没有任何值**
 *
 * 秘密是 **write-only**（`04` 端点 21 的形状即防线 —— DTO 里没有值字段）。
 * 行上**没有「查看」「编辑」** —— 页面里**不存在**任何显示值的组件。
 * **这是设计，不是遗漏**：能读回的秘密就不是秘密了（`05` §2.1）。
 *
 * ## ⚠️ 与变量的区别（同一权限点，不同语义 —— `MEMORY.md` 1.8）
 *
 * | | 变量 | 秘密 |
 * |---|---|---|
 * | 列表含值 | ✅（明文） | ❌（**永不回显**） |
 * | 二次确认 | ❌ | ✅（428） |
 * | 脚本读取 | $NX_VAR_&lt;键&gt; | $NX_SECRET_&lt;键&gt; |
 *
 * ## ⚠️ 残余风险必须如实写出来（`05` §2.1 逐字）
 *
 * 平台只脱敏**自己注入的原始值** —— 脚本自己打印的变体（base64 / 拼接 / 子串）
 * **不受控**。这句话必须常驻在新建表单里：它是**用户的责任边界**，不是平台的免责声明。
 */
import { Eye, EyeOff, Plus, RefreshCw } from "lucide-react";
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
  useCreateSecret,
  useDeleteSecret,
  usePipelineOptions,
  useSecrets,
} from "../hooks/use-cicd";
import { formatCiTime, formatRelativeTime, formatScope } from "../lib/ci-display";
import { describeCiError } from "../lib/ci-error-messages";
import { CI_PERMISSIONS } from "../permissions";
import type { Secret } from "../types";

/** 租户级作用域的哨兵（Radix Select 不接受空串作为 value）。 */
const TENANT_SCOPE = "__tenant__";

/** 新建表单。 */
interface SecretForm {
  key: string;
  /** null = 租户级。 */
  pipelineId: number | null;
  value: string;
}

function emptyForm(): SecretForm {
  return { key: "", pipelineId: null, value: "" };
}

export function SecretsPage() {
  const [page, setPage] = useState(1);
  const [scopeFilter, setScopeFilter] = useState<number | null>(null);
  const secrets = useSecrets(scopeFilter, page);
  const pipelines = usePipelineOptions();
  const createSecret = useCreateSecret();
  const deleteSecret = useDeleteSecret();

  const [dialogOpen, setDialogOpen] = useState(false);
  const [form, setForm] = useState<SecretForm>(emptyForm());
  const [revealValue, setRevealValue] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<Secret | null>(null);
  /** 保存成功后的提示（⚠️ 只说事实：值取不回来了）。 */
  const [savedNotice, setSavedNotice] = useState<string | null>(null);

  const records = secrets.data?.records ?? [];
  const total = secrets.data?.total ?? 0;
  const pipelineRecords = pipelines.data?.data?.records ?? [];

  /** 作用域 → 显示名。 */
  function scopeLabel(pipelineId: number | null): string {
    if (pipelineId === null) {
      return formatScope(null);
    }
    const found = pipelineRecords.find((pipeline) => pipeline.id === pipelineId);
    return formatScope(pipelineId, found?.name ?? null);
  }

  async function submit() {
    const saved = await createSecret.mutateAsync({
      key: form.key.trim(),
      pipelineId: form.pipelineId,
      value: form.value,
      confirmed: true,
    });
    // ⚠️ 成功后**清空表单 + 关闭**（值不可再取回）
    setDialogOpen(false);
    setForm(emptyForm());
    setRevealValue(false);
    setSavedNotice(
      `已保存「${saved.key}」（轮换号 ${saved.rotationNo}）—— 值无法再取回；要换值请再建一次（轮换号 +1）。`,
    );
  }

  const submitDisabled = form.key.trim() === "" || form.value === "";

  const columns: DataTableColumn<Secret>[] = [
    {
      key: "key",
      header: "键名",
      cell: (secret) => <code className="font-mono text-xs">{secret.key}</code>,
    },
    {
      key: "scope",
      header: "作用域",
      cell: (secret) => <span className="text-xs">{scopeLabel(secret.pipelineId)}</span>,
    },
    {
      key: "rotation",
      header: "轮换号",
      cell: (secret) => <span className="text-xs">#{secret.rotationNo}</span>,
    },
    {
      key: "updatedAt",
      header: "更新于",
      cell: (secret) => (
        <span className="text-xs" title={formatCiTime(secret.updatedAt)}>
          {formatRelativeTime(secret.updatedAt)}
        </span>
      ),
    },
    {
      key: "actions",
      header: "操作",
      cell: (secret) => (
        <Can permission={CI_PERMISSIONS.SECRET_MANAGE}>
          <Button size="sm" variant="outline" onClick={() => setDeleteTarget(secret)}>
            删除
          </Button>
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">秘密</h1>
          <p className="text-muted-foreground text-xs">
            值写入后<strong>无法取回</strong>（write-only）—— 脚本用 $NX_SECRET_&lt;键&gt; 读取。
          </p>
        </div>
        <div className="flex gap-2">
          <Button size="sm" variant="outline" onClick={() => void secrets.refetch()}>
            <RefreshCw className="mr-1 size-3.5" />
            刷新
          </Button>
          <Can permission={CI_PERMISSIONS.SECRET_MANAGE}>
            <Button
              size="sm"
              onClick={() => {
                setForm(emptyForm());
                setRevealValue(false);
                setDialogOpen(true);
              }}
            >
              <Plus className="mr-1 size-3.5" />
              新建秘密
            </Button>
          </Can>
        </div>
      </div>

      {savedNotice === null ? null : (
        <div className="flex items-start justify-between gap-3 rounded-md border border-emerald-600/30 bg-emerald-50 px-3 py-2 text-xs text-emerald-700">
          <span>{savedNotice}</span>
          <button type="button" className="underline" onClick={() => setSavedNotice(null)}>
            关闭
          </button>
        </div>
      )}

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
        rowKey={(secret) => secret.id}
        loading={secrets.isLoading}
        error={secrets.isError ? { message: describeCiError(secrets.error) } : null}
        emptyText="还没有秘密 —— 用右上角「新建秘密」添加（值写入后不可读回）。"
        onRetry={() => void secrets.refetch()}
        pagination={{ page, pageSize: CI_PAGE_SIZE, total, onPageChange: setPage }}
      />

      <p className="text-muted-foreground text-xs">
        行上没有「查看」「编辑」—— 秘密的值不会回显。要换值请再建一次（轮换号 +1）。
      </p>

      {/* 新建（⚠️ 428 —— confirmed 在 body） */}
      <Dialog
        open={dialogOpen}
        onOpenChange={(next) => {
          setDialogOpen(next);
          if (!next) {
            setForm(emptyForm());
            setRevealValue(false);
          }
        }}
      >
        <DialogContent className="max-w-lg">
          <DialogHeader>
            <DialogTitle>新建秘密</DialogTitle>
            <DialogDescription>
              值保存后<strong>无法取回</strong> —— 请确认它来自可信来源（不要临时拼凑）。
            </DialogDescription>
          </DialogHeader>

          <div className="space-y-3">
            <div className="space-y-1">
              <Label htmlFor="secret-key">键名</Label>
              <Input
                id="secret-key"
                placeholder="GIT_TOKEN"
                value={form.key}
                onChange={(event) => setForm({ ...form, key: event.target.value })}
              />
              <p className="text-muted-foreground text-xs">
                形如 ABC_1（大写字母开头，只含大写字母 / 数字 / 下划线）。与变量不能同名。
              </p>
            </div>

            <div className="space-y-1">
              <Label htmlFor="secret-scope">作用域</Label>
              <Select
                value={form.pipelineId === null ? TENANT_SCOPE : String(form.pipelineId)}
                onValueChange={(value) =>
                  setForm({ ...form, pipelineId: value === TENANT_SCOPE ? null : Number(value) })
                }
              >
                <SelectTrigger id="secret-scope">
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
              <Label htmlFor="secret-value">值</Label>
              <div className="flex items-center gap-2">
                <Input
                  id="secret-value"
                  type={revealValue ? "text" : "password"}
                  autoComplete="off"
                  value={form.value}
                  onChange={(event) => setForm({ ...form, value: event.target.value })}
                />
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  aria-label={revealValue ? "隐藏值" : "显示值"}
                  onClick={() => setRevealValue(!revealValue)}
                >
                  {revealValue ? <EyeOff className="size-3.5" /> : <Eye className="size-3.5" />}
                </Button>
              </div>
              <p className="text-muted-foreground text-xs">
                显隐开关只影响输入回显 —— 保存后它仍然是 write-only。
              </p>
            </div>

            <div className="rounded-md border border-amber-600/30 bg-amber-50 px-3 py-2 text-xs text-amber-800">
              保存后<strong>无法取回</strong>；脚本用 $NX_SECRET_&lt;键&gt; 读取；
              <strong>不要</strong>把值打印进构建日志 —— 平台只脱敏自己注入的原始值，
              脚本自己打印的变体（拼接 / 编码 / 子串）不受控。
            </div>

            {createSecret.isError ? (
              <p className="text-destructive text-sm">{describeCiError(createSecret.error)}</p>
            ) : null}
          </div>

          <DialogFooter>
            <Button variant="outline" onClick={() => setDialogOpen(false)}>
              取消
            </Button>
            <Button
              disabled={submitDisabled || createSecret.isPending}
              onClick={() => void submit()}
            >
              {createSecret.isPending ? "保存中…" : "保存"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* 删除（⚠️ 428 确认） */}
      <ConfirmDialog
        open={deleteTarget !== null}
        onOpenChange={(next) => {
          if (!next) {
            setDeleteTarget(null);
          }
        }}
        title="删除这个秘密？"
        description="使用该键的脚本步骤会拿不到值（运行会失败）—— 先改 pipeline 再删。"
        destructive
        confirmText="确认删除"
        submitting={deleteSecret.isPending}
        error={deleteSecret.error}
        onConfirm={() => {
          if (deleteTarget === null) {
            return;
          }
          void deleteSecret
            .mutateAsync({ id: deleteTarget.id, confirmed: true })
            .then(() => setDeleteTarget(null));
        }}
      />
    </div>
  );
}
