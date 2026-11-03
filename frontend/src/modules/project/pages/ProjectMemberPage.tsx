/**
 * 项目成员 `/projects/:id/members`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.5 与 {@code 04-api-contract.md} §3。
 *
 * <p>五个不能省的呈现：
 *
 * 1. **已离职成员保留在列表里**：移除成员的行为是「置为 `INACTIVE` + 记录离开时间」，
 *    **不删行**——「谁曾经在这个项目里」是审计要回答的问题。这些行的操作列不可用；
 * 2. **最后一个负责人的「移除」按钮禁用**：项目必须至少有一个负责人。
 *    前端禁用只是体验，**后端仍会拒绝**（409）——并发下只有服务端判定可靠；
 * 3. **移除是隐性权限变更**：移除后他将看不到本项目。因此确认对话框必须写出这一点
 *    （见 {@code ProjectMemberRemoveDialog}）；
 * 4. **批量添加是「整批生效或整批不生效」**（决策 D63）：后端遇到第一个非法员工
 *    就抛异常，**不给逐条明细**。因此错误提示必须说清「整批未生效，请逐个确认」，
 *    否则用户会以为「一部分成功了」而反复重试；
 * 5. **不显示账号状态**：「账号被禁用」与「员工已离职」是两件事，
 *    前者不影响成员身份，显示它只会制造误解。
 *
 * <p>「负责人数量」取自项目详情返回的成员数组（默认只含在职成员），
 * 因此不需要额外请求统计接口。
 */
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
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

import { ProjectMemberPicker } from "../components/ProjectMemberPicker";
import { ProjectMemberRemoveDialog } from "../components/ProjectMemberRemoveDialog";
import { ProjectRoleGuard } from "../components/ProjectRoleGuard";
import { useChangeMemberRole, useMemberList } from "../hooks/use-project-members";
import {
  describeProjectError,
  displayDepartmentName,
  displayEmployeeName,
  formatDateTime,
} from "../lib/project-format";
import { PROJECT_PERMISSIONS, roleAtLeastOrGovernor } from "../permissions";
import { useProjectContext } from "../project-context";
import {
  MEMBER_PAGE_SIZE,
  MEMBER_STATUS_FILTERS,
  MEMBER_STATUS_FILTER_LABELS,
  MEMBER_STATUS_LABELS,
  PROJECT_LIMITS,
  PROJECT_ROLES,
  PROJECT_ROLE_LABELS,
  type MemberStatus,
  type MemberStatusFilter,
  isProjectRole,
  type ProjectMember,
  type ProjectRole,
} from "../types";

/** 「全部角色」的哨兵值：Radix 的 `SelectItem` 不接受空字符串作为 value。 */
const ALL_ROLES = "__all__";

