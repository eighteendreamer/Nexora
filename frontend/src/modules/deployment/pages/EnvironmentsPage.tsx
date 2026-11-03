/**
 * 环境（`/deploy/environments`）—— `07-ui-pages.md` §六。
 *
 * ## ⚠️ 保护级别是第一列
 *
 * 它是本模块**最危险的一个开关**（`05` §1.2）—— 把它藏在编辑框里，
 * 等于让「谁关掉了审批」这件事最难被发现。
 *
 * ## ⚠️⚠️ `PROTECTED → NORMAL` 的确认文案必须写明后果
 *
 * 「将关闭审批」——这是本模块**唯一**需要「二次确认里再强调一次」的地方（`07` §6.2）。
 * 只在**降级**时弹，升级（`NORMAL → PROTECTED`）不弹（那是收紧，不是放松）。
 *
 * ## ⚠️ 没有删除
 *
 * 环境不可删（`02` §2.3）—— 列表页也就没有删除按钮。
 */
import { Layers, Plus } from "lucide-react";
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
import { Switch } from "@/components/ui/switch";

import {
  useCreateEnvironment,
  useEnvironments,
  useUpdateEnvironment,
} from "../hooks/use-deployment";
import {
  DEPLOY_TONE_CLASS,
  describeProtection,
  formatRelativeTime,
  protectionTone,
} from "../lib/deploy-display";
import { describeDeployError } from "../lib/deploy-error-messages";
import { DEPLOY_PERMISSIONS } from "../permissions";
import type { Environment, ProtectionLevel } from "../types";

const environmentSchema = z.object({
  name: z.string().min(1, "请填写环境名称").max(64, "名称不能超过 64 个字符"),
  protectionLevel: z.enum(["NORMAL", "PROTECTED"]),
  description: z.string().max(200, "描述不能超过 200 个字符"),
});

type EnvironmentFormValues = z.infer<typeof environmentSchema>;

/** 表单默认值。 */
const EMPTY_FORM: EnvironmentFormValues = {
  name: "",
  protectionLevel: "NORMAL",
  description: "",
};

