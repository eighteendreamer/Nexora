/**
 * Nexora_Project 的纯函数与格式化规则。
 *
 * 单独成文件而不是塞进页面或组件：这些规则（时间显示格式、降级文案、
 * 错误码到提示的映射、里程碑分组）被列表页、详情页、多个对话框共用，
 * 各写一份必然漂移——而「同一个规则只有一个可信实现」是工程的硬要求。
 *
 * 本文件**不依赖 React，也不发起请求**，因此可以直接被单测覆盖。
 */
import { ApiError } from "@/lib/api-client";

import {
  DEGRADATION_IMPACTS,
  PROJECT_ERROR_CODES,
  PROJECT_ERROR_MESSAGES,
  PROJECT_STATUS_LABELS,
  type Degradation,
  type MilestoneStatus,
  type ProjectListItem,
  type ProjectMilestone,
  type ProjectStatus,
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
 */
export function formatLocalDate(value: string | null): string {
  return value === null || value === "" ? "—" : value;
}

/** 显示到分钟：`09-17 15:04`（列表用，`07-ui-pages.md` §4.1.4）。 */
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

/** 显示到分钟：`2026-09-17 15:04`（详情与概览用）。 */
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

/** 只取日期部分（把 `Instant` 转成 `YYYY-MM-DD`，详情页的「创建于」用）。 */
export function formatDatePart(iso: string | null): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
}

/**
 * `YYYY-MM-DD`（`<input type="date">` 的取值）→ 提交用字符串。
 *
 * 空串返回 `undefined` 而不是空串：`api-client` 会丢弃 `undefined`，
 * 而空串会被后端当作一个真实值去解析（Jackson 会报解析失败）。
 */
export function fromDateInput(value: string): string | undefined {
  const trimmed = value.trim();
  return trimmed === "" ? undefined : trimmed;
}

/** 提交用字符串 → `YYYY-MM-DD`（表单回填）。 */
export function toDateInput(value: string | null | undefined): string {
  return value ?? "";
}

/** 百分比显示；`null` 表示「无法计算」（如没有里程碑），不显示成 0%。 */
export function formatPercent(rate: number | null): string {
  return rate === null ? "—" : `${Math.round(rate * 100)}%`;
}

// ------------------------------------------------------------ 降级显示

/**
 * 企业名显示。
 *
 * 降级时**保留 id**（`企业 #10`）而不是显示 `—`（`07-ui-pages.md` §6.4）：
 * `—` 会让人以为「这个字段是空的」，而 `企业 #10` 明确表达
 * 「我知道它指向 10 号企业，只是查不到名字」。
 */
export function displayOrganizationName(id: number, name: string | null): string {
  return name ?? `企业 #${id}`;
}

/** 员工姓名显示；降级时保留 id。 */
export function displayEmployeeName(id: number | null, name: string | null): string {
  if (name !== null) {
    return name;
  }
  return id === null ? "—" : `员工 #${id}`;
}

/** 部门名显示；降级时保留 id。 */
export function displayDepartmentName(id: number | null, name: string | null): string {
  if (name !== null) {
    return name;
  }
  return id === null ? "—" : `部门 #${id}`;
}

