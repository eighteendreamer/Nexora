/**
 * Nexora_CICD 的查询与写操作 hook。
 *
 * ## ⚠️ 写操作**不失效全模块**
 *
 * 每个 mutation 精确失效它影响的那组 key —— 一次「保存 YAML」不该把秘密列表也重拉。
 *
 * ## ⚠️ 触发 / 取消 / 重试的失效面
 *
 * 它们改变的是「运行」这一族（`runs` / `run`）**以及**流水线的 `lastRun`
 * （列表页显示「最近运行」）—— 少失效任何一个，界面就会显示过期的事实。
 *
 * ## ⚠️ 日志轮询是**独立 hook**（`useRunLogs`）—— 不是 React Query 的 `useQuery`
 *
 * 因为它要**累积**分段（按 `nextAfterSeq` 增量拉取），而 `useQuery` 的语义是
 * 「每次拿一份新的完整数据」。用 `useQuery` + `refetchInterval` 会把已渲染的段冲掉。
 * ⚠️ 停止条件与清理照 M13 的跟随（`AbortController` + `clearInterval`）——
 * 否则返回上一页还在后台打接口。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";

import { cicdApi, type PageQuery, type RunFilters } from "../api";
import { ciKeys } from "../lib/ci-keys";
import { LOG_POLL_INTERVAL_MS, isRunActive } from "../lib/ci-display";
import type {
  LogSegment,
  Run,
  RunStatus,
  SavePipelinePayload,
  SaveRepositoryPayload,
  SaveSecretPayload,
  SaveVariablePayload,
  TriggerRunPayload,
  UpdatePipelinePayload,
  UpdateRepositoryPayload,
} from "../types";

/** 列表页的统一页大小。 */
export const CI_PAGE_SIZE = 20;

/** 流水线下拉的取数页大小（⚠️ pipeline 数量级小 —— 取大页一页够；登记为可增强项）。 */
export const CI_LOOKUP_PAGE_SIZE = 200;

/** 上限（端点 25 —— 几乎不变）。 */
export function useCiLimits() {
  return useQuery({
    queryKey: ciKeys.limits(),
    queryFn: () => cicdApi.limits(),
    staleTime: 30 * 60_000,
  });
}

// ── 仓库 ──────────────────────────────────────────────────────

/** 仓库列表。 */
export function useRepositories(page: number) {
  return useQuery({
    queryKey: ciKeys.repositories(page, CI_PAGE_SIZE),
    queryFn: () => cicdApi.repositories(pageQuery(page)),
    staleTime: 30_000,
  });
}

/**
 * 仓库**下拉选项**（取大页 —— 仓库数量级小）。
 *
 * ⚠️ 与 `useRepositories` 分开的理由同 {@link usePipelineOptions}：
 * 列表页要分页浏览，下拉要「一份够长的清单」—— 合并会让一边迁就另一边。
 */
export function useRepositoryOptions() {
  return useQuery({
    queryKey: ciKeys.repositories(1, CI_LOOKUP_PAGE_SIZE),
    queryFn: () => cicdApi.repositories({ page: 1, pageSize: CI_LOOKUP_PAGE_SIZE }),
    staleTime: 30_000,
  });
}

/** 新建仓库（⚠️ 高危；响应回显一次 token）。 */
export function useCreateRepository() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SaveRepositoryPayload) => cicdApi.createRepository(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "repositories"] });
    },
  });
}

/** 修改仓库。 */
export function useUpdateRepository() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: UpdateRepositoryPayload }) =>
      cicdApi.updateRepository(id, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "repositories"] });
    },
  });
}

/** 软删仓库。 */
export function useDeleteRepository() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, confirmed }: { id: number; version: number; confirmed: boolean }) =>
      cicdApi.deleteRepository(id, version, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "repositories"] });
    },
  });
}

