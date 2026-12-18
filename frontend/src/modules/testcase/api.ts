/**
 * Nexora_TestCase 接口调用。
 *
 * 与后端 6 个 Controller（`TestProjectController` / `TestSuiteController` /
 * `TestCaseController` / `TestCaseTransitionController` /
 * `TestCaseCollaborationController` / `TestCaseHistoryController`）及
 * `docs/modules/Nexora_TestCase/04-api-contract.md` 对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，不含业务判断。
 *
 * **租户一律取自服务端上下文**（契约 §1.2）：本文件所有调用都不传 `tenantId`。
 * 做成可传入的参数会让任何持有 `testcase:view` 的用户读到别的租户的用例，
 * 而这类越权不会报错，只会静默串数据。
 *
 * ## 为什么必须走共享客户端
 *
 * M08 曾见过同类缺陷（O-24）：为了读响应体里的 `degradations` 而自建一条
 * `fetch` 路径，绕过了 `api-client`，结果那条路径**没有带 `X-Tenant-Id`**，
 * 整个模块的读接口在前端 400。根因不是「少写一个头」，而是
 * **同一个规则有了两个实现**（AGENTS.md：同一规则只能有一个可信实现）。
 * 因此**本模块不得出现任何原生 `fetch`**。
 *
 * ## 哪几个读接口会带 `degradations`（逐字核对控制器，2026-10-31 重核）
 *
 * | 端点 | 带 `degradations` | 本文件用的方法 |
 * |---|---|---|
 * | `GET /api/v1/testcases`（池视图） | ✅ `queryService.degradations()` | `api.getEnvelope` |
 * | `GET /api/v1/projects/{id}/testcases` | ✅ 同上 | `api.getEnvelope` |
 * | `GET /api/v1/test-projects/{id}/test-cases` | ✅ 同上 | `api.getEnvelope` |
 * | `GET /api/v1/test-cases/{id}`（详情） | ✅ `detailQueryService.degradations()` | `api.getEnvelope` |
 * | `GET /api/v1/test-cases/{id}/versions` | ✅ `versionQueryService.degradations()` | `api.getEnvelope` |
 * | `GET /api/v1/test-cases/{id}/versions/{no}` | ✅ 同上 | `api.getEnvelope` |
 * | `GET /api/v1/test-cases/{id}/change-logs` | ✅ `changeLogQueryService.degradations()` | `api.getEnvelope` |
 * | `GET /api/v1/projects/{id}/test-projects` | ✅ `testProjectQueryService.degradations()` | `api.getEnvelope` |
 * | `GET /api/v1/test-projects/{id}` | ✅ 同上 | `api.getEnvelope` |
 * | `GET /api/v1/test-projects/{id}/test-suites/tree` | ❌（控制器未传） | `api.get` |
 *
 * ⚠️ **本表此前是错的**（2026-10-31 修正）：原文写着「M09 的读接口一个都不带
 * `degradations`」，理由是「可见性降级由 M06 的响应负责」。前半句在第 99 轮
 * 就不成立了 —— 那轮把 9 个读端点的降级接到了响应里（`04-api-contract.md` §1.7.4），
 * 而前端仍用 `api.get`（只返回 `data`），**降级在客户端这一层被丢掉**，
 * 于是后端修好了、用户依旧看到「优先级显示成 P1」而不知道为什么。
 *
 * 现在的判据是**后端源码**：控制器里 `Result.success(..., xxx.degradations())`
 * 出现过的端点才用 `getEnvelope`。套件树没有，所以它继续用 `api.get`
 * （「顺手统一成 getEnvelope」会让调用方多一层 `.data`，还暗示这里有降级）。
 */

import { api, type PageResult } from "@/lib/api-client";

import type {
  CreateTestCasePayload,
  CreateTestRunPayload,
  DeletionImpact,
  MoveSuiteResult,
  RecordTestRunItemPayload,
  StepInput,
  TestCaseAttachment,
  TestCaseChangeLog,
  TestCaseDetail,
  TestCaseLink,
  TestCaseStatus,
  TestCaseSummary,
  TestCaseTransition,
  TestCaseVersionDetail,
  TestCaseVersionSummary,
  TestProject,
  TestProjectReport,
  TestProjectStatus,
  TestRunDetail,
  TestRunItem,
  TestRunSummary,
  TestSuiteTree,
  UpdateTestCasePayload,
} from "./types";

/** 列表查询参数（三个列表入口共用）。 */
export interface TestCaseListQuery {
  pageNumber?: number;
  pageSize?: number;
  status?: TestCaseStatus;
  keyword?: string;
  testProjectId?: number;
  testSuiteId?: number;
  requirementId?: number;
}