export function ProjectMemberPage() {
  const { project, myRole, governor, archived } = useProjectContext();

  const [keywordDraft, setKeywordDraft] = useState("");
  const [roleDraft, setRoleDraft] = useState<string>(ALL_ROLES);
  const [statusDraft, setStatusDraft] = useState<MemberStatusFilter>("ACTIVE");

  const [keyword, setKeyword] = useState("");
  const [role, setRole] = useState<string | undefined>(undefined);
  const [status, setStatus] = useState<MemberStatusFilter>("ACTIVE");
  const [page, setPage] = useState(1);

  const [pickerOpen, setPickerOpen] = useState(false);
  const [removing, setRemoving] = useState<ProjectMember | null>(null);

  const changeRole = useChangeMemberRole(project.id);
  const members = useMemberList(project.id, {
    status,
    role,
    keyword: keyword.trim() === "" ? undefined : keyword.trim(),
    page,
    pageSize: MEMBER_PAGE_SIZE,
  });

  const rows = members.data?.records ?? [];
  const total = members.data?.total ?? 0;
  const writable = !archived;
  const limitReached = project.memberCount >= PROJECT_LIMITS.MEMBER_MAX_COUNT;

  /** 在职负责人数量：详情默认只带在职成员，因此这里数出来的就是「当前可用的负责人」。 */
  const activeOwnerCount = project.members.filter(
    (member) => member.status === "ACTIVE" && member.role === "OWNER",
  ).length;
  const isLastOwner = (member: ProjectMember) =>
    member.status === "ACTIVE" && member.role === "OWNER" && activeOwnerCount <= 1;

  const handleQuery = () => {
    setKeyword(keywordDraft);
    setRole(roleDraft === ALL_ROLES ? undefined : roleDraft);
    setStatus(statusDraft);
    setPage(1);
  };

  const handleReset = () => {
    setKeywordDraft("");
    setRoleDraft(ALL_ROLES);
    setStatusDraft("ACTIVE");
    setKeyword("");
    setRole(undefined);
    setStatus("ACTIVE");
    setPage(1);
  };

  const columns: DataTableColumn<ProjectMember>[] = [
    {
      key: "name",
      header: "姓名",
      cell: (row) => (
        <span className="flex items-center gap-2">
          <span>{displayEmployeeName(row.employeeId, row.employeeName)}</span>
          <span className="font-mono text-xs text-muted-foreground">#{row.employeeId}</span>
          {row.userId === null ? (
            <span
              className="text-xs text-muted-foreground"
              title="员工尚未绑定登录账号，这不影响成员身份"
            >
              未绑定账号
            </span>
          ) : null}
        </span>
      ),
    },
    {
      key: "department",
      header: "部门",
      className: "text-sm",
      cell: (row) => displayDepartmentName(row.departmentId, row.departmentName),
    },
    {
      key: "role",
      header: "项目角色",
      headClassName: "w-40",
      cell: (row) => (
        <Can
          permission={PROJECT_PERMISSIONS.MEMBER_MANAGE}
          fallback={
            <span className="text-sm">
              {PROJECT_ROLE_LABELS[row.role as ProjectRole] ?? row.role}
            </span>
          }
        >
          <ProjectRoleGuard atLeast="OWNER" role={myRole} asGovernor={governor}>
            {() => (
              <Select
                value={row.role}
                disabled={
                  !writable || row.status !== "ACTIVE" || isLastOwner(row) || changeRole.isPending
                }
                onValueChange={(value) => {
                  if (!isProjectRole(value)) {
                    return;
                  }
                  changeRole.mutate({ memberId: row.id, payload: { role: value } });
                }}
              >
                <SelectTrigger
                  className="w-32"
                  title={
                    writable
                      ? isLastOwner(row)
                        ? "项目必须至少有一个负责人，不能把最后一个负责人降级"
                        : undefined
                      : "项目已归档，内容为只读"
                  }
                >
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {PROJECT_ROLES.map((item) => (
                    <SelectItem key={item} value={item}>
                      {PROJECT_ROLE_LABELS[item]}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )}
          </ProjectRoleGuard>
        </Can>
      ),
    },
    {
      key: "status",
      header: "状态",
      headClassName: "w-28",
      cell: (row) => (
        <span className="text-sm">
          <span aria-hidden className="mr-1 text-muted-foreground">
            {row.status === "ACTIVE" ? "●" : "⚫"}
          </span>
          {MEMBER_STATUS_LABELS[row.status as MemberStatus] ?? row.status}
        </span>
      ),
    },
    {
      key: "joinedAt",
      header: "加入时间",
      className: "text-xs text-muted-foreground",
      cell: (row) => formatDateTime(row.joinedAt),
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-24",
      cell: (row) => {
        if (row.status !== "ACTIVE") {
          return <span className="text-xs text-muted-foreground">已离职，不可操作</span>;
        }
        return (
          <Can permission={PROJECT_PERMISSIONS.MEMBER_MANAGE}>
            <ProjectRoleGuard atLeast="OWNER" role={myRole} asGovernor={governor}>
              {() => (
                <Button
                  variant="ghost"
                  size="sm"
                  className="text-destructive"
                  disabled={!writable || isLastOwner(row)}
                  title={
                    writable
                      ? isLastOwner(row)
                        ? "项目必须至少有一个负责人，请先转移负责人"
                        : undefined
                      : "项目已归档，内容为只读"
                  }
                  onClick={() => setRemoving(row)}
                >
                  移除
                </Button>
              )}
            </ProjectRoleGuard>
          </Can>
        );
      },
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">
            成员（{project.memberCount} / 上限 {PROJECT_LIMITS.MEMBER_MAX_COUNT}）
          </h1>
          <p className="text-sm text-muted-foreground">
            成员名单是敏感信息，因此「查看成员」是一个独立权限。已离职成员保留在列表中以便追溯。
          </p>
        </div>
        <Can permission={PROJECT_PERMISSIONS.MEMBER_MANAGE}>
          <ProjectRoleGuard atLeast="OWNER" role={myRole} asGovernor={governor}>
            {() => (
              <Button
                disabled={!writable || limitReached}
                title={
                  writable
                    ? limitReached
                      ? "成员数已达上限，请联系管理员调整"
                      : undefined
                    : "项目已归档，内容为只读"
                }
                onClick={() => setPickerOpen(true)}
              >
                添加成员
              </Button>
            )}
          </ProjectRoleGuard>
        </Can>
      </div>

      {changeRole.error ? (
        <Alert variant="destructive">
          <AlertTitle>角色变更失败</AlertTitle>
          <AlertDescription>{describeProjectError(changeRole.error)}</AlertDescription>
        </Alert>
      ) : null}

      <div className="flex flex-wrap items-end gap-3 rounded-lg border p-3">
        <div className="flex items-center gap-1.5">
          <Label htmlFor="member-filter-keyword" className="shrink-0 text-xs text-muted-foreground">关键字</Label>
          <Input
            id="member-filter-keyword"
            value={keywordDraft}
            placeholder="姓名"
            className="w-56"
            onChange={(event) => setKeywordDraft(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                handleQuery();
              }
            }}
          />
        </div>

        <div className="flex items-center gap-1.5">
          <Label htmlFor="member-filter-role" className="shrink-0 text-xs text-muted-foreground">项目角色</Label>
          <Select value={roleDraft} onValueChange={setRoleDraft}>
            <SelectTrigger id="member-filter-role" className="w-36">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL_ROLES}>全部角色</SelectItem>
              {PROJECT_ROLES.map((item) => (
                <SelectItem key={item} value={item}>
                  {PROJECT_ROLE_LABELS[item]}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        <div className="flex items-center gap-1.5">
          <Label htmlFor="member-filter-status" className="shrink-0 text-xs text-muted-foreground">状态</Label>
          <Select
            value={statusDraft}
            onValueChange={(value) => setStatusDraft(value as MemberStatusFilter)}
          >
            <SelectTrigger id="member-filter-status" className="w-32">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {MEMBER_STATUS_FILTERS.map((item) => (
                <SelectItem key={item} value={item}>
                  {MEMBER_STATUS_FILTER_LABELS[item]}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        <div className="flex gap-2">
          <Button onClick={handleQuery}>查询</Button>
          <Button variant="outline" onClick={handleReset}>
            重置
          </Button>
        </div>

        <span className="ml-auto text-sm text-muted-foreground">
          共 {total.toLocaleString("zh-CN")} 名成员
        </span>
      </div>

      <DataTable
        columns={columns}
        rows={rows}
        rowKey={(row) => row.id}
        loading={members.isLoading}
        error={members.error}
        emptyText={
          status === "ACTIVE"
            ? "没有符合条件的在职成员。若刚添加过成员，请确认「状态」筛选是否包含了已离职成员。"
            : "没有符合条件的成员。"
        }
        onRetry={() => void members.refetch()}
        pagination={{
          page,
          pageSize: members.data?.pageSize ?? MEMBER_PAGE_SIZE,
          total,
          onPageChange: setPage,
        }}
      />

      <p className="text-xs text-muted-foreground">
        批量添加是「整批生效或整批不生效」：若其中任何一名员工无效，则一条都不会加入，
        且接口不会返回逐条明细——失败时请逐个确认成员有效性。
      </p>

      {roleAtLeastOrGovernor(myRole, "OWNER", governor) ? null : (
        <p className="text-xs text-muted-foreground">
          添加 / 移除成员与变更角色需要「项目负责人」角色（权限点{" "}
          {PROJECT_PERMISSIONS.MEMBER_MANAGE}）。你可以正常查看成员名单。
        </p>
      )}

      <ProjectMemberPicker
        open={pickerOpen}
        onOpenChange={setPickerOpen}
        projectId={project.id}
        organizationId={project.organizationId}
        // 详情默认只带在职成员，因此这里列出的「已在项目中」不含已离职成员。
        // 已离职员工若被再次添加，由后端判定（前端不猜）。
        existingEmployeeIds={project.members.map((member) => member.employeeId)}
        memberCount={project.memberCount}
      />

      <ProjectMemberRemoveDialog
        member={removing}
        projectId={project.id}
        onOpenChange={(open) => {
          if (!open) {
            setRemoving(null);
          }
        }}
      />
    </div>
  );
}
