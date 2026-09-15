/**
 * 团队面板（企业详情「团队」页签）。
 *
 * 团队是扁平结构，不构成树。编码创建后不可修改。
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

import { useCreateTeam, useDisableTeam, useTeamList, useUpdateTeam } from "../hooks/use-teams";
import { ORGANIZATION_PERMISSIONS } from "../permissions";
import type { Team } from "../types";

const teamSchema = z.object({
  code: z
    .string()
    .regex(/^[A-Za-z0-9_-]{1,32}$/, "编码仅允许字母、数字、下划线、连字符，长度 1–32"),
  name: z.string().min(1, "请填写团队名称").max(64, "名称不能超过 64 个字符"),
  description: z.string().max(512, "描述不能超过 512 个字符"),
});

type TeamFormValues = z.infer<typeof teamSchema>;

function TeamFormDialog({
  open,
  onOpenChange,
  organizationId,
  team,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  organizationId: number;
  team?: Team | null;
}) {
  const isEdit = Boolean(team);
  const createTeam = useCreateTeam(organizationId);
  const updateTeam = useUpdateTeam(organizationId);
  const mutation = isEdit ? updateTeam : createTeam;

  return (
    <FormDialog<TeamFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "修改团队" : "新建团队"}
      description={isEdit ? "团队编码不可修改。" : "团队编码创建后不可修改。"}
      schema={teamSchema}
      defaultValues={{
        code: team?.code ?? "",
        name: team?.name ?? "",
        description: team?.description ?? "",
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        const description = values.description.trim() || undefined;
        if (isEdit && team) {
          updateTeam.mutate(
            { teamId: team.id, payload: { name: values.name, description } },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        createTeam.mutate(
          { code: values.code, name: values.name, description },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="team-code">团队编码</Label>
            <Input
              id="team-code"
              placeholder="infra"
              disabled={isEdit}
              {...form.register("code")}
            />
            {form.formState.errors.code ? (
              <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="team-name">团队名称</Label>
            <Input id="team-name" placeholder="基础设施组" {...form.register("name")} />
            {form.formState.errors.name ? (
              <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="team-description">描述</Label>
            <Input id="team-description" placeholder="可空" {...form.register("description")} />
          </div>
        </>
      )}
    </FormDialog>
  );
}

export function TeamPanel({ organizationId }: { organizationId: number }) {
  const teams = useTeamList(organizationId);
  const disableTeam = useDisableTeam(organizationId);

  const [editing, setEditing] = useState<{ team?: Team | null; open: boolean }>({ open: false });
  const [disabling, setDisabling] = useState<Team | null>(null);

  const columns: DataTableColumn<Team>[] = [
    { key: "code", header: "编码", className: "font-mono text-xs", cell: (row) => row.code },
    { key: "name", header: "名称", cell: (row) => row.name },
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
          <Can permission={ORGANIZATION_PERMISSIONS.TEAM_MANAGE}>
            <Button variant="ghost" size="sm" onClick={() => setEditing({ team: row, open: true })}>
              修改
            </Button>
          </Can>
          {row.status === "ACTIVE" ? (
            <Can permission={ORGANIZATION_PERMISSIONS.TEAM_MANAGE}>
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
          团队是跨部门的协作单元，扁平结构，不构成层级。
        </p>
        <Can permission={ORGANIZATION_PERMISSIONS.TEAM_MANAGE}>
          <Button size="sm" onClick={() => setEditing({ team: null, open: true })}>
            新建团队
          </Button>
        </Can>
      </div>

      <DataTable
        columns={columns}
        rows={teams.data ?? []}
        rowKey={(row) => row.id}
        loading={teams.isLoading}
        error={teams.error}
        emptyText="该企业还没有团队。"
        onRetry={() => void teams.refetch()}
      />

      <TeamFormDialog
        key={`${editing.team?.id ?? "new"}-${editing.open}`}
        open={editing.open}
        onOpenChange={(open) => setEditing((prev) => ({ ...prev, open }))}
        organizationId={organizationId}
        team={editing.team}
      />

      <ConfirmDialog
        open={disabling !== null}
        onOpenChange={(open) => {
          if (!open) {
            disableTeam.reset();
            setDisabling(null);
          }
        }}
        title="停用团队"
        description={`停用「${disabling?.name ?? ""}」后不可再新增成员归属，已有数据仍可查询。`}
        destructive
        requireReason
        reasonLabel="停用原因"
        confirmText="确认停用"
        submitting={disableTeam.isPending}
        error={disableTeam.error}
        onConfirm={(reason) => {
          if (disabling) {
            disableTeam.mutate(
              { teamId: disabling.id, payload: { reason } },
              { onSuccess: () => setDisabling(null) },
            );
          }
        }}
      />
    </div>
  );
}
