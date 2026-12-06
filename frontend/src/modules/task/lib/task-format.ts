/**
 * Nexora_Task 的纯函数与格式化规则。
 *
 * 单独成文件而不是塞进页面或组件：这些规则（时间格式、工时格式、降级文案、
 * 错误码到提示的映射、树遍历、更新请求体的组装）被列表页、详情页、看板页、
 * 树页与多个对话框共用，各写一份必然漂移——而「同一个规则只有一个可信实现」
 * 是工程的硬要求。
 *
 * 本文件**不依赖 React，也不发起请求**，因此可以直接被单测覆盖。
 */
import { ApiError } from "@/lib/api-client";

import {
  DEGRADATION_DEPENDENCIES,
  DEGRADATION_IMPACTS,
  TASK_BOARD_COLUMNS,
  TASK_CHANGE_FIELD_LABELS,
  TASK_CHANGE_TYPE_LABELS,
  TASK_CHANGE_TYPES,
  TASK_ERROR_CODES,
  TASK_ERROR_MESSAGES,
  TASK_LIMITS,
  TASK_STATUS_DESCRIPTIONS,
  TASK_STATUS_LABELS,
  TASK_TYPE_LABELS,
  isTaskStatus,
  isTaskType,
  type Degradation,
  type TaskBoardColumn,
  type TaskChangeLog,
  type TaskDetail,
  type TaskSummary,
  type TaskTreeNode,
  type UpdateTaskPayload,
} from "../types";

// ------------------------------------------------------------ 时间与日期

function pad2(value: number): string {
  return String(value).padStart(2, "0");
}

/**
 * 后端 `LocalDate` 字段（`2026-09-01`）直接透传。
 *
 * 刻意**不用 `new Date()` 解析**：`new Date("2026-09-01")` 按 UTC 解释，
 * 在东八区会显示成 `2026-08-31`——一个纯粹的日期字段被时区悄悄改了一天。
 * 这条规则与 M06 / M07 的 `formatLocalDate` 一致（同一坑，同一处理）。
 */
export function formatLocalDate(value: string | null): string {
  return value === null || value === "" ? "—" : value;
}

/** 显示到分钟：`2026-09-17 15:04`（详情与变更记录用）。 */
export function formatDateTime(iso: string | null): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())} ${pad2(
    date.getHours(),
  )}:${pad2(date.getMinutes())}`;
}

/** 显示到分钟：`09-17 15:04`（列表用，列宽有限）。 */
export function formatShortDateTime(iso: string | null): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  return `${pad2(date.getMonth() + 1)}-${pad2(date.getDate())} ${pad2(date.getHours())}:${pad2(
    date.getMinutes(),
  )}`;
}

/** 今天的 `YYYY-MM-DD`（**按本地日期**，用于「是否已过期」与工时表单的默认值）。 */
export function today(now: Date = new Date()): string {
  return `${now.getFullYear()}-${pad2(now.getMonth() + 1)}-${pad2(now.getDate())}`;
}

/**
 * 截止日期是否已过期。
 *
 * 判据是「日期早于今天」——**按字符串比较**（`YYYY-MM-DD` 的字典序与时间序一致），
 * 不做时区解析。这样「今天到期」不算过期（用户还有今天一整天）。
 *
 * 与 `07-ui-pages.md` §5.1 的 `TaskDueDateCell` 对应：**未完成且已过期 → 红色**。
 */
export function isOverdue(dueDate: string | null, now: Date = new Date()): boolean {
  if (dueDate === null || dueDate === "") {
    return false;
  }
  return dueDate < today(now);
}

/**
 * `YYYY-MM-DD`（`<input type="date">` 的取值）→ 提交用字符串。
 *
 * 空串返回 `undefined` 而不是空串：`api-client` 会丢弃 `undefined`，
 * 而空串会被后端当作一个真实值去解析（Jackson 解析 `LocalDate` 会失败）。
 */
export function fromDateInput(value: string): string | undefined {
  const trimmed = value.trim();
  return trimmed === "" ? undefined : trimmed;
}

/** 提交用字符串 → `YYYY-MM-DD`（表单回填）。 */
export function toDateInput(value: string | null | undefined): string {
  return value ?? "";
}

// ------------------------------------------------------------ 工时

/**
 * 工时显示（`8` / `8.5` / `—`）。
 *
 * 去掉无意义的小数位：后端用 `BigDecimal`，`8.00` 与 `8` 是同一个值，
 * 但列表里显示成 `8.00` 会让「预估 8h 实际 8.5h」这类对比变难读。
 */
export function formatHours(hours: number | null): string {
  if (hours === null || !Number.isFinite(hours)) {
    return "—";
  }
  // 去掉浮点误差（0.1 + 0.2）与无意义的小数位，但不做四舍五入到整数——
  // 「8.5 小时」是一个真实且常见的取值。
  return String(Math.round(hours * 100) / 100);
}

/** 带单位的工时显示（`8.5h`）。 */
export function formatHoursWithUnit(hours: number | null): string {
  const text = formatHours(hours);
  return text === "—" ? text : `${text}h`;
}

/**
 * 工时完成度（实际 / 预估）。
 *
 * 预估为 `null` 或 `0` 时返回 `null`（**不做除零**，也不假装完成度是 0%）：
 * 「没有预估」与「预估了 0 小时」是两件事，而界面需要区分它们。
 */
export function hoursProgress(actual: number | null, estimated: number | null): number | null {
  if (actual === null || estimated === null || estimated <= 0) {
    return null;
  }
  return actual / estimated;
}

/** 工时数值是否合法（正数且不超过单日上限）——**只用于提前提示**，真正的判定在后端。 */
export function isValidWorkLogHours(hours: number): boolean {
  return Number.isFinite(hours) && hours > 0 && hours <= TASK_LIMITS.WORK_LOG_MAX_HOURS;
}

// ------------------------------------------------------------ 附件

/** 附件大小显示（1024 进制，保留一位小数）。 */
export function formatFileSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) {
    return "—";
  }
  if (bytes < 1024) {
    return `${bytes} B`;
  }
  const kib = bytes / 1024;
  if (kib < 1024) {
    return `${kib.toFixed(1)} KB`;
  }
  return `${(kib / 1024).toFixed(1)} MB`;
}

// ------------------------------------------------------------ 名称与文案

/**
 * 员工姓名显示；**任务列表与详情响应只给员工标识，不给姓名**
 * （`TaskSummaryResponse` / `TaskDetailResponse` 都只有 `assigneeEmployeeId`）。
 *
 * 因此这里统一显示 `员工 #88`，而不是 `—`：
 * `—` 会让人以为「没有负责人」，而 `员工 #88` 明确表达「我知道它指向 88 号员工」。
 * 这与 M07 的降级显示是同一判据，只是 M08 的**正常情况**也是如此
 * ——这是 M08 相对 M07 的一处接口能力缺口，如实记录在 `types.ts` 里。
 */
