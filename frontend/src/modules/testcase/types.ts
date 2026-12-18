/**
 * Nexora_TestCase 的接口类型。
 *
 * 与 `docs/modules/Nexora_TestCase/04-api-contract.md` 及后端
 * `adapter/input/web/dto/` 对应。**以实现为准**，差异在下面逐条记录。
 *
 * ## 契约与实现的已知差异
 *
 * | 项 | 契约 | 实现 | 本文件的处理 |
 * |---|---|---|---|
 * | 分页参数名 | `page` | **`pageNumber`** | 全部列表接口发 `pageNumber` |
 * | 分页响应 | `PageSlice` | **`PageResult`**（`records`/`page`/`pageSize`/`total`） | 用 `PageResult<T>` |
 * | 嵌套集合字段名 | `records` | **`items`** | 步骤用 `items`（与 M08 的 D60 结论一致：**两个名字并存**） |
 * | 用例列表的 `status` | 可多值 | **单值**（多值 400） | 只发单值 |
 * | `PATCH` 的「清空」 | 传 `null` | **显式的 `clearXxx` 标志** | 用 `clearXxx`（record 无法区分「缺失」与「null」） |
 * | 状态流转响应 | 完整详情 | **`TransitionResponse`** | 返回该类型，由 hook 合并进缓存 |
 * | 附件响应 | 含 `storageKey` | **不含**（敏感值） | 只在登记请求里不传（登记也不传） |
 * | 变更记录筛选 | `changeType` 可选 | **不提供**（O-41 的教训） | 不发该参数，界面也不提供 |
 *
 * ## 三处「契约说可选、实现拒绝」的历史教训（O-41）
 *
 * 契约里写过可选的参数而实现没有，会让前端「按契约发请求 → 400」。
 * M09 的处置是**第一版就不提供**（变更记录的 `changeType`），
 * 从而不可能出现这类错位。
 */

/** 测试项目状态（只有两态，**没有「删除」**——归档即终态）。 */
export type TestProjectStatus = "ACTIVE" | "ARCHIVED";

/**
 * 用例状态（4 态）。
 *
 * ⚠️ `ARCHIVED` 是**终态**：它到任何状态（含自身）的流转都被拒，
 * 且**没有「取消归档」**。因此界面上归档按钮必须走二次确认。
 */
export type TestCaseStatus = "DRAFT" | "ACTIVE" | "DEPRECATED" | "ARCHIVED";

/** 用例类型。 */
export const TEST_CASE_TYPES = ["FUNCTIONAL", "API", "PERFORMANCE", "SMOKE"] as const;
export type TestCaseType = (typeof TEST_CASE_TYPES)[number];
export const TEST_CASE_TYPE_LABELS: Record<TestCaseType, string> = {
  FUNCTIONAL: "功能测试",
  API: "接口测试",
  PERFORMANCE: "性能测试",
  SMOKE: "冒烟测试",
};

/** 自动化状态。 */
export const TEST_CASE_AUTOMATION_STATUSES = ["MANUAL", "AUTOMATED"] as const;
export type TestCaseAutomationStatus = (typeof TEST_CASE_AUTOMATION_STATUSES)[number];
export const TEST_CASE_AUTOMATION_LABELS: Record<TestCaseAutomationStatus, string> = {
  MANUAL: "手工执行",
  AUTOMATED: "已自动化",
};

/** 变更分类（与后端的 `ChangeType` 逐字一致）。 */
export type TestCaseChangeType =
  "CREATED" | "UPDATED" | "STATUS" | "STEPS" | "LINK" | "TAG" | "VERSION";

/** 附件上传状态。 */
export type UploadStatus = "PENDING" | "READY" | "FAILED";

/**
 * 用例详情里的步骤。
 *
 * ⚠️ **没有 `id`**：步骤只接受整组替换，每次保存都会重新生成 id
 * （`02-domain-model.md` §6.1.1）。因此它不能作为列表的 key——
 * 用 `stepNo` 作 key（服务端保证它连续且唯一）。
 */
export interface TestCaseStep {
  stepNo: number;
  action: string;
  testData: string | null;
  expectedResult: string;
}

/** 步骤列表（`{items, total}` 形态）。 */
export interface TestCaseStepList {
  items: TestCaseStep[];
  total: number;
}

