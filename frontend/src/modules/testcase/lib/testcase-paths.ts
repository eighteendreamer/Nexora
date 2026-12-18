/**
 * Nexora_TestCase 的路由路径常量。
 *
 * **集中在这里而不是散落各处**：路径写错（少个 s、层级不对）不会编译失败，
 * 也不会让应用起不来，只在用户点击时 404——而 404 的信息量极低。
 *
 * ## ⚠️ 三个列表入口的路径命名**风格不一致**，这是契约的既成事实
 *
 * | 路径 | 命名 | 说明 |
 * |---|---|---|
 * | `/testcases` | **无连字符** | 池视图（跨项目） |
 * | `/projects/:projectId/testcases` | **无连字符** | 项目内视图 |
 * | `/test-projects/:testProjectId/test-cases` | **有连字符** | 测试项目内视图 |
 *
 * 后端的 `RouteRegistrationTest` 把这三种写法都断言了。
 * **前端不能「统一」它们**——统一会让其中一条 404。
 * 把它们收在本文件里，至少让「不一致」只出现一次。
 */
export const TESTCASE_PATHS = {
  /** 池视图（跨项目用例列表）。 */
  pool: "/testcases",

  /** 项目内用例列表。 */
  projectCases: (projectId: number | string) => `/projects/${projectId}/testcases`,

  /** 测试项目内用例列表。 */
  testProjectCases: (testProjectId: number | string) =>
    `/test-projects/${testProjectId}/test-cases`,

  /** 用例详情。 */
  caseDetail: (testCaseId: number | string) => `/test-cases/${testCaseId}`,

  /** 测试项目详情（套件树 + 用例列表）。 */
  testProjectDetail: (testProjectId: number | string) => `/test-projects/${testProjectId}`,

  /** 测试执行轮次详情。 */
  testRunDetail: (runId: number | string) => `/test-runs/${runId}`,

  /** 测试项目执行报告。 */
  testProjectReport: (testProjectId: number | string) => `/test-projects/${testProjectId}/report`,

  /** 项目详情页内的「测试用例」Tab（由 `testcase-tabs.tsx` 贡献）。 */
  projectTab: (projectId: number | string) => `/projects/${projectId}/testcases`,

  /** 项目详情页内的「套件树」子路由。 */
  projectSuiteTree: (projectId: number | string) => `/projects/${projectId}/testcase-suites`,
} as const;

/**
 * 判断某个路径是否属于本模块（供面包屑与高亮使用）。
 *
 * @param pathname 当前路径
 * @returns 属于本模块返回 `true`
 */
export function isTestCasePath(pathname: string): boolean {
  return (
    pathname === TESTCASE_PATHS.pool ||
    pathname.startsWith("/testcases/") ||
    pathname.startsWith("/test-cases/") ||
    pathname.startsWith("/test-runs/") ||
    pathname.endsWith("/testcases") ||
    pathname.includes("/test-cases") ||
    pathname.endsWith("/testcase-suites")
  );
}
