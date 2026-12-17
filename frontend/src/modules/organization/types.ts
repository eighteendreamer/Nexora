/**
 * Nexora_Organization 前端类型。
 *
 * 与后端 DTO 一一对应，字段名严格对齐
 * `docs/modules/Nexora_Organization/04-api-contract.md` 与
 * `backend/.../adapter/input/web/dto`。
 *
 * 注意请求与响应的布尔字段命名差异：请求用 `isPrimary`（后端 record 组件名），
 * 响应用 `primary`（后端 `boolean primary`）——这是后端既有契约，前端如实对齐。
 */

/** 企业状态。 */
export type OrganizationStatus = "ACTIVE" | "DISABLED";

/** 部门状态。 */
export type DepartmentStatus = "ACTIVE" | "DISABLED";

/** 团队状态。 */
export type TeamStatus = "ACTIVE" | "DISABLED";

/** 岗位状态。 */
export type PositionStatus = "ACTIVE" | "DISABLED";

/** 员工状态。`RESIGNED` 为终态。 */
export type EmployeeStatus = "PENDING" | "ACTIVE" | "RESIGNED" | "DISABLED";

/** 邀请状态。 */
export type InvitationStatus = "PENDING" | "ACCEPTED" | "EXPIRED" | "REVOKED";

/** 企业（列表项）。 */
export interface Organization {
  id: number;
  code: string;
  name: string;
  shortName: string | null;
  logoUrl: string | null;
  industry: string | null;
  scale: string | null;
  legalName?: string | null;
  creditCode?: string | null;
  website?: string | null;
  address?: string | null;
  contactName?: string | null;
  status: OrganizationStatus;
  createdAt: string;
  updatedAt: string;
}

/** 企业详情，含统计。 */
export interface OrganizationDetail extends Organization {
  departmentCount: number;
  teamCount: number;
  positionCount: number;
  activeEmployeeCount: number;
}

/** 企业角色分配视图。 */
export interface OrganizationRoleAssignment {
  id: number;
  userId: number;
  username: string;
  roleId: number;
  roleCode: string;
  roleName: string;
  scopeType: string;
  scopeId: number;
  dataScopeType: string;
  dataScopeValue: string | null;
  grantedAt: string;
  grantedBy: string | null;
}

/** 部门（扁平）。 */
export interface Department {
  id: number;
  code: string;
  name: string;
  parentId: number | null;
  path: string;
  level: number;
  leaderEmployeeId: number | null;
  sortOrder: number;
  status: DepartmentStatus;
}

/** 部门树节点的负责人。 */
export interface DepartmentLeader {
  employeeId: number;
  name: string | null;
}

/** 部门树节点（后端已组装嵌套结构）。 */
export interface DepartmentTreeNode {
  id: number;
  code: string;
  name: string;
  level: number;
  parentId: number | null;
  leader: DepartmentLeader | null;
  sortOrder: number;
  status: DepartmentStatus;
  children: DepartmentTreeNode[];
}

/** 团队。 */
export interface Team {
  id: number;
  code: string;
  name: string;
  description: string | null;
  status: TeamStatus;
  createdAt: string;
  updatedAt: string;
}

/** 岗位。 */
export interface Position {
  id: number;
  code: string;
  name: string;
  level: number | null;
  description: string | null;
  status: PositionStatus;
  createdAt: string;
  updatedAt: string;
}

export const EMPLOYMENT_TYPE_LABELS: Record<string, string> = {
  FULL_TIME: "全职",
  PART_TIME: "兼职",
  INTERN: "实习",
  CONTRACTOR: "顾问/合同",
  OUTSOURCED: "外包",
};

/** 员工（列表项）。 */
export interface Employee {
  id: number;
  employeeNo: string;
  name: string;
  email: string | null;
  phone: string | null;
  positionId: number | null;
  status: EmployeeStatus;
  hiredAt: string | null;
  resignedAt: string | null;
  userId: string | null;
  organizationId: number;
  employmentType?: string | null;
  workLocation?: string | null;
  managerEmployeeId?: number | null;
}

/** 员工-部门归属。 */
export interface EmployeeDepartment {
  departmentId: number;
  departmentCode: string;
  departmentName: string;
  primary: boolean;
  joinedAt: string | null;
}

/** 员工-团队归属。 */
export interface EmployeeTeam {
  teamId: number;
  teamCode: string;
  teamName: string;
  teamRole: string | null;
  joinedAt: string | null;
}

