/** M22 的查询与写操作 hook（⚠️ 精确失效；没有轮询 —— `07` §五）。 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { aiApi } from "../api";
import { aiKeys } from "../lib/ai-keys";
import type { InvocationPurpose } from "../types";

/** 列表页统一页大小。 */
export const AI_PAGE_SIZE = 20;

export function useAiLimits() {
  return useQuery({
    queryKey: aiKeys.limits(),
    queryFn: () => aiApi.limits(),
    staleTime: 60_000,
  });
}

export function useAiUsage() {
  return useQuery({
    queryKey: aiKeys.usage(),
    queryFn: () => aiApi.usage(),
    staleTime: 10_000,
  });
}

export function useProviders() {
  return useQuery({
    queryKey: aiKeys.providers(),
    queryFn: () => aiApi.providers(),
    staleTime: 30_000,
  });
}

export function useInvocations(purpose: InvocationPurpose | null, page: number) {
  return useQuery({
    queryKey: aiKeys.invocations(purpose, page),
    queryFn: () => aiApi.invocations(purpose, page, AI_PAGE_SIZE),
    staleTime: 5_000,
  });
}

export function useAnalyses(page: number) {
  return useQuery({
    queryKey: aiKeys.analyses(page),
    queryFn: () => aiApi.analyses(page, AI_PAGE_SIZE),
    staleTime: 10_000,
  });
}

export function useProposals(page: number) {
  return useQuery({
    queryKey: aiKeys.proposals(page),
    queryFn: () => aiApi.proposals(page, AI_PAGE_SIZE),
    staleTime: 10_000,
  });
}

/**
 * 失效「与 AI 有关的一切」。
 *
 * ⚠️ 一次调用会同时改变：调用记录、今日用量、分析/提案列表 ——
 * 精确到单个 key 时很容易漏一个（表现为「分析完今日调用数没变」）。
 */
function useInvalidateAi() {
  const queryClient = useQueryClient();
  return () => queryClient.invalidateQueries({ queryKey: aiKeys.all });
}

export function useCreateProvider() {
  const invalidate = useInvalidateAi();
  return useMutation({ mutationFn: aiApi.createProvider, onSuccess: invalidate });
}

export function useUpdateProvider() {
  const invalidate = useInvalidateAi();
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: Parameters<typeof aiApi.updateProvider>[1] }) =>
      aiApi.updateProvider(id, body),
    onSuccess: invalidate,
  });
}

export function useAnalyze() {
  const invalidate = useInvalidateAi();
  return useMutation({ mutationFn: aiApi.analyze, onSuccess: invalidate });
}

export function usePropose() {
  const invalidate = useInvalidateAi();
  return useMutation({ mutationFn: aiApi.propose, onSuccess: invalidate });
}

export function useExecuteProposal() {
  const invalidate = useInvalidateAi();
  return useMutation({
    mutationFn: ({ id, version }: { id: number; version: number }) => aiApi.execute(id, version),
    onSuccess: invalidate,
  });
}

/**
 * 起草报表（⚠️ **草稿不落库**：只用于预填 M18 的新建表单，`01` D2211）。
 *
 * ⚠️ 这里**不** invalidate 任何缓存：草稿不写库、不影响列表 ——
 * 唯一变化是「今日调用数」，由 {@link useAiUsage} 的 staleTime 兜住。
 */
export function useDraftReport() {
  return useMutation({ mutationFn: aiApi.draftReport });
}

export function useRejectProposal() {
  const invalidate = useInvalidateAi();
  return useMutation({
    mutationFn: ({ id, version }: { id: number; version: number }) => aiApi.reject(id, version),
    onSuccess: invalidate,
  });
}
