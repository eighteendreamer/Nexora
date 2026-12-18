/**
 * 用例模块的 queryKey 工厂。
 *
 * **所有 key 都以 `["testcase", ...]` 开头**，因此「失效整个模块的缓存」
 * 只需要 `testCaseKeys.all`。
 *
 * ## 为什么把 queryKey 集中在这个文件
 *
 * 与 M06 的 `use-projects.ts`、M07 的 `use-requirements.ts`、
 * M08 的 `use-tasks.ts` 同一理由：一次写操作往往要失效
 * 「列表 + 详情 + 套件树 + 版本历史 + 变更记录」五类缓存。
 * 若 key 分散在六个文件里，每个写操作都要 import 六个模块才能拼出正确的 key，
 * **漏一个就是「某个视图不刷新」**这类只在特定路径下复现的缺陷。
 */
import type { TestCaseListQuery } from "../api";

export const testCaseKeys = {
  /** 本模块所有缓存的根。写操作一律失效它（宁可多失效，也不要留下不一致的列表）。 */
  all: ["testcase"] as const,

  // ── 用例列表 ────────────────────────────────────────────────────
  lists: () => [...testCaseKeys.all, "list"] as const,
  /** 池视图（跨项目）。 */
  pool: (query: TestCaseListQuery) => [...testCaseKeys.lists(), "pool", query] as const,
  /** 项目内列表（项目由路径决定，因此项目 id 进 key）。 */
  projectList: (projectId: number, query: TestCaseListQuery) =>
    [...testCaseKeys.lists(), "project", projectId, query] as const,
  /** 某测试项目内的用例列表（含「未分组」标志）。 */
  testProjectCaseList: (
    testProjectId: number,
    query: TestCaseListQuery & { ungrouped?: boolean },
  ) => [...testCaseKeys.lists(), "test-project", testProjectId, query] as const,

  // ── 用例详情 ────────────────────────────────────────────────────
  details: () => [...testCaseKeys.all, "detail"] as const,
  detail: (testCaseId: number) => [...testCaseKeys.details(), testCaseId] as const,

  // ── 测试项目与套件树 ────────────────────────────────────────────
  testProjects: () => [...testCaseKeys.all, "test-project"] as const,
  /** 某 M06 项目下的**测试项目**列表（注意与上面的用例列表区分）。 */
  testProjectList: (projectId: number, query: { status?: string }) =>
    [...testCaseKeys.testProjects(), "list", projectId, query] as const,
  testProjectDetail: (testProjectId: number) =>
    [...testCaseKeys.testProjects(), "detail", testProjectId] as const,
  testProjectReport: (testProjectId: number) =>
    [...testCaseKeys.testProjects(), "report", testProjectId] as const,

  suiteTrees: () => [...testCaseKeys.all, "suite-tree"] as const,
  suiteTree: (testProjectId: number) => [...testCaseKeys.suiteTrees(), testProjectId] as const,

  // ── 协作（标签 / 链接 / 附件）───────────────────────────────────
  tags: (testCaseId: number) => [...testCaseKeys.all, "tags", testCaseId] as const,
  links: (testCaseId: number) => [...testCaseKeys.all, "links", testCaseId] as const,
  attachments: (testCaseId: number) => [...testCaseKeys.all, "attachments", testCaseId] as const,

  // ── 历史 ────────────────────────────────────────────────────────
  versions: (testCaseId: number) => [...testCaseKeys.all, "versions", testCaseId] as const,
  changeLogs: (testCaseId: number) => [...testCaseKeys.all, "change-logs", testCaseId] as const,

  // ── 测试执行轮次 ────────────────────────────────────────────────
  runs: () => [...testCaseKeys.all, "runs"] as const,
  testProjectRuns: (testProjectId: number) =>
    [...testCaseKeys.runs(), "test-project", testProjectId] as const,
  runDetail: (runId: number) => [...testCaseKeys.runs(), "detail", runId] as const,
} as const;
