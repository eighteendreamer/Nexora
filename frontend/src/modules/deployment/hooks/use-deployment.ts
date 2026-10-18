/**
 * Nexora_Deployment 的查询与写操作 hook。
 *
 * ## ⚠️ 写操作**不失效全模块**
 *
 * 每个 mutation 精确失效它影响的那组 key —— 一次「保存环境」不该把发布列表也重拉。
 *
 * ## ⚠️⚠️ 发布详情的轮询是「状态驱动」的
 *
 * `RUNNING` 时才 5 秒刷一次（`DEPLOY_RELEASE_REFETCH_MS`）；终态立刻停 ——
 * 用 `refetchInterval` 的**函数形式**（读最新数据判断），而不是把值传死在配置里
 * （传死值会让「变终态后仍然每 5 秒打一次接口」，直到用户离开页面）。
 *
 * ## ⚠️ 部署历史与详情**分开轮询**
 *
 * 详情（状态）与历史（阶段）是两个端点：状态变化时历史通常也变了，
 * 但把两者合成一个查询会让「历史很长」拖慢状态刷新。两者用同一节奏即可。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { deploymentApi, type PageQuery, type ReleaseFilters } from "../api";
import { DEPLOY_RELEASE_REFETCH_MS, isActiveStatus } from "../lib/deploy-display";
import { deployKeys } from "../lib/deploy-keys";
import type {
  CreateReleasePayload,
  Release,
  SaveEnvironmentPayload,
  SaveTargetPayload,
} from "../types";

/** 列表页的统一页大小。 */
export const DEPLOY_PAGE_SIZE = 20;

/** 下拉的取数页大小（⚠️ 环境 / 目标数量级小 —— 取大页一页够）。 */
export const DEPLOY_LOOKUP_PAGE_SIZE = 200;

/** 把页码转成查询参数。 */
function pageQuery(page: number): PageQuery {
  return { page, pageSize: DEPLOY_PAGE_SIZE };
}

/** 限额（端点 18 —— 几乎不变）。 */
export function useDeployLimits() {
  return useQuery({
    queryKey: deployKeys.limits(),
    queryFn: () => deploymentApi.limits(),
    staleTime: 30 * 60_000,
  });
}

// ── 环境 ──────────────────────────────────────────────────────

/** 环境列表（**不分页**）。 */
export function useEnvironments() {
  return useQuery({
    queryKey: deployKeys.environments(),
    queryFn: () => deploymentApi.environments(),
    staleTime: 30_000,
  });
}

/** 新建环境（⚠️ 高危）。 */
export function useCreateEnvironment() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SaveEnvironmentPayload) => deploymentApi.createEnvironment(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: deployKeys.environments() });
    },
  });
}

/** 修改环境（⚠️ 高危：可关掉审批）。 */
export function useUpdateEnvironment() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: SaveEnvironmentPayload }) =>
      deploymentApi.updateEnvironment(id, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: deployKeys.environments() });
      // ⚠️ 目标的 `environmentName` 与「受保护环境缺备份」的提示都依赖环境数据
      void queryClient.invalidateQueries({ queryKey: [...deployKeys.all, "targets"] });
    },
  });
}

// ── 部署目标 ──────────────────────────────────────────────────

/** 目标列表（含降级信息 —— 服务器名可能为空）。 */
export function useTargets(environmentId: number | null, page: number) {
  return useQuery({
    queryKey: deployKeys.targets(environmentId, page, DEPLOY_PAGE_SIZE),
    queryFn: () => deploymentApi.targets(pageQuery(page), environmentId),
    staleTime: 15_000,
  });
}

/** 目标详情。 */
export function useTarget(id: number | null) {
  return useQuery({
    queryKey: deployKeys.target(id ?? -1),
    queryFn: () => deploymentApi.target(id as number),
    enabled: id !== null,
    staleTime: 15_000,
  });
}

/** 新建目标（⚠️ 高危）。 */
export function useCreateTarget() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SaveTargetPayload) => deploymentApi.createTarget(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...deployKeys.all, "targets"] });
      // 目标数变了 → 环境列表的 targetCount 也变了
      void queryClient.invalidateQueries({ queryKey: deployKeys.environments() });
    },
  });
}

/** 修改目标（⚠️ 高危）。 */
export function useUpdateTarget() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: SaveTargetPayload }) =>
      deploymentApi.updateTarget(id, payload),
    onSuccess: (target) => {
      void queryClient.invalidateQueries({ queryKey: [...deployKeys.all, "targets"] });
      void queryClient.invalidateQueries({ queryKey: deployKeys.target(target.id) });
    },
  });
}

/** 软删目标（⚠️ 高危；发布历史保留）。 */
export function useDeleteTarget() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, confirmed }: { id: number; version: number; confirmed: boolean }) =>
      deploymentApi.deleteTarget(id, version, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...deployKeys.all, "targets"] });
      void queryClient.invalidateQueries({ queryKey: deployKeys.environments() });
    },
  });
}

// ── 发布 ──────────────────────────────────────────────────────

