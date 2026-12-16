/**
 * 租户相关的 TanStack Query 封装。
 *
 * 统一在这里定义 queryKey，避免各处手写字符串导致缓存失效不干净。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { iamApi } from "@/modules/iam/api";

import { tenantApi } from "../api";
import type {
  CreateTenantPayload,
  MemberType,
  Tenant,
  TenantListParams,
  TenantStatusAction,
  UpdateTenantPayload,
} from "../types";

/**
 * 建租户时的**占位所有者**（`OPEN-DECISIONS.md` O-21 的既定做法）。
 *
 * <p>后端的 `ownerUserId` 必填，而真实账号要到租户存在之后才能建出来，
 * 两者互为前提。占位值不是数值，`TenantProvisioningService` 会跳过自动分配并记一条 WARN，
 * 随后由平台级接口建出真实账号 —— 那条路径已有集成测试覆盖。
 */
const PENDING_OWNER = "pending-owner";

/** 「一键开通租户」的入参：租户主体（不含所有者，由本流程建号后补）+ 所有者账号。 */
export interface CreateTenantWithAdminInput {
  tenant: Omit<CreateTenantPayload, "ownerUserId">;
  admin: {
    username: string;
    password: string;
    /** 留空时用登录名代替。 */
    displayName: string;
  };
}

/**
 * 「一键开通租户」的结果。
 *
 * <p>`tenant-only` 表示**租户建成、账号没建成**：这是要显式交给界面的中间态，
 * 不能折叠成一句报错（见 {@link useCreateTenantWithAdmin} 的说明）。
 */
export type CreateTenantWithAdminResult =
  | {
      status: "created";
      tenant: Tenant;
      username: string;
      /** 成员表是否同步成功；失败只影响「最后一个所有者」保护，不影响登录。 */
      memberSynced: boolean;
    }
  | { status: "tenant-only"; tenant: Tenant; error: unknown };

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
  current: (tenantId: number | null) => [...tenantKeys.all, "current", tenantId] as const,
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

/** 当前业务租户；租户 ID 用来为登录后的名称查询隔离缓存。 */
export function useCurrentTenant(tenantId: number | null) {
  return useQuery({
    queryKey: tenantKeys.current(tenantId),
    queryFn: () => tenantApi.current(),
    enabled: tenantId != null && tenantId > 0,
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

/**
 * 创建租户时**同时开通所有者账号**。
 *
 * <h2>⚠️ 为什么是「两步编排」而不是一个新接口</h2>
 * 后端已有完整链路（`OPEN-DECISIONS.md` O-21）：
 * ① `POST /tenants` 建租户；② `POST /iam/platform/tenants/{id}/users` 在该租户内建号并授角色。
 * 但两步互为前提 —— 建号要租户先存在，建租户又要求 `ownerUserId`（`@NotBlank`）。
 * O-21 既定的解法就是**先用一个非数值占位值建租户**（`TenantProvisioningService` 会跳过
 * 自动分配并记一条 WARN），随后由平台级接口建出真实账号并授予 `TENANT_OWNER`。
 * 这里复用的正是那条**已被集成测试覆盖**的路径，不新增后端契约。
 *
 * <h2>⚠️ 为什么失败不抛异常，而是返回 `tenant-only`</h2>
 * 第二步失败时**租户已经建好了**。抛异常会让调用方只拿到一句报错，
 * 丢掉「租户 ID 是多少」，用户既不知道去哪补账号，也可能重复点一次建出第二个租户。
 * 因此把中间态作为**返回值**交出去，由界面告诉用户「租户 #N 已建成，账号没建成」。
 */
export function useCreateTenantWithAdmin() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({
      tenant,
      admin,
    }: CreateTenantWithAdminInput): Promise<CreateTenantWithAdminResult> => {
      const created = await tenantApi.create({ ...tenant, ownerUserId: PENDING_OWNER });

      try {
        const user = await iamApi.provisionTenantUser(created.id, {
          username: admin.username.trim(),
          displayName: admin.displayName.trim() || admin.username.trim(),
          password: admin.password,
          roleCodes: ["TENANT_OWNER"],
          confirmed: true,
        });

        // 成员表与 IAM 账号是两套记录（M01 的 ownerCount 保护读的是前者），
        // 同步失败不影响登录，但会让「最后一个所有者」保护看不见这个人，故单独回报。
        let memberSynced = true;
        try {
          await tenantApi.addMember(created.id, String(user.id), "OWNER");
        } catch {
          memberSynced = false;
        }

        return { status: "created", tenant: created, username: user.username, memberSynced };
      } catch (error) {
        return { status: "tenant-only", tenant: created, error };
      }
    },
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
