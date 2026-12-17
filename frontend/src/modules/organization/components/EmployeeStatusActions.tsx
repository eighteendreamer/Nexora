/**
 * 员工状态操作区。
 *
 * 按当前状态显隐可用操作（07-ui-pages.md §4.5）：
 * - PENDING → 入职
 * - ACTIVE → 离职 / 禁用
 * - DISABLED → 启用 / 离职
 * - RESIGNED → 终态，不提供任何操作
 *
 * 离职为**高危且不可逆**：必须填写离职日期与原因并二次确认（`confirmed: true`），
 * 且要求 `organization:employee:offboard` 权限。
 */
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { FormDialog } from "@/components/form/form-dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useErrorToast } from "@/lib/use-error-toast";

import {
  useDisableEmployee,
  useEnableEmployee,
  useOnboardEmployee,
  useResignEmployee,
} from "../hooks/use-employees";
import { ORGANIZATION_PERMISSIONS } from "../permissions";
import type { EmployeeStatus } from "../types";

const resignSchema = z.object({
  resignedAt: z.string().min(1, "请选择离职日期"),
  reason: z.string().min(1, "请填写离职原因"),
});

type ResignFormValues = z.infer<typeof resignSchema>;

function today(): string {
  return new Date().toISOString().slice(0, 10);
}

interface EmployeeStatusActionsProps {
  organizationId: number;
  employeeId: number;
  status: EmployeeStatus;
}

export function EmployeeStatusActions({
  organizationId,
  employeeId,
  status,
}: EmployeeStatusActionsProps) {
  const [onboardOpen, setOnboardOpen] = useState(false);
  const [disableOpen, setDisableOpen] = useState(false);
  const [resignOpen, setResignOpen] = useState(false);

  const onboard = useOnboardEmployee(organizationId, employeeId);
  const disable = useDisableEmployee(organizationId, employeeId);
  const enable = useEnableEmployee(organizationId, employeeId);
  const resign = useResignEmployee(organizationId, employeeId);

  // 启用失败走全局提示，不在按钮下方内联一块红字。
  useErrorToast(
    enable.error,
    enable.error
      ? `启用员工失败：${enable.error instanceof Error ? enable.error.message : "未知错误"}`
      : undefined,
  );

  if (status === "RESIGNED") {
    return <p className="text-sm text-muted-foreground">员工已离职，为终态，不可再变更。</p>;
  }

  return (
    <div className="flex flex-wrap gap-2">
      {status === "PENDING" ? (
        <Can permission={ORGANIZATION_PERMISSIONS.EMPLOYEE_MANAGE}>
          <Button variant="outline" onClick={() => setOnboardOpen(true)}>
            办理入职
          </Button>
        </Can>
      ) : null}

      {status === "DISABLED" ? (
        <Can permission={ORGANIZATION_PERMISSIONS.EMPLOYEE_MANAGE}>
          <Button variant="outline" disabled={enable.isPending} onClick={() => enable.mutate()}>
            启用
          </Button>
        </Can>
      ) : null}

      {status === "ACTIVE" ? (
        <Can permission={ORGANIZATION_PERMISSIONS.EMPLOYEE_MANAGE}>
          <Button variant="outline" onClick={() => setDisableOpen(true)}>
            禁用
          </Button>
        </Can>
      ) : null}

      {status === "ACTIVE" || status === "DISABLED" ? (
        <Can permission={ORGANIZATION_PERMISSIONS.EMPLOYEE_OFFBOARD}>
          <Button variant="destructive" onClick={() => setResignOpen(true)}>
            办理离职
          </Button>
        </Can>
      ) : null}

      <ConfirmDialog
        open={onboardOpen}
        onOpenChange={(open) => {
          if (!open) {
            onboard.reset();
          }
          setOnboardOpen(open);
        }}
        title="办理入职"
        description="入职后状态由「待入职」转为「在职」，并记录入职日期。"
        confirmText="确认入职"
        submitting={onboard.isPending}
        error={onboard.error}
        onConfirm={() => {
          onboard.mutate({ hiredAt: today() }, { onSuccess: () => setOnboardOpen(false) });
        }}
      />

      <ConfirmDialog
        open={disableOpen}
        onOpenChange={(open) => {
          if (!open) {
            disable.reset();
          }
          setDisableOpen(open);
        }}
        title="禁用员工"
        description="禁用后员工不可登录与参与业务，档案保留。"
        destructive
        requireReason
        reasonLabel="禁用原因"
        confirmText="确认禁用"
        submitting={disable.isPending}
        error={disable.error}
        onConfirm={(reason) => {
          disable.mutate({ reason }, { onSuccess: () => setDisableOpen(false) });
        }}
      />

      <FormDialog<ResignFormValues>
        open={resignOpen}
        onOpenChange={setResignOpen}
        title="办理离职"
        description="离职是不可逆的终态操作，会触发账号停用、项目成员回收等连锁动作，请确认。"
        schema={resignSchema}
        defaultValues={{ resignedAt: today(), reason: "" }}
        submitText="确认离职"
        submitting={resign.isPending}
        error={resign.error}
        onSubmit={(values) => {
          resign.mutate(
            { resignedAt: values.resignedAt, reason: values.reason, confirmed: true },
            { onSuccess: () => setResignOpen(false) },
          );
        }}
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="resign-date">离职日期</Label>
              <Input id="resign-date" type="date" {...form.register("resignedAt")} />
              {form.formState.errors.resignedAt ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.resignedAt.message}
                </p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="resign-reason">离职原因</Label>
              <Input id="resign-reason" placeholder="例如：个人原因" {...form.register("reason")} />
              {form.formState.errors.reason ? (
                <p className="text-xs text-destructive">{form.formState.errors.reason.message}</p>
              ) : null}
            </div>
          </>
        )}
      </FormDialog>
    </div>
  );
}
