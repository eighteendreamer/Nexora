/**
 * 用户相关 TanStack Query 封装。queryKey 集中定义，避免缓存失效不干净。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { iamApi } from "../api";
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
  lists: () => [...userKeys.all, "list"] as const,
  list: (params: UserListParams) => [...userKeys.lists(), params] as const,
  details: () => [...userKeys.all, "detail"] as const,
  detail: (userId: number) => [...userKeys.details(), userId] as const,
  roles: (userId: number) => [...userKeys.detail(userId), "roles"] as const,
};

/** 用户列表。 */
export function useUserList(params: UserListParams) {
  return useQuery({
    queryKey: userKeys.list(params),
    queryFn: () => iamApi.users(params),
  });
}

/** 用户详情。 */
export function useUser(userId: number) {
  return useQuery({
    queryKey: userKeys.detail(userId),
    queryFn: () => iamApi.user(userId),
    enabled: Number.isFinite(userId) && userId > 0,
  });
}

/** 创建用户。 */
export function useCreateUser() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateUserPayload) => iamApi.createUser(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: userKeys.lists() });
    },
  });
}

/** 以用户为单位失效缓存（详情 + 列表）。 */
function useInvalidateUser(userId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: userKeys.detail(userId) });
    void queryClient.invalidateQueries({ queryKey: userKeys.lists() });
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
  return useQuery({
    queryKey: userKeys.roles(userId),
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
