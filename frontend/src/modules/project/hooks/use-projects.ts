/**
 * 项目主体相关 TanStack Query 封装（列表 / 我的项目 / 创建 / 更新 / 转移负责人 / 归档）。
 *
 * queryKey 集中定义，避免缓存失效不干净。
 *
 * **归档与恢复都让整个项目缓存失效**（`projectKeys.all`）：归档会改变
 * 所有页面的写操作可用性（横幅、按钮禁用），只失效列表会让用户在详情页
 * 对着一个「看起来还能编辑」的项目继续操作。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { projectApi } from "../api";
import type {
  CreateProjectPayload,
  ProjectListParams,
  TransferLeadPayload,
  UpdateProjectPayload,
} from "../types";

export const projectKeys = {
  all: ["project"] as const,
  lists: () => [...projectKeys.all, "list"] as const,
  list: (params: ProjectListParams) => [...projectKeys.lists(), params] as const,
  my: () => [...projectKeys.all, "my"] as const,
  details: () => [...projectKeys.all, "detail"] as const,
  detail: (projectId: number, includeInactive: boolean) =>
    [...projectKeys.details(), projectId, includeInactive] as const,
  statistics: (projectId: number) => [...projectKeys.all, "statistics", projectId] as const,
};

/**
 * 项目列表。
 *
 * 可见范围由后端按数据范围计算，**前端不做过滤**。
 * `params.status` 必须显式给出：不传时后端只返回 `ACTIVE`。
 */
export function useProjectList(params: ProjectListParams) {
  return useQuery({
    queryKey: projectKeys.list(params),
    queryFn: () => projectApi.list(params),
  });
}

/**
 * 「我的项目」。
 *
 * 与 {@link useProjectList} **不是同一个接口**（契约 §3.5），返回数组而不是分页，
 * 且不受数据范围收窄。`enabled` 由调用方按 `?scope=my` 控制，
 * 避免「全部项目」视图下白跑一次请求。
 */
export function useMyProjects(enabled: boolean) {
  return useQuery({
    queryKey: projectKeys.my(),
    queryFn: () => projectApi.myProjects(),
    enabled,
  });
}

function useInvalidateProjects() {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: projectKeys.all });
  };
}

/** 创建项目；创建者与指定负责人自动成为 `OWNER` 成员。 */
export function useCreateProject() {
  const invalidate = useInvalidateProjects();
  return useMutation({
    mutationFn: (payload: CreateProjectPayload) => projectApi.create(payload),
    onSuccess: invalidate,
  });
}

/**
 * 更新项目（局部更新，`version` 必填做乐观锁）。
 *
 * **不传 `code`**：编码不可修改，后端收到非空 `code` 直接返回 `PROJECT_CODE_INVALID`。
 */
export function useUpdateProject() {
  const invalidate = useInvalidateProjects();
  return useMutation({
    mutationFn: (vars: { projectId: number; payload: UpdateProjectPayload }) =>
      projectApi.update(vars.projectId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 转移负责人（高危，`confirmed` 必填）。 */
export function useTransferLead() {
  const invalidate = useInvalidateProjects();
  return useMutation({
    mutationFn: (vars: { projectId: number; payload: TransferLeadPayload }) =>
      projectApi.transferLead(vars.projectId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 归档项目（高危，需二次确认）。归档后写操作一律 409，读操作正常。 */
export function useArchiveProject() {
  const invalidate = useInvalidateProjects();
  return useMutation({
    mutationFn: (projectId: number) => projectApi.archive(projectId, true),
    onSuccess: invalidate,
  });
}

/** 恢复归档（不需要二次确认）。 */
export function useUnarchiveProject() {
  const invalidate = useInvalidateProjects();
  return useMutation({
    mutationFn: (projectId: number) => projectApi.unarchive(projectId),
    onSuccess: invalidate,
  });
}
