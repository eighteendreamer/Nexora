/**
 * 岗位相关 TanStack Query 封装。
 *
 * 与团队同理，单列一个文件。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { organizationApi } from "../api";
import type {
  CreatePositionPayload,
  DisablePositionPayload,
  UpdatePositionPayload,
} from "../types";
import { organizationKeys } from "./use-organizations";

export const positionKeys = {
  all: ["position"] as const,
  lists: (organizationId: number) => [...positionKeys.all, "list", organizationId] as const,
  list: (organizationId: number, status?: string) =>
    [...positionKeys.lists(organizationId), status ?? "ALL"] as const,
};

/** 岗位列表。 */
export function usePositionList(organizationId: number, status?: string) {
  return useQuery({
    queryKey: positionKeys.list(organizationId, status),
    queryFn: () => organizationApi.positions(organizationId, status),
    enabled: Number.isFinite(organizationId) && organizationId > 0,
  });
}

function useInvalidatePositions(organizationId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: positionKeys.lists(organizationId) });
    void queryClient.invalidateQueries({ queryKey: organizationKeys.detail(organizationId) });
  };
}

/** 创建岗位。 */
export function useCreatePosition(organizationId: number) {
  const invalidate = useInvalidatePositions(organizationId);
  return useMutation({
    mutationFn: (payload: CreatePositionPayload) =>
      organizationApi.createPosition(organizationId, payload),
    onSuccess: invalidate,
  });
}

/** 修改岗位。 */
export function useUpdatePosition(organizationId: number) {
  const invalidate = useInvalidatePositions(organizationId);
  return useMutation({
    mutationFn: (vars: { positionId: number; payload: UpdatePositionPayload }) =>
      organizationApi.updatePosition(organizationId, vars.positionId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 停用岗位。 */
export function useDisablePosition(organizationId: number) {
  const invalidate = useInvalidatePositions(organizationId);
  return useMutation({
    mutationFn: (vars: { positionId: number; payload: DisablePositionPayload }) =>
      organizationApi.disablePosition(organizationId, vars.positionId, vars.payload),
    onSuccess: invalidate,
  });
}