/** 测试项目（列表项与详情**共用同一形状**）。 */
export interface TestProject {
  id: number;
  projectId: number;
  name: string;
  description: string | null;
  status: TestProjectStatus;
  version: number;
  caseCount: number;
  suiteCount: number;
  createdAt: string;
  createdByName: string | null;
  updatedAt: string;
}

/** 套件树节点。 */
export interface TestSuiteTreeNode {
  id: number;
  parentId: number | null;
  name: string;
  sortOrder: number;
  depth: number;
  /** 本节点**直接**挂的用例数（不含子树）。 */
  caseCount: number;
  /**
   * 乐观锁版本（**写请求必须回传**）。
   *
   * ⚠️ 它是本轮才加进树响应的：套件的 PATCH / 移动 / 删除都要求 `version`，
   * 而**没有「读单个套件」的端点**——树是拿到它的唯一途径。
   * 契约 §3.4 原本没有这个字段，那意味着前端**无法完成一次合法的套件更新**。
   */
  version: number;
  children: TestSuiteTreeNode[];
}

/** 套件树。 */
export interface TestSuiteTree {
  testProjectId: number;
  items: TestSuiteTreeNode[];
  totalSuites: number;
  /** 未分组用例数（**不是**树里的一个节点）。 */
  ungroupedCount: number;
}

/** 用例列表项。 */
export interface TestCaseSummary {
  id: number;
  code: string;
  projectId: number;
  testProjectId: number;
  testProjectName: string | null;
  testSuiteId: number | null;
  testSuiteName: string | null;
  title: string;
  status: TestCaseStatus;
  priority: string | null;
  priorityLabel: string | null;
  requirementId: number | null;
  taskId: number | null;
  versionNo: number;
  version: number;
  /**
   * 当前用户在该项目内是否治理者。
   *
   * ⚠️ **每个列表项上都有**（O-25 的教训）：M09 的前端有
   * 「选一个项目 → 判断我能不能在里面建用例」这类交互。
   * 若它只在详情接口返回，前端就要**为每个候选项目各调一次详情**。
   */
  governor: boolean;
  updatedAt: string;
  caseType?: TestCaseType;
  automationStatus?: TestCaseAutomationStatus;
}

/** 用例详情。 */
export interface TestCaseDetail extends TestCaseSummary {
  description: string | null;
  precondition: string | null;
  expectedResult: string | null;
  requirementTitle: string | null;
  taskTitle: string | null;
  steps: TestCaseStepList;
  labelIds: number[];
  /**
   * 当前状态下允许的动作（由**状态机**唯一决定）。
   *
   * ⚠️ **它不是权限判定**（与 M07 / M08 逐字同）：
   * 它表达「当前状态下业务上允许什么」，**不含**「用户有没有权限点」。
   * 界面用 `allowedActions` 决定**显示什么按钮**，
   * 用权限点决定**显示什么菜单**——两者都不能省。
   */
  allowedActions: string[];
  createdByName: string | null;
  updatedByName: string | null;
}

/** 状态流转响应。 */
export interface TestCaseTransition {
  id: number;
  status: TestCaseStatus;
  version: number;
  versionNo: number;
  allowedActions: string[];
}

/** 版本列表项（**不含 snapshot**）。 */
export interface TestCaseVersionSummary {
  versionNo: number;
  changeSummary: string | null;
  createdAt: string;
  createdByName: string | null;
}

/** 单个版本（**含 snapshot**）。 */
export interface TestCaseVersionDetail extends TestCaseVersionSummary {
  /** 快照 JSON 文本（服务端**不解析**它，由前端按需渲染）。 */
  snapshot: string;
}

/** 变更记录。 */
export interface TestCaseChangeLog {
  changeType: TestCaseChangeType;
  fieldName: string | null;
  oldValue: string | null;
  newValue: string | null;
  createdAt: string;
  createdByName: string | null;
}

/**
 * 附件。
 *
 * ⚠️ **2026-10-31（O-47）起含 `storageKey`**：三模块（M07/M08/M09）统一口径。
 * 下载 = `storageApi.downloadUrlByKey(key, fileName)` 换一个短时效地址。
 *
 * ⚠️ 早先不返回它，理由是「对象键属敏感值」；那条理由的**前提**是
 * 「服务端能代换临时地址」，而 M09 没有这个入口 ⇒ 附件**没有下载能力**。
 */
