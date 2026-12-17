/**
 * 仓库（`/ci/repositories`）—— **本模块的第 8 个页面**（`07-ui-pages.md` §一 / §七）。
 *
 * ## ⚠️⚠️ 为什么这个页面必须存在（`07` §一 的发现）
 *
 * §34 的 CI/CD 段原本只有 8 项，**没有「仓库」** —— 而端点 1–5 与权限点
 * `ci:repository:manage` 没有任何页面落点。后果是**链路起点断了**：
 *
 * ```text
 * 新租户打开 /ci → 空态 → 点「新建流水线」→ 表单要求先选【仓库】→ 仓库从哪来？
 * → 没有任何界面能建出第一个仓库 → pipeline 建不出来 → 整条链没有起点
 * ```
 *
 * ## ⚠️⚠️ Token 的一次性回显（§7.2 —— 本页的承重交互）
 *
 * 端点 2（建）与端点 5（轮换）的响应**全生命周期只出现这一次** `webhookToken`。
 * 关掉 `TokenRevealDialog` 就不再显示 —— **仪式感是设计的一部分**（不是缺陷）。
 * ⚠️ 列表**没有 token 列**（DTO 里没有 —— 形状即防线）。
 *
 * ## ⚠️ 编辑态**不显示** providerKind / repoUrl / checkoutSecretKey（§7.3）
 *
 * `04` 端点 3 只允许改名 / 分支 / 启停 —— 换 provider 或换 URL = **新建一条**
 * （改它们等于换了一个仓库，历史与 token 都该重新开始）。
 */
import { Plus, RefreshCw } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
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
import { Switch } from "@/components/ui/switch";
import { useErrorToast } from "@/lib/use-error-toast";

import { TokenRevealDialog } from "../components/TokenRevealDialog";
import {
  CI_PAGE_SIZE,
  useCreateRepository,
  useDeleteRepository,
  useRepositories,
  useRotateWebhook,
  useSecrets,
  useUpdateRepository,
} from "../hooks/use-cicd";
import { formatCiTime, formatProviderKind, formatRelativeTime } from "../lib/ci-display";
import { describeCiError } from "../lib/ci-error-messages";
import { CI_PERMISSIONS } from "../permissions";
import type { GitProviderKind, Repository } from "../types";

/** 新建表单。 */
interface CreateForm {
  name: string;
  providerKind: GitProviderKind;
  repoUrl: string;
  defaultBranch: string;
  checkoutSecretKey: string;
}

/** 编辑表单（⚠️ 只有改名 / 分支 / 启停）。 */
interface EditForm {
  name: string;
  defaultBranch: string;
  enabled: boolean;
}

function emptyCreateForm(): CreateForm {
  return {
    name: "",
    providerKind: "GITEA",
    repoUrl: "",
    defaultBranch: "main",
    checkoutSecretKey: "",
  };
}

/** 一次性 token 的回显态。 */
interface RevealState {
  token: string;
  path: string;
  providerKind: string;
}

