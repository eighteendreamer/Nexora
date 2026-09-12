/**
 * 租户相关的 TanStack Query 封装。
 *
 * 统一在这里定义 queryKey，避免各处手写字符串导致缓存失效不干净。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { tenantApi } from "../api";
import type {
  CreateTenantPayload,
  MemberType,
  TenantListParams,
  TenantStatusAction,
  UpdateTenantPayload,
} from "../types";

/** 集中管理 queryKey，防止散落的字符串拼写不一致。 */
export const tenantKeys = {
  all: ["tenant"] as const,
  lists: () => [...tenantKeys.all, "list"] as const,
  list: (params: TenantListParams) => [...tenantKeys.lists(), params] as const,
  details: () => [...tenantKeys.all, "detail"] as const,
  detail: (id: number) => [...tenantKeys.details(), id] as const,
  settings: (id: number) => [...tenantKeys.all, "settings", id] as const,
  features: (id: number) => [...tenantKeys.all, "features", id] as const,
  members: (id: number) => [...tenantKeys.all, "members", id] as const,
  mine: () => [...tenantKeys.all, "mine"] as const,
  current: () => [...tenantKeys.all, "current"] as const,
};

/** 租户列表。 */
export function useTenantList(params: TenantListParams) {
  return useQuery({
    queryKey: tenantKeys.list(params),
    queryFn: () => tenantApi.list(params),
  });
}

/** 租户详情。 */
export function useTenantDetail(id: number) {
  return useQuery({
    queryKey: tenantKeys.detail(id),
    queryFn: () => tenantApi.detail(id),
    enabled: Number.isFinite(id) && id > 0,
  });
}

/** 租户配置。 */
export function useTenantSettings(id: number) {
  return useQuery({
    queryKey: tenantKeys.settings(id),
    queryFn: () => tenantApi.listSettings(id),
    enabled: Number.isFinite(id) && id > 0,
  });
}

/** 租户功能开关。 */
export function useTenantFeatures(id: number) {
  return useQuery({
    queryKey: tenantKeys.features(id),
    queryFn: () => tenantApi.listFeatures(id),
    enabled: Number.isFinite(id) && id > 0,
  });
}

/** 租户成员。 */
export function useTenantMembers(id: number) {
  return useQuery({
    queryKey: tenantKeys.members(id),
    queryFn: () => tenantApi.listMembers(id),
    enabled: Number.isFinite(id) && id > 0,
  });
}

/** 我可访问的租户（切换器）。 */
export function useMyTenants() {
  return useQuery({
    queryKey: tenantKeys.mine(),
    queryFn: () => tenantApi.mine(),
    staleTime: 5 * 60 * 1000,
  });
}

/** 创建租户。 */
export function useCreateTenant() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateTenantPayload) => tenantApi.create(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: tenantKeys.lists() });
    },
  });
}

/** 修改租户。 */
export function useUpdateTenant(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: UpdateTenantPayload) => tenantApi.update(id, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: tenantKeys.detail(id) });
      void queryClient.invalidateQueries({ queryKey: tenantKeys.lists() });
    },
  });
}

/** 变更租户状态。 */
export function useChangeTenantStatus(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { action: TenantStatusAction; reason: string; confirmed: boolean }) =>
      tenantApi.changeStatus(id, vars.action, vars.reason, vars.confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: tenantKeys.detail(id) });
      void queryClient.invalidateQueries({ queryKey: tenantKeys.lists() });
      void queryClient.invalidateQueries({ queryKey: tenantKeys.mine() });
    },
  });
}

/** 写入配置覆盖。 */
export function usePutSetting(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { key: string; value: string; valueType: string }) =>
      tenantApi.putSetting(id, vars.key, vars.value, vars.valueType),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: tenantKeys.settings(id) });
      void queryClient.invalidateQueries({ queryKey: tenantKeys.detail(id) });
    },
  });
}

/** 删除配置覆盖。 */
export function useDeleteSetting(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (key: string) => tenantApi.deleteSetting(id, key),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: tenantKeys.settings(id) });
      void queryClient.invalidateQueries({ queryKey: tenantKeys.detail(id) });
    },
  });
}

/** 写入开关覆盖。 */
export function usePutFeature(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { featureKey: string; enabled: boolean; config?: string | null }) =>
      tenantApi.putFeature(id, vars.featureKey, vars.enabled, vars.config),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: tenantKeys.features(id) });
      void queryClient.invalidateQueries({ queryKey: tenantKeys.detail(id) });
    },
  });
}

/** 添加成员。 */
export function useAddMember(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { userId: string; memberType: MemberType }) =>
      tenantApi.addMember(id, vars.userId, vars.memberType),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: tenantKeys.members(id) });
      void queryClient.invalidateQueries({ queryKey: tenantKeys.detail(id) });
    },
  });
}

/** 修改成员类型。 */
export function useUpdateMember(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { userId: string; memberType: MemberType }) =>
      tenantApi.updateMember(id, vars.userId, vars.memberType),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: tenantKeys.members(id) });
    },
  });
}

/** 移除成员。 */
export function useRemoveMember(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { userId: string; reason: string }) =>
      tenantApi.removeMember(id, vars.userId, vars.reason),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: tenantKeys.members(id) });
      void queryClient.invalidateQueries({ queryKey: tenantKeys.detail(id) });
    },
  });
}

/** 切换租户。成功后全局失效——切换租户后所有数据都应重新拉取。 */
export function useSwitchTenant() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (tenantId: number) => tenantApi.switchTo(tenantId),
    onSuccess: () => {
      void queryClient.invalidateQueries();
    },
  });
}