/** 轮换 webhook token（⚠️ 旧 token 立即失效）。 */
export function useRotateWebhook() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, confirmed }: { id: number; confirmed: boolean }) =>
      cicdApi.rotateWebhook(id, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "repositories"] });
    },
  });
}

// ── 流水线 ────────────────────────────────────────────────────

/** 流水线列表。 */
export function usePipelines(page: number) {
  return useQuery({
    queryKey: ciKeys.pipelines(page, CI_PAGE_SIZE),
    queryFn: () => cicdApi.pipelines(pageQuery(page)),
    staleTime: 30_000,
  });
}

/** 流水线详情（`id` 为 null 时不发请求 —— 新建对话框未选仓库时用得上）。 */
export function usePipeline(id: number | null) {
  return useQuery({
    queryKey: ciKeys.pipeline(id ?? -1),
    queryFn: () => cicdApi.pipeline(id as number),
    enabled: id !== null,
    staleTime: 30_000,
  });
}

/**
 * 流水线**下拉选项**（取大页 —— pipeline 数量级小；`07-ui-pages.md` §5.1 登记为可增强项）。
 *
 * ⚠️ 与 `usePipelines` 分开（后者是列表页的分页查询）：
 * 同一个「取流水线」在这里的语义是「拿一份足够长的清单给下拉用」，不是「翻页浏览」。
 * 合并会让其中一边的参数被迫迁就另一边。
 */
export function usePipelineOptions() {
  return useQuery({
    queryKey: ciKeys.pipelines(1, CI_LOOKUP_PAGE_SIZE),
    queryFn: () => cicdApi.pipelines({ page: 1, pageSize: CI_LOOKUP_PAGE_SIZE }),
    staleTime: 30_000,
  });
}

/** 新建流水线。 */
export function useCreatePipeline() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SavePipelinePayload) => cicdApi.createPipeline(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "pipelines"] });
    },
  });
}

/** 修改流水线（⚠️ 保存 = 解析 + `revisionNo + 1`）。 */
export function useUpdatePipeline() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: UpdatePipelinePayload }) =>
      cicdApi.updatePipeline(id, payload),
    onSuccess: (detail) => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "pipelines"] });
      void queryClient.invalidateQueries({ queryKey: ciKeys.pipeline(detail.id) });
    },
  });
}

/** 软删流水线。 */
export function useDeletePipeline() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, confirmed }: { id: number; version: number; confirmed: boolean }) =>
      cicdApi.deletePipeline(id, version, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "pipelines"] });
    },
  });
}

// ── 运行 ──────────────────────────────────────────────────────

/**
 * 手动触发（⚠️ 202 即返；调用方据返回的 `runId` **跳运行详情**）。
 *
 * ⚠️ 成功必须失效「运行列表」与「流水线列表」（`lastRun` 变了）。
 */
export function useTriggerRun() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ pipelineId, payload }: { pipelineId: number; payload: TriggerRunPayload }) =>
      cicdApi.trigger(pipelineId, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "runs"] });
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "pipelines"] });
    },
  });
}

/**
 * 运行列表。
 *
 * @param filters         筛选（pipelineId / status / triggerKind）
 * @param page            页码
 * @param refetchInterval 自动刷新策略：
 *                        - 数字 = 固定间隔；
 *                        - `false` = 不刷新；
 *                        - **函数 = 按当前数据决定**（`07-ui-pages.md` §5.2：
 *                          列表里有活跃 run 才 5s 刷，全部终态就停）。
 *                        ⚠️ 用函数形式而不是「页面算好再传」：后者会形成
 *                        「data → interval → 请求」的循环依赖，且首帧必然算错。
 */