/**
 * 降级记录的提示文案（`07-ui-pages.md` §5.4）。
 *
 * ## 数据来源是 `Result` 信封顶层的 `degradations[]`
 *
 * 本文件此前有一个 `describeNameDegradation({ organization: name === null, ... })`，
 * 它**由「名称为 `null`」反推降级**——因为当时 `api.ts` 用 `api.get`，
 * 降级记录在客户端第一层就被丢掉了。反推必然把两件事混为一谈：
 *
 * - 企业**本来就没填名字**（正常数据）；
 * - 组织模块**挂了**（故障）。
 *
 * 这正是「读不到当没有」。2026-10-31 起 `api.ts` 改用 `api.getEnvelope`，
 * 反推函数删除，提示改由**真实的 `degradations`** 驱动。
 * 名称退化为「企业 #7」仍然会发生，但那只是**显示规则**，不再附带任何猜测。
 *
 * ## 两种 `impact` 必须说成两件事
 *
 * `ORGANIZATION_NAME_UNAVAILABLE` 是「模块整体不在」（Bean 缺失），
 * `ORGANIZATION_READ_FAILED` 是「这一次调用抛了」。用户能做的事一样（稍后重试），
 * 但管理员要查的东西完全不同，因此措辞必须能区分 —— 见
 * `lib/project-format.test.ts` 里「两条的措辞必须不同」那条。
 *
 * @param degradations 信封里的降级记录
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

    if (item.impact === DEGRADATION_IMPACTS.ORGANIZATION_NAME_UNAVAILABLE) {
      sentences.push(
        "组织模块当前不可用：企业名称与成员姓名暂时无法解析，已退化为显示标识（如「企业 #7」）。" +
          "这不是「没有名字」——是这个模块没有装配上。其余功能正常，请联系管理员。" +
          hint,
      );
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.ORGANIZATION_READ_FAILED) {
      sentences.push(
        "组织数据这次读取失败：企业名称与成员姓名暂时无法解析，已退化为显示标识。" +
          "数据本身没有丢失，稍后重试即可恢复；若持续失败请联系管理员。" +
          hint,
      );
      continue;
    }

    // 不认识的 impact：如实展示原始标识，不猜它的含义。
    // 猜错会让用户去排查一个本来正常的东西。
    sentences.push(
      `依赖「${item.dependency}」发生了降级（影响标识 ${item.impact}），含义请咨询管理员。${hint}`,
    );
  }

  return sentences.length === 0 ? null : sentences.join("");
}

// ------------------------------------------------------------ 错误提示

/** 是否「项目不存在或不可见」（404）。两种含义刻意不区分，见契约 D58。 */
export function isProjectNotFound(error: unknown): boolean {
  return error instanceof ApiError && error.code === PROJECT_ERROR_CODES.NOT_FOUND;
}

/** 是否权限点不足（403 `FORBIDDEN`）。 */
export function isForbidden(error: unknown): boolean {
  return error instanceof ApiError && error.code === PROJECT_ERROR_CODES.FORBIDDEN;
}

/** 是否依赖降级（503 的两个码）。 */
export function isDependencyUnavailable(error: unknown): boolean {
  return (
    error instanceof ApiError &&
    (error.code === PROJECT_ERROR_CODES.DEPENDENCY_UNAVAILABLE ||
      error.code === PROJECT_ERROR_CODES.ORGANIZATION_UNAVAILABLE)
  );
}

/**
 * 自定义字段写入不可用（**M04 未交付 `CustomFieldWriteFacade`**）。
 *
 * 后端在「取值非空」时返回 503 `PROJECT_DEPENDENCY_UNAVAILABLE`。这与
 * 「组织模块不可用」共用同一个错误码，因此**只能靠调用点区分**：
 * 自定义字段的保存失败走这里，给出「能力尚未交付」的可读提示，
 * 而不是让用户看到一个空白错误。
 */
export function isCustomFieldWriteUnavailable(error: unknown): boolean {
  return isDependencyUnavailable(error);
}

/**
 * 错误 → 用户可读提示。
 *
 * 优先用本模块维护的文案（`PROJECT_ERROR_MESSAGES`），没有映射时回落到后端
 * `message`——M03 的拒绝响应里带权限点编码（`10-open-questions.md` Q23），
 * 因此「缺少权限 project:create」这类信息不会丢。
 */
