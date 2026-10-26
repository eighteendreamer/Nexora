/// <reference types="node" />
/**
 * O-33 守卫测试：前端硬编码的后端错误文案 ↔ 后端错误码默认文案。
 *
 * ## 为什么放在前端
 *
 * 这是一条**跨前后端**的守卫。放前端的理由：
 * 1. **失败方是前端** —— 差异要么是前端副本过期，要么是前端该更新；放前端离责任人最近。
 * 2. **CI 里跑得快** —— 它只读后端 Java 源文件（不做任何后端构建/启动），
 *    不必等 Maven 打包，也不会因为后端模块多而变慢。
 * 3. **不需要数据库/Spring 上下文** —— 纯文本解析 + 导入前端常量。
 *
 * ## 比对什么
 *
 * 前端在三份 `types.ts` 里维护了「错误码 → 展示层文案」的映射，用它覆盖后端返回的
 * `message`（后端改文案，界面不变 —— 这就是 O-33）。本测试：
 * - **后端侧**：解析各模块的 `XxxErrorCode.java`，取枚举常量第二个构造参数（默认文案）。
 * - **前端侧**：导入三份 `*_ERROR_MESSAGES` 映射。
 * - **只比对错误码**：以前缀 `PROJECT_` / `REQUIREMENT_` / `TASK_` 开头的键。
 *   同一批文件里的**枚举标签**（`ACTIVE: "活跃"`、`OWNER: "负责人"`）**不参与比对**
 *   —— 它们不是错误码，误把它们算进来正是 O-33 里「283 vs 47」那次数错的来源。
 *
 * ## 差异如何处理
 *
 * 前端这份映射的定位是**展示层文案**（见各 `types.ts` 的注释）：它在后端事实描述之外
 * 补「然后我该做什么」，因此与后端默认文案**有意不同** —— 逐字相等不是目标。
 * 因此每条差异都登记在 {@link KNOWN_DIFFERENCES}：**同时钉住前端与后端两侧的快照**。
 * 任一侧改动（后端改文案、前端改副本、或某条差异消失）都会让本测试失败并指出是哪一条、
 * 两边各是什么 —— 这正是要防的漂移。
 *
 * 若某条差异**没有正当理由**（不是「补建议 / 改写措辞」，而是过期或说错了事实），
 * 必须登记进 {@link UNJUSTIFIED_DIFFERENCES} 并写明原因，不得伪装成正常差异。
 *
 * ## 本守卫**不覆盖**什么
 *
 * - **后端新增错误码而前端没加**：前端映射本来就允许「只覆盖需要解释的码」，
 *   未覆盖的码由 `describeXxxError` 回落到后端 `message`（这是**设计内行为**，不是缺口），
 *   所以本测试不会、也不该因为「后端多了个码」而失败。
 * - **前端删掉某个码的映射**：同样回落后端 `message`，行为正确；仅当该码已在
 *   {@link KNOWN_DIFFERENCES} 登记时会报「登记失效」，提示同步清理清单。
 * - **平台级错误码**（`FORBIDDEN` / `MODULE_DISABLED` / `CONFIRMATION_REQUIRED`）：
 *   它们定义在 Core，不属于本测试解析的三个模块枚举，故不在比对范围。
 * - **文案的语义正确性**：本测试只保证「两侧快照没变」，不判断文案写得好不好。
 */
import { existsSync, readFileSync } from "node:fs";
import path from "node:path";
import process from "node:process";

import { describe, expect, it } from "vitest";

import { DATABASE_ERROR_MESSAGES } from "@/modules/database/lib/database-error-messages";
import { CI_ERROR_MESSAGES } from "@/modules/cicd/lib/ci-error-messages";
import { DEPLOY_ERROR_MESSAGES } from "@/modules/deployment/lib/deploy-error-messages";
import { ARTIFACT_ERROR_MESSAGES } from "@/modules/artifact/lib/artifact-error-messages";
import { BILLING_ERROR_MESSAGES } from "@/modules/billing/lib/billing-error-messages";
import { AI_ERROR_MESSAGES } from "@/modules/ai/lib/ai-error-messages";
import { PLUGIN_ERROR_MESSAGES } from "@/modules/plugin/lib/plugin-error-messages";
import { REPORT_ERROR_MESSAGES } from "@/modules/report/lib/report-error-messages";
import { LOG_ERROR_MESSAGES } from "@/modules/log/lib/log-error-messages";
import { PROJECT_ERROR_MESSAGES } from "@/modules/project/types";
import { REQUIREMENT_ERROR_MESSAGES } from "@/modules/requirement/types";
import { MONITOR_ERROR_MESSAGES } from "@/modules/monitor/lib/monitor-error-messages";
import { NOTIFICATION_ERROR_MESSAGES } from "@/modules/notification/lib/notification-format";
import { TASK_ERROR_MESSAGES } from "@/modules/task/types";

/** 参与比对的模块错误码前缀。平台级码（`FORBIDDEN` 等）不在内。 */
const MODULE_PREFIXES = [
  "PROJECT_",
  "REQUIREMENT_",
  "TASK_",
  "NOTIFICATION_",
  "MONITOR_",
  "LOG_",
  "DATABASE_",
  "CI_",
  "DEPLOY_",
  "ARTIFACT_",
  "REPORT_",
  "BILLING_",
  "AI_",
  "PLUGIN_",
];

/** 后端错误码枚举：默认文案是枚举常量的**第二个**构造参数。 */
const BACKEND_ENUMS = [
  "backend/modules/Nexora_Project/src/main/java/com/nexora/project/domain/ProjectErrorCode.java",
  "backend/modules/Nexora_Requirement/src/main/java/com/nexora/requirement/domain/RequirementErrorCode.java",
  "backend/modules/Nexora_Task/src/main/java/com/nexora/task/domain/TaskErrorCode.java",
  "backend/modules/Nexora_Notification/src/main/java/com/nexora/notification/domain/NotificationErrorCode.java",
  "backend/modules/Nexora_Monitor/src/main/java/com/nexora/monitor/domain/MonitorErrorCode.java",
  "backend/modules/Nexora_Log/src/main/java/com/nexora/log/domain/LogErrorCode.java",
  "backend/modules/Nexora_Database/src/main/java/com/nexora/database/domain/DatabaseErrorCode.java",
  "backend/modules/Nexora_CICD/src/main/java/com/nexora/cicd/domain/CiErrorCode.java",
  "backend/modules/Nexora_Deployment/src/main/java/com/nexora/deployment/domain/DeployErrorCode.java",
  "backend/modules/Nexora_Artifact/src/main/java/com/nexora/artifact/domain/ArtifactErrorCode.java",
  "backend/modules/Nexora_Report/src/main/java/com/nexora/report/domain/ReportErrorCode.java",
  "backend/modules/Nexora_Billing/src/main/java/com/nexora/billing/domain/BillingErrorCode.java",
  "backend/modules/Nexora_AI/src/main/java/com/nexora/ai/domain/AiErrorCode.java",
  "backend/plugins/Nexora_Plugin_API/src/main/java/com/nexora/plugin/domain/PluginErrorCode.java",
];

/**
 * 匹配一条枚举常量：`CODE("CODE", "默认文案", HttpStatus.XXX)`。
 *
 * `\s*` 允许跨行（多行书写，如 `PROJECT_ORGANIZATION_REQUIRED(` 的换行）。
 * 类注释里出现的错误码（如 `PROJECT_API_DEPENDENCY_MISSING`）后面没有 `("…"`，
 * 因此不会被误匹配；构造器声明（`ProjectErrorCode(String code, …)`）同理。
 */