/**
 * 发布列表。
 *
 * @param filters         筛选（三个都是**服务端**参数）
 * @param page            页码
 * @param refetchInterval 自动刷新策略：
 *                        - 数字 = 固定间隔；
 *                        - `false` = 不刷新；
 *                        - **函数 = 按当前数据决定**（`07` §4.5：列表里有活跃发布
 *                          才 5s 刷，全部终态就停）。
 *                        ⚠️ 用函数形式而不是「页面算好再传」：后者会形成
 *                        「data → interval → 请求」的循环依赖，且首帧必然算错。
 */
export function useReleases(
  filters: ReleaseFilters,
  page: number,
  refetchInterval: number | false | ((rows: Release[]) => number | false) = false,
) {
  return useQuery({
    queryKey: deployKeys.releases(
      {
        environmentId: filters.environmentId ?? null,
        targetId: filters.targetId ?? null,
        status: filters.status ?? null,
      },
      page,
      DEPLOY_PAGE_SIZE,
    ),
    queryFn: () => deploymentApi.releases(filters, pageQuery(page)),
    staleTime: 5_000,
    refetchInterval: (query) => {
      if (typeof refetchInterval === "function") {
        return refetchInterval(query.state.data?.records ?? []);
      }
      return refetchInterval;
    },
  });
}

/** 发布详情（`RUNNING` 时 5 秒轮询，终态立刻停）。 */
export function useRelease(id: number | null) {
  return useQuery({
    queryKey: deployKeys.release(id ?? -1),
    queryFn: () => deploymentApi.release(id as number),
    enabled: id !== null,
    staleTime: 2_000,
    refetchInterval: (query) => {
      const data = query.state.data as Release | undefined;
      if (data === undefined) {
        return false;
      }
      return data.status === "RUNNING" ? DEPLOY_RELEASE_REFETCH_MS : false;
    },
  });
}

/** 部署历史（与详情同节奏 —— `RUNNING` 时 5 秒）。 */
export function useSteps(id: number | null, active: boolean) {
  return useQuery({
    queryKey: deployKeys.steps(id ?? -1),
    queryFn: () => deploymentApi.steps(id as number),
    enabled: id !== null,
    staleTime: 2_000,
    refetchInterval: active ? DEPLOY_RELEASE_REFETCH_MS : false,
  });
}

/** 发起发布（⚠️ 高危）。 */
export function useCreateRelease() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateReleasePayload) => deploymentApi.createRelease(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...deployKeys.all, "releases"] });
    },
  });
}

/** 审批通过（⚠️ 高危；自批 409）。 */
export function useApproveRelease() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, confirmed }: { id: number; confirmed: boolean }) =>
      deploymentApi.approve(id, confirmed),
    onSuccess: (release) => {
      void queryClient.invalidateQueries({ queryKey: deployKeys.release(release.id) });
      void queryClient.invalidateQueries({ queryKey: [...deployKeys.all, "releases"] });
    },
  });
}

/** 拒绝（理由必填）。 */
export function useRejectRelease() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, reason }: { id: number; reason: string }) =>
      deploymentApi.reject(id, reason),
    onSuccess: (release) => {
      void queryClient.invalidateQueries({ queryKey: deployKeys.release(release.id) });
      void queryClient.invalidateQueries({ queryKey: [...deployKeys.all, "releases"] });
    },
  });
}

/** 取消（仅执行前）。 */
export function useCancelRelease() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => deploymentApi.cancel(id),
    onSuccess: (release) => {
      void queryClient.invalidateQueries({ queryKey: deployKeys.release(release.id) });
      void queryClient.invalidateQueries({ queryKey: [...deployKeys.all, "releases"] });
    },
  });
}

/** 开始执行（⚠️ 高危；202 即返 —— 之后靠轮询看结果）。 */
export function useStartRelease() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, confirmed }: { id: number; confirmed: boolean }) =>
      deploymentApi.start(id, confirmed),
    onSuccess: (release) => {
      void queryClient.invalidateQueries({ queryKey: deployKeys.release(release.id) });
      void queryClient.invalidateQueries({ queryKey: deployKeys.steps(release.id) });
      void queryClient.invalidateQueries({ queryKey: [...deployKeys.all, "releases"] });
    },
  });
}

/** 发起回滚（⚠️ 返回**一次新发布**）。 */
export function useRollbackRelease() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, confirmed }: { id: number; confirmed: boolean }) =>
      deploymentApi.rollback(id, confirmed),
    onSuccess: (release) => {
      void queryClient.invalidateQueries({ queryKey: deployKeys.release(release.id) });
      void queryClient.invalidateQueries({ queryKey: [...deployKeys.all, "releases"] });
    },
  });
}

/**
 * 列表页是否需要轮询（有活跃发布才刷）。
 *
 * @param statuses 当前页的状态
 * @returns 间隔或 `false`
 */
export function refetchIntervalOf(statuses: readonly string[]): number | false {
  const hasActive = statuses.some((status) => isActiveStatus(status as never));
  return hasActive ? DEPLOY_RELEASE_REFETCH_MS : false;
}
