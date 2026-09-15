/**
 * 员工-部门归属面板。
 *
 * 一人可属多部门，主部门唯一（后端部分唯一索引兜底，前端只需正确传 `isPrimary`）。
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
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { useDepartmentList } from "../hooks/use-departments";
import {
  useAddEmployeeDepartment,
  useEmployeeDepartments,
  useRemoveEmployeeDepartment,
  useSetPrimaryDepartment,
} from "../hooks/use-employees";
import { ORGANIZATION_PERMISSIONS } from "../permissions";
import type { EmployeeDepartment } from "../types";

const addSchema = z.object({
  departmentId: z.string().min(1, "请选择部门"),
  isPrimary: z.enum(["YES", "NO"]),
  joinedAt: z.string(),
});

type AddFormValues = z.infer<typeof addSchema>;

interface EmployeeDepartmentPanelProps {
  organizationId: number;
  employeeId: number;
}

export function EmployeeDepartmentPanel({
  organizationId,
  employeeId,
}: EmployeeDepartmentPanelProps) {
  const departments = useEmployeeDepartments(organizationId, employeeId);
  const allDepartments = useDepartmentList(organizationId, "ACTIVE");
  const addDepartment = useAddEmployeeDepartment(organizationId, employeeId);
  const setPrimary = useSetPrimaryDepartment(organizationId, employeeId);
  const removeDepartment = useRemoveEmployeeDepartment(organizationId, employeeId);

  const [addOpen, setAddOpen] = useState(false);
  const [removing, setRemoving] = useState<EmployeeDepartment | null>(null);

  const columns: DataTableColumn<EmployeeDepartment>[] = [
    {
      key: "department",
      header: "部门",
      cell: (row) => (
        <span className="flex items-center gap-2">
          <span>{row.departmentName}</span>
          <span className="font-mono text-xs text-muted-foreground">{row.departmentCode}</span>
          {row.primary ? <Badge>主部门</Badge> : null}
        </span>
      ),
    },
    {
      key: "joinedAt",
      header: "加入时间",
      className: "text-sm text-muted-foreground",
      cell: (row) => row.joinedAt ?? "—",
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-48 text-right",
      className: "text-right",
      cell: (row) => (
        <div className="flex justify-end gap-2">
          {row.primary ? null : (
            <Can permission={ORGANIZATION_PERMISSIONS.EMPLOYEE_MANAGE}>
              <Button
                variant="ghost"
                size="sm"
                disabled={setPrimary.isPending}
                onClick={() => setPrimary.mutate(row.departmentId)}
              >
                设为主部门
              </Button>
            </Can>
          )}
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
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between">
        <p className="text-sm text-muted-foreground">
          一人可属多部门；把某部门设为主部门时，后端会自动清除该员工其它部门的主部门标记。
        </p>
        <Can permission={ORGANIZATION_PERMISSIONS.EMPLOYEE_MANAGE}>
          <Button size="sm" onClick={() => setAddOpen(true)}>
            添加部门
          </Button>
        </Can>
      </div>

      <DataTable
        columns={columns}
        rows={departments.data ?? []}
        rowKey={(row) => row.departmentId}
        loading={departments.isLoading}
        error={departments.error}
        emptyText="该员工暂无部门归属。"
        onRetry={() => void departments.refetch()}
      />

      <FormDialog<AddFormValues>
        open={addOpen}
        onOpenChange={setAddOpen}
        title="添加部门归属"
        description="加入时间可空；主部门同一时间只能有一个。"
        schema={addSchema}
        defaultValues={{ departmentId: "", isPrimary: "NO", joinedAt: "" }}
        submitText="添加"
        submitting={addDepartment.isPending}
        error={addDepartment.error}
        onSubmit={(values) => {
          addDepartment.mutate(
            {
              departmentId: Number(values.departmentId),
              isPrimary: values.isPrimary === "YES",
              joinedAt: values.joinedAt || null,
            },
            { onSuccess: () => setAddOpen(false) },
          );
        }}
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="employee-department">部门</Label>
              <Select
                value={form.watch("departmentId")}
                onValueChange={(value) => form.setValue("departmentId", value)}
              >
                <SelectTrigger id="employee-department">
                  <SelectValue placeholder="选择部门" />
                </SelectTrigger>
                <SelectContent>
                  {(allDepartments.data ?? []).map((department) => (
                    <SelectItem key={department.id} value={String(department.id)}>
                      {department.name}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {form.formState.errors.departmentId ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.departmentId.message}
                </p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="employee-department-primary">是否主部门</Label>
              <Select
                value={form.watch("isPrimary")}
                onValueChange={(value) => form.setValue("isPrimary", value as "YES" | "NO")}
              >
                <SelectTrigger id="employee-department-primary">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="NO">否</SelectItem>
                  <SelectItem value="YES">是（将清除原主部门标记）</SelectItem>
                </SelectContent>
              </Select>
            </div>

            <div className="space-y-2">
              <Label htmlFor="employee-department-joined">加入时间</Label>
              <Input id="employee-department-joined" type="date" {...form.register("joinedAt")} />
            </div>
          </>
        )}
      </FormDialog>

      <ConfirmDialog
        open={removing !== null}
        onOpenChange={(open) => {
          if (!open) {
            removeDepartment.reset();
            setRemoving(null);
          }
        }}
        title="移除部门归属"
        description={`将「${removing?.departmentName ?? ""}」从该员工名下移除。历史归属记录不会被删除。`}
        destructive
        confirmText="确认移除"
        submitting={removeDepartment.isPending}
        error={removeDepartment.error}
        onConfirm={() => {
          if (removing) {
            removeDepartment.mutate(removing.departmentId, { onSuccess: () => setRemoving(null) });
          }
        }}
      />
    </div>
  );
}
