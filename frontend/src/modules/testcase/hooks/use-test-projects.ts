/**
 * 测试项目与套件树的读 hook。
 *
 * ## 套件树为什么是一次请求而不是递归拉取
 *
 * 后端 `GET /test-projects/{id}/test-suites/tree` 一次返回**整棵树**
 * （含 `children` 嵌套）。前端**不做**「按需展开时再拉子节点」——
 * 那需要一个新的「按父查子」端点，而契约里没有；
 * 更要紧的是，套件树通常只有几十个节点（超过 200 个套件的测试项目本身就该拆分），
 * 一次拉完的代价远低于「展开时才 404」的风险。
 *
 * ⚠️ **`ungroupedCount` 不是树里的一个节点**：它没有 id、不能重命名、不能移动。
 * 把它伪装成节点会让点击时需要一个「这个节点其实不是套件」的特判。
 */
import { useQuery } from "@tanstack/react-query";

import { testCaseApi } from "../api";
import type { TestProjectStatus } from "../types";

import { testCaseKeys } from "./use-testcase-keys";

/**
 * 某项目下的测试项目列表。
 *
 * @param projectId 项目标识
 * @param query     查询参数
 * @returns TanStack Query 结果
 */
export function useTestProjects(
  projectId: number,
  query: { status?: TestProjectStatus; pageNumber?: number; pageSize?: number } = {},
) {
  return useQuery({
    queryKey: testCaseKeys.testProjectList(projectId, query),
    queryFn: () => testCaseApi.listTestProjects(projectId, query),
    enabled: Number.isFinite(projectId) && projectId > 0,
  });
}

/**
 * 测试项目详情。
 *
 * @param testProjectId 测试项目标识
 * @returns TanStack Query 结果
 */
export function useTestProject(testProjectId: number) {
  return useQuery({
    queryKey: testCaseKeys.testProjectDetail(testProjectId),
    queryFn: () => testCaseApi.getTestProject(testProjectId),
    enabled: Number.isFinite(testProjectId) && testProjectId > 0,
  });
}

/** 测试项目全量执行报告。 */
export function useTestProjectReport(testProjectId: number) {
  return useQuery({
    queryKey: testCaseKeys.testProjectReport(testProjectId),
    queryFn: () => testCaseApi.getTestProjectReport(testProjectId),
    enabled: Number.isFinite(testProjectId) && testProjectId > 0,
  });
}

/**
 * 套件树。
 *
 * @param testProjectId 测试项目标识
 * @returns TanStack Query 结果
 */
export function useSuiteTree(testProjectId: number) {
  return useQuery({
    queryKey: testCaseKeys.suiteTree(testProjectId),
    queryFn: () => testCaseApi.getSuiteTree(testProjectId),
    enabled: Number.isFinite(testProjectId) && testProjectId > 0,
  });
}

/**
 * 删除套件前的影响预览。
 *
 * ⚠️ **`enabled` 默认 `false`，必须显式打开**：这个请求只在用户
 * **已经点了删除**、准备显示确认对话框时才发。
 * 默认打开会让「浏览套件树」这个动作顺带发一堆预览请求。
 *
 * ⚠️ **若本请求失败，确认按钮必须禁用**，不降级为「直接确认」——
 * 删除套件会把其下用例退回「未分组」且**不可撤销**。
 * 对照那些「降级显示空列表 + 提示条」的场景，它们的后果是可恢复的（列表不全），
 * 而删除**不可逆**（`01-module-design.md` §9 的降级底线）。
 *
 * @param testSuiteId 套件标识
 * @param enabled     是否启用（默认 `false`）
 * @returns TanStack Query 结果
 */
export function useDeletionImpact(testSuiteId: number, enabled = false) {
  return useQuery({
    queryKey: [...testCaseKeys.all, "deletion-impact", testSuiteId] as const,
    queryFn: () => testCaseApi.getDeletionImpact(testSuiteId),
    enabled: enabled && Number.isFinite(testSuiteId) && testSuiteId > 0,
  });
}
