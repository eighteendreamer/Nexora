/**
 * 制品仓库（`/artifacts/repositories`）—— `07` §五。
 *
 * ## ⚠️ 类型是第一列
 *
 * 它决定这个仓库里能放什么，且**建后不可改**（`01` D207）——
 * 藏在编辑框里会让「为什么这个仓库不能登记镜像」最难被发现。
 *
 * ## ⚠️⚠️ 缩短保留期的确认文案必须写明后果
 *
 * 「已登记的 N 个制品会**立刻**变成已过期」—— 这是本模块最容易被误解的一处：
 * 用户以为「改个配置而已」，实际上它**立刻**改变了待清理范围（清理是另一个动作）。
 *
 * ## ⚠️ 没有删除
 *
 * 仓库不可删（`02` §2.2 不变式 4 —— 有制品引用）；要「不再使用」就停用。
 */
import { Boxes, Plus, Trash2 } from "lucide-react";
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { FormDialog } from "@/components/form/form-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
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
import { formatAbsoluteTime, formatRelativeTime } from "@/lib/time-format";

import {
  ARTIFACT_TONE_CLASS,
  describeRetention,
  expiredCountTone,
  repositoryEnabledTone,
} from "../lib/artifact-display";
import { describeArtifactError } from "../lib/artifact-error-messages";
import {
  useArtifactLimits,
  useCreateRepository,
  usePurgeArtifacts,
  useRepositories,
  useUpdateRepository,
} from "../hooks/use-artifact";
import { ARTIFACT_PERMISSIONS } from "../permissions";
import type { ArtifactKind, ArtifactRepository } from "../types";

const repositorySchema = z.object({
  name: z.string().min(1, "请填写仓库名称").max(64, "名称不能超过 64 个字符"),
  kind: z.enum(["FILE", "OCI"]),
  retentionDays: z.string().regex(/^\d+$/, "请填写天数（0 = 永久）"),
  description: z.string().max(200, "描述不能超过 200 个字符"),
});

type RepositoryValues = z.infer<typeof repositorySchema>;

const EMPTY_VALUES: RepositoryValues = {
  name: "",
  kind: "FILE",
  retentionDays: "0",
  description: "",
};

