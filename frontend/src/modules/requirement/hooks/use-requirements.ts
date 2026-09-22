/**
 * 需求列表相关 TanStack Query 封装（需求池 / 项目内列表 / 创建）。
 *
 * queryKey 集中定义，避免缓存失效不干净。**所有 key 都以 `["requirement", ...]`
 * 开头**（`07-ui-pages.md` §1.1 的约定），因此「失效整个模块的缓存」
 * 只需要 `requirementKeys.all`。
 *
 * ## 为什么把 queryKey 放在这个文件而不是各 hook 里
 *
 * 与 M06 的 `use-projects.ts` 同一理由：流转、评论、附件、自定义字段的写操作
 * 都要失效「列表 + 详情 + 树」三类缓存。若 key 分散在四个文件里，
 * 每个写操作都要 import 四个模块才能拼出正确的 key，**漏一个就是「列表不刷新」**
 * 这类只在特定路径下复现的缺陷。集中定义后，写操作只 import 这一个文件。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { requirementApi } from "../api";
import type {
  CreateRequirementPayload,
  ProjectRequirementListParams,
  RequirementListParams,
} from "../types";

export const requirementKeys = {
  /** 本模块所有缓存的根。写操作一律失效它（宁可多失效，也不要留下不一致的列表）。 */
  all: ["requirement"] as const,

  // 列表
  lists: () => [...requirementKeys.all, "list"] as const,
  /** 需求池列表（跨项目）。 */
  list: (params: RequirementListParams) => [...requirementKeys.lists(), "pool", params] as const,
  /** 项目内需求列表（项目由路径决定，因此项目 id 进 key）。 */
  projectList: (projectId: number, params: ProjectRequirementListParams) =>
    [...requirementKeys.lists(), "project", projectId, params] as const,

  // 详情
  details: () => [...requirementKeys.all, "detail"] as const,
  detail: (requirementId: number) => [...requirementKeys.details(), requirementId] as const,

  // 树
  trees: () => [...requirementKeys.all, "tree"] as const,
  tree: (projectId: number, rootId: number | undefined, maxDepth: number | undefined) =>
    [...requirementKeys.trees(), projectId, rootId ?? null, maxDepth ?? null] as const,

  // 子资源（都以需求 id 为维度）
  comments: (requirementId: number, page: number, pageSize: number) =>
    [...requirementKeys.all, "comment", requirementId, page, pageSize] as const,
  commentRoot: (requirementId: number) =>
    [...requirementKeys.all, "comment", requirementId] as const,
  attachments: (requirementId: number) =>
    [...requirementKeys.all, "attachment", requirementId] as const,
  changeLogs: (requirementId: number, page: number, pageSize: number) =>
    [...requirementKeys.all, "change-log", requirementId, page, pageSize] as const,
  customFields: (requirementId: number) =>
    [...requirementKeys.all, "custom-field", requirementId] as const,
  unfinishedChildren: (requirementId: number) =>
    [...requirementKeys.all, "unfinished-children", requirementId] as const,

  // 模板
  templates: () => [...requirementKeys.all, "template"] as const,
  templateList: (projectId: number | undefined) =>
    [...requirementKeys.templates(), "list", projectId ?? null] as const,
  template: (templateId: number) => [...requirementKeys.templates(), "detail", templateId] as const,

  // 跨模块只读依赖（字典与可见项目），放在本模块下便于统一失效
  priorities: () => [...requirementKeys.all, "priority"] as const,
  visibleProjects: () => [...requirementKeys.all, "visible-project"] as const,
};

/**
 * 需求池列表。
 *
 * 可见范围由后端按数据范围计算，**前端不做过滤**。
 * 返回的是 `{data, degradations}`：本接口在 M06 不可用时会**降级为空列表**
 * 而不是 503，因此 `degradations` 必须被展示，否则「依赖挂了」会伪装成「没有需求」。
 */
export function useRequirementList(params: RequirementListParams) {
  return useQuery({
    queryKey: requirementKeys.list(params),
    queryFn: () => requirementApi.list(params),
  });
}

/**
 * 项目内需求列表。
 *
 * `enabled` 由调用方控制（项目 id 非法时不发请求）——项目 id 来自 URL，
 * `/projects/abc/requirements` 这种链接会让 `Number("abc")` 变成 `NaN`。
 */
export function useProjectRequirementList(
  projectId: number,
  params: ProjectRequirementListParams,
  enabled = true,
) {
  return useQuery({
    queryKey: requirementKeys.projectList(projectId, params),
    queryFn: () => requirementApi.projectRequirements(projectId, params),
    enabled: enabled && Number.isFinite(projectId) && projectId > 0,
  });
}

/**
 * 创建需求。
 *
 * 创建会影响「列表 + 树 + 父需求的 `childCount`」，因此失效整个模块的缓存
 * （`requirementKeys.all`）：只失效列表会让用户在树视图里看不到新节点，
 * 而用户会以为创建失败了。
 */
export function useCreateRequirement() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateRequirementPayload) => requirementApi.create(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: requirementKeys.all });
    },
  });
}

/**
 * 失效「列表 + 详情 + 树 + 未完成子需求」的公共回调。
 *
 * 写操作（流转 / 移动 / 自定义字段）都会同时影响这四类缓存：
 * 列表里的状态与 `updatedAt`、详情里的 `allowedActions`、树里的状态徽标、
 * 以及「未完成子需求」的列表（`complete` 失败后用得上）。
 * 抽成一个函数而不是每个 hook 各写一遍——**漏一个就是「某个视图不刷新」**。
 *
 * @param queryClient React Query 客户端
 * @param requirementId 需求标识
 */
export function invalidateRequirementViews(
  queryClient: ReturnType<typeof useQueryClient>,
  requirementId: number,
): void {
  void queryClient.invalidateQueries({ queryKey: requirementKeys.lists() });
  void queryClient.invalidateQueries({ queryKey: requirementKeys.detail(requirementId) });
  void queryClient.invalidateQueries({ queryKey: requirementKeys.trees() });
  void queryClient.invalidateQueries({
    queryKey: requirementKeys.unfinishedChildren(requirementId),
  });
}
