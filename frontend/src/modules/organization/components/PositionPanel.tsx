/**
 * 岗位面板（企业详情「岗位」页签）。
 *
 * 岗位是 HR 概念，与 M03 IAM 的权限角色是两回事，不建立强制映射。
 */
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { FormDialog } from "@/components/form/form-dialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import {
  useCreatePosition,
  useDisablePosition,
  usePositionList,
  useUpdatePosition,
} from "../hooks/use-positions";
import { ORGANIZATION_PERMISSIONS } from "../permissions";
import type { Position } from "../types";

const positionSchema = z.object({
  code: z
    .string()
    .regex(/^[A-Za-z0-9_-]{1,32}$/, "编码仅允许字母、数字、下划线、连字符，长度 1–32"),
  name: z.string().min(1, "请填写岗位名称").max(64, "名称不能超过 64 个字符"),
  level: z.string(),
  description: z.string().max(512, "描述不能超过 512 个字符"),
});

type PositionFormValues = z.infer<typeof positionSchema>;

function toOptionalNumber(value: string | undefined): number | undefined {
  const trimmed = (value ?? "").trim();
  if (!trimmed) {
    return undefined;
  }
  const parsed = Number(trimmed);
  return Number.isFinite(parsed) ? parsed : undefined;
}

function PositionFormDialog({
  open,
  onOpenChange,
  organizationId,
  position,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  organizationId: number;
  position?: Position | null;
}) {
  const isEdit = Boolean(position);
  const createPosition = useCreatePosition(organizationId);
  const updatePosition = useUpdatePosition(organizationId);
  const mutation = isEdit ? updatePosition : createPosition;

  return (
    <FormDialog<PositionFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "修改岗位" : "新建岗位"}
      description={isEdit ? "岗位编码不可修改。" : "岗位编码创建后不可修改。"}
      schema={positionSchema}
      defaultValues={{
        code: position?.code ?? "",
        name: position?.name ?? "",
        level: position?.level != null ? String(position.level) : "",
        description: position?.description ?? "",
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        const level = toOptionalNumber(values.level);
        const description = values.description.trim() || undefined;
        if (isEdit && position) {
          updatePosition.mutate(
            { positionId: position.id, payload: { name: values.name, level, description } },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        createPosition.mutate(
          { code: values.code, name: values.name, level, description },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="position-code">岗位编码</Label>
              <Input
                id="position-code"
                placeholder="p-backend-senior"
                disabled={isEdit}
                {...form.register("code")}
              />
              {form.formState.errors.code ? (
                <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="position-level">职级</Label>
              <Input
                id="position-level"
                inputMode="numeric"
                placeholder="可空"
                {...form.register("level")}
              />
            </div>
          </div>
          <div className="space-y-2">
            <Label htmlFor="position-name">岗位名称</Label>
            <Input id="position-name" placeholder="高级后端工程师" {...form.register("name")} />
            {form.formState.errors.name ? (
              <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="position-description">描述</Label>
            <Input id="position-description" placeholder="可空" {...form.register("description")} />
          </div>
        </>
      )}
    </FormDialog>
  );
}

export function PositionPanel({ organizationId }: { organizationId: number }) {
  const positions = usePositionList(organizationId);
  const disablePosition = useDisablePosition(organizationId);

  const [editing, setEditing] = useState<{ position?: Position | null; open: boolean }>({
    open: false,
  });
  const [disabling, setDisabling] = useState<Position | null>(null);

  const columns: DataTableColumn<Position>[] = [
    { key: "code", header: "编码", className: "font-mono text-xs", cell: (row) => row.code },
    { key: "name", header: "名称", cell: (row) => row.name },
    {
      key: "level",
      header: "职级",
      headClassName: "w-20",
      cell: (row) => row.level ?? "—",
    },
    {
      key: "description",
      header: "描述",
      className: "text-sm text-muted-foreground",
      cell: (row) => row.description ?? "—",
    },
    {
      key: "status",
      header: "状态",
      headClassName: "w-24",
      cell: (row) => (
        <Badge variant={row.status === "ACTIVE" ? "default" : "secondary"}>
          {row.status === "ACTIVE" ? "正常" : "已停用"}
        </Badge>
      ),
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-40 text-right",
      className: "text-right",
      cell: (row) => (
        <div className="flex justify-end gap-2">
          <Can permission={ORGANIZATION_PERMISSIONS.POSITION_MANAGE}>
            <Button
              variant="ghost"
              size="sm"
              onClick={() => setEditing({ position: row, open: true })}
            >
              修改
            </Button>
          </Can>
          {row.status === "ACTIVE" ? (
            <Can permission={ORGANIZATION_PERMISSIONS.POSITION_MANAGE}>
              <Button
                variant="ghost"
                size="sm"
                className="text-muted-foreground"
                onClick={() => setDisabling(row)}
              >
                停用
              </Button>
            </Can>
          ) : null}
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between">
        <p className="text-sm text-muted-foreground">
          岗位是 HR 概念，与权限角色（Nexora_IAM）不建立强制映射。
        </p>
        <Can permission={ORGANIZATION_PERMISSIONS.POSITION_MANAGE}>
          <Button size="sm" onClick={() => setEditing({ position: null, open: true })}>
            新建岗位
          </Button>
        </Can>
      </div>

      <DataTable
        columns={columns}
        rows={positions.data ?? []}
        rowKey={(row) => row.id}
        loading={positions.isLoading}
        error={positions.error}
        emptyText="该企业还没有岗位。"
        onRetry={() => void positions.refetch()}
      />

      <PositionFormDialog
        key={`${editing.position?.id ?? "new"}-${editing.open}`}
        open={editing.open}
        onOpenChange={(open) => setEditing((prev) => ({ ...prev, open }))}
        organizationId={organizationId}
        position={editing.position}
      />

      <ConfirmDialog
        open={disabling !== null}
        onOpenChange={(open) => {
          if (!open) {
            disablePosition.reset();
            setDisabling(null);
          }
        }}
        title="停用岗位"
        description={`停用「${disabling?.name ?? ""}」后不可再被员工挂载，已有数据仍可查询。`}
        destructive
        requireReason
        reasonLabel="停用原因"
        confirmText="确认停用"
        submitting={disablePosition.isPending}
        error={disablePosition.error}
        onConfirm={(reason) => {
          if (disabling) {
            disablePosition.mutate(
              { positionId: disabling.id, payload: { reason } },
              { onSuccess: () => setDisabling(null) },
            );
          }
        }}
      />
    </div>
  );
}
