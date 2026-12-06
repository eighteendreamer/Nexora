/**
 * 员工相关 TanStack Query 封装。
 *
 * 归属变更会影响企业详情的在职人数统计，因此成功后退企业详情缓存。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { organizationApi } from "../api";
import type {
  AddEmployeeDepartmentPayload,
  AddEmployeeTeamPayload,
  CreateEmployeePayload,
  DisableEmployeePayload,
  EmployeeListParams,
  OnboardEmployeePayload,
  ResignEmployeePayload,
  UpdateEmployeePayload,
} from "../types";
import { organizationKeys } from "./use-organizations";

export const employeeKeys = {
  all: ["employee"] as const,
  me: () => [...employeeKeys.all, "me"] as const,
  lists: (organizationId: number) => [...employeeKeys.all, "list", organizationId] as const,
  list: (organizationId: number, params: EmployeeListParams) =>
    [...employeeKeys.lists(organizationId), params] as const,
  details: (organizationId: number) => [...employeeKeys.all, "detail", organizationId] as const,
  detail: (organizationId: number, employeeId: number) =>
    [...employeeKeys.details(organizationId), employeeId] as const,
  departments: (organizationId: number, employeeId: number) =>
    [...employeeKeys.detail(organizationId, employeeId), "departments"] as const,
  teams: (organizationId: number, employeeId: number) =>
    [...employeeKeys.detail(organizationId, employeeId), "teams"] as const,
};

/** 当前登录用户在当前租户下的员工档案（未绑定时返回 null）。 */
export function useMyEmployee(enabled = true) {
  return useQuery({
    queryKey: employeeKeys.me(),
    queryFn: () => organizationApi.myEmployee(),
    enabled,
    staleTime: 60_000,
    retry: false,
  });
}

/** 员工列表。 */
export function useEmployeeList(organizationId: number, params: EmployeeListParams) {
  return useQuery({
    queryKey: employeeKeys.list(organizationId, params),
    queryFn: () => organizationApi.employees(organizationId, params),
    enabled: Number.isFinite(organizationId) && organizationId > 0,
  });
}

/** 员工详情（含部门与团队归属）。 */
export function useEmployeeDetail(organizationId: number, employeeId: number) {
  return useQuery({
    queryKey: employeeKeys.detail(organizationId, employeeId),
    queryFn: () => organizationApi.employee(organizationId, employeeId),
    enabled:
      Number.isFinite(organizationId) &&
      organizationId > 0 &&
      Number.isFinite(employeeId) &&
      employeeId > 0,
  });
}

function useInvalidateEmployee(organizationId: number, employeeId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({
      queryKey: employeeKeys.detail(organizationId, employeeId),
    });
    void queryClient.invalidateQueries({ queryKey: employeeKeys.lists(organizationId) });
    void queryClient.invalidateQueries({ queryKey: organizationKeys.detail(organizationId) });
  };
}

/** 创建员工档案（初始 PENDING）。 */
export function useCreateEmployee(organizationId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateEmployeePayload) =>
      organizationApi.createEmployee(organizationId, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: employeeKeys.lists(organizationId) });
      void queryClient.invalidateQueries({ queryKey: organizationKeys.detail(organizationId) });
    },
  });
}

/** 修改员工档案。 */
export function useUpdateEmployee(organizationId: number, employeeId: number) {
  const invalidate = useInvalidateEmployee(organizationId, employeeId);
  return useMutation({
    mutationFn: (payload: UpdateEmployeePayload) =>
      organizationApi.updateEmployee(organizationId, employeeId, payload),
    onSuccess: invalidate,
  });
}

/** 办理入职。 */
export function useOnboardEmployee(organizationId: number, employeeId: number) {
  const invalidate = useInvalidateEmployee(organizationId, employeeId);
  return useMutation({
    mutationFn: (payload: OnboardEmployeePayload) =>
      organizationApi.onboardEmployee(organizationId, employeeId, payload),
    onSuccess: invalidate,
  });
}

