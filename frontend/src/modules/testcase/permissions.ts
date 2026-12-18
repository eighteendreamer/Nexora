/**
 * Nexora_TestCase 的权限点常量。
 *
 * 与后端 `@RequiresPermission` 的值**逐字一致**（`05-permission-matrix.md` §3），
 * 共 18 个。它们是字符串而不是枚举，与 `api-client` 的 `can()` 入参形状一致。
 *
 * ## 为什么集中在这里而不是散落在页面里
 *
 * 后端已把权限点登记进 `IamPermissionCatalog`，前端这边若各处写字符串字面量，
 * 一个拼写错误（`testcase:status:change` 写成 `testcase:status:change `）
 * **不会报错**——`can()` 只是返回 `false`，表现为「这个按钮永远不显示」，
 * 而排查会从「权限配置错了」开始，方向完全错。
 *
 * ## 18 个权限点里，只有 5 个是「读」
 *
 * `testcase:view` 是唯一的全局读权限点；其余 13 个都是写操作。
 * 这与 M09 的「写操作按前置条件拆成多个端点」一致——
 * **每个高危动作一个独立权限点**，让「谁能归档」可以独立授权
 * （`archive` 与 `status:change` 分开，因为归档**不可逆**）。
 */
export const TESTCASE_PERMISSIONS = {
  /** 查看用例（唯一读权限点）。 */
  VIEW: "testcase:view",

  /** 创建用例。 */
  CREATE: "testcase:create",

  /** 更新用例基本信息 / 替换步骤。 */
  UPDATE: "testcase:update",

  /** 状态流转（提交生效 / 标记过时）。 */
  STATUS_CHANGE: "testcase:status:change",

  /** 发起或取消外部测试执行。 */
  RUN_EXECUTE: "testcase:run:execute",

  /** 归档用例（**高危，不可逆**，独立权限点）。 */
  ARCHIVE: "testcase:archive",

  /** 创建测试项目。 */
  PROJECT_CREATE: "testcase:project:create",

  /** 更新测试项目。 */
  PROJECT_UPDATE: "testcase:project:update",

  /** 归档测试项目（高危）。 */
  PROJECT_ARCHIVE: "testcase:project:archive",

  /** 删除测试项目（高危）。 */
  PROJECT_DELETE: "testcase:project:delete",

  /** 创建测试套件。 */
  SUITE_CREATE: "testcase:suite:create",

  /** 更新 / 移动测试套件。 */
  SUITE_UPDATE: "testcase:suite:update",

  /** 删除测试套件（高危）。 */
  SUITE_DELETE: "testcase:suite:delete",

  /** 整体替换标签。 */
  TAG_REPLACE: "testcase:tag:replace",

  /** 整体替换外部链接。 */
  LINK_REPLACE: "testcase:link:replace",

  /** 关联 / 解除关联需求。 */
  LINK_REQUIREMENT: "testcase:link:requirement",

  /** 关联 / 解除关联任务。 */
  LINK_TASK: "testcase:link:task",

  /** 登记附件。 */
  ATTACHMENT_ADD: "testcase:attachment:add",

  /** 删除附件（高危）。 */
  ATTACHMENT_DELETE: "testcase:attachment:delete",
} as const;

/** 权限点值的联合类型（供需要精确类型的入参使用）。 */
export type TestCasePermission = (typeof TESTCASE_PERMISSIONS)[keyof typeof TESTCASE_PERMISSIONS];
