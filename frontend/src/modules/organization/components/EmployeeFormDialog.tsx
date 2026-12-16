/**
 * 员工新建 / 修改对话框。
 *
 * 工号创建后不可修改（后端 `UpdateEmployeeRequest` 不含 employeeNo），编辑态置为禁用。
 * 邮箱为可空字段，但填了就必须合法——后端 `@Email` 会拒绝。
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

import { useCreateEmployee, useEmployeeList, useUpdateEmployee } from "../hooks/use-employees";
import { usePositionList } from "../hooks/use-positions";
import { EMPLOYMENT_TYPE_LABELS, type Employee } from "../types";

const NO_POSITION = "__none__";
const NO_OPTION = "__none__";

const employeeSchema = z.object({
  employeeNo: z
    .string()
    .regex(/^[A-Za-z0-9_-]{1,32}$/, "工号仅允许字母、数字、下划线、连字符，长度 1–32"),
  name: z.string().min(1, "请填写员工姓名").max(32, "姓名不能超过 32 个字符"),
  email: z.union([z.literal(""), z.email("邮箱格式不合法")]),
  phone: z.string().max(32, "手机号不能超过 32 个字符"),
  positionId: z.string(),
  employmentType: z.string(),
  workLocation: z.string().max(128, "工作地不能超过 128 个字符"),
  managerEmployeeId: z.string(),
});

type EmployeeFormValues = z.infer<typeof employeeSchema>;

function toOptionalNumber(value: string | undefined): number | undefined {
  const trimmed = (value ?? "").trim();
  if (!trimmed) {
    return undefined;
  }
  const parsed = Number(trimmed);
  return Number.isFinite(parsed) ? parsed : undefined;
}

interface EmployeeFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  organizationId: number;
  /** 编辑时传入；新增时不传。 */
  employee?: Employee | null;
  /**
   * 岗位是否只读。
   *
   * 员工离职后不可再变更岗位（02-domain-model.md §6.4）。此时把岗位输入置为禁用，
   * react-hook-form 仍会带上原始 `positionId` 提交，因此不会误清空既有岗位。
   */
  positionReadOnly?: boolean;
}

