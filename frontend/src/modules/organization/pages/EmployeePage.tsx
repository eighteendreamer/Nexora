/**
 * 员工列表页 `/organizations/:orgId/employees`。
 *
 * 对应 07-ui-pages.md §4.4。
 *
 * 说明：后端列表接口 `EmployeeResponse` 不含部门名称与岗位名称（只有详情接口
 * `EmployeeDetailResponse` 才有），故列表展示岗位 id；部门归属请在员工详情查看。
 */
import { useState } from "react";
import { Link, useParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useErrorToast } from "@/lib/use-error-toast";

import { EmployeeFormDialog } from "../components/EmployeeFormDialog";
import { EmployeeStatusBadge } from "../components/EmployeeStatusBadge";
import { useDepartmentList } from "../hooks/use-departments";
import { useEmployeeList } from "../hooks/use-employees";
import { useTeamList } from "../hooks/use-teams";
import { ORGANIZATION_PERMISSIONS } from "../permissions";
import type { Employee, EmployeeStatus } from "../types";

const ALL = "ALL";

const columns: DataTableColumn<Employee>[] = [
  {
    key: "employeeNo",
    header: "工号",
    className: "font-mono text-xs",
    cell: (row) => row.employeeNo,
  },
  { key: "name", header: "姓名", cell: (row) => row.name },
  {
    key: "email",
    header: "邮箱",
    className: "text-sm text-muted-foreground",
    cell: (row) => row.email ?? "—",
  },
  {
    key: "positionId",
    header: "岗位 id",
    headClassName: "w-24",
    cell: (row) => (row.positionId != null ? String(row.positionId) : "—"),
  },
  {
    key: "status",
    header: "状态",
    headClassName: "w-24",
    cell: (row) => <EmployeeStatusBadge status={row.status} />,
  },
  {
    key: "hiredAt",
    header: "入职日期",
    className: "text-sm text-muted-foreground",
    cell: (row) => row.hiredAt ?? "—",
  },
  {
    key: "actions",
    header: "操作",
    headClassName: "w-24 text-right",
    className: "text-right",
    cell: (row) => (
      <Button variant="ghost" size="sm" asChild>
        <Link to={`/organizations/${row.organizationId}/employees/${row.id}`}>详情</Link>
      </Button>
    ),
  },
];

export function EmployeePage() {
  const params = useParams<{ orgId: string }>();
  const organizationId = Number(params.orgId);

  const [keyword, setKeyword] = useState("");
  const [status, setStatus] = useState<EmployeeStatus | typeof ALL>(ALL);
  const [departmentId, setDepartmentId] = useState<string>(ALL);
  const [teamId, setTeamId] = useState<string>(ALL);
  const [page, setPage] = useState(1);
  const [createOpen, setCreateOpen] = useState(false);

  const departments = useDepartmentList(organizationId, "ACTIVE");
  const teams = useTeamList(organizationId, "ACTIVE");

  const invalidOrganizationId = !Number.isFinite(organizationId) || organizationId <= 0;
  // 路由参数不合法也是「失败提示」，走 toast；此时页面没有可信数据可画。
  useErrorToast(
    invalidOrganizationId ? `invalid-org-id:${params.orgId ?? ""}` : undefined,
    invalidOrganizationId ? "企业标识不合法" : undefined,
  );

  const { data, isLoading, error, refetch } = useEmployeeList(organizationId, {
    keyword: keyword || undefined,
    status: status === ALL ? undefined : status,
    departmentId: departmentId === ALL ? undefined : Number(departmentId),
    teamId: teamId === ALL ? undefined : Number(teamId),
    page,
    pageSize: 20,
  });

  if (!Number.isFinite(organizationId) || organizationId <= 0) {
    return null;
  }

  const records = data?.records ?? [];
  const hasFilter = Boolean(keyword) || status !== ALL || departmentId !== ALL || teamId !== ALL;

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">员工</h1>
        <Can permission={ORGANIZATION_PERMISSIONS.EMPLOYEE_MANAGE}>
          <Button onClick={() => setCreateOpen(true)}>新增员工</Button>
        </Can>
      </div>

      <div className="flex flex-wrap items-center gap-3">
        <Input
          placeholder="搜索姓名 / 工号 / 邮箱"
          value={keyword}
          onChange={(event) => {
            setKeyword(event.target.value);
            setPage(1);
          }}
          className="max-w-64"
        />
        <Select
          value={status}
          onValueChange={(value) => {
            setStatus(value as EmployeeStatus | typeof ALL);
            setPage(1);
          }}
        >
          <SelectTrigger className="w-32">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={ALL}>全部状态</SelectItem>
            <SelectItem value="PENDING">待入职</SelectItem>
            <SelectItem value="ACTIVE">在职</SelectItem>
            <SelectItem value="DISABLED">已禁用</SelectItem>
            <SelectItem value="RESIGNED">已离职</SelectItem>
          </SelectContent>
        </Select>
        <Select
          value={departmentId}
          onValueChange={(value) => {
            setDepartmentId(value);
            setPage(1);
          }}
        >
          <SelectTrigger className="w-40">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={ALL}>全部部门</SelectItem>
            {(departments.data ?? []).map((department) => (
              <SelectItem key={department.id} value={String(department.id)}>
                {department.name}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
        <Select
          value={teamId}
          onValueChange={(value) => {
            setTeamId(value);
            setPage(1);
          }}
        >
          <SelectTrigger className="w-40">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={ALL}>全部团队</SelectItem>
            {(teams.data ?? []).map((team) => (
              <SelectItem key={team.id} value={String(team.id)}>
                {team.name}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
        {hasFilter ? (
          <Button
            variant="ghost"
            size="sm"
            onClick={() => {
              setKeyword("");
              setStatus(ALL);
              setDepartmentId(ALL);
              setTeamId(ALL);
              setPage(1);
            }}
          >
            重置
          </Button>
        ) : null}
      </div>

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(row) => row.id}
        loading={isLoading}
        error={error}
        emptyText={hasFilter ? "没有符合条件的员工。" : "该企业还没有员工。"}
        emptyAction={
          hasFilter ? null : (
            <Can permission={ORGANIZATION_PERMISSIONS.EMPLOYEE_MANAGE}>
              <Button onClick={() => setCreateOpen(true)}>新增员工</Button>
            </Can>
          )
        }
        onRetry={() => void refetch()}
        pagination={{
          page,
          pageSize: data?.pageSize ?? 20,
          total: data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      <EmployeeFormDialog
        key={createOpen ? "open" : "closed"}
        open={createOpen}
        onOpenChange={setCreateOpen}
        organizationId={organizationId}
      />
    </div>
  );
}
