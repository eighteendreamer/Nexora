/**
 * Nexora_Organization 接口调用。
 *
 * 与后端 `04-api-contract.md` 及 `adapter/input/web/*Controller` 一一对应。
 * 本文件只做「路径 + 入参 + 返回类型」的映射，不含任何业务判断。
 *
 * 无请求体的写接口（启用企业 / 启用员工 / 设主部门 / 撤销邀请）刻意不传 body，
 * 对应后端没有 `@RequestBody` 参数。
 */
import { api, type PageResult } from "@/lib/api-client";

import type {
  AddEmployeeDepartmentPayload,
  AddEmployeeTeamPayload,
  ChangeOrganizationStatusPayload,
  CreateDepartmentPayload,
  CreateEmployeePayload,
  CreateOrganizationPayload,
  CreatePositionPayload,
  CreateTeamPayload,
  Department,
  DepartmentTreeNode,
  DisableDepartmentPayload,
  DisableEmployeePayload,
  DisablePositionPayload,
  DisableTeamPayload,
  Employee,
  EmployeeDepartment,
  EmployeeDetail,
  EmployeeListParams,
  EmployeeTeam,
  Invitation,
  InvitationCreated,
  MoveDepartmentPayload,
  OnboardEmployeePayload,
  Organization,
  OrganizationDetail,
  OrganizationListParams,
  OrganizationRoleAssignment,
  Position,
  ResignEmployeePayload,
  SendInvitationPayload,
  Team,
  UpdateDepartmentPayload,
  UpdateEmployeePayload,
  UpdateOrganizationPayload,
  UpdatePositionPayload,
  UpdateTeamPayload,
} from "./types";

const BASE = "/organizations";