export function RepositoriesPage() {
  const repositories = useRepositories();
  const limits = useArtifactLimits();
  const createRepository = useCreateRepository();
  const updateRepository = useUpdateRepository();
  const purge = usePurgeArtifacts();

  const [editing, setEditing] = useState<ArtifactRepository | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [pendingShorten, setPendingShorten] = useState<{
    repository: ArtifactRepository;
    values: RepositoryValues;
  } | null>(null);
  const [pendingPurge, setPendingPurge] = useState<ArtifactRepository | null>(null);

  const records = repositories.data ?? [];

  const openCreate = () => {
    setEditing(null);
    setFormOpen(true);
  };

  const openEdit = (repository: ArtifactRepository) => {
    setEditing(repository);
    setFormOpen(true);
  };

  const submit = (values: RepositoryValues) => {
    const retentionDays = Number(values.retentionDays);
    if (editing === null) {
      createRepository.mutate(
        {
          name: values.name,
          kind: values.kind as ArtifactKind,
          retentionDays,
          description: values.description === "" ? null : values.description,
          confirmed: true,
        },
        { onSuccess: () => setFormOpen(false) },
      );
      return;
    }
    // ⚠️ 缩短保留期 → 一批制品立刻变过期，需要再强调一次
    if (retentionDays < editing.retentionDays) {
      setPendingShorten({ repository: editing, values });
      return;
    }
    updateRepository.mutate(
      {
        id: editing.id,
        payload: {
          name: values.name,
          retentionDays,
          description: values.description === "" ? null : values.description,
          version: editing.version,
          confirmed: true,
        },
      },
      { onSuccess: () => setFormOpen(false) },
    );
  };

  const confirmShorten = () => {
    if (pendingShorten === null) {
      return;
    }
    const { repository, values } = pendingShorten;
    updateRepository.mutate(
      {
        id: repository.id,
        payload: {
          name: values.name,
          retentionDays: Number(values.retentionDays),
          description: values.description === "" ? null : values.description,
          version: repository.version,
          confirmed: true,
        },
      },
      {
        onSuccess: () => {
          setPendingShorten(null);
          setFormOpen(false);
        },
      },
    );
  };

  const toggleEnabled = (repository: ArtifactRepository) => {
    updateRepository.mutate({
      id: repository.id,
      payload: { enabled: !repository.enabled, version: repository.version, confirmed: true },
    });
  };

  const error = createRepository.error ?? updateRepository.error ?? purge.error;

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">制品仓库</h1>
          <p className="text-muted-foreground text-sm">
            仓库 = 类型（OCI / 文件）+ 保留期。类型<strong>建后不可改</strong>
            ；仓库不可删，只可停用。
          </p>
        </div>
        <Can permission={ARTIFACT_PERMISSIONS.MANAGE}>
          <Button onClick={openCreate}>
            <Plus />
            新建仓库
          </Button>
        </Can>
      </div>

      {error ? (
        <Alert variant="destructive">
          <AlertDescription>{describeArtifactError(error)}</AlertDescription>
        </Alert>
      ) : null}

      <DataTable
        columns={[
          {
            key: "kind",
            header: "类型",
            cell: (repository: ArtifactRepository) => (
              <Badge variant="outline">
                <span
                  className={
                    repository.kind === "OCI" ? ARTIFACT_TONE_CLASS.info : ARTIFACT_TONE_CLASS.muted
                  }
                >
                  {repository.kind === "OCI" ? "OCI 镜像" : "文件"}
                </span>
              </Badge>
            ),
          },
          {
            key: "name",
            header: "名称",
            cell: (repository) => <span className="font-medium">{repository.name}</span>,
          },
          {
            key: "artifacts",
            header: "制品数",
            cell: (repository) => <span className="text-sm">{repository.artifactCount}</span>,
          },
          {
            key: "expired",
            header: "待清理",
            cell: (repository) => (
              <span className={ARTIFACT_TONE_CLASS[expiredCountTone(repository.expiredCount)]}>
                {repository.expiredCount}
              </span>
            ),
          },
          {
            key: "retention",
            header: "保留期",
            cell: (repository) => (
              <span className="text-sm">{describeRetention(repository.retentionDays)}</span>
            ),
          },
          {
            key: "enabled",
            header: "启用",
            cell: (repository) => (
              <span className={ARTIFACT_TONE_CLASS[repositoryEnabledTone(repository.enabled)]}>
                {repository.enabled ? "启用" : "停用"}
              </span>
            ),
          },
          {
            key: "updatedAt",
            header: "更新于",
            cell: (repository) => (
              <span
                className="text-muted-foreground text-xs"
                title={formatAbsoluteTime(repository.updatedAt)}
              >
                {formatRelativeTime(repository.updatedAt)}
              </span>
            ),
          },
          {
            key: "actions",
            header: "操作",
            cell: (repository) => (
              <div className="flex items-center gap-1">
                <Can permission={ARTIFACT_PERMISSIONS.MANAGE}>
                  <Button size="sm" variant="ghost" onClick={() => openEdit(repository)}>
                    编辑
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => toggleEnabled(repository)}>
                    {repository.enabled ? "停用" : "启用"}
                  </Button>
                </Can>
                <Can permission={ARTIFACT_PERMISSIONS.PURGE}>
                  <Button
                    size="sm"
                    variant="ghost"
                    disabled={repository.expiredCount === 0}
                    onClick={() => setPendingPurge(repository)}
                  >
                    <Trash2 />
                    清理过期
                  </Button>
                </Can>
              </div>
            ),
          },
        ]}
        rows={records}
        rowKey={(repository) => repository.id}
        loading={repositories.isLoading}
        error={repositories.error}
        emptyText="还没有制品仓库 —— 制品要先归到一个仓库（OCI 镜像 / 文件）。"
        emptyAction={
          <Can permission={ARTIFACT_PERMISSIONS.MANAGE}>
            <Button variant="outline" onClick={openCreate}>
              <Boxes />
              新建第一个仓库
            </Button>
          </Can>
        }
        onRetry={() => void repositories.refetch()}
      />

      <FormDialog
        open={formOpen}
        onOpenChange={setFormOpen}
        title={editing === null ? "新建制品仓库" : "编辑制品仓库"}
        description="仓库类型决定能放什么，建后不可改；保留期 0 = 永久。"
        schema={repositorySchema}
        defaultValues={
          editing === null
            ? EMPTY_VALUES
            : {
                name: editing.name,
                kind: editing.kind,
                retentionDays: String(editing.retentionDays),
                description: editing.description ?? "",
              }
        }
        submitting={createRepository.isPending || updateRepository.isPending}
        error={error}
        onSubmit={submit}
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="repository-name">名称</Label>
              <Input id="repository-name" placeholder="releases" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-destructive text-xs">{form.formState.errors.name.message}</p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="repository-kind">类型</Label>
              <Select
                value={form.watch("kind")}
                onValueChange={(value) =>
                  form.setValue("kind", value as "FILE" | "OCI", { shouldValidate: true })
                }
                disabled={editing !== null}
              >
                <SelectTrigger id="repository-kind">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="FILE">文件（JAR / ZIP / …）</SelectItem>
                  <SelectItem value="OCI">OCI 镜像（只登记坐标）</SelectItem>
                </SelectContent>
              </Select>
              {editing !== null ? (
                <p className="text-muted-foreground text-xs">
                  ⚠️ 仓库类型建后不可改（一个仓库里混 OCI 与文件会让「怎么下载」没有统一答案）。
                </p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="repository-retention">保留期（天，0 = 永久）</Label>
              <Input
                id="repository-retention"
                placeholder="30"
                {...form.register("retentionDays")}
              />
              {form.formState.errors.retentionDays ? (
                <p className="text-destructive text-xs">
                  {form.formState.errors.retentionDays.message}
                </p>
              ) : (
                <p className="text-muted-foreground text-xs">
                  上限 {limits.data?.maxRetentionDays ?? "—"} 天（租户可收紧）。 ⚠️
                  保留期只影响「是否标为已过期」，<strong>不会自动删</strong>。
                </p>
              )}
            </div>

            <div className="space-y-2">
              <Label htmlFor="repository-description">描述（可空）</Label>
              <Input id="repository-description" {...form.register("description")} />
            </div>

            {editing !== null ? (
              <div className="flex items-center gap-2">
                <Switch
                  id="repository-enabled"
                  checked={editing.enabled}
                  onCheckedChange={(checked) =>
                    updateRepository.mutate({
                      id: editing.id,
                      payload: { enabled: checked, version: editing.version, confirmed: true },
                    })
                  }
                />
                <Label htmlFor="repository-enabled">启用（停用后不能登记新制品）</Label>
              </div>
            ) : null}
          </>
        )}
      </FormDialog>

      <ConfirmDialog
        open={pendingShorten !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingShorten(null);
            updateRepository.reset();
          }
        }}
        title="将缩短保留期"
        destructive
        confirmText="确认缩短"
        description={
          pendingShorten === null ? null : (
            <>
              缩短到 {pendingShorten.values.retentionDays} 天后，
              <strong>
                该仓库下已登记的 {pendingShorten.repository.artifactCount}{" "}
                个制品会立刻变成「已过期」
              </strong>
              （仍可下载，但会出现在待清理列表里）。清理是另一个动作，不会自动发生。
            </>
          )
        }
        submitting={updateRepository.isPending}
        error={updateRepository.error}
        onConfirm={confirmShorten}
      />

      <ConfirmDialog
        open={pendingPurge !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingPurge(null);
            purge.reset();
          }
        }}
        title="清理过期制品"
        destructive
        confirmText="确认清理"
        description={
          pendingPurge === null ? null : (
            <>
              将删除「{pendingPurge.name}」下<strong>所有已过期</strong>的制品登记（
              {pendingPurge.expiredCount} 个）。 ⚠️ 本模块只删登记记录，
              <strong>对象存储里的字节不会被删除</strong>
              （需在「存储」页按 storage:delete 删除）。
            </>
          )
        }
        submitting={purge.isPending}
        error={purge.error}
        onConfirm={() => {
          if (pendingPurge === null) {
            return;
          }
          purge.mutate(
            { repositoryId: pendingPurge.id, confirmed: true },
            {
              onSuccess: (result) => {
                setPendingPurge(null);
                // ⚠️ 部分失败如实显示（不合并成「完成」）
                if (result.failed > 0) {
                  window.alert(`已清理 ${result.purged} 个，失败 ${result.failed} 个`);
                }
              },
            },
          );
        }}
      />
    </div>
  );
}