export function EmployeeFormDialog({
  open,
  onOpenChange,
  organizationId,
  employee,
  positionReadOnly = false,
}: EmployeeFormDialogProps) {
  const isEdit = Boolean(employee);
  const createEmployee = useCreateEmployee(organizationId);
  const updateEmployee = useUpdateEmployee(organizationId, employee?.id ?? 0);
  const positions = usePositionList(organizationId, "ACTIVE");
  const positionList = positions.data ?? [];
  const managersQuery = useEmployeeList(organizationId, {
    status: "ACTIVE",
    page: 1,
    pageSize: 100,
  });
  const managerCandidates = (managersQuery.data?.records ?? []).filter(
    (item) => item.id !== employee?.id,
  );
  const mutation = isEdit ? updateEmployee : createEmployee;

  return (
    <FormDialog<EmployeeFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "修改员工档案" : "新增员工"}
      schema={employeeSchema}
      defaultValues={{
        employeeNo: employee?.employeeNo ?? "",
        name: employee?.name ?? "",
        email: employee?.email ?? "",
        phone: employee?.phone ?? "",
        positionId: employee?.positionId != null ? String(employee.positionId) : "",
        employmentType: employee?.employmentType ?? "",
        workLocation: employee?.workLocation ?? "",
        managerEmployeeId:
          employee?.managerEmployeeId != null ? String(employee.managerEmployeeId) : "",
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        const email = values.email.trim();
        const phone = values.phone.trim();
        const positionId = toOptionalNumber(values.positionId);
        const managerEmployeeId = toOptionalNumber(values.managerEmployeeId);
        const employmentType = values.employmentType.trim();
        const workLocation = values.workLocation.trim();
        if (isEdit) {
          const clearingManager =
            employee?.managerEmployeeId != null && managerEmployeeId === undefined;
          updateEmployee.mutate(
            {
              name: values.name,
              email: email || undefined,
              phone: phone || undefined,
              positionId: positionReadOnly ? undefined : positionId,
              employmentType,
              workLocation,
              managerEmployeeId: clearingManager ? undefined : managerEmployeeId,
              clearManager: clearingManager || undefined,
            },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        createEmployee.mutate(
          {
            employeeNo: values.employeeNo,
            name: values.name,
            email: email || undefined,
            phone: phone || undefined,
            positionId,
            employmentType: employmentType || undefined,
            workLocation: workLocation || undefined,
            managerEmployeeId,
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="employee-no">工号</Label>
              <Input
                id="employee-no"
                placeholder="E1001"
                disabled={isEdit}
                {...form.register("employeeNo")}
              />
              {form.formState.errors.employeeNo ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.employeeNo.message}
                </p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="employee-name">姓名</Label>
              <Input id="employee-name" placeholder="张三" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="employee-email">邮箱</Label>
              <Input id="employee-email" placeholder="可空" {...form.register("email")} />
              {form.formState.errors.email ? (
                <p className="text-xs text-destructive">{form.formState.errors.email.message}</p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="employee-phone">手机号</Label>
              <Input id="employee-phone" placeholder="可空" {...form.register("phone")} />
              {form.formState.errors.phone ? (
                <p className="text-xs text-destructive">{form.formState.errors.phone.message}</p>
              ) : null}
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor="employee-position">岗位</Label>
            <Select
              value={form.watch("positionId") || NO_POSITION}
              disabled={positionReadOnly}
              onValueChange={(value) =>
                form.setValue("positionId", value === NO_POSITION ? "" : value)
              }
            >
              <SelectTrigger id="employee-position">
                <SelectValue placeholder="不指定岗位" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={NO_POSITION}>不指定岗位</SelectItem>
                {positionList.map((pos) => (
                  <SelectItem key={pos.id} value={String(pos.id)}>
                    {pos.name}（{pos.code}）
                  </SelectItem>
                ))}
                {employee?.positionId != null &&
                !positionList.some((pos) => pos.id === employee.positionId) ? (
                  <SelectItem value={String(employee.positionId)}>
                    岗位 #{employee.positionId}
                  </SelectItem>
                ) : null}
              </SelectContent>
            </Select>
            {positionReadOnly ? (
              <p className="text-xs text-muted-foreground">员工已离职，不可变更岗位</p>
            ) : null}
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="employee-employment-type">雇佣类型</Label>
              <Select
                value={form.watch("employmentType") || NO_OPTION}
                onValueChange={(value) =>
                  form.setValue("employmentType", value === NO_OPTION ? "" : value)
                }
              >
                <SelectTrigger id="employee-employment-type">
                  <SelectValue placeholder="未设置" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value={NO_OPTION}>未设置</SelectItem>
                  {Object.entries(EMPLOYMENT_TYPE_LABELS).map(([code, label]) => (
                    <SelectItem key={code} value={code}>
                      {label}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>

            <div className="space-y-2">
              <Label htmlFor="employee-work-location">工作地</Label>
              <Input
                id="employee-work-location"
                placeholder="如 上海 / 远程"
                {...form.register("workLocation")}
              />
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor="employee-manager">直属上级</Label>
            <Select
              value={form.watch("managerEmployeeId") || NO_OPTION}
              onValueChange={(value) =>
                form.setValue("managerEmployeeId", value === NO_OPTION ? "" : value)
              }
            >
              <SelectTrigger id="employee-manager">
                <SelectValue placeholder="未设置直属上级" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={NO_OPTION}>未设置直属上级</SelectItem>
                {managerCandidates.map((item) => (
                  <SelectItem key={item.id} value={String(item.id)}>
                    {item.name}（{item.employeeNo}）
                  </SelectItem>
                ))}
                {employee?.managerEmployeeId != null &&
                !managerCandidates.some((item) => item.id === employee.managerEmployeeId) ? (
                  <SelectItem value={String(employee.managerEmployeeId)}>
                    员工 #{employee.managerEmployeeId}
                  </SelectItem>
                ) : null}
              </SelectContent>
            </Select>
          </div>
        </>
      )}
    </FormDialog>
  );
}