export function describeProjectError(error: unknown): string {
  if (error instanceof ApiError) {
    const mapped = PROJECT_ERROR_MESSAGES[error.code as keyof typeof PROJECT_ERROR_MESSAGES];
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

// ------------------------------------------------------------ 列表与表格

/** 项目编码首字母（用于中性灰方块头像，决策 D115：不做彩色图标）。 */
export function projectInitial(code: string): string {
  return code.slice(0, 1).toUpperCase();
}

/** 项目状态文案。 */
export function projectStatusLabel(status: string): string {
  return PROJECT_STATUS_LABELS[status as ProjectStatus] ?? status;
}

/** 项目是否归档。**用 `status` 字段而不是 `archivedAt` 是否为空**（两者同源，但前者是权威枚举）。 */
export function isArchivedProject(project: Pick<ProjectListItem, "status">): boolean {
  return project.status === "ARCHIVED";
}

/** 迭代按开始日期倒序（与后端 `GET /cycles` 的默认排序一致）。 */
export function sortCyclesByStartDesc<T extends { startDate: string | null; id: number }>(
  cycles: readonly T[],
): T[] {
  return [...cycles].sort((a, b) => {
    const left = a.startDate ?? "";
    const right = b.startDate ?? "";
    if (left === right) {
      return b.id - a.id;
    }
    return left < right ? 1 : -1;
  });
}

/** 里程碑分组：有目标日期的按日期升序，未设日期的单独一组（排在最后）。 */
export function splitMilestonesByTargetDate(milestones: readonly ProjectMilestone[]): {
  dated: ProjectMilestone[];
  undated: ProjectMilestone[];
} {
  const dated: ProjectMilestone[] = [];
  const undated: ProjectMilestone[] = [];
  for (const milestone of milestones) {
    if (milestone.targetDate === null || milestone.targetDate === "") {
      undated.push(milestone);
    } else {
      dated.push(milestone);
    }
  }
  dated.sort((a, b) => {
    const left = a.targetDate ?? "";
    const right = b.targetDate ?? "";
    if (left === right) {
      return a.sortOrder - b.sortOrder;
    }
    return left < right ? -1 : 1;
  });
  undated.sort((a, b) => a.sortOrder - b.sortOrder);
  return { dated, undated };
}

/** 里程碑状态文案（`OPEN` / `COMPLETED` 之外的值原样展示）。 */
export function milestoneStatusLabel(status: string): string {
  if (status === "OPEN") {
    return "进行中";
  }
  if (status === "COMPLETED") {
    return "已完成";
  }
  return status;
}

/** 里程碑是否已完成。 */
export function isMilestoneCompleted(milestone: Pick<ProjectMilestone, "status">): boolean {
  return milestone.status === ("COMPLETED" satisfies MilestoneStatus);
}

/**
 * 当前是否存在进行中的迭代。
 *
 * 由它驱动「激活」按钮的禁用（`07-ui-pages.md` §4.3）：同一时间只能有一个 `ACTIVE`
 * 迭代，**不要让用户点了才收到 409**。
 */
export function hasActiveCycle(cycles: readonly { status: string }[]): boolean {
  return cycles.some((cycle) => cycle.status === "ACTIVE");
}

/** 迭代日期区间显示：`09-01 ~ 09-30`。 */
export function formatDateRange(start: string | null, end: string | null): string {
  const left = start ?? "未设";
  const right = end ?? "未设";
  return `${left} ~ ${right}`;
}

// ------------------------------------------------------------ 视图筛选条件

/** 视图 `filter` 的键值对编辑行（决策 D116：通用键值对编辑器，M06 不解析语义）。 */
export interface FilterEntryRow {
  key: string;
  /** 值以文本编辑；提交时尝试按 JSON 解析（数字 / 布尔 / 数组 / 对象），失败则当字符串。 */
  value: string;
}

/** 把 `filter` 对象摊平成编辑行。数组与对象按 JSON 文本展示，避免丢结构。 */
export function toFilterEntries(filter: Record<string, unknown> | null): FilterEntryRow[] {
  if (filter === null) {
    return [];
  }
  return Object.entries(filter).map(([key, value]) => ({
    key,
    value: typeof value === "string" ? value : JSON.stringify(value),
  }));
}

/**
 * 编辑行 → `filter` 对象。
 *
 * 空键的行被丢弃（用户点了「添加一行」但没填）；值优先按 JSON 解析，
 * 解析失败则当字符串——这样 `priority: ["HIGH"]` 与 `ownerId: 42` 都能正确保存，
 * 而 `name: 待办` 也不会因为不是合法 JSON 就被丢掉。
 */
export function fromFilterEntries(rows: readonly FilterEntryRow[]): Record<string, unknown> {
  const filter: Record<string, unknown> = {};
  for (const row of rows) {
    const key = row.key.trim();
    if (key === "") {
      continue;
    }
    const raw = row.value.trim();
    if (raw === "") {
      filter[key] = null;
      continue;
    }
    try {
      filter[key] = JSON.parse(raw);
    } catch {
      filter[key] = raw;
    }
  }
  return filter;
}

/**
 * 视图归属的可读说明。
 *
 * **前端不能假设「列表里的视图都是我的」**：项目 `OWNER` 会看到别人的私有视图
 * （契约 §6.2），而 `ownerId` 是 IAM 用户标识的字符串。
 */
export function describeViewOwnership(
  shared: boolean,
  ownerId: string,
  currentUserId: string | undefined,
): string {
  const mine = currentUserId !== undefined && ownerId === currentUserId;
  if (shared) {
    return mine ? "团队共享 · 我创建" : `团队共享 · 用户 #${ownerId} 创建`;
  }
  return mine ? "私有 · 我创建" : `私有 · 用户 #${ownerId} 创建`;
}
