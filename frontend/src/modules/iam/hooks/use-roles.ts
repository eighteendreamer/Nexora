/**
 * 角色与权限点相关 TanStack Query 封装。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { iamApi } from "../api";
import type {
  CreateRolePayload,
  ReplaceRoleMenusPayload,
  ReplaceRolePermissionsPayload,
  RoleScope,
  UpdateRolePayload,
} from "../types";

export const roleKeys = {
  all: ["iam", "role"] as const,
  lists: () => [...roleKeys.all, "list"] as const,
  list: (scope?: RoleScope | "") => [...roleKeys.lists(), scope ?? "ALL"] as const,
  details: () => [...roleKeys.all, "detail"] as const,
  detail: (roleId: number) => [...roleKeys.details(), roleId] as const,
  permissions: (resource?: string) => ["iam", "permission", resource ?? "ALL"] as const,
  menuTree: () => ["iam", "menu-tree"] as const,
};

/** 角色列表。 */
export function useRoleList(scope?: RoleScope | "") {
  return useQuery({
    queryKey: roleKeys.list(scope),
    queryFn: () => iamApi.roles(scope),
  });
}

/** 角色详情（含权限点、菜单、父角色）。 */
export function useRoleDetail(roleId: number) {
  return useQuery({
    queryKey: roleKeys.detail(roleId),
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
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateRolePayload) => iamApi.createRole(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: roleKeys.lists() });
    },
  });
}

function useInvalidateRole(roleId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: roleKeys.detail(roleId) });
    void queryClient.invalidateQueries({ queryKey: roleKeys.lists() });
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
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (confirmed: boolean) => iamApi.deleteRole(roleId, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: roleKeys.lists() });
    },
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