export function displayEmployeeName(id: number | null, name?: string | null): string {
  if (name !== undefined && name !== null && name.trim() !== "") {
    return name;
  }
  return id === null ? "—" : `员工 #${id}`;
}

/** 状态文案（不认识的状态值原样展示——后端将来新增状态时不该显示成空白）。 */
export function taskStatusLabel(status: string): string {
  return isTaskStatus(status) ? TASK_STATUS_LABELS[status] : status;
}

/** 状态的一句话解释（徽标 `title` 用）。 */
export function taskStatusDescription(status: string): string {
  return isTaskStatus(status)
    ? TASK_STATUS_DESCRIPTIONS[status]
    : "未知状态：前端不认识这个取值（可能是后端新增的），请刷新页面或联系管理员。";
}

/** 类型文案。 */
export function taskTypeLabel(taskType: string): string {
  return isTaskType(taskType) ? TASK_TYPE_LABELS[taskType] : taskType;
}

/** 变更分类文案。 */
export function changeTypeLabel(changeType: string): string {
  return TASK_CHANGE_TYPE_LABELS[changeType] ?? changeType;
}

/** 变更字段名文案（后端刻意返回字段名，中文名由前端映射）。 */
export function changeFieldLabel(fieldName: string | null): string {
  if (fieldName === null || fieldName === "") {
    return "";
  }
  return TASK_CHANGE_FIELD_LABELS[fieldName] ?? fieldName;
}

/** 看板列标题（复用状态文案，避免「待办」与「待办中」两种写法并存）。 */
export function boardColumnLabel(column: TaskBoardColumn): string {
  return TASK_STATUS_LABELS[column];
}

/** 看板四列之间允许的拖拽流转边（严格对齐后端 TaskStatusPolicy）。 */
const ALLOWED_BOARD_DROPS: Readonly<Record<string, readonly TaskBoardColumn[]>> = {
  TODO: ["IN_PROGRESS"],
  IN_PROGRESS: ["REVIEW"],
  REVIEW: ["DONE", "IN_PROGRESS"],
  DONE: [],
};

/** 判断任务是否可从当前状态拖拽流转到目标看板列。 */
export function canDropTaskOnColumn(fromStatus: string, targetColumn: TaskBoardColumn): boolean {
  if (fromStatus === targetColumn) {
    return false;
  }
  return (ALLOWED_BOARD_DROPS[fromStatus] ?? []).includes(targetColumn);
}

/** 判断处于该状态的任务是否存在至少一条合法的看板拖拽目标列。 */
export function hasBoardDropTargets(fromStatus: string): boolean {
  return (ALLOWED_BOARD_DROPS[fromStatus]?.length ?? 0) > 0;
}

