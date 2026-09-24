/**
 * 任务列表相关 TanStack Query 封装（任务池 / 项目内列表 / 缺陷列表 / 创建）。
 *
 * queryKey 集中定义，避免缓存失效不干净。**所有 key 都以 `["task", ...]`
 * 开头**，因此「失效整个模块的缓存」只需要 `taskKeys.all`。
 *
 * ## 为什么把 queryKey 放在这个文件而不是各 hook 里
 *
 * 与 M06 的 `use-projects.ts`、M07 的 `use-requirements.ts` 同一理由：
 * 流转、评论、附件、关联、工时、自定义字段的写操作都要失效「列表 + 详情 + 树
 * + 看板」四类缓存。若 key 分散在七个文件里，每个写操作都要 import 七个模块
 * 才能拼出正确的 key，**漏一个就是「某个视图不刷新」**这类只在特定路径下
 * 复现的缺陷。集中定义后，写操作只 import 这一个文件。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { taskApi } from "../api";
import type {
  CreateTaskPayload,
  ProjectIssueListParams,
  ProjectTaskListParams,
  TaskBoardParams,
  TaskListParams,
} from "../types";

export const taskKeys = {
  /** 本模块所有缓存的根。写操作一律失效它（宁可多失效，也不要留下不一致的列表）。 */
  all: ["task"] as const,

  // 列表
  lists: () => [...taskKeys.all, "list"] as const,
  /** 任务池列表（跨项目）。 */
  list: (params: TaskListParams) => [...taskKeys.lists(), "pool", params] as const,
  /** 项目内任务列表（项目由路径决定，因此项目 id 进 key）。 */
  projectList: (projectId: number, params: ProjectTaskListParams) =>
    [...taskKeys.lists(), "project", projectId, params] as const,
  /** 项目内缺陷列表。 */
  issueList: (projectId: number, params: ProjectIssueListParams) =>
    [...taskKeys.lists(), "issue", projectId, params] as const,

  // 看板
  boards: () => [...taskKeys.all, "board"] as const,
  board: (projectId: number, params: TaskBoardParams) =>
    [...taskKeys.boards(), projectId, params] as const,

  // 详情
  details: () => [...taskKeys.all, "detail"] as const,
  detail: (taskId: number) => [...taskKeys.details(), taskId] as const,

  // 树
  trees: () => [...taskKeys.all, "tree"] as const,
  tree: (
    projectId: number,
    rootTaskId: number | undefined,
    taskType: string | undefined,
    maxDepth: number | undefined,
  ) =>
    [
      ...taskKeys.trees(),
      projectId,
      rootTaskId ?? null,
      taskType ?? null,
      maxDepth ?? null,
    ] as const,

  // 子资源（都以任务 id 为维度）
  comments: (taskId: number, page: number, pageSize: number) =>
    [...taskKeys.all, "comment", taskId, page, pageSize] as const,
  commentRoot: (taskId: number) => [...taskKeys.all, "comment", taskId] as const,
  attachments: (taskId: number) => [...taskKeys.all, "attachment", taskId] as const,
  requirements: (taskId: number) => [...taskKeys.all, "requirement-link", taskId] as const,
  labels: (taskId: number) => [...taskKeys.all, "label-link", taskId] as const,
  workLogs: (taskId: number, page: number, pageSize: number) =>
    [...taskKeys.all, "work-log", taskId, page, pageSize] as const,
  workLogRoot: (taskId: number) => [...taskKeys.all, "work-log", taskId] as const,
  changeLogs: (taskId: number, page: number, pageSize: number) =>
    [...taskKeys.all, "change-log", taskId, page, pageSize] as const,
  customFields: (taskId: number) => [...taskKeys.all, "custom-field", taskId] as const,

  // 跨模块只读依赖（字典与可见项目），放在本模块下便于统一失效
  priorities: () => [...taskKeys.all, "priority"] as const,
  visibleProjects: () => [...taskKeys.all, "visible-project"] as const,
};

