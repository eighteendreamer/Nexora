/**
 * 项目成员相关 TanStack Query 封装。
 *
 * 三个写操作的缓存失效策略不同，理由如下：
 *
 * | 操作 | 失效范围 | 为什么 |
 * |---|---|---|
 * | 添加 / 移除成员 | 成员列表 + 项目详情 | 详情的 `members` 与 `memberCount` 都会变 |
 * | 变更角色 | 成员列表 + 项目详情 | 详情的成员角色会变（可能影响「最后一个负责人」判定） |
 *
 * 三者都让**项目列表**失效：列表页显示成员数，且「我参与的项目」可能因此增减。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { projectApi } from "../api";
import type { AddMembersPayload, ChangeMemberRolePayload, MemberListParams } from "../types";

import { projectKeys } from "./use-projects";

export const memberKeys = {
  all: ["project", "member"] as const,
  lists: (projectId: number) => [...memberKeys.all, "list", projectId] as const,
  list: (projectId: number, params: MemberListParams) =>
    [...memberKeys.lists(projectId), params] as const,
};

/**
 * 成员列表。
 *
 * `keyword` 由服务端解析姓名后在内存里过滤（决策 D60），因此它**不能**与其他
 * 条件一起走数据库分页——成员上限 500 是这条实现的护栏。
 */
export function useMemberList(projectId: number, params: MemberListParams) {
  return useQuery({
    queryKey: memberKeys.list(projectId, params),
    queryFn: () => projectApi.members(projectId, params),
    enabled: Number.isFinite(projectId) && projectId > 0,
  });
}

function useInvalidateMembers(projectId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: memberKeys.lists(projectId) });
    void queryClient.invalidateQueries({ queryKey: projectKeys.all });
  };
}

/**
 * 批量添加成员。
 *
 * **整批成功或整批失败**（决策 D63）：后端遇到第一个非法员工就抛 400，
 * **不给逐条明细**。因此界面上的错误提示必须说清「整批未生效，请逐个确认成员有效性」
 * ——否则用户会以为「前面几个加进去了」。
 */
export function useAddMembers(projectId: number) {
  const invalidate = useInvalidateMembers(projectId);
  return useMutation({
    mutationFn: (payload: AddMembersPayload) => projectApi.addMembers(projectId, payload),
    onSuccess: invalidate,
  });
}

/** 变更成员项目角色（高危审计）。已离职成员不参与角色变更。 */
export function useChangeMemberRole(projectId: number) {
  const invalidate = useInvalidateMembers(projectId);
  return useMutation({
    mutationFn: (vars: { memberId: number; payload: ChangeMemberRolePayload }) =>
      projectApi.changeMemberRole(projectId, vars.memberId, vars.payload),
    onSuccess: invalidate,
  });
}

/**
 * 移除成员（高危，需二次确认）。
 *
 * 语义是「置为已离职」而不是删行，**不做任何跨模块副作用**
 * （不动他在任务 / 缺陷里已指派的工作，那是 M08 的提示职责）。
 */
export function useRemoveMember(projectId: number) {
  const invalidate = useInvalidateMembers(projectId);
  return useMutation({
    mutationFn: (memberId: number) => projectApi.removeMember(projectId, memberId, true),
    onSuccess: invalidate,
  });
}
