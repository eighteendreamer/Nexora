/**
 * 角色与权限点相关 TanStack Query 封装。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { usePermission } from "@/app/permissions/permission-context";
import { organizationApi } from "@/modules/organization/api";
import { organizationKeys } from "@/modules/organization/hooks/use-organizations";
import { ORGANIZATION_PERMISSIONS } from "@/modules/organization/permissions";

import { iamApi } from "../api";
import { useAuthStore } from "../auth/auth-store";
import { IAM_PERMISSIONS } from "../permissions";
import type {
  CreateRolePayload,
  ReplaceRoleMenusPayload,
  ReplaceRolePermissionsPayload,
  RoleScope,
  UpdateRolePayload,
} from "../types";

export const roleKeys = {
  all: ["iam", "role"] as const,
  lists: (tenantId: number | null) => [...roleKeys.all, "list", tenantId] as const,
  detail: (tenantId: number | null, roleId: number) =>
    [...roleKeys.all, "detail", tenantId, roleId] as const,
  grantable: (tenantId: number | null) => ["iam", "roles", "grantable", tenantId] as const,
  permissions: (resource?: string) => ["iam", "permission", resource ?? "ALL"] as const,
  menuTree: () => ["iam", "menu-tree"] as const,
};

/** 角色列表。 */
export function useRoleList(scope?: RoleScope | "", enabled = true) {
  const tenantId = useAuthStore((state) => state.tenantId);
  return useQuery({
    queryKey: [...roleKeys.lists(tenantId), scope ?? "ALL"],
    queryFn: () => iamApi.roles(scope),
    enabled,
  });
}

export function useGrantableRoles(open: boolean) {
  const tenantId = useAuthStore((state) => state.tenantId);
  const operatorId = useAuthStore((state) => state.user?.id);
  const { can } = usePermission();
  return useQuery({
    queryKey: [...roleKeys.grantable(tenantId), operatorId],
    queryFn: iamApi.grantableRoles,
    enabled: open && can(IAM_PERMISSIONS.ROLE_ASSIGN),
    select: (items) => items.filter((item) => item.grantable).map((item) => item.role),
  });
}

export function useAssignmentOrganizations(enabled: boolean, keyword = "") {
  const tenantId = useAuthStore((state) => state.tenantId);
  const { can } = usePermission();
  return useQuery({
    queryKey: [...organizationKeys.lists(), "iam", tenantId, keyword],
    queryFn: () => organizationApi.list({ page: 1, pageSize: 100, keyword: keyword || undefined }),
    enabled: enabled && can(ORGANIZATION_PERMISSIONS.VIEW),
  });
}

/** 角色详情（含权限点、菜单、父角色）。 */
export function useRoleDetail(roleId: number) {
  const tenantId = useAuthStore((state) => state.tenantId);
  return useQuery({
    queryKey: roleKeys.detail(tenantId, roleId),
    queryFn: () => iamApi.role(roleId),
    enabled: Number.isFinite(roleId) && roleId > 0,
  });
}

/** 权限点（只读）。 */
export function usePermissions(resource?: string, enabled = true) {
  return useQuery({
    queryKey: roleKeys.permissions(resource),
    queryFn: () => iamApi.permissions(resource),
    enabled,
  });
}

/** 菜单树。只有调用方确认具备所需权限时才允许查询。 */
export function useMenuTree(enabled: boolean) {
  return useQuery({
    queryKey: roleKeys.menuTree(),
    queryFn: () => iamApi.menuTree(),
    enabled,
  });
}

/** 创建角色。 */
export function useCreateRole() {
  const invalidate = useInvalidateRole();
  return useMutation({
    mutationFn: (payload: CreateRolePayload) => iamApi.createRole(payload),
    onSuccess: invalidate,
  });
}

function useInvalidateRole(roleId?: number) {
  const queryClient = useQueryClient();
  const tenantId = useAuthStore((state) => state.tenantId);
  return () => {
    if (roleId !== undefined) {
      void queryClient.invalidateQueries({ queryKey: roleKeys.detail(tenantId, roleId) });
    }
    void queryClient.invalidateQueries({ queryKey: roleKeys.lists(tenantId) });
    void queryClient.invalidateQueries({ queryKey: roleKeys.grantable(tenantId) });
  };
}

/** 修改角色。 */
export function useUpdateRole(roleId: number) {
  const invalidate = useInvalidateRole(roleId);
  return useMutation({
    mutationFn: (payload: UpdateRolePayload) => iamApi.updateRole(roleId, payload),
    onSuccess: invalidate,
  });
}

/** 删除角色（高危）。 */
export function useDeleteRole(roleId: number) {
  const invalidate = useInvalidateRole();
  return useMutation({
    mutationFn: (confirmed: boolean) => iamApi.deleteRole(roleId, confirmed),
    onSuccess: invalidate,
  });
}

/** 替换角色权限点（全量替换）。 */
export function useReplaceRolePermissions(roleId: number) {
  const invalidate = useInvalidateRole(roleId);
  return useMutation({
    mutationFn: (payload: ReplaceRolePermissionsPayload) =>
      iamApi.replaceRolePermissions(roleId, payload),
    onSuccess: invalidate,
  });
}

/** 替换角色菜单可见性（全量替换）。 */
export function useReplaceRoleMenus(roleId: number) {
  const invalidate = useInvalidateRole(roleId);
  return useMutation({
    mutationFn: (payload: ReplaceRoleMenusPayload) => iamApi.replaceRoleMenus(roleId, payload),
    onSuccess: invalidate,
  });
}

/** 建立角色继承。 */
export function useAddInheritance(roleId: number) {
  const invalidate = useInvalidateRole(roleId);
  return useMutation({
    mutationFn: (parentRoleId: number) => iamApi.addInheritance(roleId, parentRoleId),
    onSuccess: invalidate,
  });
}

/** 解除角色继承。 */
export function useRemoveInheritance(roleId: number) {
  const invalidate = useInvalidateRole(roleId);
  return useMutation({
    mutationFn: (parentRoleId: number) => iamApi.removeInheritance(roleId, parentRoleId),
    onSuccess: invalidate,
  });
}
