/**
 * 员工-团队归属面板。
 *
 * 团队角色是自由文本，**不是权限角色**——权限仍归 M03 IAM。
 */
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { FormDialog } from "@/components/form/form-dialog";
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

import {
  useAddEmployeeTeam,
  useEmployeeTeams,
  useRemoveEmployeeTeam,
} from "../hooks/use-employees";
import { useTeamList } from "../hooks/use-teams";
import { ORGANIZATION_PERMISSIONS } from "../permissions";
import type { EmployeeTeam } from "../types";

const addSchema = z.object({
  teamId: z.string().min(1, "请选择团队"),
  teamRole: z.string().max(64, "团队角色不能超过 64 个字符"),
  joinedAt: z.string(),
});

type AddFormValues = z.infer<typeof addSchema>;

interface EmployeeTeamPanelProps {
  organizationId: number;
  employeeId: number;
}

export function EmployeeTeamPanel({ organizationId, employeeId }: EmployeeTeamPanelProps) {
  const teams = useEmployeeTeams(organizationId, employeeId);
  const allTeams = useTeamList(organizationId, "ACTIVE");
  const addTeam = useAddEmployeeTeam(organizationId, employeeId);
  const removeTeam = useRemoveEmployeeTeam(organizationId, employeeId);

  const [addOpen, setAddOpen] = useState(false);
  const [removing, setRemoving] = useState<EmployeeTeam | null>(null);

  const columns: DataTableColumn<EmployeeTeam>[] = [
    {
      key: "team",
      header: "团队",
      cell: (row) => (
        <span className="flex items-center gap-2">
          <span>{row.teamName}</span>
          <span className="font-mono text-xs text-muted-foreground">{row.teamCode}</span>
        </span>
      ),
    },
    { key: "teamRole", header: "团队角色", cell: (row) => row.teamRole ?? "—" },
    {
      key: "joinedAt",
      header: "加入时间",
      className: "text-sm text-muted-foreground",
      cell: (row) => row.joinedAt ?? "—",
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-24 text-right",
      className: "text-right",
      cell: (row) => (
        <Can permission={ORGANIZATION_PERMISSIONS.EMPLOYEE_MANAGE}>
          <Button
            variant="ghost"
            size="sm"
            className="text-muted-foreground"
            onClick={() => setRemoving(row)}
          >
            移除
          </Button>
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between">
        <p className="text-sm text-muted-foreground">
          团队角色是自由文本描述，与权限角色无关（权限归 Nexora_IAM）。
        </p>
        <Can permission={ORGANIZATION_PERMISSIONS.EMPLOYEE_MANAGE}>
          <Button size="sm" onClick={() => setAddOpen(true)}>
            添加团队
          </Button>
        </Can>
      </div>

      <DataTable
        columns={columns}
        rows={teams.data ?? []}
        rowKey={(row) => row.teamId}
        loading={teams.isLoading}
        error={teams.error}
        emptyText="该员工暂无团队归属。"
        onRetry={() => void teams.refetch()}
      />

      <FormDialog<AddFormValues>
        open={addOpen}
        onOpenChange={setAddOpen}
        title="添加团队归属"
        schema={addSchema}
        defaultValues={{ teamId: "", teamRole: "", joinedAt: "" }}
        submitText="添加"
        submitting={addTeam.isPending}
        error={addTeam.error}
        onSubmit={(values) => {
          addTeam.mutate(
            {
              teamId: Number(values.teamId),
              teamRole: values.teamRole.trim() || undefined,
              joinedAt: values.joinedAt || null,
            },
            { onSuccess: () => setAddOpen(false) },
          );
        }}
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="employee-team">团队</Label>
              <Select
                value={form.watch("teamId")}
                onValueChange={(value) => form.setValue("teamId", value)}
              >
                <SelectTrigger id="employee-team">
                  <SelectValue placeholder="选择团队" />
                </SelectTrigger>
                <SelectContent>
                  {(allTeams.data ?? []).map((team) => (
                    <SelectItem key={team.id} value={String(team.id)}>
                      {team.name}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {form.formState.errors.teamId ? (
                <p className="text-xs text-destructive">{form.formState.errors.teamId.message}</p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="employee-team-role">团队角色</Label>
              <Input
                id="employee-team-role"
                placeholder="例如：负责人（可空）"
                {...form.register("teamRole")}
              />
            </div>

            <div className="space-y-2">
              <Label htmlFor="employee-team-joined">加入时间</Label>
              <Input id="employee-team-joined" type="date" {...form.register("joinedAt")} />
            </div>
          </>
        )}
      </FormDialog>

      <ConfirmDialog
        open={removing !== null}
        onOpenChange={(open) => {
          if (!open) {
            removeTeam.reset();
            setRemoving(null);
          }
        }}
        title="移除团队归属"
        description={`将「${removing?.teamName ?? ""}」从该员工名下移除。`}
        destructive
        confirmText="确认移除"
        submitting={removeTeam.isPending}
        error={removeTeam.error}
        onConfirm={() => {
          if (removing) {
            removeTeam.mutate(removing.teamId, { onSuccess: () => setRemoving(null) });
          }
        }}
      />
    </div>
  );
}
