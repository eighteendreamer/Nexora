/**
 * 团队相关 TanStack Query 封装。
 *
 * 设计文档的 hooks 清单未单列团队，但团队是企业详情下的独立子资源，
 * 与部门/员工并列，单列一个文件比塞进 use-organizations 更清晰。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { organizationApi } from "../api";
import type { CreateTeamPayload, DisableTeamPayload, UpdateTeamPayload } from "../types";
import { organizationKeys } from "./use-organizations";

export const teamKeys = {
  all: ["team"] as const,
  lists: (organizationId: number) => [...teamKeys.all, "list", organizationId] as const,
  list: (organizationId: number, status?: string) =>
    [...teamKeys.lists(organizationId), status ?? "ALL"] as const,
};

/** 团队列表。 */
export function useTeamList(organizationId: number, status?: string) {
  return useQuery({
    queryKey: teamKeys.list(organizationId, status),
    queryFn: () => organizationApi.teams(organizationId, status),
    enabled: Number.isFinite(organizationId) && organizationId > 0,
  });
}

function useInvalidateTeams(organizationId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: teamKeys.lists(organizationId) });
    void queryClient.invalidateQueries({ queryKey: organizationKeys.detail(organizationId) });
  };
}

/** 创建团队。 */
export function useCreateTeam(organizationId: number) {
  const invalidate = useInvalidateTeams(organizationId);
  return useMutation({
    mutationFn: (payload: CreateTeamPayload) => organizationApi.createTeam(organizationId, payload),
    onSuccess: invalidate,
  });
}

/** 修改团队。 */
export function useUpdateTeam(organizationId: number) {
  const invalidate = useInvalidateTeams(organizationId);
  return useMutation({
    mutationFn: (vars: { teamId: number; payload: UpdateTeamPayload }) =>
      organizationApi.updateTeam(organizationId, vars.teamId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 停用团队。 */
export function useDisableTeam(organizationId: number) {
  const invalidate = useInvalidateTeams(organizationId);
  return useMutation({
    mutationFn: (vars: { teamId: number; payload: DisableTeamPayload }) =>
      organizationApi.disableTeam(organizationId, vars.teamId, vars.payload),
    onSuccess: invalidate,
  });
}