export function RepositoriesPage() {
  const [page, setPage] = useState(1);
  const repositories = useRepositories(page);
  const secrets = useSecrets(null, 1);
  const createRepository = useCreateRepository();
  const updateRepository = useUpdateRepository();
  const deleteRepository = useDeleteRepository();
  const rotateWebhook = useRotateWebhook();
  const secretKeys = (secrets.data?.records ?? []).map((item) => item.key);

  const [createOpen, setCreateOpen] = useState(false);
  const [createForm, setCreateForm] = useState<CreateForm>(emptyCreateForm());

  const [editTarget, setEditTarget] = useState<Repository | null>(null);
  const [editForm, setEditForm] = useState<EditForm>({
    name: "",
    defaultBranch: "",
    enabled: true,
  });

  const [rotateTarget, setRotateTarget] = useState<Repository | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<Repository | null>(null);

  const [reveal, setReveal] = useState<RevealState | null>(null);

  const records = repositories.data?.records ?? [];
  const total = repositories.data?.total ?? 0;

  const createInvalid =
    createForm.name.trim() === "" ||
    createForm.repoUrl.trim() === "" ||
    createForm.defaultBranch.trim() === "";

  // 新建 / 编辑失败的提示走全局消息提示，弹窗里不再留红字（2026-12-17 口径）。
  useErrorToast(
    createRepository.error,
    createRepository.isError ? describeCiError(createRepository.error) : undefined,
  );
  useErrorToast(
    updateRepository.error,
    updateRepository.isError ? describeCiError(updateRepository.error) : undefined,
  );

  async function submitCreate() {
    if (createInvalid) {
      return;
    }
    try {
      const created = await createRepository.mutateAsync({
        name: createForm.name.trim(),
        providerKind: createForm.providerKind,
        repoUrl: createForm.repoUrl.trim(),
        defaultBranch: createForm.defaultBranch.trim(),
        checkoutSecretKey:
          createForm.checkoutSecretKey.trim() === "" ? null : createForm.checkoutSecretKey.trim(),
        confirmed: true,
      });
      setCreateOpen(false);
      setCreateForm(emptyCreateForm());
      // ⚠️ 立刻回显 token —— 它只出现这一次
      setReveal({
        token: created.webhookToken,
        path: created.webhookUrl,
        providerKind: created.providerKind,
      });
    } catch {
      // 错误已写入 createRepository.error，由全局消息提示展示
    }
  }

  async function submitEdit() {
    if (
      editTarget === null ||
      editForm.name.trim() === "" ||
      editForm.defaultBranch.trim() === ""
    ) {
      return;
    }
    try {
      await updateRepository.mutateAsync({
        id: editTarget.id,
        payload: {
          name: editForm.name.trim(),
          defaultBranch: editForm.defaultBranch.trim(),
          enabled: editForm.enabled,
          version: editTarget.version,
          confirmed: true,
        },
      });
      setEditTarget(null);
    } catch {
      // 错误已写入 updateRepository.error，由全局消息提示展示
    }
  }

  const columns: DataTableColumn<Repository>[] = [
    {
      key: "name",
      header: "名称",
      cell: (repository) => <span className="font-medium">{repository.name}</span>,
    },
    {
      key: "provider",
      header: "提供商",
      cell: (repository) => (
        <Badge variant="secondary">{formatProviderKind(repository.providerKind)}</Badge>
      ),
    },
    {
      key: "url",
      header: "仓库地址",
      cell: (repository) => (
        <code className="block max-w-[280px] truncate font-mono text-xs" title={repository.repoUrl}>
          {repository.repoUrl}
        </code>
      ),
    },
    {
      key: "branch",
      header: "默认分支",
      cell: (repository) => <span className="text-xs">{repository.defaultBranch}</span>,
    },
    {
      key: "enabled",
      header: "状态",
      cell: (repository) =>
        repository.enabled ? <Badge>启用</Badge> : <Badge variant="secondary">已停用</Badge>,
    },
    {
      key: "updatedAt",
      header: "更新于",
      cell: (repository) => (
        <span className="text-xs" title={formatCiTime(repository.updatedAt)}>
          {formatRelativeTime(repository.updatedAt)}
        </span>
      ),
    },
    {
      key: "actions",
      header: "操作",
      cell: (repository) => (
        <Can permission={CI_PERMISSIONS.REPOSITORY_MANAGE}>
          <div className="flex gap-2">
            <Button
              size="sm"
              variant="outline"
              onClick={() => {
                setEditTarget(repository);
                setEditForm({
                  name: repository.name,
                  defaultBranch: repository.defaultBranch,
                  enabled: repository.enabled,
                });
              }}
            >
              编辑
            </Button>
            <Button size="sm" variant="outline" onClick={() => setRotateTarget(repository)}>
              轮换 token
            </Button>
            <Button size="sm" variant="outline" onClick={() => setDeleteTarget(repository)}>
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
        <h1 className="text-xl font-semibold tracking-tight">仓库</h1>
        <div className="flex gap-2">
          <Button size="sm" variant="outline" onClick={() => void repositories.refetch()}>
            <RefreshCw className="mr-1 size-3.5" />
            刷新
          </Button>
          <Can permission={CI_PERMISSIONS.REPOSITORY_MANAGE}>
            <Button
              size="sm"
              onClick={() => {
                setCreateForm(emptyCreateForm());
                setCreateOpen(true);
              }}
            >
              <Plus className="mr-1 size-3.5" />
              新建仓库
            </Button>
          </Can>
        </div>
      </div>

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(repository) => repository.id}
        loading={repositories.isLoading}
        error={repositories.isError ? { message: describeCiError(repositories.error) } : null}
        emptyText="暂无仓库"
        onRetry={() => void repositories.refetch()}
        pagination={{ page, pageSize: CI_PAGE_SIZE, total, onPageChange: setPage }}
      />

      {/* 新建 */}
      <Dialog
        open={createOpen}
        onOpenChange={(next) => {
          setCreateOpen(next);
          if (!next) {
            setCreateForm(emptyCreateForm());
          }
        }}
      >
        <DialogContent className="max-w-lg">
          <DialogHeader>
            <DialogTitle>新建仓库</DialogTitle>
          </DialogHeader>

          <div className="space-y-3">
            <div className="space-y-1">
              <Label htmlFor="repo-name">名称（租户内唯一）</Label>
              <Input
                id="repo-name"
                value={createForm.name}
                onChange={(event) => setCreateForm({ ...createForm, name: event.target.value })}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="repo-provider">提供商</Label>
              <Select
                value={createForm.providerKind}
                onValueChange={(value) =>
                  setCreateForm({ ...createForm, providerKind: value as GitProviderKind })
                }
              >
                <SelectTrigger id="repo-provider">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="GITEA">Gitea</SelectItem>
                  <SelectItem value="GITLAB">GitLab</SelectItem>
                  <SelectItem value="GITHUB">GitHub</SelectItem>
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label htmlFor="repo-url">仓库地址（只接受 https://）</Label>
              <Input
                id="repo-url"
                placeholder="https://git.example.com/team/app.git"
                value={createForm.repoUrl}
                onChange={(event) => setCreateForm({ ...createForm, repoUrl: event.target.value })}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="repo-branch">默认分支</Label>
              <Input
                id="repo-branch"
                value={createForm.defaultBranch}
                onChange={(event) =>
                  setCreateForm({ ...createForm, defaultBranch: event.target.value })
                }
              />
            </div>
            <div className="space-y-1">
              <div className="flex items-center justify-between gap-2">
                <Label htmlFor="repo-secret">检出凭据的键名（私有仓库填写，公开仓库可空）</Label>
                <Link
                  to="/ci/secrets"
                  className="text-xs text-primary underline underline-offset-4"
                >
                  去配置秘密
                </Link>
              </div>
              <Input
                id="repo-secret"
                list="ci-repo-secret-keys"
                placeholder="例如 GIT_TOKEN（须为大写字母/数字/下划线）"
                value={createForm.checkoutSecretKey}
                onChange={(event) =>
                  setCreateForm({ ...createForm, checkoutSecretKey: event.target.value })
                }
              />
              {secretKeys.length > 0 ? (
                <datalist id="ci-repo-secret-keys">
                  {secretKeys.map((key) => (
                    <option key={key} value={key} />
                  ))}
                </datalist>
              ) : null}
            </div>
          </div>

          <DialogFooter>
            <Button variant="outline" onClick={() => setCreateOpen(false)}>
              取消
            </Button>
            <Button
              disabled={createInvalid || createRepository.isPending}
              onClick={() => void submitCreate()}
            >
              {createRepository.isPending ? "创建中…" : "创建"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* 编辑（⚠️ 只有改名 / 分支 / 启停 —— provider 与 URL 不显示） */}
      <Dialog
        open={editTarget !== null}
        onOpenChange={(next) => {
          if (!next) {
            updateRepository.reset();
            setEditTarget(null);
          }
        }}
      >
        <DialogContent className="max-w-lg">
          <DialogHeader>
            <DialogTitle>编辑仓库：{editTarget?.name ?? ""}</DialogTitle>
          </DialogHeader>

          <div className="space-y-3">
            <div className="space-y-1">
              <Label htmlFor="repo-edit-name">名称</Label>
              <Input
                id="repo-edit-name"
                value={editForm.name}
                onChange={(event) => setEditForm({ ...editForm, name: event.target.value })}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="repo-edit-branch">默认分支</Label>
              <Input
                id="repo-edit-branch"
                value={editForm.defaultBranch}
                onChange={(event) =>
                  setEditForm({ ...editForm, defaultBranch: event.target.value })
                }
              />
            </div>
            <label className="flex items-center gap-2 text-sm">
              <Switch
                checked={editForm.enabled}
                onCheckedChange={(checked) => setEditForm({ ...editForm, enabled: checked })}
              />
              启用（停用后来自该仓库的 webhook 不再触发）
            </label>
          </div>

          <DialogFooter>
            <Button variant="outline" onClick={() => setEditTarget(null)}>
              取消
            </Button>
            <Button
              disabled={
                updateRepository.isPending ||
                editForm.name.trim() === "" ||
                editForm.defaultBranch.trim() === ""
              }
              onClick={() => void submitEdit()}
            >
              {updateRepository.isPending ? "保存中…" : "保存"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* 轮换 token（⚠️ 旧 token 立即失效） */}
      <ConfirmDialog
        open={rotateTarget !== null}
        onOpenChange={(next) => {
          if (!next) {
            setRotateTarget(null);
          }
        }}
        title="轮换 webhook token？"
        description="轮换后旧 token 将立即失效，需更新仓库中的 webhook 配置。"
        destructive
        confirmText="确认轮换"
        submitting={rotateWebhook.isPending}
        error={rotateWebhook.error}
        onConfirm={() => {
          if (rotateTarget === null) {
            return;
          }
          void rotateWebhook.mutateAsync({ id: rotateTarget.id, confirmed: true }).then((token) => {
            setReveal({
              token: token.webhookToken,
              path: token.webhookUrl,
              providerKind: rotateTarget.providerKind,
            });
            setRotateTarget(null);
          });
        }}
      />

      {/* 删除 */}
      <ConfirmDialog
        open={deleteTarget !== null}
        onOpenChange={(next) => {
          if (!next) {
            setDeleteTarget(null);
          }
        }}
        title="删除这个仓库？"
        description="删除后 webhook 不再触发，流水线与运行历史将保留。"
        destructive
        confirmText="确认删除"
        submitting={deleteRepository.isPending}
        error={deleteRepository.error}
        onConfirm={() => {
          if (deleteTarget === null) {
            return;
          }
          void deleteRepository
            .mutateAsync({
              id: deleteTarget.id,
              version: deleteTarget.version,
              confirmed: true,
            })
            .then(() => setDeleteTarget(null));
        }}
      />

      {/* 一次性 token 回显 */}
      <TokenRevealDialog
        open={reveal !== null}
        onOpenChange={(next) => {
          if (!next) {
            // ⚠️ 关掉就**清空** —— 不再显示（仪式感是设计的一部分）
            setReveal(null);
          }
        }}
        token={reveal?.token ?? null}
        webhookPath={reveal?.path ?? null}
        providerKind={reveal?.providerKind ?? null}
      />
    </div>
  );
}