export const organizationApi = {
  // ---------------------------------------------------------------- 企业

  /** 分页查询企业（平台管理员视角）。 */
  list: (params: OrganizationListParams = {}) =>
    api.get<PageResult<Organization>>(BASE, { query: { ...params } }),

  /** 查询企业详情，含统计。 */
  detail: (id: number) => api.get<OrganizationDetail>(`${BASE}/${id}`),

  /** 查询企业成员的角色分配视图。 */
  roleAssignments: (organizationId: number) =>
    api.get<OrganizationRoleAssignment[]>(`/iam/organizations/${organizationId}/role-assignments`),

  /** 查询当前登录用户在当前租户下的员工档案（未绑定时返回 null；后端 @JsonInclude(NON_NULL) 省略 data 时归一为 null）。 */
  myEmployee: async (): Promise<Employee | null> =>
    (await api.get<Employee | null>(`${BASE}/employees/me`)) ?? null,

  /** 创建企业。编码已存在且未停用时返回既有企业（后端保证幂等）。 */
  create: (payload: CreateOrganizationPayload) => api.post<Organization>(BASE, { body: payload }),

  /** 修改企业信息。编码不可修改。 */
  update: (id: number, payload: UpdateOrganizationPayload) =>
    api.patch<Organization>(`${BASE}/${id}`, { body: payload }),

  /** 停用企业（高危，需 reason + confirmed）。 */
  disable: (id: number, payload: ChangeOrganizationStatusPayload) =>
    api.post<Organization>(`${BASE}/${id}/disable`, { body: payload }),

  /** 启用企业。 */
  enable: (id: number, payload: ChangeOrganizationStatusPayload) =>
    api.post<Organization>(`${BASE}/${id}/enable`, { body: payload }),

  // ---------------------------------------------------------------- 部门

  /** 查询部门树（后端已组装嵌套结构）。 */
  departmentTree: (organizationId: number) =>
    api.get<DepartmentTreeNode[]>(`${BASE}/${organizationId}/departments/tree`),

  /** 查询部门扁平列表。 */
  departments: (organizationId: number, status?: string) =>
    api.get<Department[]>(`${BASE}/${organizationId}/departments`, { query: { status } }),

  /** 创建部门。`parentId` 为空表示根部门。 */
  createDepartment: (organizationId: number, payload: CreateDepartmentPayload) =>
    api.post<Department>(`${BASE}/${organizationId}/departments`, { body: payload }),

  /** 修改部门名称 / 负责人 / 排序。 */
  updateDepartment: (
    organizationId: number,
    departmentId: number,
    payload: UpdateDepartmentPayload,
  ) =>
    api.patch<Department>(`${BASE}/${organizationId}/departments/${departmentId}`, {
      body: payload,
    }),

  /** 移动部门（高危，会重建整棵子树路径，需 confirmed）。 */
  moveDepartment: (organizationId: number, departmentId: number, payload: MoveDepartmentPayload) =>
    api.post<Department>(`${BASE}/${organizationId}/departments/${departmentId}/move`, {
      body: payload,
    }),

  /** 停用部门（高危，需 reason + confirmed）。 */
  disableDepartment: (
    organizationId: number,
    departmentId: number,
    payload: DisableDepartmentPayload,
  ) =>
    api.post<Department>(`${BASE}/${organizationId}/departments/${departmentId}/disable`, {
      body: payload,
    }),

  // ---------------------------------------------------------------- 团队

  /** 查询团队列表。 */
  teams: (organizationId: number, status?: string) =>
    api.get<Team[]>(`${BASE}/${organizationId}/teams`, { query: { status } }),

  /** 查询团队详情。 */
  team: (organizationId: number, teamId: number) =>
    api.get<Team>(`${BASE}/${organizationId}/teams/${teamId}`),

  /** 创建团队。 */
  createTeam: (organizationId: number, payload: CreateTeamPayload) =>
    api.post<Team>(`${BASE}/${organizationId}/teams`, { body: payload }),

  /** 修改团队。 */
  updateTeam: (organizationId: number, teamId: number, payload: UpdateTeamPayload) =>
    api.patch<Team>(`${BASE}/${organizationId}/teams/${teamId}`, { body: payload }),

  /** 停用团队。 */
  disableTeam: (organizationId: number, teamId: number, payload: DisableTeamPayload) =>
    api.post<Team>(`${BASE}/${organizationId}/teams/${teamId}/disable`, { body: payload }),

  // ---------------------------------------------------------------- 岗位

  /** 查询岗位列表。 */
  positions: (organizationId: number, status?: string) =>
    api.get<Position[]>(`${BASE}/${organizationId}/positions`, { query: { status } }),

  /** 创建岗位。 */
  createPosition: (organizationId: number, payload: CreatePositionPayload) =>
    api.post<Position>(`${BASE}/${organizationId}/positions`, { body: payload }),

  /** 修改岗位。 */
  updatePosition: (organizationId: number, positionId: number, payload: UpdatePositionPayload) =>
    api.patch<Position>(`${BASE}/${organizationId}/positions/${positionId}`, { body: payload }),

  /** 停用岗位。 */
  disablePosition: (organizationId: number, positionId: number, payload: DisablePositionPayload) =>
    api.post<Position>(`${BASE}/${organizationId}/positions/${positionId}/disable`, {
      body: payload,
    }),

  // ---------------------------------------------------------------- 员工

  /** 分页查询员工，支持状态 / 部门 / 团队 / 关键字筛选。 */
  employees: (organizationId: number, params: EmployeeListParams = {}) =>
    api.get<PageResult<Employee>>(`${BASE}/${organizationId}/employees`, {
      query: { ...params },
    }),

  /** 查询员工详情（含部门与团队归属）。 */
  employee: (organizationId: number, employeeId: number) =>
    api.get<EmployeeDetail>(`${BASE}/${organizationId}/employees/${employeeId}`),

  /** 创建员工档案（初始状态 PENDING）。 */
  createEmployee: (organizationId: number, payload: CreateEmployeePayload) =>
    api.post<Employee>(`${BASE}/${organizationId}/employees`, { body: payload }),

  /** 修改员工档案。 */
  updateEmployee: (organizationId: number, employeeId: number, payload: UpdateEmployeePayload) =>
    api.patch<Employee>(`${BASE}/${organizationId}/employees/${employeeId}`, { body: payload }),

  /** 办理入职。 */
  onboardEmployee: (organizationId: number, employeeId: number, payload: OnboardEmployeePayload) =>
    api.post<Employee>(`${BASE}/${organizationId}/employees/${employeeId}/onboard`, {
      body: payload,
    }),

  /** 办理离职（高危，需 resignedAt + reason + confirmed）。 */
  resignEmployee: (organizationId: number, employeeId: number, payload: ResignEmployeePayload) =>
    api.post<Employee>(`${BASE}/${organizationId}/employees/${employeeId}/resign`, {
      body: payload,
    }),

  /** 禁用员工。 */
  disableEmployee: (organizationId: number, employeeId: number, payload: DisableEmployeePayload) =>
    api.post<Employee>(`${BASE}/${organizationId}/employees/${employeeId}/disable`, {
      body: payload,
    }),

  /** 启用员工（无请求体）。 */
  enableEmployee: (organizationId: number, employeeId: number) =>
    api.post<Employee>(`${BASE}/${organizationId}/employees/${employeeId}/enable`),

  // ---------------------------------------------------------------- 员工归属

  /** 查询员工的部门归属。 */
  employeeDepartments: (organizationId: number, employeeId: number) =>
    api.get<EmployeeDepartment[]>(`${BASE}/${organizationId}/employees/${employeeId}/departments`),

  /** 添加部门归属。设为主部门时后端会自动清除旧标记。 */
  addEmployeeDepartment: (
    organizationId: number,
    employeeId: number,
    payload: AddEmployeeDepartmentPayload,
  ) =>
    api.post<EmployeeDepartment>(`${BASE}/${organizationId}/employees/${employeeId}/departments`, {
      body: payload,
    }),

  /** 把某部门设为该员工的主部门（无请求体）。 */
  setPrimaryDepartment: (organizationId: number, employeeId: number, departmentId: number) =>
    api.put<EmployeeDepartment>(
      `${BASE}/${organizationId}/employees/${employeeId}/departments/${departmentId}/primary`,
    ),

  /** 移除部门归属。 */
  removeEmployeeDepartment: (organizationId: number, employeeId: number, departmentId: number) =>
    api.delete<void>(
      `${BASE}/${organizationId}/employees/${employeeId}/departments/${departmentId}`,
    ),

  /** 查询员工的团队归属。 */
  employeeTeams: (organizationId: number, employeeId: number) =>
    api.get<EmployeeTeam[]>(`${BASE}/${organizationId}/employees/${employeeId}/teams`),

  /** 添加团队归属。 */
  addEmployeeTeam: (organizationId: number, employeeId: number, payload: AddEmployeeTeamPayload) =>
    api.post<EmployeeTeam>(`${BASE}/${organizationId}/employees/${employeeId}/teams`, {
      body: payload,
    }),

  /** 移除团队归属。 */
  removeEmployeeTeam: (organizationId: number, employeeId: number, teamId: number) =>
    api.delete<void>(`${BASE}/${organizationId}/employees/${employeeId}/teams/${teamId}`),

  // ---------------------------------------------------------------- 邀请

  /** 查询邀请列表（**不含令牌**）。 */
  invitations: (organizationId: number, status?: string) =>
    api.get<Invitation[]>(`${BASE}/${organizationId}/invitations`, { query: { status } }),

  /** 发出邀请。响应中的 `token` **只返回一次**，不提供查询接口。 */
  sendInvitation: (organizationId: number, payload: SendInvitationPayload) =>
    api.post<InvitationCreated>(`${BASE}/${organizationId}/invitations`, { body: payload }),

  /** 撤销邀请（无请求体）。 */
  revokeInvitation: (organizationId: number, invitationId: number) =>
    api.post<Invitation>(`${BASE}/${organizationId}/invitations/${invitationId}/revoke`),

  /**
   * 接受邀请。
   *
   * 路径**不在** `/organizations` 前缀下：接受邀请时用户尚未归属任何企业，
   * 由令牌本身确定企业（设计决策 D28）。
   *
   * ⚠️ **没有请求体**（O-57，2026-10-24）：账号由后端从会话推导 ——
   * 原先调用方传 `{ userId }` 等于自报身份（可把员工绑到任意账号）。
   */
  acceptInvitation: (token: string) => api.post<Invitation>(`/invitations/${token}/accept`),
};