export interface TestCaseAttachment {
  id: number;
  fileName: string;
  fileSize: number;
  contentType: string | null;
  /** 对象存储键（`PENDING` 时为 `null`）。⚠️ 换下载地址要用它。 */
  storageKey: string | null;
  uploadStatus: UploadStatus;
  createdAt: string;
  createdByName: string | null;
}

/** 外部链接。 */
export interface TestCaseLink {
  id: number;
  title: string;
  url: string;
  sortOrder: number;
}

/** 删除套件前的影响预览。 */
export interface DeletionImpact {
  testSuiteId: number;
  suiteName: string;
  subtreeSuiteCount: number;
  caseCount: number;
  attachmentCount: number;
}

/** 移动套件的结果。 */
export interface MoveSuiteResult {
  testSuiteId: number;
  previousParentId: number | null;
  newParentId: number | null;
  affectedCount: number;
}

/** 创建用例时的步骤输入（**不含 stepNo**——序号由服务端重排）。 */
export interface StepInput {
  action: string;
  testData: string | null;
  expectedResult: string;
}

/** 创建用例的请求体。 */
export interface CreateTestCasePayload {
  testSuiteId: number | null;
  title: string;
  description: string | null;
  precondition: string | null;
  expectedResult: string | null;
  priority: string | null;
  steps: StepInput[] | null;
  caseType?: TestCaseType;
  automationStatus?: TestCaseAutomationStatus;
}

/**
 * 更新用例的请求体。
 *
 * ⚠️ **`clearXxx` 标志是「清空」的唯一表达**：JSON 里「字段缺失」与
 * 「字段为 `null`」在反序列化后**无法区分**，因此后端用显式标志。
 * 只改标题时**不要**带 `clearXxx`，否则会把描述一起清掉。
 */
export interface UpdateTestCasePayload {
  title?: string;
  description?: string;
  clearDescription?: boolean;
  precondition?: string;
  clearPrecondition?: boolean;
  expectedResult?: string;
  clearExpectedResult?: boolean;
  priority?: string;
  clearPriority?: boolean;
  testSuiteId?: number;
  clearTestSuite?: boolean;
  version: number;
  caseType?: TestCaseType;
  automationStatus?: TestCaseAutomationStatus;
}

// ------------------------------------------------------------ 降级

/**
 * 降级记录（`04-api-contract.md` §1.7）。
 *
 * 类型定义在 `@/lib/api-client` —— 它是**响应信封**的一部分，
 * 各模块只转发、不各写一份（同一规则只能有一个可信实现）。
 */
export type { Degradation } from "@/lib/api-client";

/**
 * 降级来源模块标识。
 *
 * ⚠️ 与后端 `*FacadeAdapter` 里 `Degradation.of(dependency, ...)` 的**第一个参数**逐字一致。
 */
export const DEGRADATION_DEPENDENCIES = {
  ORGANIZATION: "organization",
  PROJECT: "project",
  REQUIREMENT: "requirement",
  TASK: "task",
  SYSTEM: "system",
} as const;

/**
 * 降级影响标识 —— **以后端适配器的实际常量为准**。
 *
 * ## ⚠️ 不要照 `04-api-contract.md` §1.7 开头那张表写
 *
 * 那张表（2026-09 版）写的是 `EMPLOYEE_NAME_UNAVAILABLE` / `LABEL_NAME_UNAVAILABLE` /
 * `REQUIREMENT_TITLE_UNAVAILABLE` / `TASK_TITLE_UNAVAILABLE` —— **一个都不会出现**。
 * 第 95–98 轮补齐适配器时按「用户可见影响」重新命名并落在 §1.7.2 / §1.7.3 的表里，
 * 实际下发的是下面这些 `*_READ_FAILED` / `*_UNRESOLVED` 常量。
 *
 * 判据：**前端只认后端源码里真实存在的字符串**，不认文档里更自然的命名。
 * 按旧名字写 `switch` 会让提示条永远走兜底分支（而且不会报错）。
 */