// ------------------------------------------------------------ 降级显示

/**
 * 降级记录 → 用户可读提示。
 *
 * **数据来源是响应里的 `degradations[]`**（不是像 M06 那样「由字段为 `null` 反推」）：
 * 后端 `Result.success(data, degradations)` 真的带了它，因此这里的措辞可以**确定**，
 * 不需要「可能」这类模糊词。
 *
 * 只提示**当前页面用到的降级项**由调用方负责（传进来的就是本页的响应）。
 *
 * @param degradations 响应里的降级记录
 * @returns 提示文本；无降级时返回 `null`
 */
export function describeDegradations(
  degradations: readonly Degradation[] | undefined,
): string | null {
  if (degradations === undefined || degradations.length === 0) {
    return null;
  }

  const seen = new Set<string>();
  const sentences: string[] = [];

  for (const item of degradations) {
    const key = `${item.dependency}|${item.impact}`;
    if (seen.has(key)) {
      continue;
    }
    seen.add(key);

    const hint = item.hint === null || item.hint === "" ? "" : `（${item.hint}）`;

    if (item.impact === DEGRADATION_IMPACTS.VISIBLE_SCOPE_TRUNCATED) {
      sentences.push(
        "你可见的项目过多，本次列表已收窄为「与我相关的任务」。这不是「系统里只有这些任务」——" +
          "请用「项目」筛选器缩小范围后查看完整列表。",
      );
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.DEPENDENCY_UNAVAILABLE) {
      if (item.dependency === DEGRADATION_DEPENDENCIES.PROJECT) {
        sentences.push(
          "项目模块暂时不可用：跨项目的任务列表无法计算可见范围，因此只显示与你相关的任务；" +
            "迭代信息与看板可能不完整。" +
            hint,
        );
        continue;
      }
      if (item.dependency === DEGRADATION_DEPENDENCIES.ORGANIZATION) {
        sentences.push(
          "组织模块暂时不可用：负责人 / 报告人的姓名无法解析，已退化为显示标识（如「员工 #88」）。" +
            hint,
        );
        continue;
      }
      if (item.dependency === DEGRADATION_DEPENDENCIES.SYSTEM) {
        sentences.push(
          "字典与自定义字段服务暂时不可用：优先级显示原始编码（不翻译成中文），自定义字段区域不渲染。" +
            hint,
        );
        continue;
      }
      if (item.dependency === DEGRADATION_DEPENDENCIES.REQUIREMENT) {
        sentences.push("需求模块暂时不可用：关联需求区块无法解析，相关条目已退化显示。" + hint);
        continue;
      }
      sentences.push(`依赖「${item.dependency}」暂时不可用，相关字段已退化显示。${hint}`);
      continue;
    }

    // ---- 运行期「读库失败」这一类（第 95–98 轮后端新增，前端此前没跟上）----
    // 与 DEPENDENCY_UNAVAILABLE 的区别：那是「模块整体不在」（Bean 缺失），
    // 这些是「模块在、但这次调用抛了」——用户能做的事一样（稍后重试），
    // 但受影响的列不同，必须说清楚是哪一列。

    if (item.impact === DEGRADATION_IMPACTS.VISIBLE_SCOPE_UNAVAILABLE) {
      sentences.push(
        "可见项目范围暂时不可用：当前列表可能不完整，它只包含已确认与你相关的任务；" +
          "这不是「系统里只有这些任务」。稍后重试即可恢复。" +
          hint,
      );
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.EMPLOYEE_READ_FAILED) {
      sentences.push(
        "组织模块暂时不可用：负责人 / 报告人的姓名无法解析，已退化为显示标识。" + hint,
      );
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.PROJECT_READ_FAILED) {
      sentences.push("项目模块暂时不可用：项目名称无法解析，已退化为显示标识。" + hint);
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.PROJECT_MEMBER_READ_FAILED) {
      sentences.push(
        "项目成员列表暂时无法读取：成员选择器可能不完整，已选中的成员不受影响。" + hint,
      );
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.PROJECT_ROLE_READ_FAILED) {
      sentences.push(
        "项目角色暂时无法读取：可操作范围可能偏保守，后端仍会按真实角色校验每一次写操作。" + hint,
      );
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.LINK_METADATA_UNRESOLVED) {
      sentences.push("项目模块暂时不可用：标签名称无法解析，已退化为显示标签标识。" + hint);
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.REQUIREMENT_READ_FAILED) {
      sentences.push("需求模块暂时不可用：关联需求的标题无法解析，已退化为显示需求标识。" + hint);
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.PRIORITY_LABEL_READ_FAILED) {
      sentences.push(
        "字典服务暂时不可用：优先级显示原始编码（如 P1），未翻译成中文；不是你的配置错了。" + hint,
      );
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.CUSTOM_FIELD_READ_FAILED) {
      sentences.push("字典服务暂时不可用：自定义字段区域暂不渲染，字段值本身没有丢失。" + hint);
      continue;
    }

    // 不认识的 impact：如实展示原始标识，不猜它的含义。
    // 猜错会让用户去排查一个本来正常的东西。
    sentences.push(
      `依赖「${item.dependency}」发生了降级（影响标识 ${item.impact}），含义请咨询管理员。${hint}`,
    );
  }

  return sentences.length === 0 ? null : sentences.join(" ");
}