/**
 * 构造查询串（跳过 `undefined` 与空串）。
 *
 * ⚠️ **必须跳过空串**：`?status=` 会让后端的 `TestCaseWebSupport` 拿到空串——
 * 它把空串当作「不筛选」（`isBlank()` 分支），因此**行为上没问题**，
 * 但 URL 会变得不可读且难以复制。跳过它更干净。
 *
 * ⚠️ **不发 `status` 的逗号分隔多值**：后端按单值解析，
 * `status=DRAFT,ACTIVE` 会被 `valueOf` 判为非法并返回 400。
 *
 * @param query 查询参数（任意对象——不要求索引签名，否则每个查询接口
 *              都得额外声明 `[key: string]: unknown`）
 * @returns 形如 `?a=1&b=2` 的串（无参数时为空串）
 */
function toQueryString(query: object): string {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query as Record<string, unknown>)) {
    if (value === undefined || value === null || value === "") {
      continue;
    }
    params.set(key, String(value));
  }
  const text = params.toString();
  return text === "" ? "" : `?${text}`;
}

export const testCaseApi = {
  // ── 测试项目（TestProjectController）────────────────────────────

  /** 某项目下的测试项目列表。 */
  listTestProjects: (
    projectId: number,
    query: { status?: TestProjectStatus; pageNumber?: number; pageSize?: number } = {},
  ) =>
    api.getEnvelope<PageResult<TestProject>>(
      `/projects/${projectId}/test-projects${toQueryString(query)}`,
    ),

  /** 创建测试项目。 */
  createTestProject: (projectId: number, payload: { name: string; description: string | null }) =>
    api.post<number>(`/projects/${projectId}/test-projects`, { body: payload }),

  /** 测试项目详情。 */
  getTestProject: (testProjectId: number) =>
    api.getEnvelope<TestProject>(`/test-projects/${testProjectId}`),

  /** 测试项目全量执行报告。 */
  getTestProjectReport: (testProjectId: number) =>
    api.get<TestProjectReport>(`/test-projects/${testProjectId}/report`),

  /** 更新测试项目（`PATCH` 语义）。 */
  updateTestProject: (
    testProjectId: number,
    payload: {
      name?: string;
      description?: string;
      clearDescription?: boolean;
      version: number;
    },
  ) => api.patch<void>(`/test-projects/${testProjectId}`, { body: payload }),

  /** 归档测试项目（**高危，需二次确认**）。 */
  archiveTestProject: (testProjectId: number, payload: { version: number; confirmed: boolean }) =>
    api.post<void>(`/test-projects/${testProjectId}/archive`, { body: payload }),

  /**
   * 删除测试项目（**高危，需二次确认**）。
   *
   * ⚠️ `confirmed` 走 **query** 而不是请求体：部分客户端与代理会丢弃
   * `DELETE` 的 body，那会让「我明明确认了」变成 428 且无从解释。
   */
  deleteTestProject: (testProjectId: number, confirmed: boolean) =>
    api.delete<void>(`/test-projects/${testProjectId}${toQueryString({ confirmed })}`),

  // ── 测试套件（TestSuiteController）──────────────────────────────

  /** 创建测试套件。 */
  createTestSuite: (testProjectId: number, payload: { parentId: number | null; name: string }) =>
    api.post<number>(`/test-projects/${testProjectId}/test-suites`, { body: payload }),

  /** 套件树。 */
  getSuiteTree: (testProjectId: number) =>
    api.get<TestSuiteTree>(`/test-projects/${testProjectId}/test-suites/tree`),

  /** 更新测试套件（重命名 / 调整排序）。 */
  updateTestSuite: (
    testSuiteId: number,
    payload: { name?: string; sortOrder?: number; version: number },
  ) => api.patch<void>(`/test-suites/${testSuiteId}`, { body: payload }),

  /** 移动测试套件（**高危，含整棵子树**）。 */
  moveTestSuite: (
    testSuiteId: number,
    payload: { newParentId: number | null; version: number; confirmed: boolean },
  ) => api.post<MoveSuiteResult>(`/test-suites/${testSuiteId}/move`, { body: payload }),

  /**
   * 删除套件前的影响预览。
   *
   * ⚠️ **若本接口失败，界面必须禁用确认按钮**，不降级为「直接确认」——
   * 删除套件会把其下用例退回「未分组」且**不可撤销**。
   * 对照那些「降级显示空列表 + 提示条」的场景，它们的后果是可恢复的（列表不全），
   * 而删除**不可逆**（`01-module-design.md` §9 的降级底线）。
   */
  getDeletionImpact: (testSuiteId: number) =>
    api.get<DeletionImpact>(`/test-suites/${testSuiteId}/deletion-impact`),

  /** 删除测试套件（**高危，需二次确认**）。`confirmed` 走 query。 */
  deleteTestSuite: (testSuiteId: number, version: number, confirmed: boolean) =>
    api.delete<void>(`/test-suites/${testSuiteId}${toQueryString({ version, confirmed })}`),

  // ── 用例列表与主体（TestCaseController）─────────────────────────

  /**
   * 池视图：跨项目用例列表。
   *
   * ⚠️ 路径是 `/testcases`（**没有连字符**），与
   * `/test-projects/{id}/test-cases`（**有**连字符）不同——
   * 这是契约里的既成事实，两个路径的命名风格不一致，**不能「统一」**。
   */
  listPoolTestCases: (query: TestCaseListQuery = {}) =>
    api.getEnvelope<PageResult<TestCaseSummary>>(`/testcases${toQueryString(query)}`),

  /** 项目内用例列表。 */
  listProjectTestCases: (projectId: number, query: TestCaseListQuery = {}) =>
    api.getEnvelope<PageResult<TestCaseSummary>>(
      `/projects/${projectId}/testcases${toQueryString(query)}`,
    ),

  /** 某测试项目下的用例列表（含「未分组」视图）。 */
  listTestProjectTestCases: (
    testProjectId: number,
    query: TestCaseListQuery & { ungrouped?: boolean } = {},
  ) =>
    api.getEnvelope<PageResult<TestCaseSummary>>(
      `/test-projects/${testProjectId}/test-cases${toQueryString(query)}`,
    ),

  /**
   * 创建用例。
   *
   * ⚠️ **请求体里没有 `projectId`**：后端从测试项目推导。
   * 让客户端传会让「A 项目的用例挂到 B 项目的测试项目下」成为可能——
   * 而可见性、标签集合、项目角色全部按 `projectId` 判定。
   */
  createTestCase: (testProjectId: number, payload: CreateTestCasePayload) =>
    api.post<number>(`/test-projects/${testProjectId}/test-cases`, { body: payload }),

  /** 用例详情（含 `allowedActions`）。 */
  getTestCase: (testCaseId: number) => api.getEnvelope<TestCaseDetail>(`/test-cases/${testCaseId}`),

  /** 更新用例基本信息（`PATCH` 语义）。 */
  updateTestCase: (testCaseId: number, payload: UpdateTestCasePayload) =>
    api.patch<void>(`/test-cases/${testCaseId}`, { body: payload }),

  /** 整体替换步骤（`PUT`：没传的步骤会被删除）。 */
  replaceSteps: (testCaseId: number, payload: { steps: StepInput[]; version: number }) =>
    api.put<void>(`/test-cases/${testCaseId}/steps`, { body: payload }),

  // ── 状态流转（TestCaseTransitionController，一动作一端点）──────

  /** 提交生效（`DRAFT`/`DEPRECATED` → `ACTIVE`）。 */
  activateTestCase: (testCaseId: number, payload: { version: number }) =>
    api.post<TestCaseTransition>(`/test-cases/${testCaseId}/activate`, { body: payload }),

  /** 标记过时（`ACTIVE` → `DEPRECATED`）。 */
  deprecateTestCase: (testCaseId: number, payload: { version: number }) =>
    api.post<TestCaseTransition>(`/test-cases/${testCaseId}/deprecate`, { body: payload }),

  /** 归档（**高危 + 二次确认**，任意状态 → `ARCHIVED`，不可逆）。 */
  archiveTestCase: (testCaseId: number, payload: { version: number; confirmed: boolean }) =>
    api.post<TestCaseTransition>(`/test-cases/${testCaseId}/archive`, { body: payload }),

  // ── 协作（TestCaseCollaborationController）──────────────────────

  /** 查用例标签标识列表。 */
  getTestCaseTags: (testCaseId: number) => api.get<number[]>(`/test-cases/${testCaseId}/tags`),

  /** 整体替换标签（空数组 = 清空）。 */
  replaceTestCaseTags: (testCaseId: number, payload: { labelIds: number[]; version: number }) =>
    api.put<void>(`/test-cases/${testCaseId}/tags`, { body: payload }),

  /** 查用例外部链接。 */
  getTestCaseLinks: (testCaseId: number) =>
    api.get<TestCaseLink[]>(`/test-cases/${testCaseId}/links`),

  /** 整体替换外部链接。 */
  replaceTestCaseLinks: (
    testCaseId: number,
    payload: { links: Array<{ title: string; url: string }>; version: number },
  ) => api.put<void>(`/test-cases/${testCaseId}/links`, { body: payload }),

  /** 查用例附件。 */
  getTestCaseAttachments: (testCaseId: number) =>
    api.get<TestCaseAttachment[]>(`/test-cases/${testCaseId}/attachments`),

  /** 登记附件元数据（返回附件标识，随后配合 `confirmTestCaseAttachment` 完成 M19 核实）。 */
  registerTestCaseAttachment: (
    testCaseId: number,
    payload: { fileName: string; fileSize: number; contentType: string | null },
  ) => api.post<number>(`/test-cases/${testCaseId}/attachments`, { body: payload }),

  /** 确认附件上传完成（`PENDING → READY`，服务端向 M19 复核 `storageKey`）。 */
  confirmTestCaseAttachment: (
    testCaseId: number,
    attachmentId: number,
    payload: { storageKey: string },
  ) => api.patch<void>(`/test-cases/${testCaseId}/attachments/${attachmentId}`, { body: payload }),

  /** 删除附件（**高危 + 二次确认**）。`confirmed` 走 query。 */
  deleteTestCaseAttachment: (testCaseId: number, attachmentId: number, confirmed: boolean) =>
    api.delete<void>(
      `/test-cases/${testCaseId}/attachments/${attachmentId}${toQueryString({ confirmed })}`,
    ),

  /**
   * 关联 / 解除关联需求。
   *
   * ⚠️ `present` 必须显式传 `true`：后端用它区分「请求体里没有这个字段」
   * 与「显式传了 `null`」。只改任务关联时**不要**调本方法。
   */
  linkRequirement: (
    testCaseId: number,
    payload: { requirementId: number | null; version: number },
  ) =>
    api.put<void>(`/test-cases/${testCaseId}/requirement`, {
      body: { ...payload, present: true },
    }),

  /** 关联 / 解除关联任务。`present` 同上。 */
  linkTask: (testCaseId: number, payload: { taskId: number | null; version: number }) =>
    api.put<void>(`/test-cases/${testCaseId}/task`, { body: { ...payload, present: true } }),

  // ── 历史（TestCaseHistoryController）────────────────────────────

  /** 版本列表（**不含 snapshot**）。 */
  listTestCaseVersions: (
    testCaseId: number,
    query: { pageNumber?: number; pageSize?: number } = {},
  ) =>
    api.getEnvelope<PageResult<TestCaseVersionSummary>>(
      `/test-cases/${testCaseId}/versions${toQueryString(query)}`,
    ),

  /** 单个版本（**含 snapshot**）。 */
  getTestCaseVersion: (testCaseId: number, versionNo: number) =>
    api.getEnvelope<TestCaseVersionDetail>(`/test-cases/${testCaseId}/versions/${versionNo}`),

  /**
   * 变更记录列表。
   *
   * ⚠️ **不支持 `changeType` 筛选**（O-41 的教训）：第一版就不提供该参数，
   * 从而不可能出现「契约说可选、实现拒绝」的错位。
   */
  listTestCaseChangeLogs: (
    testCaseId: number,
    query: { pageNumber?: number; pageSize?: number } = {},
  ) =>
    api.getEnvelope<PageResult<TestCaseChangeLog>>(
      `/test-cases/${testCaseId}/change-logs${toQueryString(query)}`,
    ),

  // ── 测试执行轮次（TestRunController）────────────────────────────

  /** 创建测试执行轮次。 */
  createTestRun: (testProjectId: number, payload: CreateTestRunPayload) =>
    api.post<TestRunDetail>(`/test-projects/${testProjectId}/runs`, { body: payload }),

  /** 查询测试项目下的执行轮次列表。 */
  listTestRuns: (testProjectId: number) =>
    api.get<TestRunSummary[]>(`/test-projects/${testProjectId}/runs`),

  /** 查询执行轮次详情（含用例执行明细）。 */
  getTestRun: (runId: number) => api.get<TestRunDetail>(`/test-runs/${runId}`),

  /** 记录单条用例的执行结果 / 实际输出 / 关联缺陷。 */
  recordTestRunItem: (runId: number, itemId: number, payload: RecordTestRunItemPayload) =>
    api.patch<TestRunItem>(`/test-runs/${runId}/items/${itemId}`, { body: payload }),

  /** 完结执行轮次。 */
  completeTestRun: (runId: number) => api.post<TestRunDetail>(`/test-runs/${runId}/complete`),
};
