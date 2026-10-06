/**
 * 用例历史（版本 + 变更记录）与协作（标签 / 链接 / 附件）的读 hook。
 *
 * ## 版本列表与单个版本是**两个**请求
 *
 * 列表**不含 `snapshot`**（它是历史内容的完整副本，可能含测试账号密码，
 * 且体积可能很大）。把它放进列表会让一次「看看改过几次」的请求
 * **拉回几十 MB**。因此：
 *
 * - {@link useTestCaseVersions}：列表（轻）
 * - {@link useTestCaseVersion}：单个版本（含 `snapshot`，**点开某一版才拉**）
 */
import { useQuery } from "@tanstack/react-query";

import { testCaseApi } from "../api";

import { testCaseKeys } from "./use-testcase-keys";

/**
 * 版本列表（**不含 snapshot**）。
 *
 * @param testCaseId 用例标识
 * @param query      分页参数
 * @returns TanStack Query 结果
 */
export function useTestCaseVersions(
  testCaseId: number,
  query: { pageNumber?: number; pageSize?: number } = {},
) {
  return useQuery({
    queryKey: [...testCaseKeys.versions(testCaseId), query] as const,
    queryFn: () => testCaseApi.listTestCaseVersions(testCaseId, query),
    enabled: Number.isFinite(testCaseId) && testCaseId > 0,
  });
}

/**
 * 单个版本（**含 snapshot**）。
 *
 * ⚠️ **`enabled` 默认 `false`**：`snapshot` 可能很大，
 * 只在用户点开某一版时才拉。
 *
 * @param testCaseId 用例标识
 * @param versionNo  业务版本号
 * @param enabled    是否启用（默认 `false`）
 * @returns TanStack Query 结果
 */
export function useTestCaseVersion(testCaseId: number, versionNo: number, enabled = false) {
  return useQuery({
    queryKey: [...testCaseKeys.versions(testCaseId), "detail", versionNo] as const,
    queryFn: () => testCaseApi.getTestCaseVersion(testCaseId, versionNo),
    enabled: enabled && versionNo > 0,
  });
}

/**
 * 变更记录列表。
 *
 * ⚠️ **不支持 `changeType` 筛选**（O-41 的教训）：第一版就不提供该参数，
 * 从而不可能出现「契约说可选、实现拒绝」的错位。
 *
 * @param testCaseId 用例标识
 * @param query      分页参数
 * @returns TanStack Query 结果
 */
export function useTestCaseChangeLogs(
  testCaseId: number,
  query: { pageNumber?: number; pageSize?: number } = {},
) {
  return useQuery({
    queryKey: [...testCaseKeys.changeLogs(testCaseId), query] as const,
    queryFn: () => testCaseApi.listTestCaseChangeLogs(testCaseId, query),
    enabled: Number.isFinite(testCaseId) && testCaseId > 0,
  });
}

/**
 * 用例标签标识列表。
 *
 * @param testCaseId 用例标识
 * @returns TanStack Query 结果
 */
export function useTestCaseTags(testCaseId: number) {
  return useQuery({
    queryKey: testCaseKeys.tags(testCaseId),
    queryFn: () => testCaseApi.getTestCaseTags(testCaseId),
    enabled: Number.isFinite(testCaseId) && testCaseId > 0,
  });
}

/**
 * 用例外部链接。
 *
 * ⚠️ 这里的「链接」是**外部 URL**（脑图 / 设计稿 / 外部平台的用例页），
 * **不是**需求 / 任务关联——那两项在详情响应的 `requirementId` / `taskId` 上。
 *
 * @param testCaseId 用例标识
 * @returns TanStack Query 结果
 */
export function useTestCaseLinks(testCaseId: number) {
  return useQuery({
    queryKey: testCaseKeys.links(testCaseId),
    queryFn: () => testCaseApi.getTestCaseLinks(testCaseId),
    enabled: Number.isFinite(testCaseId) && testCaseId > 0,
  });
}

/**
 * 用例附件（**不含 storageKey**）。
 *
 * @param testCaseId 用例标识
 * @returns TanStack Query 结果
 */
export function useTestCaseAttachments(testCaseId: number) {
  return useQuery({
    queryKey: testCaseKeys.attachments(testCaseId),
    queryFn: () => testCaseApi.getTestCaseAttachments(testCaseId),
    enabled: Number.isFinite(testCaseId) && testCaseId > 0,
  });
}
