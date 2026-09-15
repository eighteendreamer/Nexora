/**
 * 部门相关 TanStack Query 封装。
 *
 * 部门变更会影响企业详情的统计（部门数），因此成功后退企业详情缓存。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { organizationApi } from "../api";
import type {
  CreateDepartmentPayload,
  DisableDepartmentPayload,
  MoveDepartmentPayload,
  UpdateDepartmentPayload,
} from "../types";
import { organizationKeys } from "./use-organizations";

export const departmentKeys = {
  all: ["department"] as const,
  trees: (organizationId: number) => [...departmentKeys.all, "tree", organizationId] as const,
  lists: (organizationId: number) => [...departmentKeys.all, "list", organizationId] as const,
  list: (organizationId: number, status?: string) =>
    [...departmentKeys.lists(organizationId), status ?? "ALL"] as const,
};

/** 部门树（后端已组装嵌套结构）。 */
export function useDepartmentTree(organizationId: number) {
  return useQuery({
    queryKey: departmentKeys.trees(organizationId),
    queryFn: () => organizationApi.departmentTree(organizationId),
    enabled: Number.isFinite(organizationId) && organizationId > 0,
  });
}

/** 部门扁平列表。 */
export function useDepartmentList(organizationId: number, status?: string) {
  return useQuery({
    queryKey: departmentKeys.list(organizationId, status),
    queryFn: () => organizationApi.departments(organizationId, status),
    enabled: Number.isFinite(organizationId) && organizationId > 0,
  });
}

function useInvalidateDepartments(organizationId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: departmentKeys.trees(organizationId) });
    void queryClient.invalidateQueries({ queryKey: departmentKeys.lists(organizationId) });
    void queryClient.invalidateQueries({ queryKey: organizationKeys.detail(organizationId) });
  };
}

/** 创建部门。 */
export function useCreateDepartment(organizationId: number) {
  const invalidate = useInvalidateDepartments(organizationId);
  return useMutation({
    mutationFn: (payload: CreateDepartmentPayload) =>
      organizationApi.createDepartment(organizationId, payload),
    onSuccess: invalidate,
  });
}

/** 修改部门。 */
export function useUpdateDepartment(organizationId: number) {
  const invalidate = useInvalidateDepartments(organizationId);
  return useMutation({
    mutationFn: (vars: { departmentId: number; payload: UpdateDepartmentPayload }) =>
      organizationApi.updateDepartment(organizationId, vars.departmentId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 移动部门（高危，会重建整棵子树路径）。 */
export function useMoveDepartment(organizationId: number) {
  const invalidate = useInvalidateDepartments(organizationId);
  return useMutation({
    mutationFn: (vars: { departmentId: number; payload: MoveDepartmentPayload }) =>
      organizationApi.moveDepartment(organizationId, vars.departmentId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 停用部门（高危）。 */
export function useDisableDepartment(organizationId: number) {
  const invalidate = useInvalidateDepartments(organizationId);
  return useMutation({
    mutationFn: (vars: { departmentId: number; payload: DisableDepartmentPayload }) =>
      organizationApi.disableDepartment(organizationId, vars.departmentId, vars.payload),
    onSuccess: invalidate,
  });
}
