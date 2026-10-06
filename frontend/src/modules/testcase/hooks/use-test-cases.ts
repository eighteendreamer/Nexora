/**
 * 用例列表与详情的读 hook。
 *
 * ## 三个列表入口的差别（与后端逐字对应）
 *
 * | hook | 端点 | 范围 | 项目不可见时 |
 * |---|---|---|---|
 * | {@link usePoolTestCases} | `/testcases` | 跨项目 | 按可见项目集合过滤（不报错） |
 * | {@link useProjectTestCases} | `/projects/{id}/testcases` | 某 M06 项目内 | **404**（不返回空列表） |
 * | {@link useTestProjectTestCases} | `/test-projects/{id}/test-cases` | 某测试项目内 | 继承 M06 项目的可见性 |
 *
 * ⚠️ **项目内列表不可见时后端返回 404 而不是空列表**：
 * 空列表会让前端把「这个项目不归你」读成「这个项目还没有用例」。
 * 因此本文件不把 404 静默转成空数组——让 `isError` 为真，
 * 由页面渲染「项目不存在或无权访问」。
 */
import { useQuery } from "@tanstack/react-query";

import { testCaseApi, type TestCaseListQuery } from "../api";

import { testCaseKeys } from "./use-testcase-keys";

/**
 * 池视图：跨项目用例列表。
 *
 * @param query 查询参数
 * @param enabled 是否启用（默认启用；父组件在缺少必要上下文时传 `false`）
 * @returns TanStack Query 结果
 */
export function usePoolTestCases(query: TestCaseListQuery = {}, enabled = true) {
  return useQuery({
    queryKey: testCaseKeys.pool(query),
    queryFn: () => testCaseApi.listPoolTestCases(query),
    enabled,
  });
}

/**
 * 项目内用例列表。
 *
 * @param projectId 项目标识
 * @param query     查询参数
 * @returns TanStack Query 结果
 */
export function useProjectTestCases(projectId: number, query: TestCaseListQuery = {}) {
  return useQuery({
    queryKey: testCaseKeys.projectList(projectId, query),
    queryFn: () => testCaseApi.listProjectTestCases(projectId, query),
    enabled: Number.isFinite(projectId) && projectId > 0,
  });
}

/**
 * 测试项目内用例列表（含「未分组」视图）。
 *
 * @param testProjectId 测试项目标识
 * @param query         查询参数（`ungrouped = true` 时只看未分组）
 * @returns TanStack Query 结果
 */
export function useTestProjectTestCases(
  testProjectId: number,
  query: TestCaseListQuery & { ungrouped?: boolean } = {},
) {
  return useQuery({
    queryKey: testCaseKeys.testProjectCaseList(testProjectId, query),
    queryFn: () => testCaseApi.listTestProjectTestCases(testProjectId, query),
    enabled: Number.isFinite(testProjectId) && testProjectId > 0,
  });
}

/**
 * 用例详情（含 `allowedActions`）。
 *
 * ⚠️ **`allowedActions` 由后端按状态机算出**，前端**不重算**。
 * 若前端自己维护一份状态机，它会与后端分叉，而分叉的表现是
 * 「界面显示了按钮、点下去 409」。
 *
 * @param testCaseId 用例标识
 * @returns TanStack Query 结果
 */
export function useTestCaseDetail(testCaseId: number) {
  return useQuery({
    queryKey: testCaseKeys.detail(testCaseId),
    queryFn: () => testCaseApi.getTestCase(testCaseId),
    enabled: Number.isFinite(testCaseId) && testCaseId > 0,
  });
}