/**
 * 任务池列表。
 *
 * 可见范围由后端按**可见项目集合**计算（M06 的 `ProjectVisibilityFacade`），
 * **前端不做过滤**。返回的是 `{data, degradations}`：本接口在 M06 不可用时
 * 会**降级为空列表**而不是 503，因此 `degradations` 必须被展示，
 * 否则「依赖挂了」会伪装成「没有任务」。
 */
export function useTaskList(params: TaskListParams) {
  return useQuery({
    queryKey: taskKeys.list(params),
    queryFn: () => taskApi.list(params),
  });
}

/**
 * 项目内任务列表。
 *
 * `enabled` 由调用方控制（项目 id 非法时不发请求）——项目 id 来自 URL，
 * `/projects/abc/tasks` 这种链接会让 `Number("abc")` 变成 `NaN`。
 */
export function useProjectTaskList(
  projectId: number,
  params: ProjectTaskListParams,
  enabled = true,
) {
  return useQuery({
    queryKey: taskKeys.projectList(projectId, params),
    queryFn: () => taskApi.projectTasks(projectId, params),
    enabled: enabled && Number.isFinite(projectId) && projectId > 0,
  });
}

/** 项目内缺陷列表（**与项目内任务列表不是同一个接口**，但响应形状逐字相同）。 */
export function useProjectIssueList(
  projectId: number,
  params: ProjectIssueListParams,
  enabled = true,
) {
  return useQuery({
    queryKey: taskKeys.issueList(projectId, params),
    queryFn: () => taskApi.projectIssues(projectId, params),
    enabled: enabled && Number.isFinite(projectId) && projectId > 0,
  });
}

/**
 * 创建任务 / 缺陷。
 *
 * 创建会影响「列表 + 看板 + 树 + 父任务的 `childCount`」，因此失效整个模块的
 * 缓存（`taskKeys.all`）：只失效列表会让用户在树视图里看不到新节点，
 * 而用户会以为创建失败了。
 */
export function useCreateTask() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateTaskPayload) => taskApi.create(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: taskKeys.all });
    },
  });
}

/**
 * 失效「列表 + 看板 + 树」三类缓存（**不含详情**）。
 *
 * 这三类都按任务的状态 / 标题 / 更新时间聚合，任何写操作都可能改变它们，
 * 因此「宁可多失效，也不要留下不一致的列表」。
 *
 * **为什么不含详情**：详情由调用方决定怎么更新（决策 D89）——
 * 状态流转用响应里的 `allowedActions` **原地合并**，不需要一次额外往返；
 * 而其它写操作（更新 / 改类型 / 分配 / 移动 / 关联 / 工时 / 自定义字段）
 * 用 {@link invalidateTaskViewsAndDetail}。
 *
 * @param queryClient React Query 客户端
 */
export function invalidateTaskViews(queryClient: ReturnType<typeof useQueryClient>): void {
  void queryClient.invalidateQueries({ queryKey: taskKeys.lists() });
  void queryClient.invalidateQueries({ queryKey: taskKeys.boards() });
  void queryClient.invalidateQueries({ queryKey: taskKeys.trees() });
}

/**
 * 失效「列表 + 看板 + 树 + 详情」四类缓存。
 *
 * 用于**响应不是完整详情**的写操作：`move` 返回 `TaskMoveResult`、
 * 关联 / 标签返回 `TaskLinkReplaceResult`、评论 / 附件 / 工时 / 自定义字段
 * 返回各自的子资源。这些响应都不足以重建详情，因此必须重新拉一次。
 *
 * 抽成一个函数而不是每个 hook 各写一遍——**漏一个就是「某个视图不刷新」**。
 *
 * @param queryClient React Query 客户端
 * @param taskId      任务标识
 */
export function invalidateTaskViewsAndDetail(
  queryClient: ReturnType<typeof useQueryClient>,
  taskId: number,
): void {
  invalidateTaskViews(queryClient);
  void queryClient.invalidateQueries({ queryKey: taskKeys.detail(taskId) });
}