export function useRuns(
  filters: RunFilters,
  page: number,
  refetchInterval: number | false | ((rows: Run[]) => number | false) = false,
) {
  return useQuery({
    queryKey: ciKeys.runs(
      {
        pipelineId: filters.pipelineId ?? null,
        status: filters.status ?? null,
        triggerKind: filters.triggerKind ?? null,
      },
      page,
      CI_PAGE_SIZE,
    ),
    queryFn: () => cicdApi.runs(filters, pageQuery(page)),
    staleTime: 5_000,
    refetchInterval: (query) => {
      if (typeof refetchInterval === "function") {
        return refetchInterval(query.state.data?.records ?? []);
      }
      return refetchInterval;
    },
  });
}

/** 运行详情（`id` 为 null 时不发请求）。 */
export function useRun(id: number | null) {
  return useQuery({
    queryKey: ciKeys.run(id ?? -1),
    queryFn: () => cicdApi.run(id as number),
    enabled: id !== null,
    staleTime: 5_000,
  });
}

/** 置取消位（⚠️ 无 428 —— 尽力而为）。 */
export function useCancelRun() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => cicdApi.cancelRun(id),
    onSuccess: (_result, id) => {
      void queryClient.invalidateQueries({ queryKey: ciKeys.run(id) });
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "runs"] });
    },
  });
}

/** 重试（⚠️ 428 确认；202 返回新 `runId` —— 调用方跳新运行）。 */
export function useRetryRun() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, confirmed }: { id: number; confirmed: boolean }) =>
      cicdApi.retryRun(id, confirmed),
    onSuccess: (_result, variables) => {
      void queryClient.invalidateQueries({ queryKey: ciKeys.run(variables.id) });
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "runs"] });
    },
  });
}

/** `useRunLogs` 的返回形状。 */
export interface RunLogsState {
  /** 已累积的段（按 `seq` 递增 —— 增量追加）。 */
  segments: LogSegment[];
  /** 最近一次轮询拿到的运行状态（null = 还没拿到）。 */
  runStatus: RunStatus | null;
  /** 首屏加载中。 */
  loading: boolean;
  /** 首屏错误（轮询期间的失败**静默** —— 下一轮自动重试）。 */
  error: unknown;
}

/**
 * 分段日志轮询（打开页面即开始；`runStatus` 变终态时停止）。
 *
 * ⚠️ 增量累积：首次无 `afterSeq` 取全部段，之后按 `nextAfterSeq` 只取新段。
 * ⚠️ 终态时**失效运行详情 key**（把 `finishedAt` / `failedStepName` 等终态字段补齐一次）。
 * ⚠️ 组件卸载 / `runId` 变化时**中止在途请求并清掉计时器**。
 *
 * @param runId 运行标识（null = 不发请求）
 * @returns 累积段 + 状态 + 首屏 loading / error
 */
