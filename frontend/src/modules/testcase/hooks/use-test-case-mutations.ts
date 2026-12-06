/**
 * 用例的写操作 hook。
 *
 * ## 一次写操作要失效哪些缓存
 *
 * 用例的写操作会同时影响「列表 / 详情 / 套件树 / 版本历史 / 变更记录」
 * 五类缓存，因此统一用 {@link invalidateAll} 失效整棵 `["testcase", ...]` 树。
 *
 * **为什么宁可多失效**：精确失效（只失效「这一条详情」）看起来更省请求，
 * 但**漏掉一类缓存的表现是「某个视图不刷新」**——用户改了标题，
 * 列表页还是旧标题，而刷新页面就正常。这类缺陷只在特定路径下复现，
 * 排查成本远高于一次多发的列表请求（列表本来就是分页的，代价很小）。
 *
 * ## 冲突处理
 *
 * 后端的乐观锁失败返回 **409 `TEST_CASE_VERSION_CONFLICT`**，
 * 且**带回服务端最新版本号与状态**（`TestCaseConflictSnapshot`）。
 * 前端据此给出「已被他人修改，当前版本 N」的提示，
 * 而不是一句没有信息量的「保存失败」。
 *
 * ⚠️ **判定函数在 `lib/testcase-format.ts`**（`isVersionConflict` /
 * `conflictSnapshot`），本文件**不重复实现也不 re-export**——
 * 它们会被多个写操作的错误处理共用，放在这里会让别处
 * 为了两个纯函数而依赖整个 hook 文件（连带 TanStack Query）。
 * 调用方直接从 `lib/testcase-format` 取。
 */
import { useMutation, useQueryClient } from "@tanstack/react-query";

import { testCaseApi } from "../api";
import type { CreateTestCasePayload, StepInput, UpdateTestCasePayload } from "../types";

import { testCaseKeys } from "./use-testcase-keys";

/**
 * 失效整个用例模块的缓存。
 *
 * @param queryClient TanStack Query 客户端
 */
function invalidateAll(queryClient: ReturnType<typeof useQueryClient>): void {
  void queryClient.invalidateQueries({ queryKey: testCaseKeys.all });
}

/** 创建测试项目。 */
export function useCreateTestProject(projectId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { name: string; description: string | null }) =>
      testCaseApi.createTestProject(projectId, payload),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 创建用例。 */
export function useCreateTestCase(testProjectId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateTestCasePayload) =>
      testCaseApi.createTestCase(testProjectId, payload),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 更新用例基本信息（`PATCH` 语义）。 */
export function useUpdateTestCase(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: UpdateTestCasePayload) => testCaseApi.updateTestCase(testCaseId, payload),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 整体替换步骤。 */
export function useReplaceSteps(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { steps: StepInput[]; version: number }) =>
      testCaseApi.replaceSteps(testCaseId, payload),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 状态流转：提交生效。 */
export function useActivateTestCase(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (version: number) => testCaseApi.activateTestCase(testCaseId, { version }),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 状态流转：标记过时。 */
export function useDeprecateTestCase(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (version: number) => testCaseApi.deprecateTestCase(testCaseId, { version }),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/**
 * 状态流转：归档（**高危，必须传 `confirmed: true`**）。
 *
 * ⚠️ **前端的确认对话框不是安全边界**——它只是让用户意识到后果。
 * 真正的拦截是后端的 `CommandSupport.requireConfirmed`（缺 `confirmed` 返回 428）。
 * 因此 `confirmed` 必须真的传上去，而不是「前端确认过就当作已确认」。
 */
export function useArchiveTestCase(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { version: number; confirmed: boolean }) =>
      testCaseApi.archiveTestCase(testCaseId, payload),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 整体替换标签。 */
export function useReplaceTestCaseTags(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { labelIds: number[]; version: number }) =>
      testCaseApi.replaceTestCaseTags(testCaseId, payload),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 整体替换外部链接。 */
export function useReplaceTestCaseLinks(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { links: Array<{ title: string; url: string }>; version: number }) =>
      testCaseApi.replaceTestCaseLinks(testCaseId, payload),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 登记附件元数据。 */
export function useRegisterTestCaseAttachment(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { fileName: string; fileSize: number; contentType: string | null }) =>
      testCaseApi.registerTestCaseAttachment(testCaseId, payload),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 确认附件上传完成（`PENDING → READY`）。 */
export function useConfirmTestCaseAttachment(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { attachmentId: number; storageKey: string }) =>
      testCaseApi.confirmTestCaseAttachment(testCaseId, payload.attachmentId, {
        storageKey: payload.storageKey,
      }),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 删除附件（**高危 + 二次确认**）。 */
export function useDeleteTestCaseAttachment(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { attachmentId: number; confirmed: boolean }) =>
      testCaseApi.deleteTestCaseAttachment(testCaseId, payload.attachmentId, payload.confirmed),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 关联 / 解除关联需求。 */
export function useLinkRequirement(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { requirementId: number | null; version: number }) =>
      testCaseApi.linkRequirement(testCaseId, payload),
    onSuccess: () => invalidateAll(queryClient),
  });
}

/** 关联 / 解除关联任务。 */
export function useLinkTask(testCaseId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { taskId: number | null; version: number }) =>
      testCaseApi.linkTask(testCaseId, payload),
    onSuccess: () => invalidateAll(queryClient),
  });
}