/** 降级记录里是否含「可见范围被收窄」（决定任务池是否显示「按项目筛选」的引导按钮）。 */
export function isVisibleScopeTruncated(degradations: readonly Degradation[] | undefined): boolean {
  return (
    degradations?.some((item) => item.impact === DEGRADATION_IMPACTS.VISIBLE_SCOPE_TRUNCATED) ??
    false
  );
}

// ------------------------------------------------------------ 错误判定

/** 是否「任务不存在或不可见」（404，两种情况刻意不区分）。 */
export function isTaskNotFound(error: unknown): boolean {
  return error instanceof ApiError && error.code === TASK_ERROR_CODES.NOT_FOUND;
}

/** 是否权限点不足（403 `FORBIDDEN`）。 */
export function isForbidden(error: unknown): boolean {
  return error instanceof ApiError && error.code === TASK_ERROR_CODES.FORBIDDEN;
}

/** 是否项目角色不足（403）。 */
export function isProjectRoleInsufficient(error: unknown): boolean {
  return error instanceof ApiError && error.code === TASK_ERROR_CODES.PERMISSION_DENIED;
}

/**
 * 是否乐观锁冲突（409）。
 *
 * O-16 之后，后端在这种失败里**带回最新版本号与状态**
 * （`{ version: number, status: string }`），见 {@link conflictSnapshot}。
 */
export function isVersionConflict(error: unknown): boolean {
  return error instanceof ApiError && error.code === TASK_ERROR_CODES.VERSION_CONFLICT;
}

/**
 * 取版本冲突响应里的**服务端最新状态快照**。
 *
 * 后端在 `TASK_VERSION_CONFLICT` 的失败响应 `data` 里给出
 * `{ version, status }`（O-16），因此前端可以就地更新手上的版本号重试，
 * **不必整页重载**（`07-ui-pages.md` §6.2 第 2 项原本的对价说明已不适用）。
 *
 * 两种情况下返回 `null`，调用方应退回「整页重载」：
 *
 * | 情况 | 为什么 |
 * |---|---|
 * | 请求带 `version` 但快照缺失 | 冲突发生在「带 version 条件的 UPDATE 影响 0 行」时，那条路径拿不到最新状态（后端 `concurrent()` 只给错误码） |
 * | 快照形状不对 | 后端契约变更时不要静默当成 `0`，否则会用错误的版本号重试并再次失败 |
 *
 * 形状校验**逐字段做**（不是 `as` 断言）：这是跨进程契约的边界，
 * 类型断言在这里等于放弃校验——而校验失败不会报错，只会让重试一直失败。
 */
export function conflictSnapshot(error: unknown): { version: number; status: string } | null {
  if (!(error instanceof ApiError) || !isVersionConflict(error)) {
    return null;
  }
  const data = error.data;
  if (typeof data !== "object" || data === null) {
    return null;
  }
  const { version, status } = data as { version?: unknown; status?: unknown };
  if (typeof version !== "number" || typeof status !== "string") {
    return null;
  }
  return { version, status };
}

/** 是否状态流转非法（409）——通常是「别人先操作了」，应提示刷新。 */
export function isStatusTransitionInvalid(error: unknown): boolean {
  return error instanceof ApiError && error.code === TASK_ERROR_CODES.STATUS_TRANSITION_INVALID;
}

/** 是否项目已归档（409）。 */
export function isProjectArchived(error: unknown): boolean {
  return error instanceof ApiError && error.code === TASK_ERROR_CODES.PROJECT_ARCHIVED;
}

