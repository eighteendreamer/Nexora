/**
 * 用户相关 TanStack Query 封装。queryKey 集中定义，避免缓存失效不干净。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { iamApi } from "../api";
import { useAuthStore } from "../auth/auth-store";
import { roleKeys } from "./use-roles";
import type {
  AssignRolePayload,
  CreateUserPayload,
  DisableUserPayload,
  ResetPasswordPayload,
  UpdateUserPayload,
  UserListParams,
} from "../types";

export const userKeys = {
  all: ["iam", "user"] as const,
  lists: (tenantId: number | null) => [...userKeys.all, "list", tenantId] as const,
  detail: (tenantId: number | null, userId: number) =>
    [...userKeys.all, "detail", tenantId, userId] as const,
};

/** 用户列表。 */
export function useUserList(params: UserListParams) {
  const tenantId = useAuthStore((state) => state.tenantId);
  return useQuery({
    queryKey: [...userKeys.lists(tenantId), params],
    queryFn: () => iamApi.users(params),
  });
}

/** 用户详情。 */
export function useUser(userId: number) {
  const tenantId = useAuthStore((state) => state.tenantId);
  return useQuery({
    queryKey: userKeys.detail(tenantId, userId),
    queryFn: () => iamApi.user(userId),
    enabled: Number.isFinite(userId) && userId > 0,
  });
}

/** 创建用户。 */
export function useCreateUser() {
  const invalidate = useInvalidateUser();
  return useMutation({
    mutationFn: (payload: CreateUserPayload) => iamApi.createUser(payload),
    onSuccess: invalidate,
  });
}

/** 以用户为单位失效缓存（详情 + 列表）。 */
function useInvalidateUser(userId?: number) {
  const queryClient = useQueryClient();
  const tenantId = useAuthStore((state) => state.tenantId);
  const operatorId = useAuthStore((state) => state.user?.id);
  return () => {
    if (userId !== undefined) {
      void queryClient.invalidateQueries({ queryKey: userKeys.detail(tenantId, userId) });
      if (userId === operatorId) {
        void queryClient.invalidateQueries({ queryKey: roleKeys.grantable(tenantId) });
      }
    }
    void queryClient.invalidateQueries({ queryKey: userKeys.lists(tenantId) });
  };
}

/** 修改用户。 */
export function useUpdateUser(userId: number) {
  const invalidate = useInvalidateUser(userId);
  return useMutation({
    mutationFn: (payload: UpdateUserPayload) => iamApi.updateUser(userId, payload),
    onSuccess: invalidate,
  });
}

/** 禁用用户（高危，payload 必须含 confirmed）。 */
export function useDisableUser(userId: number) {
  const invalidate = useInvalidateUser(userId);
  return useMutation({
    mutationFn: (payload: DisableUserPayload) => iamApi.disableUser(userId, payload),
    onSuccess: invalidate,
  });
}

/** 启用用户。 */
export function useEnableUser(userId: number) {
  const invalidate = useInvalidateUser(userId);
  return useMutation({
    mutationFn: () => iamApi.enableUser(userId),
    onSuccess: invalidate,
  });
}

/** 解锁用户。 */
export function useUnlockUser(userId: number) {
  const invalidate = useInvalidateUser(userId);
  return useMutation({
    mutationFn: () => iamApi.unlockUser(userId),
    onSuccess: invalidate,
  });
}

/** 重置他人密码（高危）。 */
export function useResetPassword(userId: number) {
  const invalidate = useInvalidateUser(userId);
  return useMutation({
    mutationFn: (payload: ResetPasswordPayload) => iamApi.resetPassword(userId, payload),
    onSuccess: invalidate,
  });
}

/** 用户的角色分配。 */
export function useUserRoles(userId: number) {
  const tenantId = useAuthStore((state) => state.tenantId);
  return useQuery({
    queryKey: [...userKeys.detail(tenantId, userId), "roles"],
    queryFn: () => iamApi.userRoles(userId),
    enabled: Number.isFinite(userId) && userId > 0,
  });
}

/** 授予角色（含数据范围）。 */
export function useAssignRole(userId: number) {
  const invalidate = useInvalidateUser(userId);
  return useMutation({
    mutationFn: (payload: AssignRolePayload) => iamApi.assignRole(userId, payload),
    onSuccess: invalidate,
  });
}

/** 撤销角色分配。 */
export function useRevokeRole(userId: number) {
  const invalidate = useInvalidateUser(userId);
  return useMutation({
    mutationFn: (assignmentId: number) => iamApi.revokeRole(userId, assignmentId),
    onSuccess: invalidate,
  });
}