const ENUM_ENTRY =
  /([A-Z][A-Z0-9_]*)\s*\(\s*"([A-Z][A-Z0-9_]*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*,\s*HttpStatus\./g;

/** 从测试文件位置向上找到同时含 `backend/` 与 `frontend/` 的目录（仓库根）。 */
function findRepoRoot(): string {
  let dir = process.cwd();
  for (;;) {
    if (existsSync(path.join(dir, "backend")) && existsSync(path.join(dir, "frontend"))) {
      return dir;
    }
    const parent = path.dirname(dir);
    if (parent === dir) {
      throw new Error(
        `未找到仓库根目录（从 ${process.cwd()} 向上未发现同时含 backend/ 与 frontend/ 的目录）`,
      );
    }
    dir = parent;
  }
}

/** 解析三个后端枚举 → `错误码 → 默认文案`。 */
function parseBackendMessages(): Map<string, string> {
  const out = new Map<string, string>();
  const root = findRepoRoot();
  for (const relative of BACKEND_ENUMS) {
    const source = readFileSync(path.join(root, relative), "utf8");
    for (const match of source.matchAll(ENUM_ENTRY)) {
      out.set(match[2], match[3]);
    }
  }
  return out;
}

/** 汇总三份前端映射 → `错误码 → 前端文案`。 */
function collectFrontendMessages(): Map<string, string> {
  const out = new Map<string, string>();
  const sources: Array<Record<string, string | undefined>> = [
    PROJECT_ERROR_MESSAGES,
    REQUIREMENT_ERROR_MESSAGES,
    TASK_ERROR_MESSAGES,
    NOTIFICATION_ERROR_MESSAGES,
    MONITOR_ERROR_MESSAGES,
    LOG_ERROR_MESSAGES,
    DATABASE_ERROR_MESSAGES,
    CI_ERROR_MESSAGES,
    DEPLOY_ERROR_MESSAGES,
    ARTIFACT_ERROR_MESSAGES,
    REPORT_ERROR_MESSAGES,
    BILLING_ERROR_MESSAGES,
    AI_ERROR_MESSAGES,
    PLUGIN_ERROR_MESSAGES,
  ];
  for (const source of sources) {
    for (const [code, message] of Object.entries(source)) {
      if (message !== undefined) {
        out.set(code, message);
      }
    }
  }
  return out;
}

function isModuleCode(code: string): boolean {
  return MODULE_PREFIXES.some((prefix) => code.startsWith(prefix));
}

/**
 * 已知差异清单：前端文案与后端默认文案不同的每一条都在此登记。
 *
 * 值的语义：`[前端文案, 后端默认文案]` —— **两侧快照**。
 * 任一侧改动都会让守卫失败，强制重新核对（这正是 O-33 要防的「后端改了、界面没改」）。
 *
 * 这些差异为什么是**有意**的：前端这份映射是展示层文案，它在后端事实描述之外补
 * 「然后我该做什么」或改写为更面向用户的措辞（见各 `types.ts` 的注释）。
 * 逐字相等不是目标，但两侧的**快照**必须被显式登记。
 *
 * 不属于上述理由的差异（过期、说错事实）必须登记进 {@link UNJUSTIFIED_DIFFERENCES}。
 */
const KNOWN_DIFFERENCES: Record<string, readonly [frontend: string, backend: string]> = {
  PROJECT_NOT_FOUND: ["项目不存在或你没有访问权限。", "项目不存在或无权访问"],
  PROJECT_ARCHIVED: ["项目已归档，内容为只读。恢复归档后可继续编辑。", "项目已归档，内容只读"],
  PROJECT_NOT_ARCHIVED: ["项目未归档，无需恢复。", "项目未归档，无法恢复"],
  PROJECT_CONCURRENT_MODIFICATION: [
    "该项目已被他人修改，请刷新后重试。",
    "项目已被他人修改，请刷新后重试",
  ],
  PROJECT_ROLE_INSUFFICIENT: ["你在本项目中的角色不足，请联系项目负责人。", "项目内角色不足"],
  PROJECT_LAST_OWNER_REMOVAL: [
    "项目必须至少有一个负责人：请先指定新的负责人。",
    "不能移除或降级项目最后一个负责人",
  ],
  PROJECT_CODE_DUPLICATE: ["该编码在本租户内已被占用，请换一个。", "项目编码已被占用"],
  PROJECT_CODE_INVALID: ["项目编码格式非法（编码创建后不可修改）。", "项目编码格式非法"],
  PROJECT_ORGANIZATION_DISABLED: ["归属企业已停用，不能在其下创建项目。", "归属企业已停用"],
  PROJECT_ORGANIZATION_UNAVAILABLE: [
    "组织服务暂时不可用，无法校验企业与员工，请稍后重试。",
    "组织模块不可用，暂时无法完成该操作",
  ],
  PROJECT_DEPENDENCY_UNAVAILABLE: [
    "依赖服务暂时不可用，请稍后重试。",
    "依赖模块不可用，暂时无法完成该操作",
  ],
  PROJECT_MEMBER_DUPLICATE: ["该员工已经是项目成员。", "该员工已是项目成员"],
  PROJECT_MEMBER_EMPLOYEE_NOT_FOUND: ["员工不存在或不属于本租户。", "员工不存在"],
  PROJECT_MEMBER_EMPLOYEE_INACTIVE: [
    "员工已离职或已禁用，不可加入项目。",
    "员工当前状态不可加入项目（待入职 / 已离职 / 已禁用）",
  ],
  PROJECT_MEMBER_LIMIT_EXCEEDED: ["成员数已达上限，请联系管理员调整。", "项目成员数已达上限"],
  PROJECT_VIEW_LIMIT_EXCEEDED: ["视图数已达上限，请先删除不再使用的视图。", "项目视图数已达上限"],
  PROJECT_DOC_LINK_LIMIT_EXCEEDED: [
    "文档链接数已达上限，请先删除不再使用的链接。",
    "项目文档链接数已达上限",
  ],
  PROJECT_CYCLE_STATE_INVALID: [
    "当前迭代状态不允许该操作（同一时间只能有一个进行中的迭代）。",
    "迭代状态不允许该操作",
  ],
  PROJECT_CYCLE_DATE_INVALID: ["迭代的结束日期不能早于开始日期。", "迭代起止日期非法"],
  PROJECT_VIEW_LAYOUT_INVALID: ["视图布局不在允许的取值内。", "视图布局非法"],
  PROJECT_VIEW_FILTER_INVALID: ["视图筛选条件必须是合法的 JSON 对象。", "视图筛选条件非法"],
  PROJECT_LABEL_CODE_DUPLICATE: ["该标签编码在项目内已存在。", "标签编码在该项目内已存在"],
  PROJECT_LABEL_COLOR_INVALID: ["标签颜色格式非法，须为 #RRGGBB。", "标签颜色格式非法"],
  PROJECT_DOC_LINK_URL_INVALID: ["文档链接必须是 http / https 绝对地址。", "文档链接地址非法"],
  PROJECT_CUSTOM_FIELD_UNKNOWN: [
    "自定义字段定义不存在（可能已被停用或删除）。",
    "自定义字段不存在",
  ],
  PROJECT_CUSTOM_FIELD_DISABLED: ["该自定义字段已停用，无法写入取值。", "自定义字段已停用"],
  PROJECT_CUSTOM_FIELD_REQUIRED_MISSING: [
    "必填的自定义字段未提供取值。",
    "必填自定义字段未提供取值",
  ],
  PROJECT_CUSTOM_FIELD_TYPE_MISMATCH: [
    "自定义字段取值与字段类型不符。",
    "自定义字段取值与类型不符",
  ],
  PROJECT_CUSTOM_FIELD_REFERENCE_INVALID: [
    "自定义字段引用的用户 / 部门 / 项目无效。",
    "自定义字段引用的对象无效",
  ],
  PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE: [
    "取值命中凭据形态，已拒绝写入。",
    "自定义字段取值疑似凭据，拒绝写入",
  ],
  PROJECT_DATA_SCOPE_UNSUPPORTED: [
    "当前数据范围类型（CUSTOM）第一阶段不支持。",
    "当前数据范围类型不受支持",
  ],
  REQUIREMENT_NOT_FOUND: [
    "需求不存在或你没有访问权限。出于安全考虑，两种情况返回同一个提示——请确认链接是否正确，或联系管理员确认你的数据范围。",
    "需求不存在或你没有访问权限",
  ],
  REQUIREMENT_PROJECT_NOT_FOUND: [
    "项目不存在或你没有访问权限。请确认需求归属的项目，或联系管理员确认你的数据范围。",
    "项目不存在或你没有访问权限",
  ],
  REQUIREMENT_PROJECT_REQUIRED: [
    "提交前必须关联项目：没有项目的需求提交后除创建者外没人看得见，评审无法进行。请先补上项目。",
    "提交前必须关联项目",
  ],
  REQUIREMENT_PROJECT_ARCHIVED: [
    "项目已归档，不能写需求。如需继续推进，请先让项目负责人恢复归档。",
    "项目已归档，不能写需求",
  ],
  REQUIREMENT_PROJECT_ROLE_INSUFFICIENT: [
    "你在该项目里的角色不足（需要项目成员及以上）。请联系项目负责人添加你为成员。",
    "项目角色不足",
  ],
  REQUIREMENT_STATUS_TRANSITION_INVALID: [
    "该操作在当前状态下不可用——通常是别人先操作了。已为你刷新最新状态，请确认后重试。",
    "需求状态不允许该操作",
  ],
  REQUIREMENT_SELF_REVIEW_FORBIDDEN: [
    "不能评审自己创建的需求（四眼原则）。请让其他有评审权限的人处理。",
    "不能评审自己创建的需求",
  ],
  REQUIREMENT_CHILDREN_NOT_DONE: [
    "还有子需求未完成或未取消，无法完成本需求。已列出未完成的子需求，请先处理它们，或改用「取消」并选择级联取消。",
    "还有子需求未完成或未取消",
  ],
  REQUIREMENT_HIERARCHY_SELF_PARENT: ["不能把需求移到自己下面。", "不能把需求移到自己下面"],
  REQUIREMENT_HIERARCHY_CYCLE: [
    "不能把需求移到自己的子需求下面——那会形成环，子需求会变成自己的祖先。",
    "不能把需求移到自己的子需求下面",
  ],
  REQUIREMENT_HIERARCHY_CROSS_PROJECT: [
    "子需求必须与父需求属于同一个项目，不支持跨项目移动。",
    "子需求必须与父需求属于同一项目",
  ],
  REQUIREMENT_TREE_DEPTH_EXCEEDED: [
    "需求树深超过上限（史诗 → 需求 → 子需求，最多 3 层）。请换一个层级更浅的父需求。",
    "需求树深超过上限",
  ],
  REQUIREMENT_CHILDREN_LIMIT_EXCEEDED: [
    "该父需求的子需求数已达上限。请拆到另一个父需求下，或先把部分子需求归档。",
    "子需求数已达上限",
  ],
  REQUIREMENT_PRIORITY_INVALID: [
    "优先级不在租户的 PRIORITY 字典中（字典项可能刚被删除）。请重新选择。",
    "优先级不在字典中",
  ],
  REQUIREMENT_CONCURRENT_MODIFICATION: [
    "这条需求已被他人修改，你的修改尚未保存。请选择「刷新最新数据」（放弃我的修改）或「以我的修改覆盖」。",
    "需求已被他人修改，请刷新后重试",
  ],
  REQUIREMENT_COMMENT_DELETED: ["这条评论已被删除。", "评论已删除"],
  REQUIREMENT_COMMENT_NOT_FOUND: ["评论不存在（可能已被删除）。", "评论不存在"],
  REQUIREMENT_ATTACHMENT_NOT_FOUND: ["附件不存在（可能已被删除）。", "附件不存在"],
  REQUIREMENT_ATTACHMENT_LIMIT_EXCEEDED: [
    "附件数已达上限。请先删除不再需要的附件。",
    "附件数已达上限",
  ],
  REQUIREMENT_ATTACHMENT_SIZE_EXCEEDED: ["附件超过大小上限。", "附件超过大小上限"],
  REQUIREMENT_ATTACHMENT_STATUS_INVALID: [
    "附件上传状态不允许该操作（只允许 上传中→可用/失败、失败→重试）。",
    "附件上传状态不允许该操作",
  ],
  REQUIREMENT_TEMPLATE_NOT_FOUND: ["模板不存在或已停用。", "模板不存在或已停用"],
  REQUIREMENT_TEMPLATE_NAME_CONFLICT: [
    "模板名已存在（同一作用域内唯一）。请换一个名字。",
    "模板名已存在",
  ],
  REQUIREMENT_TEMPLATE_DEFAULT_INVALID: [
    "模板的默认值已失效（某个自定义字段的默认取值不再合法）。请修改模板后重试。",
    "模板的默认值已失效",
  ],
  REQUIREMENT_CUSTOM_FIELD_UNKNOWN: ["自定义字段不存在（定义可能已被删除）。", "自定义字段不存在"],
  REQUIREMENT_CUSTOM_FIELD_REQUIRED: ["有必填的自定义字段未填写。", "必填的自定义字段未提供取值"],
  REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID: [
    "自定义字段取值与它的类型不符。",
    "自定义字段取值与类型不符",
  ],
  REQUIREMENT_CUSTOM_FIELD_REFERENCE_INVALID: [
    "自定义字段引用的对象无效（员工或部门可能已停用）。",
    "自定义字段引用的对象无效",
  ],
  REQUIREMENT_CUSTOM_FIELD_SENSITIVE: [
    "自定义字段的取值疑似凭据（密码 / 令牌 / 密钥），已拒绝写入。请改为引用凭据管理系统。",
    "自定义字段取值疑似凭据，拒绝写入",
  ],
  REQUIREMENT_PROJECT_UNAVAILABLE: [
    "项目模块暂时不可用，无法完成该操作。需求列表与详情也依赖它，请稍后重试。",
    "项目模块不可用，暂时无法完成该操作",
  ],
  REQUIREMENT_ORGANIZATION_UNAVAILABLE: [
    "组织模块暂时不可用，无法完成该操作。负责人姓名为空是它的表现之一。",
    "组织模块不可用，暂时无法完成该操作",
  ],
  REQUIREMENT_DICTIONARY_UNAVAILABLE: [
    "字典服务暂时不可用，无法校验优先级。请稍后重试。",
    "字典服务不可用，暂时无法完成该操作",
  ],
  REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE: [
    "自定义字段服务暂时不可用。需求的其它字段不受影响。",
    "自定义字段服务不可用，暂时无法完成该操作",
  ],
  TASK_NOT_FOUND: [
    "任务不存在或你没有访问权限。出于安全考虑，两种情况返回同一个提示——请确认链接是否正确，或联系管理员确认你的数据范围。",
    "任务不存在或你没有访问权限",
  ],
  TASK_STATUS_TRANSITION_INVALID: [
    "该操作在当前状态下不可用——通常是别人先操作了。已为你刷新最新状态，请确认后重试。",
    "任务状态不允许该操作",
  ],
  TASK_VERIFY_ONLY_FOR_BUG: [
    "只有缺陷（Bug）任务有「确认修复」环节。当前任务不是缺陷，因此没有这一步。",
    "只有缺陷任务可以确认修复",
  ],
  TASK_REOPEN_ONLY_FOR_BUG: [
    "只有缺陷（Bug）任务可以「重新打开」。当前任务不是缺陷，如需继续推进请走正常流转。",
    "只有缺陷任务可以重新打开",
  ],
  TASK_VERIFY_SAME_AS_ASSIGNEE: [
    "确认修复需由修复者之外的人执行（四眼原则）。请让其他有「确认修复」权限的同事处理。",
    "不能确认修复自己负责的缺陷",
  ],
  TASK_VERSION_CONFLICT: [
    "这条任务已被他人修改，你的操作尚未生效。请刷新后重试——当前接口不返回最新版本号，因此无法自动合并。",
    "任务已被他人修改，请刷新后重试",
  ],
  TASK_VERSION_MISSING: [
    "写请求必须携带版本号。这通常是前端缺陷，请刷新页面后重试。",
    "写请求必须携带版本号",
  ],
  TASK_PROJECT_ARCHIVED: [
    "项目已归档，任务只读。如需继续推进，请先让项目负责人恢复归档。",
    "项目已归档，不能写任务",
  ],
  TASK_PROJECT_NOT_FOUND: [
    "项目不存在或你没有访问权限。请确认任务归属的项目，或联系管理员确认你的数据范围。",
    "项目不存在或你没有访问权限",
  ],
  TASK_TYPE_CHANGE_NOT_ALLOWED: [
    "该任务当前的类型 / 状态组合不允许变更类型（例如把已验证的缺陷改成普通任务会留下一个非法状态）。",
    "只有待办状态的任务可以修改类型",
  ],
  TASK_PARENT_CROSS_PROJECT: [
    "父任务必须与任务属于同一个项目，不支持跨项目移动。",
    "父任务必须与子任务属于同一项目",
  ],
  TASK_PARENT_SELF: ["不能把任务挂到自己下面。", "不能把任务挂到自己下面"],
  TASK_PARENT_CYCLE: [
    "不能把任务移到自己的子任务下面——那会形成环，子任务会变成自己的祖先。",
    "不能把任务移到自己的子任务下面",
  ],
  TASK_DEPTH_EXCEEDED: [
    "任务层级超过上限（最多 3 层）。请换一个层级更浅的父任务。",
    "任务层级超过上限",
  ],
  TASK_ASSIGNEE_NOT_PROJECT_MEMBER: [
    "负责人必须是项目成员。请先把该员工加进项目，或换一位成员。",
    "负责人必须是项目成员",
  ],
  TASK_CYCLE_NOT_IN_PROJECT: ["迭代不属于这个项目。请重新选择迭代。", "迭代不属于该项目"],
  TASK_REQUIREMENT_NOT_FOUND: ["关联的需求不存在或你没有访问权限。", "需求不存在或你没有访问权限"],
  TASK_REQUIREMENT_PROJECT_MISMATCH: [
    "只能关联同一个项目下的需求（跨项目关联会让可见性判定变得无法解释）。",
    "需求必须与任务属于同一项目",
  ],
  TASK_REQUIREMENT_READ_ONLY: [
    "该需求处于只读状态（已完成或已取消），不能再被关联。",
    "需求已结束，不能新增关联",
  ],
  TASK_LABEL_NOT_IN_PROJECT: ["标签不属于这个项目（标签是项目内私有的）。", "标签不属于该项目"],
  TASK_COMMENT_NOT_FOUND: ["评论不存在（可能已被删除）。", "评论不存在"],
  TASK_COMMENT_REPLY_DEPTH: ["只支持一级回复：不能回复一条回复。", "只支持对顶层评论的一级回复"],
  TASK_ATTACHMENT_NOT_FOUND: ["附件不存在（可能已被删除）。", "附件不存在"],
  TASK_ATTACHMENT_TOO_LARGE: ["附件超过大小上限。", "附件超过大小上限"],
  TASK_ATTACHMENT_STATUS_INVALID: [
    "附件上传状态不允许该操作（只允许 上传中→可用/失败、失败→重试）。",
    "附件上传状态不允许该操作",
  ],
  TASK_WORK_LOG_NOT_FOUND: ["工时记录不存在（可能已被删除）。", "工时记录不存在"],
  TASK_WORK_LOG_HOURS_INVALID: [
    "工时数值非法（必须为正数，且不超过一天的上限）。",
    "单条工时必须在 0 到 24 小时之间",
  ],
  TASK_WORK_LOG_DATE_IN_FUTURE: [
    "工时日期不能是未来——尚未发生的时间不能被登记。",
    "工时日期不能晚于今天",
  ],
  TASK_CUSTOM_FIELD_INVALID: [
    "自定义字段取值与它的类型不符，或引用的对象无效。",
    "自定义字段取值不合法",
  ],
  TASK_PERMISSION_DENIED: [
    "你在该项目里的角色不足（需要项目成员及以上）。请联系项目负责人添加你为成员。",
    "没有执行该操作的权限",
  ],
  // ── M20 Nexora_Notification（2026-10-10 加入守卫）──────────────────
  // ⚠️ 前端文案在「后端事实」之外补「**然后我该做什么**」——
  //    例如后端只说「模板码已存在」，而用户需要知道「它是工作流引用的键，不能重复」。
  NOTIFICATION_TEMPLATE_CODE_DUPLICATE: [
    "模板码已存在。换一个码，或直接编辑已有模板 —— 模板码是工作流引用的键，不能重复。",
    "模板码已存在",
  ],
  NOTIFICATION_VERSION_CONFLICT: [
    "这条记录已被他人修改，你的操作尚未生效。请刷新后重试。",
    "记录已被他人修改，请刷新后重试",
  ],
  NOTIFICATION_WEBHOOK_URL_INVALID: [
    "Webhook 地址非法 —— 必须是 https://，且不能带用户名密码（凭据请填「凭据引用」）。",
    "Webhook 地址非法（必须为 https 且不含凭据）",
  ],
  NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED: [
    "本接口只接受「凭据引用」（键名），不接受密码 / 密钥本身 —— 请把凭据存进密钥管理，这里只填它的名字。",
    "本接口不接受凭据字段，请使用 credentialRef",
  ],
  NOTIFICATION_CATEGORY_INVALID: [
    "分类格式非法 —— 它必须是模板码的第一段（小写字母开头，只含小写字母、数字与连字符）。",
    "偏好分类格式非法",
  ],
  NOTIFICATION_PROVIDER_NOT_CONFIGURED: [
    "这个渠道还没有可用的 Provider。请先在「Provider」页配一个（启用 + 填凭据引用）。",
    "该渠道尚未配置可用的 Provider",
  ],
  // ── M12 Nexora_Monitor（2026-10-12 加入守卫）──────────────────────
  // ⚠️ 前端文案在「后端事实」之外补「**然后我该做什么**」——
  //    例如后端只说「探测目标解析到内网地址，已拒绝」，而用户需要知道
  //    「这是 SSRF 防护，换公网地址」。
  MONITOR_PROBE_TARGET_BLOCKED: [
    "目标解析到内网 / 回环 / 链路本地地址，平台不会向内网发起探测（SSRF 防护）。请改用公网可达的地址。",
    "探测目标解析到内网地址，已拒绝",
  ],
  MONITOR_PROBE_TARGET_DUPLICATE: [
    "同一类型、同一目标的探测已存在。到列表里找到它改，而不是新建第二条 —— 重复的探测会让同一目标被探测两次。",
    "该探测目标已存在",
  ],
  MONITOR_PROBE_TIMEOUT_INVALID: [
    "超时必须短于探测间隔：否则上一轮还没结束，下一轮就开始了。",
    "超时必须短于探测间隔",
  ],
  MONITOR_PROBE_SERVER_REQUIRED: [
    "TCP / PORT 探测必须指定服务器（HTTP 可以不填 —— 它探的就是那个地址本身）。",
    "该类型的探测必须指定服务器",
  ],
  MONITOR_RULE_SOURCE_MISMATCH: [
    "规则的「来源」与条件字段对不上：指标规则只填指标 + 比较符 + 阈值，探测规则只填探测项。",
    "规则类型与它的条件字段不匹配",
  ],
  MONITOR_RULE_CHANNEL_INVALID: [
    "通知渠道不能为空、也不能重复。渠道名以通知模块的 Provider 为准。",
    "通知渠道非法（不能为空，也不能重复）",
  ],
  MONITOR_METRIC_QUERY_INVALID: [
    "指标查询参数不对：maxPoints 与 granularity 只能给一个；按维度的指标必须给 dimension。",
    "指标查询参数非法",
  ],
  MONITOR_VERSION_CONFLICT: [
    "这条记录已被他人修改，你的操作尚未生效。请刷新后重试。",
    "记录已被他人修改，请刷新后重试",
  ],
  MONITOR_SERVER_NOT_FOUND: [
    "服务器不存在，或它不属于当前租户。请回到总览重新选择一台。",
    "服务器不存在或不属于本租户",
  ],
  // ── M13 Nexora_Log（2026-10-13 加入守卫）────────────────────────
  // ⚠️ 与 M12 同款：前端文案在「后端事实」之外补「**然后我该做什么**」——
  //    例如后端只说「日志类型不可修改」，而用户需要知道答案是
  //    「新建一条并停用旧的」。
  LOG_SOURCE_KIND_IMMUTABLE: [
    "日志类型不可修改：换类型 = 新建一条源并停用旧的 —— 请「新建」而不是改这条。",
    "日志类型不可修改（请新建一条并停用旧的）",
  ],
  LOG_SOURCE_KIND_MISMATCH: [
    "按类型恰好填一个：SYSTEMD 填系统单元名、FILE 填绝对路径、DOCKER 填容器名；其余两个留空。",
    "日志类型与配置字段不匹配（按类型恰好填一个）",
  ],
  LOG_SOURCE_TARGET_INVALID: [
    "目标参数不合法：单元名只允许字母数字与 @ . _ -；路径必须是绝对路径且不含换行；容器名首字符不能是 -。",
    "日志源的目标参数非法",
  ],
  LOG_SOURCE_NAME_DUPLICATE: [
    "这台服务器上已经有同名的源了 —— 到列表里找到它改，而不是新建第二条。",
    "同一服务器内已存在同名日志源",
  ],
  LOG_SOURCE_INTERVAL_INVALID: [
    "采集间隔必须在 30 到 3600 秒之间：更密会造成 SSH 风暴，更疏基本没有意义。",
    "采集间隔必须在 30 到 3600 秒之间",
  ],
  LOG_RULE_CONDITION_MISMATCH: [
    "条件与模式不匹配：「日志条数」不需要匹配模式；「关键字 / 正则」必须填写。",
    "条件类型与匹配模式不匹配（VOLUME 不需要模式）",
  ],
  LOG_RULE_PATTERN_INVALID: [
    "正则写错了（编译失败）：存进去会让每一次评估都失败 —— 请先在本地验证正则。",
    "匹配模式非法（正则编译失败或超长）",
  ],
  LOG_RULE_PARAM_INVALID: [
    "规则参数越界：回看窗口 60–3600 秒、阈值 1–100000、冷却 0–1440 分钟。",
    "规则参数越界（窗口 60–3600 秒 / 阈值 1–100000 / 冷却 0–1440 分）",
  ],
  LOG_RULE_CHANNEL_INVALID: [
    "通知渠道不能为空、不能重复、单个不超过 16 字符。",
    "通知渠道非法（不能为空、不能重复、单个不超过 16 字符）",
  ],
  LOG_QUERY_INVALID: [
    "查询参数不对：时间区间跨度超出上限时请缩小范围；起始时间不能晚于结束时间。",
    "查询参数非法（时间区间或条数上限）",
  ],
  LOG_VERSION_CONFLICT: [
    "这条记录已被他人修改，你的操作尚未生效。请刷新后重试。",
    "数据已被他人修改，请刷新后重试",
  ],
  DATABASE_CONNECTION_NOT_FOUND: [
    "这条连接不存在（可能已被删除，或不属于当前租户）—— 刷新列表看看；不要反复重试。",
    "数据库连接不存在",
  ],
  DATABASE_CONNECTION_NAME_DUPLICATE: [
    "已有同名的连接 —— 到列表里找到它改，而不是新建第二条（软删的旧连接不占名字）。",
    "已存在同名数据库连接",
  ],
  DATABASE_CONNECTION_DISABLED: [
    "这条连接处于停用状态 —— 在列表里「启用」它，或换一条连接执行。（测试连接不受停用影响）",
    "该连接已停用（先启用再执行）",
  ],
  DATABASE_CONNECTION_KIND_IMMUTABLE: [
    "数据库类型不可修改：换类型 = 新建一条连接并停用旧的 —— 请「新建」而不是改这条。",
    "连接类型不可修改（请新建连接）",
  ],
  DATABASE_CONNECTION_TARGET_INVALID: [
    "连接目标不合法：主机名不能带 ? / 空格；端口 1–65535；库名不含引号；SSL 档位取下拉里的值。",
    "连接目标参数非法",
  ],
  DATABASE_CREDENTIAL_REQUIRED: [
    "新建连接必须同时提供账号与密码（平台将用它对连接目标库）。",
    "新建连接必须提供数据库凭据",
  ],
  DATABASE_CREDENTIAL_INVALID: [
    "账号与密码必须成对提供（轮换时也一样）—— 半对更新会产生「账号换了密码没换」，因此形状上拒绝。",
    "数据库凭据非法（账号与密码需成对提供）",
  ],
  DATABASE_SERVER_NOT_FOUND: [
    "所选服务器不存在或不属于当前租户 —— 到「服务器」页确认后重选，或先留空（服务器只是标注）。",
    "服务器不存在",
  ],
  DATABASE_SQL_NOT_ALLOWED: [
    "SQL 被只读检查器拒绝 —— 看消息里的规则号（R1–R6）对照下方说明修正；平台只允许单条只读语句。",
    "该 SQL 不在只读白名单内",
  ],
  DATABASE_SQL_TOO_LARGE: [
    "SQL 超过 64 KB 上限 —— 去掉大段注释或不必要的内容再试。",
    "SQL 过长（上限 64 KB）",
  ],
  DATABASE_AUTH_FAILED: [
    "目标库拒绝了这个账号 —— 到连接编辑里核对账号与密码（也可能是目标库把该账号锁了）。",
    "目标库拒绝该凭据",
  ],
  DATABASE_CONNECT_FAILED: [
    "连不上目标库 —— 先在连接页「测试连接」定位：网络不通 / 端口错 / 库名不存在都会落在这里。",
    "无法连接到目标库",
  ],
  DATABASE_METADATA_FAILED: [
    "读取目标库结构失败 —— 树是实时读的；先「测试连接」把连接测通，再回来浏览。",
    "读取目标库结构失败",
  ],
  DATABASE_QUERY_TIMEOUT: [
    "查询超过时限被服务器中止 —— 加 WHERE / LIMIT 收窄范围，或请管理员调整超时上限（见页面上的当前上限）。",
    "查询超时（已中止）",
  ],
  DATABASE_QUERY_FAILED: [
    "目标库执行报错 —— 消息里是目标库的原文，按它的提示改 SQL（表名 / 列名拼写最常见）。",
    "目标库执行失败",
  ],
  DATABASE_VERSION_CONFLICT: [
    "这条连接已被他人修改，你的操作尚未生效。请刷新后重试。",
    "连接已被他人修改，请刷新后重试",
  ],
  // ── M14 Nexora_CICD（2026-10-14 加入守卫）──────────────────────
  // ⚠️ 与 M12/M13/M17 同款：前端文案在「后端事实」之外补「**然后我该做什么**」——
  //    例如后端只说「流水线定义不合法」，而用户需要知道
  //    「至少要有一个 stage、每 stage 至少一个 step」。
  CI_REPOSITORY_NOT_FOUND: [
    "仓库不存在（可能已被删除，或不属于当前租户）—— 刷新列表看看，不要反复重试。",
    "仓库不存在",
  ],
  CI_REPOSITORY_DISABLED: [
    "这个仓库已停用 —— 到「仓库」页启用它。注意：外部 webhook 侧是静默忽略（返回 202 但不触发），所以「没反应」可能就是这个原因。",
    "该仓库已停用（先启用）",
  ],
  CI_REPOSITORY_NAME_DUPLICATE: [
    "已有同名的仓库 —— 到列表里找到它改，而不是新建第二条。",
    "已存在同名仓库",
  ],
  CI_PIPELINE_NOT_FOUND: [
    "流水线不存在（可能已被删除，或不属于当前租户）—— 刷新列表看看。",
    "流水线不存在",
  ],
  CI_PIPELINE_NAME_DUPLICATE: [
    "这个仓库下已有同名流水线 —— 到列表里找到它改，而不是新建第二条。",
    "该仓库下已存在同名流水线",
  ],
  CI_PIPELINE_DISABLED: [
    "流水线已停用 —— 先在详情页启用再触发（手动 / Webhook / 定时三种触发都会被它挡住）。",
    "该流水线已停用（先启用再触发）",
  ],
  CI_YAML_INVALID: [
    "YAML 无法解析 —— 消息里带「第 N 行第 M 列」，按位置改；你的编辑内容没有被清空。",
    "流水线定义无法解析",
  ],
  CI_YAML_FORBIDDEN_SYNTAX: [
    "平台不支持 YAML 锚点（&）/ 别名（*）/ 类型标签（!!）—— 需要复用时请把写法展开。",
    "流水线定义包含平台不支持的语法（锚点 / 别名 / 类型标签）",
  ],
  CI_DEFINITION_INVALID: [
    "定义不合法：至少要有一个 stage、每个 stage 至少一个 step；步骤名不能重复；触发至少要启用一种。",
    "流水线定义不合法",
  ],
  CI_RUN_NOT_FOUND: ["运行记录不存在（可能已被保留期清理，或不属于当前租户）。", "运行记录不存在"],
  CI_RUN_ALREADY_RUNNING: [
    "这条流水线已有运行中的 run（编号见后端消息）—— 到「运行」列表找到它，等它结束或先取消它。",
    "该流水线已有运行中的 run",
  ],
  CI_RUN_ALREADY_FINISHED: [
    "这次运行已经结束了 —— 要再跑一次请用「重试」（它会创建一个新的运行）。",
    "该运行已结束（重试请新建运行）",
  ],
  CI_RUNNER_SERVER_NOT_FOUND: [
    "执行器服务器不存在了 —— 到「执行器」页确认它还在（M10 里可能已被删除），再改流水线的执行器。",
    "执行器服务器不存在（可能已被删除）",
  ],
  CI_VERSION_CONFLICT: [
    "这条记录已被他人修改，你的改动尚未保存 —— 点「重新载入」拉取最新定义（未保存的改动会丢失）。",
    "数据已被他人修改（刷新后重试）",
  ],
  CI_SECRET_KEY_CONFLICT: [
    "这个名字已被变量或秘密占用 —— 两者不能同名（防写错名字的静默陷阱），换一个名字。",
    "同名键已被变量 / 秘密占用（两者不能同名）",
  ],
  CI_SECRET_INVALID: [
    "秘密不合法：键名须形如 ABC_1（大写字母开头，只含大写字母 / 数字 / 下划线）；值不能含换行或 NUL，且不超过上限。",
    "秘密非法（键名形状或值含非法字符）",
  ],
  CI_VARIABLE_INVALID: [
    "变量不合法：键名须形如 ABC_1（大写字母开头，只含大写字母 / 数字 / 下划线）；值不能含换行或 NUL，且不超过上限。",
    "变量非法（键名形状或值含非法字符）",
  ],
  // ── M15 Nexora_Deployment（2026-10-19 加入守卫）──────────────────────
  // ⚠️ 与 M14 同款：前端在「后端事实」之外补「**然后我该做什么**」。
  // ⚠️ 20 个码里映射 19 个 —— `DEPLOY_STEP_DANGEROUS_COMMAND` **刻意不映射**：
  //    它发生在**执行期**（HTTP 响应早已是 202），页面上它是阶段时间线里的一行文本，
  //    不是 API 错误码（`07` §8.3）。
  DEPLOY_ENVIRONMENT_NOT_FOUND: [
    "这个部署环境不存在（可能已被删除）—— 刷新页面看看。",
    "部署环境不存在",
  ],
  DEPLOY_ENVIRONMENT_NAME_DUPLICATE: ["已存在同名环境 —— 换一个名字。", "已存在同名部署环境"],
  DEPLOY_TARGET_NOT_FOUND: [
    "这个部署目标不存在（可能已被删除）—— 刷新页面看看。",
    "部署目标不存在",
  ],
  DEPLOY_TARGET_NAME_DUPLICATE: [
    "这个环境下已有同名目标 —— 换一个名字。",
    "该环境下已存在同名部署目标",
  ],
  DEPLOY_TARGET_DISABLED: [
    "这个部署目标已停用 —— 先启用它再发布。",
    "该部署目标已停用（先启用再发布）",
  ],
  DEPLOY_NAME_INVALID: [
    "名称不合法：不能为空、不超过 64 个字符、不能含换行或控制字符。",
    "名称不合法（非空、≤64 字符、无控制字符）",
  ],
  DEPLOY_TARGET_PATH_INVALID: [
    "部署目录不合法：必须是绝对路径（以 `/` 开头）、不能含 `..`、不能含换行、不超过 512 字符。",
    "部署目录必须是绝对路径、不含 `..`、不含换行",
  ],
  DEPLOY_TARGET_COMMAND_INVALID: [
    "命令不合法：部署命令不能为空、所有命令都不能含 NUL 字符、长度不超过配置上限。",
    "命令不合法（不能为空、不得含 NUL、不得超长）",
  ],
  DEPLOY_TARGET_HEALTH_INVALID: [
    "健康检查参数越界：重试 1–10 次、间隔 1–60 秒，且「重试 × (30 秒 + 间隔)」不能超过总时长上限。",
    "健康检查参数越界（重试 1–10、间隔 1–60 秒，且总时长不得超过上限）",
  ],
  DEPLOY_RELEASE_NOT_FOUND: ["这条发布不存在 —— 刷新页面看看。", "发布单不存在"],
  DEPLOY_RELEASE_ALREADY_ACTIVE: [
    "这个目标已有一条未结束的发布（编号见下方消息）—— 先处理它（取消或等它结束）。",
    "该部署目标已有进行中的发布",
  ],
  DEPLOY_RELEASE_STATE_INVALID: [
    "当前状态不允许这个操作 —— 刷新页面看最新状态（执行中的发布不能取消，结束后可发起回滚）。",
    "当前状态不允许该操作",
  ],
  DEPLOY_SELF_APPROVAL: [
    "不能审批自己发起的发布（四眼原则）—— 请让其他人处理。",
    "不能审批自己发起的发布（四眼原则）—— 请让其他人处理",
  ],
  DEPLOY_BACKUP_REQUIRED: [
    "受保护环境的发布必须先配置备份命令 —— 到「部署目标」页补上备份命令再发起。",
    "受保护环境的发布必须先配置备份命令（否则无法回退）",
  ],
  DEPLOY_VERSION_CONFLICT: [
    "这条记录已被他人修改，你的操作尚未生效 —— 刷新后重试。",
    "数据已被他人修改（刷新后重试）",
  ],
  DEPLOY_VERSION_LABEL_INVALID: [
    "版本号只允许字母 / 数字 / `.` `_` `+` `-`，且不超过 64 个字符。",
    "版本号只允许字母 / 数字 / `.` `_` `+` `-`，且不超过 64 个字符",
  ],
  DEPLOY_ARTIFACT_REF_INVALID: [
    "制品引用不能包含空格，且不超过 512 个字符。",
    "制品引用不能含空白字符，且不超过 512 个字符",
  ],
  DEPLOY_SERVER_NOT_FOUND: [
    "部署目标指向的服务器不存在（可能已在服务器模块里被删除）—— 到「部署目标」页改指向。",
    "部署目标指向的服务器不存在（可能已被删除）",
  ],
  DEPLOY_EXECUTOR_UNAVAILABLE: [
    "执行通道当前不可用（服务器模块缺失或不可达）—— 这是平台侧问题，请联系管理员。",
    "执行通道当前不可用（服务器模块缺失或不可达）",
  ],
  // ── M16 Nexora_Artifact（2026-10-20 加入守卫）────────────────────────
  // ⚠️ 与 M14/M15 同款：前端在「后端事实」之外补「**然后我该做什么**」。
  // ⚠️ 20 个码里映射 19 个 —— `ARTIFACT_STORAGE_KEY_REQUIRED` **刻意不映射**：
  //    它只可能来自「前端漏传 storageKey」，那是**程序错误**（用户永远看不到），
  //    给它写文案等于给一个不存在的用户场景做翻译（07 §7.3）。
  ARTIFACT_REPOSITORY_NOT_FOUND: [
    "制品仓库不存在。请刷新仓库列表；若刚被删过，它可能已不在本租户下。",
    "制品仓库不存在",
  ],
  ARTIFACT_REPOSITORY_NAME_DUPLICATE: [
    "已存在同名制品仓库。换个名字，或直接编辑已有的那个仓库。",
    "已存在同名制品仓库",
  ],
  ARTIFACT_REPOSITORY_DISABLED: [
    "该仓库已停用。先到「制品仓库」页把它启用，或登记到别的仓库；已登记的制品不受影响。",
    "该仓库已停用（不再接受新制品）",
  ],
  ARTIFACT_REPOSITORY_KIND_LOCKED: [
    "仓库类型建后不可改。请新建一个另一种类型的仓库（OCI 与文件不能混在同一个仓库里）。",
    "仓库类型建后不可改（请新建一个仓库）",
  ],
  ARTIFACT_NOT_FOUND: [
    "制品不存在。它可能已被删除；已删除的制品不再出现在列表与详情里。",
    "制品不存在",
  ],
  ARTIFACT_VERSION_EXISTS: [
    "该仓库下已存在这个版本。版本不可覆盖 —— 请换一个版本号（例如加构建号 `-b2`）。",
    "该仓库下已存在这个版本（版本不可覆盖，请发新版本）",
  ],
  ARTIFACT_ALREADY_DELETED: [
    "该制品已被删除。刷新页面查看最新状态；删除是一次性的。",
    "该制品已被删除",
  ],
  ARTIFACT_NAME_INVALID: [
    "名称不合法。名称不能为空、不超过 64 字符、不含控制字符。",
    "名称不合法（非空、≤64 字符、无控制字符）",
  ],
  ARTIFACT_VERSION_INVALID: [
    "版本号不合法。只允许字母 / 数字 / `.` `_` `+` `-`，且不超过 64 个字符（例如 `1.2.3` 或 `1.2.3-rc.1`）。",
    "版本号只允许字母 / 数字 / `.` `_` `+` `-`，且不超过 64 个字符",
  ],
  ARTIFACT_CHECKSUM_INVALID: [
    "校验和不合法。sha256 必须是 64 位十六进制；由前端对文件计算（上传对话框会自动算）。",
    "校验和必须是 64 位十六进制（sha256）",
  ],
  ARTIFACT_SIZE_INVALID: [
    "文件大小越界。上限见「限额」（默认 2 GiB，租户可收紧）；超过上限请改用分片或外部制品库。",
    "文件大小越界",
  ],
  ARTIFACT_FILE_TYPE_INVALID: [
    "文件类型不合法。只能是 JAR / ZIP / TAR / BINARY / APK / DEB / RPM 之一。",
    "文件类型必须是 JAR / ZIP / TAR / BINARY / APK / DEB / RPM 之一",
  ],
  ARTIFACT_OCI_COORDINATE_INVALID: [
    "OCI 坐标不合法。四段（registry / project / repository / tag）都要填，且不能含空白。",
    "OCI 坐标需要 registry / project / repository / tag 四段且不含空白",
  ],
  ARTIFACT_KIND_MISMATCH: [
    "制品类型与仓库类型不一致。OCI 仓库只收镜像坐标，文件仓库只收文件 —— 请换一个匹配的仓库。",
    "制品类型与仓库类型不一致（OCI 仓库只收镜像坐标）",
  ],
  ARTIFACT_STORAGE_NOT_READY: [
    "字节还没到齐。等上传完成（状态变成 READY）再点「登记」；文件大时请稍等片刻。",
    "对象存储里还没有这个文件的完整字节（先完成上传再登记）",
  ],
  ARTIFACT_STORAGE_UNAVAILABLE: [
    "对象存储模块当前不可用。这是平台侧问题（缺少存储模块），不是你填错了 —— 请联系平台管理员。",
    "对象存储模块当前不可用（平台侧问题，请联系管理员）",
  ],
  ARTIFACT_SOURCE_RUN_NOT_FOUND: [
    "来源构建不存在或不属于本租户。检查 run id；留空也是允许的（只是少了溯源信息）。",
    "来源构建运行不存在或不属于本租户",
  ],
  ARTIFACT_RETENTION_INVALID: [
    "保留天数越界。填 0 表示永久保留；上限见「限额」。",
    "保留天数必须在 0（永久）到上限之间",
  ],
  ARTIFACT_VERSION_CONFLICT: [
    "数据已被他人修改。刷新页面拿到最新版本号后重试。",
    "数据已被他人修改（刷新后重试）",
  ],
  // ── M18 Nexora_Report（2026-10-20 加入守卫）────────────────────────
  // ⚠️ 与 M14/M15/M16 同款：前端在「后端事实」之外补「**然后我该做什么**」。
  // ⚠️ 22 个码**全部映射**（与 M16 的 19/20 不同：这里没有「用户永远看不到」的码）。
  REPORT_DATASET_NOT_FOUND: ["数据集不存在。请刷新列表；它可能已被删除。", "数据集不存在"],
  REPORT_DATASET_NAME_DUPLICATE: [
    "已存在同名数据集。换个名字，或编辑已有的那个。",
    "已存在同名数据集",
  ],
  REPORT_DATASET_NOT_VALIDATED: [
    "数据集还没校验。先点「校验」（它会真的连库试跑一次）。",
    "数据集尚未校验 —— 请先点「校验」再渲染",
  ],
  REPORT_DATASET_IN_USE: [
    "这个数据集仍被图表引用。先删掉或改指向那些图表，再删数据集。",
    "该数据集仍被图表引用（请先删除或改指向那些图表）",
  ],
  REPORT_CHART_NOT_FOUND: ["图表不存在。它可能已被删除。", "图表不存在"],
  REPORT_CHART_NAME_DUPLICATE: ["已存在同名图表。换个名字。", "已存在同名图表"],
  REPORT_DASHBOARD_NOT_FOUND: ["看板不存在。它可能已被删除。", "看板不存在"],
  REPORT_DASHBOARD_NAME_DUPLICATE: ["已存在同名看板。换个名字。", "已存在同名看板"],
  REPORT_DASHBOARD_ITEM_INVALID: [
    "看板里有图表已被删除。把它从布局里去掉再保存。",
    "看板里引用了不存在或已删除的图表",
  ],
  REPORT_VERSION_CONFLICT: [
    "数据已被他人修改。刷新页面拿到最新版本号后重试。",
    "数据已被他人修改（刷新后重试）",
  ],
  REPORT_ALREADY_DELETED: ["该对象已被删除。刷新页面查看最新状态。", "该对象已被删除"],
  REPORT_NAME_INVALID: [
    "名称不合法（非空、≤64 字符、无控制字符）。",
    "名称不合法（非空、≤64 字符、无控制字符）",
  ],
  REPORT_SQL_INVALID: [
    "SQL 不合法（不能为空、≤20000 字符）。",
    "SQL 不合法（非空、≤20000 字符、不得含 NUL）",
  ],
  REPORT_PARAMETER_INVALID: [
    "参数定义不合法（名字以字母或下划线开头、类型 TEXT/NUMBER、不得重名）。",
    "参数定义不合法（名字须匹配 [A-Za-z_][A-Za-z0-9_]*、类型 TEXT/NUMBER、不得重名、最多 20 个）",
  ],
  REPORT_PARAMETER_MISSING: ["缺少必填参数的取值。填上再运行。", "缺少必填参数的取值"],
  REPORT_METRIC_INVALID: [
    "度量配置不合法（1–5 个、聚合限 SUM/AVG/COUNT/MIN/MAX）。",
    "度量配置不合法（1–5 个、聚合限 SUM/AVG/COUNT/MIN/MAX）",
  ],
  REPORT_METRIC_NOT_NUMERIC: [
    "度量字段不是数字列。换一个数字列，或在 SQL 里 CAST。",
    "度量字段必须是数字列（目标库给的类型不是 NUMBER）",
  ],
  REPORT_CHART_TYPE_INVALID: [
    "图表类型与维度 / 度量的数量不搭。按搭配表调整（例如饼图要 1 维度 1 度量）。",
    "图表类型不合法，或与维度 / 度量的数量不搭（搭配表见接口文档）",
  ],
  REPORT_COLUMN_NOT_FOUND: [
    "引用的列不在数据集的列快照里。数据集可能改过 SQL —— 重新校验并检查维度 / 度量。",
    "引用的列不在数据集的列快照里（数据集可能改过 SQL）",
  ],
  REPORT_LAYOUT_INVALID: [
    "布局不合法（12 列网格：x+w ≤ 12、同一图表不得重复）。",
    "布局不合法（12 列网格：x∈[0,11]、w∈[1,12]、x+w≤12、同一图表不得重复）",
  ],
  REPORT_CONNECTION_NOT_FOUND: [
    "数据库连接不存在或不属于本租户。换一个连接。",
    "数据库连接不存在或不属于本租户",
  ],
  REPORT_DATABASE_UNAVAILABLE: [
    "数据库模块不可用（平台侧问题，不是你填错了）—— 请联系平台管理员。",
    "数据库模块当前不可用（平台侧问题，请联系管理员）",
  ],
  // ── M21 Nexora_Billing（2026-10-20 加入守卫）────────────────────────
  // ⚠️ 23 个码**全部映射**（含实现期补的 BILLING_VERSION_CONFLICT）。
  // ⚠️ 本模块的差异几乎都是「补一句接下来点哪里」——
  //    计费的错误几乎都发生在**操作链的中间**（草稿 → 开单 → 支付 → 退款），
  //    只说「不在可收款状态」等于让用户自己去找那一步。
  BILLING_PRODUCT_NOT_FOUND: ["商品不存在。刷新列表；它可能已被删除。", "商品不存在"],
  BILLING_PRODUCT_NAME_DUPLICATE: [
    "已存在同名商品。换个名字，或编辑已有的那个。",
    "已存在同 code 的商品",
  ],
  BILLING_PLAN_NOT_FOUND: ["套餐不存在。刷新列表；它可能已被删除。", "套餐不存在"],
  BILLING_PLAN_DISABLED: [
    "这个套餐已停用，不能再建订阅。换一个启用中的套餐。",
    "该套餐已停用（请选一个启用的套餐）",
  ],
  BILLING_PLAN_PRICE_IMMUTABLE: [
    "价格不可修改。要调价请新建套餐（老订阅继续按老价）—— 改价会让已订阅客户的钱对不上。",
    "套餐价格建后不可改（调价请新建套餐）",
  ],
  BILLING_SUBSCRIPTION_NOT_FOUND: ["订阅不存在。刷新页面查看最新状态。", "订阅不存在"],
  BILLING_SUBSCRIPTION_EXISTS: [
    "本租户已有生效中的订阅。先取消它，再建新的。",
    "该租户已有活跃订阅（一个租户至多一个）",
  ],
  BILLING_ILLEGAL_TRANSITION: [
    "当前状态不允许这一步。刷新页面看最新状态后再操作。",
    "当前状态不允许这个操作",
  ],
  BILLING_INVOICE_NOT_FOUND: ["账单不存在。刷新列表；它可能已被删除。", "账单不存在"],
  BILLING_INVOICE_NOT_OPEN: [
    "只有「待支付」的账单能收款。先点「开单」。",
    "该账单不在可收款状态（需要先开单）",
  ],
  BILLING_PAYMENT_NOT_FOUND: ["支付记录不存在。刷新账单详情。", "支付记录不存在"],
  BILLING_PAYMENT_DUPLICATE: [
    "这笔支付已经登记过了。刷新账单看支付列表。",
    "该渠道的这个外部流水号已存在",
  ],
  BILLING_PROVIDER_UNAVAILABLE: [
    "支付渠道不可用（平台侧问题，不是你填错了）—— 请联系平台管理员。",
    "该支付渠道当前不可用（平台侧问题，请联系管理员）",
  ],
  BILLING_REFUND_NOT_FOUND: ["退款记录不存在。刷新账单详情。", "退款记录不存在"],
  BILLING_REFUND_EXCEEDS_PAID: [
    "退款金额超过这笔支付还能退的额度（含在途退款）。改小金额，或先确认/作废在途的那笔。",
    "退款金额超过已付金额（按累计计算）",
  ],
  BILLING_COUPON_NOT_FOUND: ["优惠券不存在。核对券码。", "优惠券不存在"],
  BILLING_COUPON_EXPIRED: ["这张券已过期。换一张，或不用券。", "优惠券不在有效期内"],
  BILLING_COUPON_EXHAUSTED: ["这张券已用完（达到总量上限）。换一张。", "优惠券已发完"],
  BILLING_COUPON_ALREADY_REDEEMED: [
    "这张券已经在这张账单上用过了，不能重复使用。",
    "该券已在这张账单上使用过",
  ],
  BILLING_AMOUNT_INVALID: [
    "金额不合法（必须大于 0，且币种正确）。",
    "金额或折扣配置不合法（金额非负、百分比 0–10000 万分比）",
  ],
  BILLING_CURRENCY_MISMATCH: [
    "币种不一致（套餐 / 账单 / 支付必须是同一币种）。",
    "币种不一致（不能跨币种运算）",
  ],
  BILLING_TENANT_NOT_BILLABLE: [
    "这个租户不能计费（平台租户或已归档）。换一个租户。",
    "平台租户不参与订阅计费",
  ],
  BILLING_VERSION_CONFLICT: [
    "数据已被他人修改。刷新页面拿到最新版本号后重试。",
    "数据已被他人修改（刷新后重试）",
  ],
  // ── M22 Nexora_AI（2026-10-20 加入守卫）────────────────────────────
  // ⚠️ 16 个码**全部映射**。本模块的差异集中在两类：
  //    ① 429/504 必须写「重试没用，该改什么」（否则用户会一直点重试）；
  //    ② 「平台侧问题，不是你填错了」—— AI 失败大多是平台/上游的错，不能让人去改自己的输入。
  AI_PROVIDER_NOT_FOUND: ["模型配置不存在。刷新列表；它可能已被删除。", "模型配置不存在"],
  AI_PROVIDER_DUPLICATE: [
    "已存在同编码的模型配置。换个 code，或编辑已有的那个。",
    "已存在同 code 的模型配置",
  ],
  AI_PROVIDER_DISABLED: [
    "这个模型配置已停用，不能发起调用。启用它，或换一个。",
    "该模型配置已停用（请启用或换一个）",
  ],
  AI_PROVIDER_UNAVAILABLE: [
    "平台还没有可用的模型（平台侧问题，不是你填错了）—— 请联系平台管理员。",
    "平台尚未配置可用的模型（请联系平台管理员）",
  ],
  AI_INVOCATION_NOT_FOUND: ["调用记录不存在。刷新列表。", "调用记录不存在"],
  AI_ANALYSIS_NOT_FOUND: ["分析结果不存在。刷新列表；它可能已被删除。", "分析结果不存在"],
  AI_SQL_PROPOSAL_NOT_FOUND: ["SQL 提案不存在。刷新列表。", "SQL 提案不存在"],
  AI_CALL_LIMIT_EXCEEDED: [
    "今日 AI 调用次数已达上限。⚠️ 重试不会成功 —— 请明天再来，或请管理员调整上限。",
    "今日 AI 调用次数已达上限（明天再来，或请管理员调整上限）",
  ],
  AI_CONTEXT_TOO_LARGE: [
    "上下文太长了。删减后再分析（提示：输入框下方有字符数上限）。",
    "上下文太长（请删减后重试）",
  ],
  AI_UPSTREAM_ERROR: [
    "模型服务暂时不可用（平台侧问题）。稍后重试；反复失败请联系管理员。",
    "模型服务暂时不可用（稍后重试）",
  ],
  AI_TIMEOUT: [
    "模型响应超时。⚠️ 直接重试大概率还会超时 —— 请先减少上下文，或换更快的模型。",
    "模型响应超时（可减少上下文或换更快的模型）",
  ],
  AI_OUTPUT_INVALID: [
    "模型返回的内容无法解析（不是你的输入问题）。可以重试一次；持续出现请联系管理员。",
    "模型返回的内容无法解析（可重试）",
  ],
  AI_SQL_NOT_READ_ONLY: [
    "只允许执行只读 SQL（SELECT / WITH / EXPLAIN）。这条提案不能执行。",
    "只允许执行只读 SQL（SELECT / WITH / EXPLAIN）",
  ],
  AI_SQL_EXECUTION_FAILED: [
    "SQL 执行失败（语法 / 权限 / 超时）。看返回信息里的原因，或换一条连接。",
    "SQL 执行失败（语法 / 权限 / 超时，详见返回信息）",
  ],
  AI_ILLEGAL_TRANSITION: [
    "当前状态不允许这一步。刷新页面看最新状态（终态不能重来）。",
    "当前状态不允许这个操作",
  ],
  AI_VERSION_CONFLICT: [
    "数据已被他人修改。刷新页面拿到最新版本号后重试。",
    "数据已被他人修改（刷新后重试）",
  ],
  // ── M23 Nexora_Plugin_API（2026-10-20 加入守卫）──────────────────────
  // ⚠️ 11 个码**全部映射**。本模块的差异集中在两类：
  //    ① 428（未校验）要说「先点校验」，而不是「前置条件不满足」；
  //    ② 409（被依赖）要说「先停用依赖方」—— 否则用户不知道被谁挡住。
  PLUGIN_INVALID_METADATA: [
    "插件元数据不合法（编码小写字母开头、版本以数字开头、实现类要带包名、权限写成 资源:动作）。",
    "插件元数据不合法（字段形状见接口文档）",
  ],
  PLUGIN_NOT_FOUND: ["插件登记不存在。刷新列表；它可能已被删除。", "插件登记不存在"],
  PLUGIN_EXTENSION_POINT_NOT_FOUND: [
    "扩展点不存在。从下拉里选一个（扩展点不能手填）。",
    "扩展点不存在",
  ],
  PLUGIN_ID_DUPLICATE: [
    "已存在同 pluginId 的登记。换个 id，或编辑已有的那个。",
    "已存在同 pluginId 的插件登记",
  ],
  PLUGIN_ILLEGAL_STATE: [
    "有启用的插件依赖它。先把那些依赖方停用，再来停用/删除它。",
    "当前状态不允许这个操作（可能有启用的插件依赖它）",
  ],
  PLUGIN_VERSION_CONFLICT: [
    "数据已被他人修改。刷新页面拿到最新版本号后重试。",
    "数据已被他人修改（刷新后重试）",
  ],
  PLUGIN_NOT_VALIDATED: [
    "还没校验通过。先点「校验」，通过后才能登记为可用。",
    "请先校验通过，再登记为可用",
  ],
  PLUGIN_API_VERSION_UNSUPPORTED: [
    "不支持的契约版本（当前只支持 1）。",
    "不支持的 apiVersion（当前只支持 1）",
  ],
  PLUGIN_IMPLEMENTATION_NOT_FOUND: [
    "实现类不在 classpath 上。核对全限定名（含包名），或先把这个类部署上来。",
    "实现类不在 classpath 上",
  ],
  PLUGIN_DEPENDENCY_MISSING: ["有依赖的插件还没登记。先登记被依赖的那个。", "有依赖的插件尚未登记"],
  PLUGIN_DEPENDENCY_DISABLED: [
    "有依赖的插件未登记为可用。先把被依赖的那个登记为可用。",
    "有依赖的插件已停用",
  ],
};

/**
 * 无正当理由的差异：既不是「补操作建议」也不是「改写措辞」，
 * 而是**过期或说错事实**的副本。这里显式登记，不得伪装成正常差异。
 */
const UNJUSTIFIED_DIFFERENCES: Record<string, string> = {
  PROJECT_MEMBER_EMPLOYEE_INACTIVE:
    "【无正当理由】前端仍是旧文案（只列「已离职 / 已禁用」两种原因），后端已按 O-22 改为「员工当前状态不可加入项目（待入职 / 已离职 / 已禁用）」。前端既没有补充操作建议、也没有别的理由 —— 这正是 O-33 描述的漂移本身。本轮只加守卫、不改文案，故显式登记于此。",
};

describe("前端错误文案与后端错误码默认文案的守卫（O-33）", () => {
  const backendMessages = parseBackendMessages();
  const frontendMessages = collectFrontendMessages();

  it("后端错误码解析有效（防止解析失效导致的假绿）", () => {
    // 解析失效（正则不匹配 / 路径变了）会让下面的比对「无差异可报」而假绿。
    // 这里钉住一个下限：各枚举合计远超 100 条。
    expect(backendMessages.size).toBeGreaterThan(100);
    for (const prefix of MODULE_PREFIXES) {
      const count = [...backendMessages.keys()].filter((code) => code.startsWith(prefix)).length;
      // ⚠️ 每个模块的错误码**数量本来就不同** —— 用一个统一的高阈值会在
      //    **新模块加入时**误报（M20 加入时：它只有 18 个，而阈值是 20）。
      //    这个断言的目的是「区分『解析成功』与『解析失效（=0）』」，
      //    因此下限取 10 就够 —— **不要把它当成「模块至少该有多少个错误码」的规范**。
      expect(count, `${prefix} 前缀的后端错误码解析数量异常`).toBeGreaterThan(10);
    }
    expect(frontendMessages.size).toBeGreaterThan(50);
  });

  it("前端映射里的模块错误码都能在后端错误码枚举中找到", () => {
    const unknown = [...frontendMessages.keys()]
      .filter(isModuleCode)
      .filter((code) => !backendMessages.has(code));
    expect(
      unknown,
      `以下前端错误码在后端枚举里不存在（拼写错误或后端已删除）：${unknown.join("、")}`,
    ).toEqual([]);
  });

  it("两侧文案的差异都已登记，且任一侧漂移都会被指出", () => {
    const problems: string[] = [];

    for (const [code, frontendText] of frontendMessages) {
      if (!isModuleCode(code)) {
        continue;
      }
      const backendText = backendMessages.get(code);
      if (backendText === undefined) {
        // 上一条用例已覆盖，这里跳过以免重复报错。
        continue;
      }
      const known = KNOWN_DIFFERENCES[code];

      if (frontendText === backendText) {
        if (known) {
          problems.push(`[多余登记] ${code}：两侧文案已一致，请从 KNOWN_DIFFERENCES 移除`);
        }
        continue;
      }
      if (!known) {
        problems.push(
          `[未登记差异] ${code}\n      前端：${frontendText}\n      后端：${backendText}`,
        );
        continue;
      }
      if (known[0] !== frontendText) {
        problems.push(
          `[前端文案已变] ${code}\n      登记：${known[0]}\n      现在：${frontendText}`,
        );
      }
      if (known[1] !== backendText) {
        problems.push(
          `[后端文案已变] ${code}\n      登记：${known[1]}\n      现在：${backendText}`,
        );
      }
    }

    for (const code of Object.keys(KNOWN_DIFFERENCES)) {
      if (!frontendMessages.has(code)) {
        problems.push(`[登记失效] ${code}：前端映射里已没有这个键，请从 KNOWN_DIFFERENCES 移除`);
      }
    }

    expect(problems, `\n${problems.join("\n")}\n`).toEqual([]);
  });

  it("无正当理由的差异仅限已登记的那一条", () => {
    for (const code of Object.keys(UNJUSTIFIED_DIFFERENCES)) {
      expect(KNOWN_DIFFERENCES[code], `${code} 未登记为已知差异`).toBeDefined();
    }
    expect(Object.keys(UNJUSTIFIED_DIFFERENCES)).toEqual(["PROJECT_MEMBER_EMPLOYEE_INACTIVE"]);
  });

  it("⚠️ 前端映射必须保留（它是有意的展示层文案，不是「过期副本」）", () => {
    // ⚠️⚠️ 这条断言的存在理由（2026-10-26）：
    //   `OPEN-DECISIONS.md` 首表曾写「**按助手建议**执行：**删除副本**、统一用后端 `message`」——
    //   而该建议**与代码里逐字写明的设计意图相反**（见本文件类注释：
    //   「前端这份映射的定位是**展示层文案**……与后端默认文案**有意不同**」）。
    //   实测登记了 263 条差异、98% 是前端更长（= 后端给事实、前端补「然后我该做什么」）。
    //   ⇒ **删掉它会让界面提示退化为「只有事实、没有下一步」**。
    //   本断言把「保留映射」钉在代码里：谁删了它，这里就红（附上该去改哪份文档）。
    expect(
      Object.keys(KNOWN_DIFFERENCES).length,
      "⚠️ 前端错误文案映射被删空/大幅删减了 —— 它**不是过期副本**而是**有意的展示层文案**（O-33 处置更正，2026-10-26）。" +
        "若确要改设计，请先改 `docs/OPEN-DECISIONS.md` §O-33 的「处置更正」而不是直接删映射。",
    ).toBeGreaterThan(30);
  });
});
