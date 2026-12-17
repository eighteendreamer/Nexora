/**
 * Nexora_IAM 接口调用。
 *
 * 与后端 `04-api-contract.md` 及 5 个 Controller 一一对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，不含业务判断。
 *
 * 无请求体的写接口（登出、启用用户、解锁用户、建立/解除继承）刻意不传 body，
 * 对应后端没有 `@RequestBody` 参数。
 */
import { api, type PageResult } from "@/lib/api-client";

import type {
  AssignRolePayload,
  ChangePasswordPayload,
  CreateRolePayload,
  CreateUserPayload,
  CurrentUser,
  DisableUserPayload,
  GrantableRole,
  LoginPayload,
  LoginResult,
  MenuNode,
  Permission,
  ProvisionPlatformTenantUserPayload,
  ReplaceRoleMenusPayload,
  ReplaceRolePermissionsPayload,
  ResetPasswordPayload,
  Role,
  RoleDetail,
  RoleScope,
  UpdateRolePayload,
  UpdateUserPayload,
  User,
  UserListParams,
  UserRole,
} from "./types";

const BASE = "/iam";

export const iamApi = {
  // ---------------------------------------------------------------- 认证

  /**
   * 登录。
   *
   * <p>登录名在租户内唯一，因此这一步是<strong>唯一</strong>还需要租户标识的地方
   * （O-1）：后端在登录成功时把租户写进会话，之后所有请求由后端从会话推导，
   * 前端不再维护租户头。
   *
   * <p>租户以参数显式传入，而不是让 {@code api-client} 从本地存储里读 ——
   * 后者的「存储里的值」与「本次登录用的值」可能不一致（例如上次登录的残留），
   * 那会导致「用 A 租户的凭据去 B 租户校验」这种难查的错。
   *
   * @param payload  登录名与密码
   * @param tenantId 本次登录所属租户
   */
  login: (payload: LoginPayload, tenantId: string) =>
    api.post<LoginResult>(`${BASE}/auth/login`, { body: payload, tenantId }),

  /** 登出。 */
  logout: () => api.post<void>(`${BASE}/auth/logout`),

  /** 当前用户：一次拿到身份、权限与可见菜单，是前端启动的唯一引导接口。 */
  me: () => api.get<CurrentUser>(`${BASE}/auth/me`),

  /** 自助改密。改密后该用户其它会话会被后端强制失效。 */
  changePassword: (payload: ChangePasswordPayload) =>
    api.post<void>(`${BASE}/auth/password`, { body: payload }),

  // ---------------------------------------------------------------- 用户

  /** 分页查询用户。 */
  users: (params: UserListParams = {}) =>
    api.get<PageResult<User>>(`${BASE}/users`, { query: { ...params } }),

  /** 查询用户详情。 */
  user: (userId: number) => api.get<User>(`${BASE}/users/${userId}`),

  /** 创建用户。 */
  createUser: (payload: CreateUserPayload) => api.post<User>(`${BASE}/users`, { body: payload }),

  /** 平台管理员在指定租户内开通账号并授予租户角色（高危，需 confirmed）。 */
  provisionTenantUser: (tenantId: number, payload: ProvisionPlatformTenantUserPayload) =>
    api.post<User>(`${BASE}/platform/tenants/${tenantId}/users`, { body: payload }),

  /** 修改用户。登录名不可修改。 */
  updateUser: (userId: number, payload: UpdateUserPayload) =>
    api.patch<User>(`${BASE}/users/${userId}`, { body: payload }),

  /** 禁用用户（高危，需 confirmed）。 */
  disableUser: (userId: number, payload: DisableUserPayload) =>
    api.post<User>(`${BASE}/users/${userId}/disable`, { body: payload }),

  /** 启用用户（无请求体）。 */
  enableUser: (userId: number) => api.post<User>(`${BASE}/users/${userId}/enable`),

  /** 解锁用户（无请求体）。 */
  unlockUser: (userId: number) => api.post<User>(`${BASE}/users/${userId}/unlock`),

  /** 重置他人密码（高危，需 confirmed）。 */
  resetPassword: (userId: number, payload: ResetPasswordPayload) =>
    api.post<User>(`${BASE}/users/${userId}/reset-password`, { body: payload }),

  // ---------------------------------------------------------------- 角色

  /** 查询角色列表。 */
  roles: (scope?: RoleScope | "") => api.get<Role[]>(`${BASE}/roles`, { query: { scope } }),

  grantableRoles: () => api.get<GrantableRole[]>(`${BASE}/roles/grantable`),

  /** 查询角色详情（含权限点、菜单与父角色）。 */
  role: (roleId: number) => api.get<RoleDetail>(`${BASE}/roles/${roleId}`),

  /** 创建角色。 */
  createRole: (payload: CreateRolePayload) => api.post<Role>(`${BASE}/roles`, { body: payload }),

  /** 修改角色。编码与作用域不可修改。 */
  updateRole: (roleId: number, payload: UpdateRolePayload) =>
    api.patch<Role>(`${BASE}/roles/${roleId}`, { body: payload }),

  /** 删除角色（高危，需二次确认）。 */
  deleteRole: (roleId: number, confirmed: boolean) =>
    api.delete<void>(`${BASE}/roles/${roleId}`, { query: { confirmed } }),

  /** 替换角色权限点（**全量替换**语义）。 */
  replaceRolePermissions: (roleId: number, payload: ReplaceRolePermissionsPayload) =>
    api.put<void>(`${BASE}/roles/${roleId}/permissions`, { body: payload }),

  /** 替换角色菜单可见性（**全量替换**语义）。 */
  replaceRoleMenus: (roleId: number, payload: ReplaceRoleMenusPayload) =>
    api.put<void>(`${BASE}/roles/${roleId}/menus`, { body: payload }),

  /** 建立角色继承（子继承父）。 */
  addInheritance: (roleId: number, parentRoleId: number) =>
    api.post<void>(`${BASE}/roles/${roleId}/inherit/${parentRoleId}`),

  /** 解除角色继承。 */
  removeInheritance: (roleId: number, parentRoleId: number) =>
    api.delete<void>(`${BASE}/roles/${roleId}/inherit/${parentRoleId}`),

  // ---------------------------------------------------------------- 权限点与菜单

  /** 查询权限点（只读，权限点是代码契约，不提供写接口）。 */
  permissions: (resource?: string) =>
    api.get<Permission[]>(`${BASE}/permissions`, { query: { resource } }),

  /**
   * 查询菜单树（供角色配置界面选择）。
   *
   * 菜单目录的权威来源是 M04 System，因此这里调的是 `/system/menus/tree` 而不是
   * `/iam/menus/tree`——IAM 只保留「谁能看见」，不再转发一份菜单目录。
   * 该接口需要 `system:menu:view`。角色详情页仅在同时具备 `iam:role:manage` 与
   * `system:menu:view` 时展示菜单配置并发起查询；后端仍独立校验权限。
   */
  menuTree: () => api.get<MenuNode[]>(`/system/menus/tree`),

  // ---------------------------------------------------------------- 角色分配

  /** 查询用户的角色分配。 */
  userRoles: (userId: number) => api.get<UserRole[]>(`${BASE}/users/${userId}/roles`),

  /** 授予角色（含数据范围）。 */
  assignRole: (userId: number, payload: AssignRolePayload) =>
    api.post<UserRole>(`${BASE}/users/${userId}/roles`, { body: payload }),

  /** 撤销角色分配。 */
  revokeRole: (userId: number, assignmentId: number) =>
    api.delete<void>(`${BASE}/users/${userId}/roles/${assignmentId}`),
};