/**
 * 写操作失败后是否**必须重新拉取详情**。
 *
 * `07-ui-pages.md` §6.2 的两个错误态都要求「强制刷新详情」：
 *
 * | 错误码 | 为什么要刷新 |
 * |---|---|
 * | `TASK_STATUS_TRANSITION_INVALID` | 通常是别人先操作了；刷新后按钮组与状态徽标才与后端一致 |
 * | `TASK_VERSION_CONFLICT` | 我拿到的 `version` 已过期。刷新后详情里的版本号才是可用的 |
 *
 * > **O-16 之后的细微差别**：版本冲突的响应里已经带了最新版本号与状态
 * > （{@link conflictSnapshot}），调用方**可以**选择「就地更新版本号后重试」
 * > 而不重新拉详情。但「重试」是否安全取决于这次操作本身
 * > （例如状态流转是相对当前状态计算的，就不能盲目重放），
 * > 因此本函数仍按「需要刷新」回答——这是保守且始终正确的选择。
 *
 * 抽成一个函数而不是在调用点写两个 `if`：这是**一条规则**（「哪些失败意味着
 * 我手上的详情已经不可信」），只应有一处实现。调用点据此决定是否刷新，
 * 但「怎么刷新」由页面决定（详情页有 `refetch`，看板页没有）。
 */
export function shouldRefreshAfterFailure(error: unknown): boolean {
  return isStatusTransitionInvalid(error) || isVersionConflict(error);
}

/**
 * 是否四眼原则拒绝（409 `TASK_VERIFY_SAME_AS_ASSIGNEE`）。
 *
 * **这是最容易被误认为 Bug 的一处**：用户看到可点击的「确认修复」，点了却收到 409。
 * 前端能做的是**把 409 解释清楚**，而不是当成通用错误——因为详情响应里
 * **没有**「我是否可以确认修复」的字段，「点击前禁用」在当前契约下无法实现。
 */
export function isVerifySelfForbidden(error: unknown): boolean {
  return error instanceof ApiError && error.code === TASK_ERROR_CODES.VERIFY_SAME_AS_ASSIGNEE;
}

/** 是否「非缺陷任务不支持该动作」（409 的两个码）。 */
export function isWrongTaskTypeForAction(error: unknown): boolean {
  return (
    error instanceof ApiError &&
    (error.code === TASK_ERROR_CODES.VERIFY_ONLY_FOR_BUG ||
      error.code === TASK_ERROR_CODES.REOPEN_ONLY_FOR_BUG)
  );
}

/** 是否缺少二次确认（428）——界面漏传 `confirmed` 时后端返回它。 */
export function isConfirmationRequired(error: unknown): boolean {
  return error instanceof ApiError && error.code === TASK_ERROR_CODES.CONFIRMATION_REQUIRED;
}

/**
 * 错误 → 用户可读提示。
 *
 * 优先用本模块维护的文案（{@link TASK_ERROR_MESSAGES}），没有映射时回落到
 * 后端 `message`——M03 的拒绝响应里带权限点编码，因此「缺少权限 task:create」
 * 这类信息不会丢。
 */
