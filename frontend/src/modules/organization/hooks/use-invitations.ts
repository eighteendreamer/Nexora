/**
 * 邀请相关 TanStack Query 封装。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { organizationApi } from "../api";
import type { SendInvitationPayload } from "../types";

export const invitationKeys = {
  all: ["invitation"] as const,
  lists: (organizationId: number) => [...invitationKeys.all, "list", organizationId] as const,
  list: (organizationId: number, status?: string) =>
    [...invitationKeys.lists(organizationId), status ?? "ALL"] as const,
};

/** 邀请列表（不含令牌）。 */
export function useInvitationList(organizationId: number, status?: string) {
  return useQuery({
    queryKey: invitationKeys.list(organizationId, status),
    queryFn: () => organizationApi.invitations(organizationId, status),
    enabled: Number.isFinite(organizationId) && organizationId > 0,
  });
}

/** 发出邀请。成功后失效列表；响应中的 token 由调用方一次性展示。 */
export function useSendInvitation(organizationId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SendInvitationPayload) =>
      organizationApi.sendInvitation(organizationId, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: invitationKeys.lists(organizationId) });
    },
  });
}

/** 撤销邀请。 */
export function useRevokeInvitation(organizationId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (invitationId: number) =>
      organizationApi.revokeInvitation(organizationId, invitationId),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: invitationKeys.lists(organizationId) });
    },
  });
}

/**
 * 接受邀请。
 *
 * 接受邀请时用户尚未归属企业，不接受 organizationId，由令牌确定企业（D28）。
 *
 * ⚠️ **没有参数**（O-57，2026-10-24）：绑定的账号由后端从会话推导 ——
 * 原先由调用方传 `userId` 等于自报身份（可把员工绑到任意账号）。
 */
export function useAcceptInvitation(token: string) {
  return useMutation({
    mutationFn: () => organizationApi.acceptInvitation(token),
  });
}