export function useRunLogs(runId: number | null): RunLogsState {
  const queryClient = useQueryClient();
  const [segments, setSegments] = useState<LogSegment[]>([]);
  const [runStatus, setRunStatus] = useState<RunStatus | null>(null);
  const [loading, setLoading] = useState(runId !== null);
  const [error, setError] = useState<unknown>(null);
  /** 已取到的最大 seq（null = 首次）。 */
  const afterSeq = useRef<number | null>(null);

  useEffect(() => {
    if (runId === null) {
      setSegments([]);
      setRunStatus(null);
      setLoading(false);
      return;
    }

    let stopped = false;
    const controller = new AbortController();
    // ⚠️ 闭包内必须用 const 副本：参数 `runId` 是可变绑定，
    //    TS 的 null 收窄**不会**穿透到嵌套函数里（会报 number | null 不可赋给 number）。
    const id = runId;
    afterSeq.current = null;
    setSegments([]);
    setRunStatus(null);
    setError(null);
    setLoading(true);

    async function tick(): Promise<void> {
      const isFirstAttempt = afterSeq.current === null;
      try {
        const page = await cicdApi.runLogs(id, afterSeq.current, controller.signal);
        if (stopped) {
          return;
        }
        if (page.segments.length > 0) {
          setSegments((previous) => [...previous, ...page.segments]);
        }
        afterSeq.current = page.nextAfterSeq;
        setRunStatus(page.runStatus);
        setLoading(false);
        setError(null);

        if (!isRunActive(page.runStatus)) {
          // 终态：置停止位 —— 计时器在下一拍看到它就把自己清掉
          // （⚠️ 不在这里 clearInterval：`timer` 是在 `void tick()` 之后才声明的 const，
          //   在 tick 体内引用它会形成「先用后声明」的脆弱写法）
          stopped = true;
          // 补齐运行详情（finishedAt / failedStepName / cancelRequested）
          void queryClient.invalidateQueries({ queryKey: ciKeys.run(id) });
          void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "runs"] });
        }
      } catch {
        // ⚠️ 轮询期间的失败**静默**（下一轮自动重试）；
        //    只有**首屏**那次失败要露出错误态（否则用户看到一片空白且不知道为什么）。
        if (isFirstAttempt && !stopped) {
          setLoading(false);
          setError(new Error("日志加载失败 —— 稍后会自动重试。"));
        }
      }
    }

    void tick();
    const timer = window.setInterval(() => {
      if (stopped) {
        window.clearInterval(timer);
        return;
      }
      void tick();
    }, LOG_POLL_INTERVAL_MS);

    return () => {
      stopped = true;
      controller.abort();
      window.clearInterval(timer);
    };
  }, [runId, queryClient]);

  return { segments, runStatus, loading, error };
}

// ── 变量与秘密 ─────────────────────────────────────────────────

/** 变量列表（`pipelineId` 为 null = 全部作用域）。 */
export function useVariables(pipelineId: number | null, page: number) {
  return useQuery({
    queryKey: ciKeys.variables(pipelineId, page, CI_PAGE_SIZE),
    queryFn: () => cicdApi.variables(pipelineId, pageQuery(page)),
    staleTime: 30_000,
  });
}

/** 新建 / 更新变量（端点 19 = upsert）。 */
export function useSaveVariable() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SaveVariablePayload) => cicdApi.saveVariable(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "variables"] });
      // ⚠️ 同键冲突是双向的：变量成功也可能让秘密列表的口径变化 —— 一并失效。
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "secrets"] });
    },
  });
}

/** 删除变量。 */
export function useDeleteVariable() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => cicdApi.deleteVariable(id),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "variables"] });
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "secrets"] });
    },
  });
}

/** 秘密列表（⚠️ 没有任何值字段）。 */
export function useSecrets(pipelineId: number | null, page: number) {
  return useQuery({
    queryKey: ciKeys.secrets(pipelineId, page, CI_PAGE_SIZE),
    queryFn: () => cicdApi.secrets(pipelineId, pageQuery(page)),
    staleTime: 30_000,
  });
}

/** 新建秘密（⚠️ 高危；write-only）。 */
export function useCreateSecret() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SaveSecretPayload) => cicdApi.createSecret(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "secrets"] });
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "variables"] });
    },
  });
}

/** 删除秘密（⚠️ 428 确认）。 */
export function useDeleteSecret() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, confirmed }: { id: number; confirmed: boolean }) =>
      cicdApi.deleteSecret(id, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "secrets"] });
      void queryClient.invalidateQueries({ queryKey: [...ciKeys.all, "variables"] });
    },
  });
}

// ── 执行器 ────────────────────────────────────────────────────

/**
 * 执行器列表（M10 投影）。
 *
 * ⚠️ 取**完整信封** —— `degradations` 让页面区分「没有服务器」与「M10 挂了」。
 */
export function useRunners() {
  return useQuery({
    queryKey: ciKeys.runners(),
    queryFn: () => cicdApi.runners(),
    staleTime: 30_000,
  });
}

/** 供页面直接复用的分页参数合成。 */
export function pageQuery(page: number): PageQuery {
  return { page, pageSize: CI_PAGE_SIZE };
}
