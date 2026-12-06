/**
 * 测试执行轮次相关的 React Query hooks。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { testCaseApi } from "../api";
import type { CreateTestRunPayload, RecordTestRunItemPayload } from "../types";
import { testCaseKeys } from "./use-testcase-keys";

/**
 * 查询某测试项目下的执行轮次列表。
 */
export function useTestRuns(testProjectId: number) {
  return useQuery({
    queryKey: testCaseKeys.testProjectRuns(testProjectId),
    queryFn: () => testCaseApi.listTestRuns(testProjectId),
    enabled: Number.isFinite(testProjectId) && testProjectId > 0,
  });
}

/**
 * 查询单个执行轮次详情。
 */
export function useTestRunDetail(runId: number) {
  return useQuery({
    queryKey: testCaseKeys.runDetail(runId),
    queryFn: () => testCaseApi.getTestRun(runId),
    enabled: Number.isFinite(runId) && runId > 0,
  });
}

/**
 * 发起新的测试执行轮次。
 */
export function useCreateTestRun(testProjectId: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateTestRunPayload) =>
      testCaseApi.createTestRun(testProjectId, payload),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: testCaseKeys.runs() });
    },
  });
}

/**
 * 记录单条用例的执行结果或关联缺陷。
 */
export function useRecordTestRunItem(runId: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (vars: { itemId: number; payload: RecordTestRunItemPayload }) =>
      testCaseApi.recordTestRunItem(runId, vars.itemId, vars.payload),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: testCaseKeys.runDetail(runId) });
      void qc.invalidateQueries({ queryKey: testCaseKeys.runs() });
    },
  });
}

/**
 * 完结执行轮次。
 */
export function useCompleteTestRun(runId: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => testCaseApi.completeTestRun(runId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: testCaseKeys.runDetail(runId) });
      void qc.invalidateQueries({ queryKey: testCaseKeys.runs() });
    },
  });
}
