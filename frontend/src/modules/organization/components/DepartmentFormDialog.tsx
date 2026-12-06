/**
 * 部门新建 / 修改对话框。
 *
 * 编码创建后不可修改（后端 `UpdateDepartmentRequest` 不含 code），
 * 因此编辑态把编码输入置为禁用而非隐藏——让用户能看到自己在改哪个部门。
 */
import { z } from "zod";

import { FormDialog } from "@/components/form/form-dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { useCreateDepartment, useUpdateDepartment } from "../hooks/use-departments";
import { useEmployeeList } from "../hooks/use-employees";
import type { Department } from "../types";

const NO_LEADER = "__none__";

const departmentSchema = z.object({
  code: z
    .string()
    .regex(/^[A-Za-z0-9_-]{1,32}$/, "编码仅允许字母、数字、下划线、连字符，长度 1–32"),
  name: z.string().min(1, "请填写部门名称").max(64, "名称不能超过 64 个字符"),
  leaderEmployeeId: z.string().optional(),
  sortOrder: z.string().optional(),
});

type DepartmentFormValues = z.infer<typeof departmentSchema>;

function toOptionalNumber(value: string | undefined): number | undefined {
  const trimmed = (value ?? "").trim();
  if (!trimmed) {
    return undefined;
  }
  const parsed = Number(trimmed);
  return Number.isFinite(parsed) ? parsed : undefined;
}

interface DepartmentFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  organizationId: number;
  /** 编辑时传入；新增时不传。 */
  department?: Department | null;
  /** 新增时的父部门 id；null 或省略表示根部门。 */
  parentId?: number | null;
}

export function DepartmentFormDialog({
  open,
  onOpenChange,
  organizationId,
  department,
  parentId,
}: DepartmentFormDialogProps) {
  const isEdit = Boolean(department);
  const createDepartment = useCreateDepartment(organizationId);
  const updateDepartment = useUpdateDepartment(organizationId);
  const employees = useEmployeeList(organizationId, { page: 1, pageSize: 100 });
  const employeeList = employees.data?.records ?? [];
  const mutation = isEdit ? updateDepartment : createDepartment;

  return (
    <FormDialog<DepartmentFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "修改部门" : parentId ? "新建下级部门" : "新建根部门"}
      schema={departmentSchema}
      defaultValues={{
        code: department?.code ?? "",
        name: department?.name ?? "",
        leaderEmployeeId:
          department?.leaderEmployeeId != null ? String(department.leaderEmployeeId) : "",
        sortOrder: department?.sortOrder != null ? String(department.sortOrder) : "",
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        const leaderEmployeeId = toOptionalNumber(values.leaderEmployeeId);
        const sortOrder = toOptionalNumber(values.sortOrder);
        if (isEdit && department) {
          updateDepartment.mutate(
            {
              departmentId: department.id,
              payload: { name: values.name, leaderEmployeeId, sortOrder },
            },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        createDepartment.mutate(
          {
            parentId: parentId ?? null,
            code: values.code,
            name: values.name,
            leaderEmployeeId,
            sortOrder,
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="department-code">部门编码</Label>
            <Input
              id="department-code"
              placeholder="backend"
              disabled={isEdit}
              {...form.register("code")}
            />
            <p className="text-xs text-muted-foreground">
              字母、数字、下划线、连字符，长度 1–32；创建后不可修改
            </p>
            {form.formState.errors.code ? (
              <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="department-name">部门名称</Label>
            <Input id="department-name" placeholder="后端组" {...form.register("name")} />
            {form.formState.errors.name ? (
              <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
            ) : null}
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="department-leader">部门负责人</Label>
              <Select
                value={form.watch("leaderEmployeeId") || NO_LEADER}
                onValueChange={(value) =>
                  form.setValue("leaderEmployeeId", value === NO_LEADER ? "" : value)
                }
              >
                <SelectTrigger id="department-leader">
                  <SelectValue placeholder="暂不指定" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value={NO_LEADER}>暂不指定</SelectItem>
                  {employeeList.map((emp) => (
                    <SelectItem key={emp.id} value={String(emp.id)}>
                      {emp.name}（{emp.employeeNo}）
                    </SelectItem>
                  ))}
                  {department?.leaderEmployeeId != null &&
                  !employeeList.some((emp) => emp.id === department.leaderEmployeeId) ? (
                    <SelectItem value={String(department.leaderEmployeeId)}>
                      员工 #{department.leaderEmployeeId}
                    </SelectItem>
                  ) : null}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-2">
              <Label htmlFor="department-sort">排序值</Label>
              <Input
                id="department-sort"
                inputMode="numeric"
                placeholder="越小越靠前"
                {...form.register("sortOrder")}
              />
            </div>
          </div>
        </>
      )}
    </FormDialog>
  );
}