/** 员工详情。 */
export interface EmployeeDetail extends Employee {
  positionName: string | null;
  primaryDepartmentId: number | null;
  departments: EmployeeDepartment[];
  teams: EmployeeTeam[];
}

/** 邀请（列表项，不含令牌）。 */
export interface Invitation {
  id: number;
  employeeId: number | null;
  email: string;
  status: InvitationStatus;
  expiresAt: string;
  acceptedAt: string | null;
  invitedBy: string;
  createdAt: string;
}

/** 新建邀请的响应——**唯一**含令牌的响应，令牌只返回一次。 */
export interface InvitationCreated {
  id: number;
  email: string;
  token: string;
  status: InvitationStatus;
  expiresAt: string;
  createdAt: string;
}

// ------------------------------------------------------------ 请求入参

export interface CreateOrganizationPayload {
  code: string;
  name: string;
  shortName?: string;
  industry?: string;
  scale?: string;
  legalName?: string;
  creditCode?: string;
  website?: string;
  address?: string;
  contactName?: string;
}

export interface UpdateOrganizationPayload {
  name?: string;
  shortName?: string;
  logoUrl?: string;
  industry?: string;
  scale?: string;
  legalName?: string;
  creditCode?: string;
  website?: string;
  address?: string;
  contactName?: string;
}

export interface ChangeOrganizationStatusPayload {
  reason: string;
  confirmed: boolean;
}

export interface CreateDepartmentPayload {
  parentId?: number | null;
  code: string;
  name: string;
  leaderEmployeeId?: number | null;
  sortOrder?: number;
}

export interface UpdateDepartmentPayload {
  name?: string;
  leaderEmployeeId?: number | null;
  sortOrder?: number;
}

export interface MoveDepartmentPayload {
  newParentId: number | null;
  reason?: string;
  confirmed: boolean;
}

export interface DisableDepartmentPayload {
  reason: string;
  confirmed: boolean;
}

export interface CreateTeamPayload {
  code: string;
  name: string;
  description?: string;
}

export interface UpdateTeamPayload {
  name?: string;
  description?: string;
}

export interface DisableTeamPayload {
  reason: string;
}

export interface CreatePositionPayload {
  code: string;
  name: string;
  level?: number;
  description?: string;
}

export interface UpdatePositionPayload {
  name?: string;
  level?: number;
  description?: string;
}

export interface DisablePositionPayload {
  reason: string;
}

export interface CreateEmployeePayload {
  employeeNo: string;
  name: string;
  email?: string;
  phone?: string;
  positionId?: number | null;
  employmentType?: string;
  workLocation?: string;
  managerEmployeeId?: number | null;
}

export interface UpdateEmployeePayload {
  name?: string;
  email?: string;
  phone?: string;
  positionId?: number | null;
  employmentType?: string;
  workLocation?: string;
  managerEmployeeId?: number | null;
  clearManager?: boolean;
  userId?: string;
  clearUser?: boolean;
}

export interface OnboardEmployeePayload {
  hiredAt?: string | null;
}

export interface ResignEmployeePayload {
  resignedAt: string;
  reason: string;
  confirmed: boolean;
}

export interface DisableEmployeePayload {
  reason: string;
}

export interface AddEmployeeDepartmentPayload {
  departmentId: number;
  isPrimary: boolean;
  joinedAt?: string | null;
}

export interface AddEmployeeTeamPayload {
  teamId: number;
  teamRole?: string;
  joinedAt?: string | null;
}

export interface SendInvitationPayload {
  email: string;
  employeeId?: number | null;
  expiresInDays?: number;
}

/**
 * 接受邀请**没有请求体**（O-57，2026-10-24）。
 *
 * 绑定到哪个账号由后端从**会话**推导 —— 原先这里有一个 `userId` 手填字段，
 * 等于让调用方自报身份（可把员工绑到任意账号）。契约已删除该字段。
 */
export type AcceptInvitationPayload = Record<string, never>;

/** 列表查询参数。 */
export interface OrganizationListParams {
  status?: OrganizationStatus | "";
  keyword?: string;
  page?: number;
  pageSize?: number;
}

export interface EmployeeListParams {
  status?: EmployeeStatus | "";
  departmentId?: number;
  teamId?: number;
  keyword?: string;
  page?: number;
  pageSize?: number;
}
