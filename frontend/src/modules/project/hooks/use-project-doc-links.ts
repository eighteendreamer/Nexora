/**
 * 文档链接相关 TanStack Query 封装。
 *
 * **只存链接，不存文档内容**（决策 D6）：M06 不抓取 URL 内容，因此没有出网请求，
 * 也就没有 SSRF 面。协议限 `http` / `https` 由领域值对象与库层约束双重保证。
 *
 * 读写复用 `project:view` / `project:update`，**没有**独立的
 * `project:doc-link:manage` 权限点（文档链接是项目的附属元数据，与「改项目描述」同级）。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { projectApi } from "../api";
import type { SaveDocLinkPayload } from "../types";

import { projectKeys } from "./use-projects";

export const docLinkKeys = {
  all: ["project", "doc-link"] as const,
  lists: (projectId: number) => [...docLinkKeys.all, "list", projectId] as const,
  list: (projectId: number) => [...docLinkKeys.lists(projectId)] as const,
};

/** 文档链接列表。 */
export function useDocLinkList(projectId: number) {
  return useQuery({
    queryKey: docLinkKeys.list(projectId),
    queryFn: () => projectApi.docLinks(projectId),
    enabled: Number.isFinite(projectId) && projectId > 0,
  });
}

function useInvalidateDocLinks(projectId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: docLinkKeys.lists(projectId) });
    // 详情里也带一份 docLinks（概览页直接用它），因此一并失效
    void queryClient.invalidateQueries({ queryKey: projectKeys.all });
  };
}

/** 新建文档链接。 */
export function useCreateDocLink(projectId: number) {
  const invalidate = useInvalidateDocLinks(projectId);
  return useMutation({
    mutationFn: (payload: SaveDocLinkPayload) => projectApi.createDocLink(projectId, payload),
    onSuccess: invalidate,
  });
}

/** 修改文档链接。 */
export function useUpdateDocLink(projectId: number) {
  const invalidate = useInvalidateDocLinks(projectId);
  return useMutation({
    mutationFn: (vars: { linkId: number; payload: SaveDocLinkPayload }) =>
      projectApi.updateDocLink(projectId, vars.linkId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 删除文档链接（需二次确认）。 */
export function useDeleteDocLink(projectId: number) {
  const invalidate = useInvalidateDocLinks(projectId);
  return useMutation({
    mutationFn: (linkId: number) => projectApi.deleteDocLink(projectId, linkId),
    onSuccess: invalidate,
  });
}