export function describeTaskError(error: unknown): string {
  if (error instanceof ApiError) {
    const mapped = TASK_ERROR_MESSAGES[error.code as keyof typeof TASK_ERROR_MESSAGES];
    if (mapped !== undefined) {
      return mapped;
    }
    return error.message;
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "请求未能完成，请稍后重试。";
}

// ------------------------------------------------------------ 更新请求体组装

/** 编辑表单的草稿（`TaskFormDialog` 的字段值）。 */
export interface TaskUpdateDraft {
  title: string;
  description: string;
  /** 优先级 code；空串表示「未设置」。 */
  priority: string;
  /** `YYYY-MM-DD`；空串表示「未设置」。 */
  dueDate: string;
  /** 预估工时的字符串形式；空串表示「未设置」。 */
  estimatedHours: string;
  /** 迭代标识的字符串形式；空串表示「未设置」。 */
  cycleId: string;
  severity?: string;
  resolution?: string;
  environment?: string;
  reproductionSteps?: string;
  storyPoints?: string;
  clearDescription?: boolean;
  clearPriority?: boolean;
  clearDueDate?: boolean;
  clearEstimatedHours?: boolean;
  clearCycle?: boolean;
  clearSeverity?: boolean;
  clearResolution?: boolean;
  clearEnvironment?: boolean;
  clearReproductionSteps?: boolean;
  clearStoryPoints?: boolean;
}

/**
 * 组装 `PATCH /tasks/{taskId}` 的请求体。
 *
 * ## 与 M07 的关键差异：**没有 `clearXxx` 标志**
 *
 * 后端 `UpdateTaskRequest.toCommand` 用 `field != null` 判断「这个字段被提供了」
 * ——因此**传 `null` 等于「不修改」**，「清空一个可空字段」在当前接口下
 * **无法表达**。这与 M07 的 `UpdateRequirementRequest`（有 `clearXxx` 标志）
 * 完全不同，前端必须跟住各自的写法。
 *
 * 本函数据此**只发非空值**：
 *
 * | 表单状态 | 发出的字段 |
 * |---|---|
 * | 填了值 | 发该字段 |
 * | 空 | **不发**（等于「不修改」——这是当前接口的唯一语义） |
 *
 * `title` **永远发**（非空必填）。**如实记录的功能缺口**：用户无法通过界面
 * 把「优先级 / 截止日期 / 预估工时 / 迭代」清空。要清空需要后端补 `clearXxx`
 * 标志（与 M07 对齐），那是一次接口变更，不属于本次交付。
 *
 * @param draft   表单草稿
 * @param version 乐观锁版本
 * @returns 请求体
 */
export function buildUpdatePayload(draft: TaskUpdateDraft, version: number): UpdateTaskPayload {
  const payload: UpdateTaskPayload = { title: draft.title.trim(), version };

  const description = draft.description.trim();
  if (draft.clearDescription) {
    payload.clearDescription = true;
  } else if (description !== "") {
    payload.description = description;
  }

  const priority = draft.priority.trim();
  if (draft.clearPriority) {
    payload.clearPriority = true;
  } else if (priority !== "") {
    payload.priority = priority;
  }

  const dueDate = fromDateInput(draft.dueDate);
  if (draft.clearDueDate) {
    payload.clearDueDate = true;
  } else if (dueDate !== undefined) {
    payload.dueDate = dueDate;
  }

  const estimated = draft.estimatedHours.trim();
  if (draft.clearEstimatedHours) {
    payload.clearEstimatedHours = true;
  } else if (estimated !== "") {
    const hours = Number(estimated);
    if (Number.isFinite(hours) && hours >= 0) {
      payload.estimatedHours = hours;
    }
  }

  const cycleId = draft.cycleId.trim();
  if (draft.clearCycle) {
    payload.clearCycle = true;
  } else if (cycleId !== "") {
    const parsed = Number(cycleId);
    if (Number.isFinite(parsed) && parsed > 0) {
      payload.cycleId = parsed;
    }
  }

  const severity = (draft.severity ?? "").trim();
  if (draft.clearSeverity) {
    payload.clearSeverity = true;
  } else if (severity !== "") {
    payload.severity = severity;
  }

  const resolution = (draft.resolution ?? "").trim();
  if (draft.clearResolution) {
    payload.clearResolution = true;
  } else if (resolution !== "") {
    payload.resolution = resolution;
  }

  const environment = (draft.environment ?? "").trim();
  if (draft.clearEnvironment) {
    payload.clearEnvironment = true;
  } else if (environment !== "") {
    payload.environment = environment;
  }

  const reproductionSteps = (draft.reproductionSteps ?? "").trim();
  if (draft.clearReproductionSteps) {
    payload.clearReproductionSteps = true;
  } else if (reproductionSteps !== "") {
    payload.reproductionSteps = reproductionSteps;
  }

  const storyPoints = (draft.storyPoints ?? "").trim();
  if (draft.clearStoryPoints) {
    payload.clearStoryPoints = true;
  } else if (storyPoints !== "") {
    const parsed = Number(storyPoints);
    if (Number.isInteger(parsed) && parsed >= 0 && parsed <= 1000) {
      payload.storyPoints = parsed;
    }
  }

  return payload;
}

// ------------------------------------------------------------ 树

/** 树的一行（节点 + 层级），供渲染与「展开全部 / 折叠全部」使用。 */
export interface FlatTaskTreeNode {
  node: TaskTreeNode;
  /**
   * 相对根节点的层级（0 起）。
   *
   * ⚠️ **不用 `depth` 字段算缩进**（决策 D91）：`depth` 是**后端算的绝对层级**
   * （根 = 0），而缩进需要的是**相对当前渲染根的层级**。当树是「以某个任务为根
   * 的子树」时（`rootTaskId` 非空），`depth` 会从 2 开始，直接拿它当缩进会让
   * 整棵子树凭空右移两层。用递归层级则永远正确。
   */
  level: number;
  /** 是否还有子节点（决定是否渲染展开箭头）。 */
  hasChildren: boolean;
}

/**
 * 按**深度优先、前序**摊平树。
 *
 * `expanded` 决定是否展开某个节点的子节点；不传表示**全部展开**。
 * 摊平而不是递归渲染的理由：展开 / 折叠是**前端本地状态，不重新请求**
 * ——摊平成数组后，折叠只是过滤掉一段连续区间。
 *
 * @param nodes    树节点
 * @param expanded 已展开的节点 id 集合；不传表示全部展开
 * @param level    当前层级（内部递归用）
 * @returns 摊平后的行
 */
export function flattenTree(
  nodes: readonly TaskTreeNode[],
  expanded?: ReadonlySet<number>,
  level = 0,
): FlatTaskTreeNode[] {
  const rows: FlatTaskTreeNode[] = [];
  for (const node of nodes) {
    const hasChildren = node.children.length > 0;
    rows.push({ node, level, hasChildren });
    if (hasChildren && (expanded === undefined || expanded.has(node.id))) {
      rows.push(...flattenTree(node.children, expanded, level + 1));
    }
  }
  return rows;
}

/**
 * 收集某节点及其全部后代的 id。
 *
 * 用途：① 「移动」对话框要**排除自己与自己的子树**（否则必然形成环，
 * 后端返回 `TASK_PARENT_CYCLE`）；② 折叠 / 展开的批量操作。
 *
 * @param nodes  树节点
 * @param rootId 目标节点 id
 * @returns id 列表（含 `rootId` 自身）；找不到时返回空数组
 */
export function collectSubtreeIds(nodes: readonly TaskTreeNode[], rootId: number): number[] {
  const found = findTreeNode(nodes, rootId);
  if (found === null) {
    return [];
  }
  const ids: number[] = [];
  const walk = (node: TaskTreeNode): void => {
    ids.push(node.id);
    node.children.forEach(walk);
  };
  walk(found);
  return ids;
}

/** 在树里按 id 查节点（深度优先）。 */
export function findTreeNode(nodes: readonly TaskTreeNode[], id: number): TaskTreeNode | null {
  for (const node of nodes) {
    if (node.id === id) {
      return node;
    }
    const hit = findTreeNode(node.children, id);
    if (hit !== null) {
      return hit;
    }
  }
  return null;
}

/** 树里的节点总数（递归）。 */
export function countTreeNodes(nodes: readonly TaskTreeNode[]): number {
  return nodes.reduce((sum, node) => sum + 1 + countTreeNodes(node.children), 0);
}

/** 树里所有「有子节点」的 id（用于「展开全部」）。 */
export function collectAllTreeIds(nodes: readonly TaskTreeNode[]): number[] {
  const ids: number[] = [];
  const walk = (node: TaskTreeNode): void => {
    if (node.children.length > 0) {
      ids.push(node.id);
      node.children.forEach(walk);
    }
  };
  nodes.forEach(walk);
  return ids;
}

/** 树的最大相对深度（0 起；空树返回 `-1`）。用于「加载了 N 层」的展示。 */
export function maxTreeLevel(nodes: readonly TaskTreeNode[]): number {
  let deepest = -1;
  const walk = (list: readonly TaskTreeNode[], level: number): void => {
    for (const node of list) {
      deepest = Math.max(deepest, level);
      walk(node.children, level + 1);
    }
  };
  walk(nodes, 0);
  return deepest;
}

/**
 * 物化路径 → 祖先 id 序列（含自身），供面包屑使用。
 *
 * 后端路径形如 `/12/7/78/`。**只做 id 切分，不推断层级**——层级由 `depth` 表达。
 * 树节点响应**不含 `path`**（`TaskTreeNodeResponse` 只有 `depth`），
 * 因此面包屑只在**详情页**用得上（详情响应有 `path`）。
 *
 * @param path 物化路径
 * @returns id 序列；格式异常时返回空数组
 */
export function parsePathIds(path: string | null): number[] {
  if (path === null || path === "") {
    return [];
  }
  return path
    .split("/")
    .map((segment) => segment.trim())
    .filter((segment) => segment !== "")
    .map((segment) => Number(segment))
    .filter((value) => Number.isFinite(value) && value > 0);
}

// ------------------------------------------------------------ 看板分组

/** 看板的一列（列 + 该列下的任务）。 */
export interface TaskBoardGroup {
  column: TaskBoardColumn;
  label: string;
  tasks: TaskSummary[];
}

/**
 * 按状态把扁平列表分到 4 列。
 *
 * ## 三件必须做对的事
 *
 * 1. **列的集合与顺序来自前端常量**（{@link TASK_BOARD_COLUMNS}，决策 D19）：
 *    即使某一列没有任务，**也要渲染空列**——否则用户会以为「这个状态不存在」；
 * 2. **落在 4 列之外的状态不丢弃**：`CANCELLED` / `REOPENED` / `VERIFIED`
 *    的任务会出现在返回的 `unplaced` 里，界面据此显示「另有 N 条不在看板上」
 *    （决策 D84）。直接过滤掉会让用户以为任务丢了；
 * 3. **列内保持后端给的顺序**（`updated_at DESC`）——重新排序会让「最近更新的
 *    在最上面」这条隐含约定失效。
 *
 * @param items 看板返回的扁平列表
 * @returns 4 列 + 未落列的条目
 */
export function groupBoardTasks(items: readonly TaskSummary[]): {
  groups: TaskBoardGroup[];
  unplaced: TaskSummary[];
} {
  const buckets = new Map<TaskBoardColumn, TaskSummary[]>();
  for (const column of TASK_BOARD_COLUMNS) {
    buckets.set(column, []);
  }

  const unplaced: TaskSummary[] = [];
  for (const task of items) {
    if ((TASK_BOARD_COLUMNS as readonly string[]).includes(task.status)) {
      buckets.get(task.status as TaskBoardColumn)?.push(task);
    } else {
      unplaced.push(task);
    }
  }

  return {
    groups: TASK_BOARD_COLUMNS.map((column) => ({
      column,
      label: boardColumnLabel(column),
      tasks: buckets.get(column) ?? [],
    })),
    unplaced,
  };
}

// ------------------------------------------------------------ 变更记录

/** 变更记录按分类分组后的一组。 */
export interface TaskChangeLogGroup {
  changeType: string;
  label: string;
  logs: TaskChangeLog[];
}

/**
 * 变更记录按 `changeType` 分组。
 *
 * **分组只针对当前页**：后端不支持按 `changeType` 筛选（非空即 400），
 * 因此「本页里有几组」不代表「这条任务一共有几组变更」。界面必须写清这一点，
 * 否则用户会以为「历史里只有字段变更」。
 *
 * 组内保持后端给的顺序（`changed_at DESC`），组间按 {@link TASK_CHANGE_TYPES}
 * 的固定顺序，未知分类排在最后（原样展示，不丢弃）。
 *
 * @param logs 当前页的变更记录
 * @returns 分组（空输入返回空数组）
 */
export function groupChangeLogsByType(logs: readonly TaskChangeLog[]): TaskChangeLogGroup[] {
  const buckets = new Map<string, TaskChangeLog[]>();
  for (const log of logs) {
    const bucket = buckets.get(log.changeType);
    if (bucket === undefined) {
      buckets.set(log.changeType, [log]);
    } else {
      bucket.push(log);
    }
  }

  const known = TASK_CHANGE_TYPES.filter((type) => buckets.has(type)).map((type) => ({
    changeType: type as string,
    label: changeTypeLabel(type),
    logs: buckets.get(type) ?? [],
  }));

  const unknown = [...buckets.keys()]
    .filter((type) => !(TASK_CHANGE_TYPES as readonly string[]).includes(type))
    .map((type) => ({ changeType: type, label: type, logs: buckets.get(type) ?? [] }));

  return [...known, ...unknown];
}

/**
 * 变更记录的「旧值 → 新值」文本。
 *
 * `oldValue` / `newValue` 都可能是 `null`（新增字段、或描述变更），
 * 因此必须按可空处理。空值统一显示成「（空）」而不是 `—`：
 * `—` 在表格里表示「这一列没有数据」，而这里表达的是「值被清空了」。
 */
export function describeChangeValues(log: TaskChangeLog): string {
  const oldText = log.oldValue === null || log.oldValue === "" ? "（空）" : log.oldValue;
  const newText = log.newValue === null || log.newValue === "" ? "（空）" : log.newValue;
  return `${oldText} → ${newText}`;
}

/**
 * 变更记录是否由治理者执行。
 *
 * 与 M07 同一判据：`asRole === "GOVERNOR"` 时显示治理者标记。
 * 用等值比较而不是 `includes`——角色值是**闭集**（`OWNER` / `MEMBER` / `VIEWER`
 * / `GOVERNOR`），而 `includes` 会让 `"NOT_GOVERNOR"` 这类值误命中。
 */
export function isGovernorChange(log: TaskChangeLog): boolean {
  return log.asRole === "GOVERNOR";
}

// ------------------------------------------------------------ 列表展示辅助

/**
 * 列表行的「标签数」文案。
 *
 * 列表响应只有 `labelIds`（不含标签详情），因此**不能**显示标签名。
 * 显示数量而不是假装能显示名字：`2 个标签` 是诚实的，
 * 而 `标签 #3` 会让用户以为标签真的叫这个名字。
 */
export function describeLabelCount(labelIds: readonly number[] | undefined): string {
  const count = labelIds?.length ?? 0;
  return count === 0 ? "—" : `${count} 个`;
}

/**
 * 详情页的「为什么按钮都没了」文案。
 *
 * ⚠️ **`projectWritable` 只用于解释，不用于判定**（`07-ui-pages.md` §4.2.1 的
 * 例外条款）：`allowedActions` 已经把它算进去了（归档 → 空数组）。
 * 因此这个函数只在**按钮组已经为空**时被调用，用来解释原因。
 */
export function explainNoActions(task: Pick<TaskDetail, "status" | "projectWritable">): string {
  if (!task.projectWritable) {
    return "项目已归档，任务只读：所有写操作在后端都被拒绝，因此这里没有可执行的按钮。";
  }
  if (task.status === "CANCELLED") {
    return "任务已取消，这是终态，不可再流转。";
  }
  if (task.status === "VERIFIED") {
    return "任务已验证，这是缺陷的终态，不可再流转。";
  }
  return "当前状态下没有可执行的操作。如需继续推进，请先让有权限的人执行上一步流转。";
}