export const DEGRADATION_IMPACTS = {
  /**
   * 可见项目过多：本次列表**只覆盖其中一部分项目**（M06 的 `truncated`）。
   *
   * ⚠️ 2026-10-31 补：此前这里**没有这个常量**，而 `Nexora_TestCase` 的
   * `ProjectFacadeAdapter` 早就在 `IMPACT_TRUNCATED = "VISIBLE_SCOPE_TRUNCATED"`
   * 定义了它（`truncatedDegradation()`）。于是即使后端把这条降级发出来，
   * 前端也只会走 `sentenceOf` 的 `default` 分支 —— 直接显示后端 `hint`，
   * 而那句 `hint` 说的是「已按「与我相关」过滤」，**本模块并没有这个过滤**
   * （用例没有「分配给我」的概念）。文案与实际行为不符，比没有文案更糟。
   *
   * 守卫：`src/guard/degradation-impact-parity.test.ts` 双向比对两侧清单。
   */
  VISIBLE_SCOPE_TRUNCATED: "VISIBLE_SCOPE_TRUNCATED",
  /** M02 读员工失败：创建人 / 负责人姓名退回原始标识。 */
  EMPLOYEE_READ_FAILED: "EMPLOYEE_READ_FAILED",
  /** M06 读标签失败：`labelId` 无法解析成名称。 */
  LINK_METADATA_UNRESOLVED: "LINK_METADATA_UNRESOLVED",
  /** M06 读项目失败：项目名退回标识。 */
  PROJECT_READ_FAILED: "PROJECT_READ_FAILED",
  /** M06 读项目角色失败：写权限判定降级（§1.7.1，仍待拍板是否改 503）。 */
  PROJECT_ROLE_READ_FAILED: "PROJECT_ROLE_READ_FAILED",
  /** M06 可见项目集合不可用 —— **安全边界**，列表可能整批缺失，不是「少一列」。 */
  VISIBLE_SCOPE_UNAVAILABLE: "VISIBLE_SCOPE_UNAVAILABLE",
  /** M07 读需求失败：关联需求标题退回标识。 */
  REQUIREMENT_READ_FAILED: "REQUIREMENT_READ_FAILED",
  /** M08 读任务失败：关联任务标题退回标识。 */
  TASK_READ_FAILED: "TASK_READ_FAILED",
  /** M04 读优先级标签失败：优先级退回 `P1` 这类原始编码。 */
  PRIORITY_LABEL_READ_FAILED: "PRIORITY_LABEL_READ_FAILED",
  /** 通用「依赖不可用」，仅作兜底。 */
  DEPENDENCY_UNAVAILABLE: "DEPENDENCY_UNAVAILABLE",
} as const;

// ------------------------------------------------------------ 测试执行轮次

/** 测试执行轮次状态。 */
export type TestRunStatus =
  "QUEUED" | "RUNNING" | "IN_PROGRESS" | "COMPLETED" | "FAILED" | "CANCELLED" | "TIMED_OUT";

/** 单条用例执行结果。 */
export type TestRunItemResult = "PENDING" | "PASSED" | "FAILED" | "BLOCKED" | "SKIPPED";

/** 测试执行轮次摘要。 */
export interface TestRunSummary {
  id: number;
  projectId: number;
  testProjectId: number;
  name: string;
  status: TestRunStatus;
  environment: string | null;
  totalCount: number;
  passedCount: number;
  failedCount: number;
  blockedCount: number;
  skippedCount: number;
  pendingCount: number;
  createdBy: string | null;
  createdAt: string;
  completedAt: string | null;
  version: number;
}

/** 测试项目全量执行报告。统计来自后端聚合，不应由分页数据推算。 */
export interface TestProjectReport {
  testProjectId: number;
  runCount: number;
  totalCount: number;
  passedCount: number;
  failedCount: number;
  blockedCount: number;
  skippedCount: number;
  pendingCount: number;
  passRate: number;
  latestRun: TestRunSummary | null;
  /** 全部执行轮次摘要，后端按最新在前返回。 */
  runs: TestRunSummary[];
}

/** 测试执行轮次单条明细。 */
export interface TestRunItem {
  id: number;
  testRunId: number;
  testCaseId: number;
  caseCode: string;
  caseTitle: string;
  result: TestRunItemResult;
  actualResult: string | null;
  defectTaskId: number | null;
  executedBy: string | null;
  executedAt: string | null;
  updatedAt: string;
}

/** 测试执行轮次详情。 */
export interface TestRunDetail extends TestRunSummary {
  items: TestRunItem[];
}

/** 创建测试执行轮次请求体。 */
export interface CreateTestRunPayload {
  name: string;
  environment?: string | null;
  testCaseIds?: number[];
}

/** 记录单条用例执行结果请求体。 */
export interface RecordTestRunItemPayload {
  result?: TestRunItemResult;
  actualResult?: string | null;
  clearActualResult?: boolean;
  defectTaskId?: number;
}
