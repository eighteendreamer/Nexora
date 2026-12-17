/**
 * 企业相关 TanStack Query 封装。集中定义 queryKey，避免缓存失效不干净。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { organizationApi } from "../api";
import type {
  ChangeOrganizationStatusPayload,
  CreateOrganizationPayload,
  OrganizationListParams,
  UpdateOrganizationPayload,
} from "../types";

export const organizationKeys = {
  all: ["organization"] as const,
  lists: () => [...organizationKeys.all, "list"] as const,
  list: (params: OrganizationListParams) => [...organizationKeys.lists(), params] as const,
  details: () => [...organizationKeys.all, "detail"] as const,
  detail: (id: number) => [...organizationKeys.details(), id] as const,
  roleAssignments: (id: number) => [...organizationKeys.all, "role-assignments", id] as const,
};

/** 企业列表。 */
export function useOrganizationList(params: OrganizationListParams) {
  return useQuery({
    queryKey: organizationKeys.list(params),
    queryFn: () => organizationApi.list(params),
  });
}

/** 企业详情。 */
export function useOrganizationRoleAssignments(id: number, enabled = true) {
  return useQuery({
    queryKey: organizationKeys.roleAssignments(id),
    queryFn: () => organizationApi.roleAssignments(id),
    enabled: enabled && Number.isFinite(id) && id > 0,
  });
}

export function useOrganizationDetail(id: number) {
  return useQuery({
    queryKey: organizationKeys.detail(id),
    queryFn: () => organizationApi.detail(id),
    enabled: Number.isFinite(id) && id > 0,
  });
}

/** 创建企业。 */
export function useCreateOrganization() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateOrganizationPayload) => organizationApi.create(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: organizationKeys.lists() });
    },
  });
}

/** 修改企业。 */
export function useUpdateOrganization(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: UpdateOrganizationPayload) => organizationApi.update(id, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: organizationKeys.detail(id) });
      void queryClient.invalidateQueries({ queryKey: organizationKeys.lists() });
    },
  });
}

/** 停用 / 启用企业（高危，payload 必须含 confirmed）。 */
export function useChangeOrganizationStatus(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: {
      action: "disable" | "enable";
      payload: ChangeOrganizationStatusPayload;
    }) =>
      vars.action === "disable"
        ? organizationApi.disable(id, vars.payload)
        : organizationApi.enable(id, vars.payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: organizationKeys.detail(id) });
      void queryClient.invalidateQueries({ queryKey: organizationKeys.lists() });
    },
  });
}
