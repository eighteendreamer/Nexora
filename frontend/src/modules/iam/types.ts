/**
 * Nexora_IAM 前端类型。
 *
 * 与后端 DTO 一一对应（`docs/modules/Nexora_IAM/04-api-contract.md`）。
 * 注意：**任何响应类型都不含密码字段**——后端契约如此，前端也不该出现。
 */

/** 用户状态。LOCKED 是安全策略自动触发（可自动解除），DISABLED 是管理动作。 */
export type UserStatus = "ACTIVE" | "DISABLED" | "LOCKED";

/** 角色作用域，三级。 */
export type RoleScope = "PLATFORM" | "TENANT" | "ORGANIZATION";

/** 角色状态。 */
export type RoleStatus = "ACTIVE" | "DISABLED";

/** 数据范围类型。 */
export type DataScopeType =
  "ALL" | "ORGANIZATION" | "DEPARTMENT_AND_SUB" | "DEPARTMENT" | "SELF" | "CUSTOM";

/** 用户摘要（登录响应内）。 */
export interface UserBrief {
  id: number;
  username: string;
  displayName: string;
}

/** 用户档案（/auth/me 内）。 */
export interface UserProfile extends UserBrief {
  status: UserStatus;
}

/** 用户（列表与详情）。 */
export interface User {
  id: number;
  username: string;
  displayName: string;
  email: string | null;
  phone: string | null;
  status: UserStatus;
  failedAttempts: number;
  lockedUntil: string | null;
  lastLoginAt: string | null;
  createdAt: string;
  updatedAt: string;
}

/** 角色。 */
export interface Role {
  id: number;
  code: string;
  name: string;
  scope: RoleScope;
  description: string | null;
  builtIn: boolean;
  status: RoleStatus;
  createdAt: string;
  updatedAt: string;
}

/** 权限点（只读）。 */
export interface Permission {
  code: string;
  resource: string;
  action: string;
  description: string;
  highRisk: boolean;
}

/** 菜单节点（/auth/me 与菜单树）。 */
export interface MenuNode {
  /** 菜单标识。配置角色菜单可见性时提交的就是它。 */
  id: number;
  code: string;
  name: string;
  path: string | null;
  children: MenuNode[];
}

/** 生效角色摘要（/auth/me 内）。 */
export interface RoleBrief {
  code: string;
  scope: RoleScope;
  scopeId: number;
}

/** 角色分配（含数据范围）。 */
export interface UserRole {
  id: number;
  userId: number;
  roleId: number;
  scopeType: RoleScope;
  scopeId: number;
  dataScopeType: DataScopeType;
  dataScopeValue: string | null;
  grantedAt: string;
  grantedBy: string;
}

/** 登录结果。 */
export interface LoginResult {
  token: string;
  tokenName: string;
  expiresIn: number;
  user: UserBrief;
  roles: string[];
  permissions: string[];
}

/** 当前用户（身份 + 权限 + 可见菜单）。 */
export interface CurrentUser {
  user: UserProfile;
  roles: RoleBrief[];
  permissions: string[];
  menus: MenuNode[];
}

/** 角色详情。 */
export interface RoleDetail {
  role: Role;
  permissions: string[];
  menuIds: number[];
  parentRoles: Role[];
}

// ------------------------------------------------------------ 请求入参

export interface LoginPayload {
  username: string;
  password: string;
}

export interface CreateUserPayload {
  username: string;
  displayName: string;
  password: string;
  email?: string;
  phone?: string;
}

export interface UpdateUserPayload {
  displayName?: string;
  email?: string;
  phone?: string;
}

export interface DisableUserPayload {
  reason: string;
  confirmed: boolean;
}

export interface ResetPasswordPayload {
  newPassword: string;
  confirmed: boolean;
}

export interface ChangePasswordPayload {
  oldPassword: string;
  newPassword: string;
}

export interface CreateRolePayload {
  code: string;
  name: string;
  scope: RoleScope;
  description?: string;
}

export interface UpdateRolePayload {
  name?: string;
  description?: string;
}

export interface ReplaceRolePermissionsPayload {
  permissions: string[];
  confirmed: boolean;
}

export interface ReplaceRoleMenusPayload {
  menuIds: number[];
}

export interface AssignRolePayload {
  roleId: number;
  scopeType: RoleScope;
  scopeId: number;
  dataScopeType: DataScopeType;
  dataScopeValue?: string | null;
  confirmed: boolean;
}

export interface UserListParams {
  status?: UserStatus | "";
  keyword?: string;
  page?: number;
  pageSize?: number;
}
