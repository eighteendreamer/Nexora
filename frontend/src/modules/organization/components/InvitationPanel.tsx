/**
 * 邀请面板（企业详情「邀请」页签）。
 *
 * 关键契约：令牌**只在创建响应中出现一次**，列表接口不含令牌（设计决策 D27）。
 * 因此发出邀请后必须立刻把令牌展示给用户，并明确提示「仅显示一次」。
 */
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { FormDialog } from "@/components/form/form-dialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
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

import { useEmployeeList } from "../hooks/use-employees";
import {
  useInvitationList,
  useRevokeInvitation,
  useSendInvitation,
} from "../hooks/use-invitations";
import { ORGANIZATION_PERMISSIONS } from "../permissions";
import type { Invitation, InvitationCreated, InvitationStatus } from "../types";

const NO_EMPLOYEE = "__none__";

const INVITATION_STATUS_TEXT: Record<InvitationStatus, string> = {
  PENDING: "待处理",
  ACCEPTED: "已接受",
  EXPIRED: "已过期",
  REVOKED: "已撤销",
};

const sendSchema = z.object({
  email: z.email("邮箱格式不合法"),
  employeeId: z.string(),
  expiresInDays: z.string(),
});

type SendFormValues = z.infer<typeof sendSchema>;

function toOptionalNumber(value: string | undefined): number | undefined {
  const trimmed = (value ?? "").trim();
  if (!trimmed) {
    return undefined;
  }
  const parsed = Number(trimmed);
  return Number.isFinite(parsed) ? parsed : undefined;
}

export function InvitationPanel({ organizationId }: { organizationId: number }) {
  const invitations = useInvitationList(organizationId);
  const employees = useEmployeeList(organizationId, { page: 1, pageSize: 100 });
  const employeeList = employees.data?.records ?? [];
  const employeeMap = new Map(employeeList.map((emp) => [emp.id, emp]));
  const sendInvitation = useSendInvitation(organizationId);
  const revokeInvitation = useRevokeInvitation(organizationId);

  const [sendOpen, setSendOpen] = useState(false);
  const [created, setCreated] = useState<InvitationCreated | null>(null);
  const [revoking, setRevoking] = useState<Invitation | null>(null);

  const columns: DataTableColumn<Invitation>[] = [
    { key: "email", header: "邮箱", cell: (row) => row.email },
    {
      key: "employeeId",
      header: "关联员工",
      headClassName: "w-36",
      cell: (row) => {
        if (row.employeeId == null) {
          return "—";
        }
        const emp = employeeMap.get(row.employeeId);
        return emp ? `${emp.name}（${emp.employeeNo}）` : `员工 #${row.employeeId}`;
      },
    },
    {
      key: "status",
      header: "状态",
      headClassName: "w-24",
      cell: (row) => (
        <Badge variant={row.status === "PENDING" ? "default" : "secondary"}>
          {INVITATION_STATUS_TEXT[row.status]}
        </Badge>
      ),
    },
    {
      key: "expiresAt",
      header: "过期时间",
      className: "text-sm text-muted-foreground",
      cell: (row) => new Date(row.expiresAt).toLocaleString("zh-CN"),
    },
    {
      key: "invitedBy",
      header: "邀请人",
      className: "text-sm text-muted-foreground",
      cell: (row) => row.invitedBy,
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-24 text-right",
      className: "text-right",
      cell: (row) =>
        row.status === "PENDING" ? (
          <Can permission={ORGANIZATION_PERMISSIONS.INVITATION_MANAGE}>
            <Button
              variant="ghost"
              size="sm"
              className="text-muted-foreground"
              onClick={() => setRevoking(row)}
            >
              撤销
            </Button>
          </Can>
        ) : null,
    },
  ];

  return (
    <div className="space-y-3">
      <div className="flex justify-end">
        <Can permission={ORGANIZATION_PERMISSIONS.INVITATION_MANAGE}>
          <Button size="sm" onClick={() => setSendOpen(true)}>
            发出邀请
          </Button>
        </Can>
      </div>

      <DataTable
        columns={columns}
        rows={invitations.data ?? []}
        rowKey={(row) => row.id}
        loading={invitations.isLoading}
        error={invitations.error}
        emptyText="暂无待处理的邀请。"
        onRetry={() => void invitations.refetch()}
      />

      <FormDialog<SendFormValues>
        open={sendOpen}
        onOpenChange={setSendOpen}
        title="发出邀请"
        schema={sendSchema}
        defaultValues={{ email: "", employeeId: "", expiresInDays: "" }}
        submitText="发出邀请"
        submitting={sendInvitation.isPending}
        error={sendInvitation.error}
        onSubmit={(values) => {
          sendInvitation.mutate(
            {
              email: values.email,
              employeeId: toOptionalNumber(values.employeeId) ?? null,
              expiresInDays: toOptionalNumber(values.expiresInDays),
            },
            {
              onSuccess: (data) => {
                setSendOpen(false);
                setCreated(data);
              },
            },
          );
        }}
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="invitation-email">被邀请人邮箱</Label>
              <Input
                id="invitation-email"
                placeholder="lisi@acme.com"
                {...form.register("email")}
              />
              {form.formState.errors.email ? (
                <p className="text-xs text-destructive">{form.formState.errors.email.message}</p>
              ) : null}
            </div>
            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-2">
                <Label htmlFor="invitation-employee">关联员工（可选）</Label>
                <Select
                  value={form.watch("employeeId") || NO_EMPLOYEE}
                  onValueChange={(value) =>
                    form.setValue("employeeId", value === NO_EMPLOYEE ? "" : value)
                  }
                >
                  <SelectTrigger id="invitation-employee">
                    <SelectValue placeholder="不指定员工" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value={NO_EMPLOYEE}>不指定员工</SelectItem>
                    {employeeList.map((emp) => (
                      <SelectItem key={emp.id} value={String(emp.id)}>
                        {emp.name}（{emp.employeeNo}）
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              <div className="space-y-2">
                <Label htmlFor="invitation-expires">有效期（天）</Label>
                <Input
                  id="invitation-expires"
                  inputMode="numeric"
                  placeholder="默认由后端决定"
                  {...form.register("expiresInDays")}
                />
              </div>
            </div>
          </>
        )}
      </FormDialog>

      <Dialog
        open={created !== null}
        onOpenChange={(open) => {
          if (!open) {
            setCreated(null);
          }
        }}
      >
        <DialogContent>
          <DialogHeader>
            <DialogTitle>邀请已发出</DialogTitle>
            <DialogDescription>
              令牌<strong>只显示这一次</strong>，关闭后无法再查询，请立即复制转交。
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="invitation-token">邀请令牌</Label>
            <Input
              id="invitation-token"
              readOnly
              value={created?.token ?? ""}
              className="font-mono"
            />
            <p className="text-xs text-muted-foreground">
              被邀请人访问 <code>/invitations/{created?.token ?? ""}</code> 接受邀请。
            </p>
          </div>
          <DialogFooter>
            <Button onClick={() => setCreated(null)}>我已复制</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={revoking !== null}
        onOpenChange={(open) => {
          if (!open) {
            revokeInvitation.reset();
            setRevoking(null);
          }
        }}
        title="撤销邀请"
        description={`撤销发给「${revoking?.email ?? ""}」的邀请后，该令牌立即失效。`}
        destructive
        confirmText="确认撤销"
        submitting={revokeInvitation.isPending}
        error={revokeInvitation.error}
        onConfirm={() => {
          if (revoking) {
            revokeInvitation.mutate(revoking.id, { onSuccess: () => setRevoking(null) });
          }
        }}
      />
    </div>
  );
}
