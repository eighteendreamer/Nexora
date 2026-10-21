/**
 * M22 接口调用（15 端点）。
 *
 * ⚠️ 走共享客户端（本模块**没有**原生 fetch）；路径只写**裸路径**，
 * 前缀 `/api/v1` 由 `@/lib/api-client` 的 `BASE` 唯一提供（`MEMORY.md` 5.3）。
 */
import { api, type PageResult } from "@/lib/api-client";

import type {
  AiAnalysis,
  AiInvocation,
  AiLimits,
  AiProvider,
  AiUsage,
  ExecuteResult,
  InvocationPurpose,
  ReportDraftResponse,
  SqlProposal,
} from "./types";

export const aiApi = {
  limits: () => api.get<AiLimits>("/ai/limits"),
  usage: () => api.get<AiUsage>("/ai/usage"),

  // ── Provider（平台级）────────────────────────────────────────────
  providers: () => api.get<AiProvider[]>("/ai/providers"),
  createProvider: (body: {
    code: string;
    baseUrl: string;
    model: string;
    apiKey?: string | null;
    timeoutSeconds?: number;
    maxOutputTokens?: number;
    supportsJsonSchema?: boolean;
    confirmed: boolean;
  }) => api.post<AiProvider>("/ai/providers", { body }),
  /**
   * 改 provider。
   *
   * ⚠️ `apiKey` 三态：**缺省 = 不改**；非空 = 换；空串 `""` = 清空。
   * 类型上允许 `string`（含空串），但**不传**与传 `""` 的语义完全不同 —— 别用 `undefined` 表达清空。
   */
  updateProvider: (
    id: number,
    body: {
      baseUrl?: string;
      model?: string;
      apiKey?: string;
      timeoutSeconds?: number;
      maxOutputTokens?: number;
      supportsJsonSchema?: boolean;
      enabled?: boolean;
      version: number;
      confirmed: boolean;
    },
  ) => api.patch<AiProvider>(`/ai/providers/${id}`, { body }),

  // ── AI Ops ───────────────────────────────────────────────────────
  analyses: (page: number, pageSize: number) =>
    api.get<PageResult<AiAnalysis>>("/ai/ops/analyses", { query: { page, pageSize } }),
  analyze: (body: { subject: string; context: string; confirmed: boolean }) =>
    api.post<AiAnalysis>("/ai/ops/analyses", { body }),
  analysis: (id: number) => api.get<AiAnalysis>(`/ai/ops/analyses/${id}`),

  // ── AI SQL ───────────────────────────────────────────────────────
  proposals: (page: number, pageSize: number) =>
    api.get<PageResult<SqlProposal>>("/ai/sql/proposals", { query: { page, pageSize } }),
  propose: (body: { connectionId: number; naturalLanguage: string; confirmed: boolean }) =>
    api.post<SqlProposal>("/ai/sql/proposals", { body }),
  proposal: (id: number) => api.get<SqlProposal>(`/ai/sql/proposals/${id}`),
  execute: (id: number, version: number) =>
    api.post<ExecuteResult>(`/ai/sql/proposals/${id}/execute`, {
      body: { version, confirmed: true },
    }),
  reject: (id: number, version: number) =>
    api.post<SqlProposal>(`/ai/sql/proposals/${id}/reject`, {
      body: { version, confirmed: true },
    }),

  // ── AI Report ────────────────────────────────────────────────────
  draftReport: (body: {
    connectionId?: number | null;
    naturalLanguage: string;
    schemaText?: string;
    confirmed: boolean;
  }) => api.post<ReportDraftResponse>("/ai/reports/drafts", { body }),

  // ── 调用记录 ─────────────────────────────────────────────────────
  invocations: (purpose: InvocationPurpose | null, page: number, pageSize: number) =>
    api.get<PageResult<AiInvocation>>("/ai/invocations", {
      query: purpose === null ? { page, pageSize } : { purpose, page, pageSize },
    }),
};
