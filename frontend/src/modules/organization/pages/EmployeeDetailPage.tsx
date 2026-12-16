/**
 * 员工详情页 `/organizations/:orgId/employees/:id`。
 *
 * 对应 07-ui-pages.md §4.5：三个 Tab（档案 / 部门归属 / 团队归属），
 * 状态操作区按当前状态显隐；离职为终态，档案只读（联系方式除外）。
 */
import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { DataState } from "@/components/data-state";
import { Alert, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { iamApi } from "@/modules/iam/api";
import { IAM_PERMISSIONS } from "@/modules/iam/permissions";

import { EmployeeDepartmentPanel } from "../components/EmployeeDepartmentPanel";
import { EmployeeFormDialog } from "../components/EmployeeFormDialog";
import { EmployeeStatusActions } from "../components/EmployeeStatusActions";
import { EmployeeStatusBadge } from "../components/EmployeeStatusBadge";
import { EmployeeTeamPanel } from "../components/EmployeeTeamPanel";
import { useEmployeeDetail, useUpdateEmployee } from "../hooks/use-employees";
import { ORGANIZATION_PERMISSIONS } from "../permissions";
import { EMPLOYMENT_TYPE_LABELS, type EmployeeDetail } from "../types";

export function EmployeeDetailPage() {
  const params = useParams<{ orgId: string; employeeId: string }>();
  const organizationId = Number(params.orgId);
  const employeeId = Number(params.employeeId);

  const detail = useEmployeeDetail(organizationId, employeeId);
  const [editOpen, setEditOpen] = useState(false);

  if (!Number.isFinite(organizationId) || organizationId <= 0) {
    return (
      <Alert variant="destructive">
        <AlertTitle>企业标识不合法</AlertTitle>
      </Alert>
    );
  }

  return (
    <div className="space-y-4">
      <DataState
        loading={detail.isLoading}
        error={detail.error}
        empty={!detail.data}
        emptyText="员工不存在"
        onRetry={() => void detail.refetch()}
        skeletonRows={3}
      >
        {detail.data ? (
          <>
            <div className="flex items-center gap-3">
              <h1 className="text-xl font-semibold tracking-tight">{detail.data.name}</h1>
              <EmployeeStatusBadge status={detail.data.status} />
              <span className="font-mono text-xs text-muted-foreground">
                {detail.data.employeeNo}
              </span>
              <Button variant="ghost" size="sm" asChild>
                <Link to={`/organizations/${organizationId}/employees`}>返回列表</Link>
              </Button>
            </div>

            <Tabs defaultValue="profile">
              <TabsList>
                <TabsTrigger value="profile">档案</TabsTrigger>
                <TabsTrigger value="departments">部门归属</TabsTrigger>
                <TabsTrigger value="teams">团队归属</TabsTrigger>
              </TabsList>

              <TabsContent value="profile" className="space-y-4">
                <ProfileTab detail={detail.data} onEdit={() => setEditOpen(true)} />
              </TabsContent>

              <TabsContent value="departments">
                <EmployeeDepartmentPanel organizationId={organizationId} employeeId={employeeId} />
              </TabsContent>

              <TabsContent value="teams">
                <EmployeeTeamPanel organizationId={organizationId} employeeId={employeeId} />
              </TabsContent>
            </Tabs>

            <EmployeeFormDialog
              key={editOpen ? "open" : "closed"}
              open={editOpen}
              onOpenChange={setEditOpen}
              organizationId={organizationId}
              employee={detail.data}
              positionReadOnly={detail.data.status === "RESIGNED"}
            />
          </>
        ) : null}
      </DataState>
    </div>
  );
}

function ProfileTab({ detail, onEdit }: { detail: EmployeeDetail; onEdit: () => void }) {
  return (
    <div className="space-y-4">
      <Card>
        <CardHeader className="flex-row items-center justify-between">
          <CardTitle className="text-sm">基本信息</CardTitle>
          <Can permission={ORGANIZATION_PERMISSIONS.EMPLOYEE_MANAGE}>
            <Button variant="outline" size="sm" onClick={onEdit}>
              修改
            </Button>
          </Can>
        </CardHeader>
        <CardContent className="grid grid-cols-2 gap-4 text-sm">
          <Field label="工号" value={detail.employeeNo} mono />
          <Field label="姓名" value={detail.name} />
          <Field label="邮箱" value={detail.email ?? "—"} />
          <Field label="手机号" value={detail.phone ?? "—"} />
          <Field label="岗位" value={detail.positionName ?? "—"} />
          <Field
            label="雇佣类型"
            value={
              detail.employmentType
                ? (EMPLOYMENT_TYPE_LABELS[detail.employmentType] ?? detail.employmentType)
                : "—"
            }
          />
          <Field label="工作地" value={detail.workLocation ?? "—"} />
          <div>
            <p className="text-xs text-muted-foreground">直属上级</p>
            {detail.managerEmployeeId != null ? (
              <Link
                to={`/organizations/${detail.organizationId}/employees/${detail.managerEmployeeId}`}
                className="text-sm text-primary hover:underline"
              >
                员工 #{detail.managerEmployeeId}
              </Link>
            ) : (
              <p className="text-sm">—</p>
            )}
          </div>
          <Field label="关联账号" value={detail.userId ?? "未绑定"} mono />
          <Field label="入职日期" value={detail.hiredAt ?? "—"} />
          <Field label="离职日期" value={detail.resignedAt ?? "—"} />
        </CardContent>
      </Card>

      <AccountBindingCard detail={detail} />

      <Card>
        <CardHeader>
          <CardTitle className="text-sm">状态操作</CardTitle>
        </CardHeader>
        <CardContent>
          <EmployeeStatusActions
            organizationId={detail.organizationId}
            employeeId={detail.id}
            status={detail.status}
          />
        </CardContent>
      </Card>
    </div>
  );
}

function Field({ label, value, mono }: { label: string; value: string; mono?: boolean }) {
  return (
    <div>
      <p className="text-xs text-muted-foreground">{label}</p>
      <p className={mono ? "font-mono text-sm" : "text-sm"}>{value}</p>
    </div>
  );
}

function AccountBindingCard({ detail }: { detail: EmployeeDetail }) {
  const { can } = usePermission();
  const canManage = can(ORGANIZATION_PERMISSIONS.EMPLOYEE_MANAGE);
  const canViewUsers = can(IAM_PERMISSIONS.USER_VIEW);
  const update = useUpdateEmployee(detail.organizationId, detail.id);
  const [selectedUserId, setSelectedUserId] = useState(detail.userId ?? "");
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const usersQuery = useQuery({
    queryKey: ["organization", "employee-bind-users"],
    queryFn: () => iamApi.users({ page: 1, pageSize: 100 }),
    enabled: canManage && canViewUsers && detail.status !== "RESIGNED",
    staleTime: 60_000,
  });

  const users = usersQuery.data?.records ?? [];
  const boundUser = detail.userId ? users.find((u) => String(u.id) === detail.userId) : undefined;

  if (!canManage || detail.status === "RESIGNED") {
    return null;
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-sm">登录账号绑定</CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        <div className="flex flex-wrap items-center gap-2 text-sm">
          <span className="text-muted-foreground">当前绑定：</span>
          {detail.userId ? (
            <span className="font-mono">
              {boundUser
                ? `${boundUser.displayName} (@${boundUser.username}, #${detail.userId})`
                : `#${detail.userId}`}
            </span>
          ) : (
            <span className="text-muted-foreground">未绑定</span>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {canViewUsers ? (
            <select
              aria-label="选择登录账号"
              className="h-9 min-w-60 rounded-md border border-input bg-background px-3 text-sm"
              value={selectedUserId}
              onChange={(event) => {
                setSelectedUserId(event.target.value);
                setErrorMsg(null);
              }}
            >
              <option value="">请选择登录账号…</option>
              {users.map((u) => (
                <option key={u.id} value={String(u.id)}>
                  {u.displayName} (@{u.username}) #{u.id}
                </option>
              ))}
            </select>
          ) : (
            <Input
              aria-label="登录账号 ID"
              className="w-48 font-mono"
              placeholder="输入登录账号 ID"
              value={selectedUserId}
              onChange={(event) => {
                setSelectedUserId(event.target.value);
                setErrorMsg(null);
              }}
            />
          )}

          <Button
            size="sm"
            disabled={
              update.isPending || !selectedUserId.trim() || selectedUserId.trim() === detail.userId
            }
            onClick={() => {
              setErrorMsg(null);
              update.mutate(
                { userId: selectedUserId.trim() },
                {
                  onError: (err) =>
                    setErrorMsg(err instanceof Error ? err.message : "绑定账号失败"),
                },
              );
            }}
          >
            {detail.userId ? "更换绑定" : "绑定账号"}
          </Button>

          {detail.userId ? (
            <Button
              size="sm"
              variant="outline"
              disabled={update.isPending}
              onClick={() => {
                setErrorMsg(null);
                update.mutate(
                  { clearUser: true },
                  {
                    onSuccess: () => setSelectedUserId(""),
                    onError: (err) =>
                      setErrorMsg(err instanceof Error ? err.message : "解绑账号失败"),
                  },
                );
              }}
            >
              解除绑定
            </Button>
          ) : null}
        </div>

        {errorMsg ? <p className="text-xs text-destructive">{errorMsg}</p> : null}
      </CardContent>
    </Card>
  );
}