export function EnvironmentsPage() {
  const environments = useEnvironments();
  const createEnvironment = useCreateEnvironment();
  const updateEnvironment = useUpdateEnvironment();

  const [editing, setEditing] = useState<Environment | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [pendingDowngrade, setPendingDowngrade] = useState<EnvironmentFormValues | null>(null);

  const openCreate = () => {
    setEditing(null);
    setFormOpen(true);
  };

  const openEdit = (environment: Environment) => {
    setEditing(environment);
    setFormOpen(true);
  };

  const submit = (values: EnvironmentFormValues) => {
    const payload = {
      name: values.name,
      protectionLevel: values.protectionLevel as ProtectionLevel,
      description: values.description === "" ? null : values.description,
      confirmed: true,
    };
    if (editing === null) {
      createEnvironment.mutate(payload, { onSuccess: () => setFormOpen(false) });
      return;
    }
    // ⚠️ 只有「降级」（PROTECTED → NORMAL）需要再强调一次
    if (editing.protectionLevel === "PROTECTED" && values.protectionLevel === "NORMAL") {
      setPendingDowngrade(values);
      return;
    }
    updateEnvironment.mutate(
      { id: editing.id, payload: { ...payload, version: editing.version } },
      { onSuccess: () => setFormOpen(false) },
    );
  };

  const confirmDowngrade = () => {
    if (editing === null || pendingDowngrade === null) {
      return;
    }
    updateEnvironment.mutate(
      {
        id: editing.id,
        payload: {
          name: pendingDowngrade.name,
          protectionLevel: "NORMAL",
          description: pendingDowngrade.description === "" ? null : pendingDowngrade.description,
          version: editing.version,
          confirmed: true,
        },
      },
      {
        onSuccess: () => {
          setPendingDowngrade(null);
          setFormOpen(false);
        },
      },
    );
  };

  const error = createEnvironment.error ?? updateEnvironment.error;

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">环境</h1>
          <p className="text-muted-foreground text-sm">
            环境 = 分组 + 审批策略。受保护环境的发布必须由<strong>他人</strong>审批（不能自批）。
          </p>
        </div>
        <Can permission={DEPLOY_PERMISSIONS.CONFIG_MANAGE}>
          <Button onClick={openCreate}>
            <Plus />
            新建环境
          </Button>
        </Can>
      </div>

      {error ? (
        <Alert variant="destructive">
          <AlertDescription>{describeDeployError(error)}</AlertDescription>
        </Alert>
      ) : null}

      <DataTable
        columns={[
          {
            key: "protection",
            header: "保护级别",
            cell: (environment) => (
              <Badge variant="outline">
                <span className={DEPLOY_TONE_CLASS[protectionTone(environment.protectionLevel)]}>
                  {describeProtection(environment.protectionLevel)}
                </span>
              </Badge>
            ),
          },
          {
            key: "name",
            header: "名称",
            cell: (environment) => <span className="font-medium">{environment.name}</span>,
          },
          {
            key: "targets",
            header: "目标数",
            cell: (environment) => <span className="text-sm">{environment.targetCount}</span>,
          },
          {
            key: "description",
            header: "描述",
            cell: (environment) => (
              <span className="text-muted-foreground text-sm">
                {environment.description ?? "—"}
              </span>
            ),
          },
          {
            key: "updatedAt",
            header: "更新于",
            cell: (environment) => (
              <span className="text-muted-foreground text-xs" title={environment.updatedAt}>
                {formatRelativeTime(environment.updatedAt)}
              </span>
            ),
          },
          {
            key: "actions",
            header: "操作",
            cell: (environment) => (
              <Can permission={DEPLOY_PERMISSIONS.CONFIG_MANAGE}>
                <Button size="sm" variant="ghost" onClick={() => openEdit(environment)}>
                  编辑
                </Button>
              </Can>
            ),
          },
        ]}
        rows={environments.data ?? []}
        rowKey={(environment) => environment.id}
        loading={environments.isLoading}
        error={environments.error}
        emptyText="还没有环境 —— 部署要先有环境（生产环境建议设为受保护）。"
        emptyAction={
          <Can permission={DEPLOY_PERMISSIONS.CONFIG_MANAGE}>
            <Button variant="outline" onClick={openCreate}>
              <Layers />
              新建第一个环境
            </Button>
          </Can>
        }
        onRetry={() => void environments.refetch()}
      />

      <FormDialog<EnvironmentFormValues>
        open={formOpen}
        onOpenChange={(open) => {
          if (!open) {
            createEnvironment.reset();
            updateEnvironment.reset();
            setFormOpen(false);
          }
        }}
        title={editing === null ? "新建环境" : `编辑环境 · ${editing.name}`}
        description="保护级别决定「发布是否需要第二个人同意」—— 它比环境名字重要得多。"
        schema={environmentSchema}
        defaultValues={
          editing === null
            ? EMPTY_FORM
            : {
                name: editing.name,
                protectionLevel: editing.protectionLevel,
                description: editing.description ?? "",
              }
        }
        submitting={createEnvironment.isPending || updateEnvironment.isPending}
        error={error}
        onSubmit={submit}
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="environment-name">名称</Label>
              <Input
                id="environment-name"
                placeholder="prod / staging"
                {...form.register("name")}
              />
              {form.formState.errors.name ? (
                <p className="text-destructive text-xs">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="environment-description">描述（可空）</Label>
              <Input
                id="environment-description"
                placeholder="这个环境用来做什么"
                {...form.register("description")}
              />
              {form.formState.errors.description ? (
                <p className="text-destructive text-xs">
                  {form.formState.errors.description.message}
                </p>
              ) : null}
            </div>
            <div className="flex items-center justify-between rounded-md border p-3">
              <div className="space-y-0.5">
                <Label htmlFor="environment-protected">受保护（发布必须经他人审批）</Label>
                <p className="text-muted-foreground text-xs">
                  开启后，这个环境的发布落「待审批」，且<strong>发起人不能自己批</strong>。
                </p>
              </div>
              <Switch
                id="environment-protected"
                checked={form.watch("protectionLevel") === "PROTECTED"}
                onCheckedChange={(checked) =>
                  form.setValue("protectionLevel", checked ? "PROTECTED" : "NORMAL")
                }
              />
            </div>
          </>
        )}
      </FormDialog>

      <ConfirmDialog
        open={pendingDowngrade !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingDowngrade(null);
            updateEnvironment.reset();
          }
        }}
        title="将关闭审批"
        destructive
        confirmText="确认关闭审批"
        description={
          <span>
            把「{editing?.name}」改成<strong>普通</strong>之后，这个环境的发布
            <strong>不再需要第二个人同意</strong>，也不再产生「待审批」记录。
            （这次改动本身会进审计。）
          </span>
        }
        submitting={updateEnvironment.isPending}
        error={updateEnvironment.error}
        onConfirm={confirmDowngrade}
      />
    </div>
  );
}