/** 办理离职（高危）。 */
export function useResignEmployee(organizationId: number, employeeId: number) {
  const invalidate = useInvalidateEmployee(organizationId, employeeId);
  return useMutation({
    mutationFn: (payload: ResignEmployeePayload) =>
      organizationApi.resignEmployee(organizationId, employeeId, payload),
    onSuccess: invalidate,
  });
}

/** 禁用员工。 */
export function useDisableEmployee(organizationId: number, employeeId: number) {
  const invalidate = useInvalidateEmployee(organizationId, employeeId);
  return useMutation({
    mutationFn: (payload: DisableEmployeePayload) =>
      organizationApi.disableEmployee(organizationId, employeeId, payload),
    onSuccess: invalidate,
  });
}

/** 启用员工。 */
export function useEnableEmployee(organizationId: number, employeeId: number) {
  const invalidate = useInvalidateEmployee(organizationId, employeeId);
  return useMutation({
    mutationFn: () => organizationApi.enableEmployee(organizationId, employeeId),
    onSuccess: invalidate,
  });
}

/** 员工部门归属。 */
export function useEmployeeDepartments(organizationId: number, employeeId: number) {
  return useQuery({
    queryKey: employeeKeys.departments(organizationId, employeeId),
    queryFn: () => organizationApi.employeeDepartments(organizationId, employeeId),
    enabled: Number.isFinite(organizationId) && Number.isFinite(employeeId) && employeeId > 0,
  });
}

/** 添加部门归属。 */
export function useAddEmployeeDepartment(organizationId: number, employeeId: number) {
  const invalidate = useInvalidateEmployee(organizationId, employeeId);
  return useMutation({
    mutationFn: (payload: AddEmployeeDepartmentPayload) =>
      organizationApi.addEmployeeDepartment(organizationId, employeeId, payload),
    onSuccess: invalidate,
  });
}

/** 设为主部门。 */
export function useSetPrimaryDepartment(organizationId: number, employeeId: number) {
  const invalidate = useInvalidateEmployee(organizationId, employeeId);
  return useMutation({
    mutationFn: (departmentId: number) =>
      organizationApi.setPrimaryDepartment(organizationId, employeeId, departmentId),
    onSuccess: invalidate,
  });
}

/** 移除部门归属。 */
export function useRemoveEmployeeDepartment(organizationId: number, employeeId: number) {
  const invalidate = useInvalidateEmployee(organizationId, employeeId);
  return useMutation({
    mutationFn: (departmentId: number) =>
      organizationApi.removeEmployeeDepartment(organizationId, employeeId, departmentId),
    onSuccess: invalidate,
  });
}

/** 员工团队归属。 */
export function useEmployeeTeams(organizationId: number, employeeId: number) {
  return useQuery({
    queryKey: employeeKeys.teams(organizationId, employeeId),
    queryFn: () => organizationApi.employeeTeams(organizationId, employeeId),
    enabled: Number.isFinite(organizationId) && Number.isFinite(employeeId) && employeeId > 0,
  });
}

/** 添加团队归属。 */
export function useAddEmployeeTeam(organizationId: number, employeeId: number) {
  const invalidate = useInvalidateEmployee(organizationId, employeeId);
  return useMutation({
    mutationFn: (payload: AddEmployeeTeamPayload) =>
      organizationApi.addEmployeeTeam(organizationId, employeeId, payload),
    onSuccess: invalidate,
  });
}

/** 移除团队归属。 */
export function useRemoveEmployeeTeam(organizationId: number, employeeId: number) {
  const invalidate = useInvalidateEmployee(organizationId, employeeId);
  return useMutation({
    mutationFn: (teamId: number) =>
      organizationApi.removeEmployeeTeam(organizationId, employeeId, teamId),
    onSuccess: invalidate,
  });
}
