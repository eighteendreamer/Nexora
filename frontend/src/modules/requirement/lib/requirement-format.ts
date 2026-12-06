/**
 * Nexora_Requirement 的纯函数与格式化规则。
 *
 * 单独成文件而不是塞进页面或组件：这些规则（时间格式、降级文案、错误码到提示的映射、
 * 树遍历、更新请求体的组装）被列表页、详情页、树页与多个对话框共用，
 * 各写一份必然漂移——而「同一个规则只有一个可信实现」是工程的硬要求。
 *
 * 本文件**不依赖 React，也不发起请求**，因此可以直接被单测覆盖。
 */
import { ApiError } from "@/lib/api-client";

import {
  CHANGE_TYPE_LABELS,
  CHANGE_TYPES,
  DEGRADATION_DEPENDENCIES,
  DEGRADATION_IMPACTS,
  REQUIREMENT_ERROR_CODES,
  REQUIREMENT_ERROR_MESSAGES,
  REQUIREMENT_LIMITS,
  REQUIREMENT_STATUS_DESCRIPTIONS,
  REQUIREMENT_STATUS_LABELS,
  REQUIREMENT_TYPE_LABELS,
  isRequirementStatus,
  isRequirementType,
  type ChangeType,
  type Degradation,
  type RequirementChangeLog,
  type RequirementDetail,
  type RequirementTreeNode,
  type UpdateRequirementPayload,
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
 * 这条规则与 M06 的 `formatLocalDate` 一致（同一坑，同一处理）。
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

/**
 * 「今天 + N 天」的 `YYYY-MM-DD`。
 *
 * 用于模板的 `defaultDueOffsetDays`（相对创建时间的截止天数偏移，决策 D110 的
 * 「从模板创建」预填）。**按本地日期计算**，并且只取日期部分——
 * 与 `formatLocalDate` 同一理由：截止日期是一个「日子」，不是时刻，
 * 用 `toISOString()` 会按 UTC 截断，在东八区会差一天。
 *
 * @param days 偏移天数（可为负）
 * @param now  基准时间（可注入，便于测试）
 * @returns `YYYY-MM-DD`
 */
export function addDaysFromToday(days: number, now: Date = new Date()): string {
  const date = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  date.setDate(date.getDate() + days);
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
}

/**
 * 附件大小显示。
 *
 * 用 1024 进制并保留一位小数：需求附件的量级在 KB–MB，
 * 用 1000 进制会让「20 MB 上限」与显示值差 4.8%，用户会疑惑「为什么 20.1 MB 被拒了」。
 */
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
  const mib = kib / 1024;
  return `${mib.toFixed(1)} MB`;
}

// ------------------------------------------------------------ 名称显示

/**
 * 员工姓名显示；降级时**保留 id**（`员工 #88`）而不是显示 `—`。
 *
 * 与 M06 的 `displayEmployeeName` 同一判据：`—` 会让人以为「这个字段是空的」，
 * 而 `员工 #88` 明确表达「我知道它指向 88 号员工，只是查不到名字」。
 * 需求里负责人与操作人两处都用到它。
 */
export function displayEmployeeName(id: number | null, name: string | null): string {
  if (name !== null && name !== "") {
    return name;
  }
  return id === null ? "—" : `员工 #${id}`;
}

/** 项目名显示；降级时保留 id（M06 不可用虽然会让详情整体 503，但列表的 `projectName` 可能为 `null`）。 */
export function displayProjectName(id: number | null, name: string | null): string {
  if (name !== null && name !== "") {
    return name;
  }
  return id === null ? "未关联项目" : `项目 #${id}`;
}

/**
 * 优先级显示。
 *
 * **中文标签来自 M04 字典**（`priorityLabel`）；M04 不可用时它是 `null`，
 * 此时退回显示原始 code 而**不翻译**——「不翻译」本身就是降级信号，
 * 与 `07-ui-pages.md` §6.4 的规定一致（本地维护一份 code → 中文的映射会在
 * 租户改了字典后显示错误的中文，比不翻译更糟）。
 */
export function displayPriority(priority: string | null, priorityLabel: string | null): string {
  if (priorityLabel !== null && priorityLabel !== "") {
    return priorityLabel;
  }
  if (priority === null || priority === "") {
    return "—";
  }
  return priority;
}

/** 状态文案（不认识的状态值原样展示——后端将来新增状态时不该显示成空白）。 */
export function requirementStatusLabel(status: string): string {
  return isRequirementStatus(status) ? REQUIREMENT_STATUS_LABELS[status] : status;
}

/** 状态的一句话解释（徽标 `title` 用）。 */
export function requirementStatusDescription(status: string): string {
  return isRequirementStatus(status)
    ? REQUIREMENT_STATUS_DESCRIPTIONS[status]
    : "未知状态：前端不认识这个取值（可能是后端新增的），请刷新页面或联系管理员。";
}

/** 类型文案。 */
export function requirementTypeLabel(requirementType: string): string {
  return isRequirementType(requirementType)
    ? REQUIREMENT_TYPE_LABELS[requirementType]
    : requirementType;
}

/** 变更分类文案。 */
export function changeTypeLabel(changeType: string): string {
  return CHANGE_TYPE_LABELS[changeType as ChangeType] ?? changeType;
}

// ------------------------------------------------------------ 降级显示

/**
 * 降级记录 → 用户可读提示。
 *
 * **数据来源是响应里的 `degradations[]`**（不是像 M06 那样「由字段为 `null` 反推」）：
 * 后端 `Result.success(data, degradations)` 真的带了它，因此这里的措辞可以**确定**，
 * 不需要「可能」这类模糊词。这是 M07 相对 M06 的实质改进，理由客观：
 * M06 的分页统一用 Core 的 `PageResult`，**没有承载 `degradations` 的位置**。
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
        "你可见的项目过多，本次列表已收窄为「与我相关的需求」。这不是「系统里只有这些需求」——" +
          "请用「项目」筛选器缩小范围后查看完整列表。",
      );
      continue;
    }

    // O-67：需求树节点数超限。与上一条**必须分开**——两件事的下一步动作不同，
    // 共用一句会在需求树页面上说「你可见的项目过多」（没发生的事），
    // 而那里「按项目筛选」没有指涉对象（页面已经在一个项目内）。
    if (item.impact === DEGRADATION_IMPACTS.TREE_TRUNCATED) {
      sentences.push(
        "这个项目的需求树节点过多，本次只返回顶层节点——顶层的子需求数仍然准确，" +
          "不是「树里只有这些」。请逐层展开查看。",
      );
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.DEPENDENCY_UNAVAILABLE) {
      if (item.dependency === DEGRADATION_DEPENDENCIES.PROJECT) {
        sentences.push(
          "项目模块暂时不可用：跨项目的需求列表无法计算可见范围，因此只显示与你相关的需求；" +
            "项目名可能显示为「项目 #12」。" +
            hint,
        );
        continue;
      }
      if (item.dependency === DEGRADATION_DEPENDENCIES.ORGANIZATION) {
        sentences.push(
          "组织模块暂时不可用：负责人与操作人的姓名无法解析，已退化为显示标识（如「员工 #88」）。" +
            hint,
        );
        continue;
      }
      if (item.dependency === DEGRADATION_DEPENDENCIES.SYSTEM) {
        sentences.push(
          "字典与自定义字段服务暂时不可用：优先级显示原始编码（不翻译成中文），" +
            "自定义字段区域不渲染。" +
            hint,
        );
        continue;
      }
      sentences.push(`依赖「${item.dependency}」暂时不可用，相关字段已退化显示。${hint}`);
      continue;
    }

    // ---- 运行期「读库失败」这一类（后端第 95–98 轮新增，前端此前没跟上）----
    // 与 DEPENDENCY_UNAVAILABLE 的区别：那是「模块整体不在」（Bean 缺失），
    // 这些是「模块在、但这次调用抛了」——用户能做的事一样（稍后重试），
    // 但受影响的列不同，必须说清楚是哪一列。
    // ⚠️ 这一组曾经**全部落到兜底**（只认上面 2 个 impact），表现为把
    //    `PROJECT_READ_FAILED` 这样的内部标识直接显示给用户。见 `types.ts` 的说明。

    if (item.impact === DEGRADATION_IMPACTS.VISIBLE_SCOPE_UNAVAILABLE) {
      sentences.push(
        "可见项目范围暂时不可用：当前列表可能不完整，它只包含已确认与你相关的需求；" +
          "这不是「系统里只有这些需求」。稍后重试即可恢复。" +
          hint,
      );
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.PROJECT_READ_FAILED) {
      sentences.push("项目模块暂时不可用：项目名称无法解析，已退化为显示项目标识。" + hint);
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.PROJECT_ROLE_READ_FAILED) {
      sentences.push(
        "项目角色暂时无法读取：可操作范围可能偏保守，后端仍会按真实角色校验每一次写操作。" + hint,
      );
      continue;
    }

    if (item.impact === DEGRADATION_IMPACTS.EMPLOYEE_READ_FAILED) {
      sentences.push(
        "组织模块暂时不可用：负责人与操作人的姓名无法解析，已退化为显示标识（如「员工 #88」）。" +
          hint,
      );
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

/** 降级记录里是否含「可见范围被收窄」（决定列表页是否显示「按项目筛选」的引导按钮）。 */
export function isVisibleScopeTruncated(degradations: readonly Degradation[] | undefined): boolean {
  return (
    degradations?.some((item) => item.impact === DEGRADATION_IMPACTS.VISIBLE_SCOPE_TRUNCATED) ??
    false
  );
}

// ------------------------------------------------------------ 错误判定

/** 是否「需求不存在或不可见」（404，两种情况刻意不区分）。 */
export function isRequirementNotFound(error: unknown): boolean {
  return error instanceof ApiError && error.code === REQUIREMENT_ERROR_CODES.NOT_FOUND;
}

/** 是否权限点不足（403 `FORBIDDEN`）。 */
export function isForbidden(error: unknown): boolean {
  return error instanceof ApiError && error.code === REQUIREMENT_ERROR_CODES.FORBIDDEN;
}

/** 是否乐观锁冲突（409）——需要「刷新最新数据 / 以我的修改覆盖」而不是普通报错。 */
export function isConcurrentModification(error: unknown): boolean {
  return (
    error instanceof ApiError && error.code === REQUIREMENT_ERROR_CODES.CONCURRENT_MODIFICATION
  );
}

/**
 * 是否四眼原则拒绝（403）。
 *
 * **这是最容易被误认为 Bug 的一处**（`07-ui-pages.md` §6.2 第 3 项）：
 * 用户看到可点击的「批准」，点了却收到 403。前端能做的是**把 403 解释清楚**，
 * 而不是当成通用错误——因为 D99 要求的 `canReview` 字段后端还没返回，
 * 「点击前禁用」在当前契约下无法实现。
 */
export function isSelfReviewForbidden(error: unknown): boolean {
  return error instanceof ApiError && error.code === REQUIREMENT_ERROR_CODES.SELF_REVIEW_FORBIDDEN;
}

/** 是否「还有子需求未完成」（409）——需要列出未完成的子需求，而不是只说一句「不行」。 */
export function isChildrenNotDone(error: unknown): boolean {
  return error instanceof ApiError && error.code === REQUIREMENT_ERROR_CODES.CHILDREN_NOT_DONE;
}

/** 是否项目已归档（409）。 */
export function isProjectArchived(error: unknown): boolean {
  return error instanceof ApiError && error.code === REQUIREMENT_ERROR_CODES.PROJECT_ARCHIVED;
}

/** 是否状态流转非法（409）——通常是「别人先操作了」，应提示刷新。 */
export function isStatusTransitionInvalid(error: unknown): boolean {
  return (
    error instanceof ApiError && error.code === REQUIREMENT_ERROR_CODES.STATUS_TRANSITION_INVALID
  );
}

/** 是否依赖模块不可用（503 的四个码）。 */
export function isDependencyUnavailable(error: unknown): boolean {
  return (
    error instanceof ApiError &&
    (error.code === REQUIREMENT_ERROR_CODES.PROJECT_UNAVAILABLE ||
      error.code === REQUIREMENT_ERROR_CODES.ORGANIZATION_UNAVAILABLE ||
      error.code === REQUIREMENT_ERROR_CODES.DICTIONARY_UNAVAILABLE ||
      error.code === REQUIREMENT_ERROR_CODES.CUSTOM_FIELD_UNAVAILABLE)
  );
}

/** 是否项目角色不足（403）。 */
export function isProjectRoleInsufficient(error: unknown): boolean {
  return (
    error instanceof ApiError && error.code === REQUIREMENT_ERROR_CODES.PROJECT_ROLE_INSUFFICIENT
  );
}

/**
 * 错误 → 用户可读提示。
 *
 * 优先用本模块维护的文案（{@link REQUIREMENT_ERROR_MESSAGES}），没有映射时回落到
 * 后端 `message`——M03 的拒绝响应里带权限点编码（`10-open-questions.md` Q23），
 * 因此「缺少权限 requirement:create」这类信息不会丢。
 */
export function describeRequirementError(error: unknown): string {
  if (error instanceof ApiError) {
    const mapped =
      REQUIREMENT_ERROR_MESSAGES[error.code as keyof typeof REQUIREMENT_ERROR_MESSAGES];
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

/** 编辑表单的草稿（`RequirementFormDialog` 的字段值）。 */
export interface RequirementUpdateDraft {
  title: string;
  description: string;
  /** 用户勾选了「清空正文」。 */
  clearDescription: boolean;
  /** 优先级 code；空串表示「未设置」。 */
  priority: string;
  clearPriority: boolean;
  /** 负责人员工标识；`null` 表示「未设置」。 */
  ownerEmployeeId: number | null;
  clearOwner: boolean;
  /** `YYYY-MM-DD`；空串表示「未设置」。 */
  dueDate: string;
  clearDueDate: boolean;
  requirementType: string;
  /** 草稿绑定所属项目（仅未关联项目的 DRAFT 草稿可提交）。 */
  projectId?: number | null;
  acceptanceCriteria?: string;
  clearAcceptanceCriteria?: boolean;
  storyPoints?: string;
  clearStoryPoints?: boolean;
}

/**
 * 组装 `PATCH /requirements/{id}` 的请求体。
 *
 * **必须保证「值与 clear 标志不同时出现」**：后端在命令构造之前就拒绝这种矛盾输入
 * （400），且错误信息与真正的原因无关，排查成本高。因此互斥性在这里一次性保证，
 * 而不是让每个调用点自己记得。
 *
 * 规则（对四个可空字段 `description` / `priority` / `ownerEmployeeId` / `dueDate` 一致）：
 *
 * | 表单状态 | 发出的字段 |
 * |---|---|
 * | 勾选「清空」 | 只发 `clearXxx: true`（**不发值**） |
 * | 填了新值 | 只发值（**不发标志**） |
 * | 空且原本就是空 | 都不发（「不传」= 不修改） |
 * | 空但原本有值 | 发 `clearXxx: true`（用户的清空意图要表达出来） |
 *
 * `title` 与 `requirementType` **永远发**（非空必填，且后端不支持「清空类型」）。
 *
 * @param draft    表单草稿
 * @param original 原始详情（用于判断「原本有没有值」）
 * @param version  乐观锁版本
 * @returns 请求体
 */
export function buildUpdatePayload(
  draft: RequirementUpdateDraft,
  original: Pick<
    RequirementDetail,
    "description" | "priority" | "ownerEmployeeId" | "dueDate" | "requirementType"
  > & {
    projectId?: number | null;
    acceptanceCriteria?: string | null;
    storyPoints?: number | null;
  },
  version: number,
): UpdateRequirementPayload {
  const payload: UpdateRequirementPayload = {
    title: draft.title.trim(),
    requirementType: draft.requirementType,
    version,
  };

  if (
    original.projectId === null &&
    draft.projectId !== undefined &&
    draft.projectId !== null
  ) {
    payload.projectId = draft.projectId;
  }

  // 正文
  const description = draft.description.trim();
  if (draft.clearDescription) {
    payload.clearDescription = true;
  } else if (description !== "") {
    payload.description = description;
  } else if (original.description !== null && original.description !== "") {
    payload.clearDescription = true;
  }

  // 优先级
  if (draft.clearPriority) {
    payload.clearPriority = true;
  } else if (draft.priority !== "") {
    payload.priority = draft.priority;
  } else if (original.priority !== null) {
    payload.clearPriority = true;
  }

  // 负责人
  if (draft.clearOwner) {
    payload.clearOwner = true;
  } else if (draft.ownerEmployeeId !== null) {
    payload.ownerEmployeeId = draft.ownerEmployeeId;
  } else if (original.ownerEmployeeId !== null) {
    payload.clearOwner = true;
  }

  // 截止日期
  const dueDate = fromDateInput(draft.dueDate);
  if (draft.clearDueDate) {
    payload.clearDueDate = true;
  } else if (dueDate !== undefined) {
    payload.dueDate = dueDate;
  } else if (original.dueDate !== null) {
    payload.clearDueDate = true;
  }

  // 验收标准
  if (draft.acceptanceCriteria !== undefined || draft.clearAcceptanceCriteria) {
    const ac = (draft.acceptanceCriteria ?? "").trim();
    if (draft.clearAcceptanceCriteria) {
      payload.clearAcceptanceCriteria = true;
    } else if (ac !== "") {
      payload.acceptanceCriteria = ac;
    } else if (original.acceptanceCriteria != null && original.acceptanceCriteria !== "") {
      payload.clearAcceptanceCriteria = true;
    }
  }

  // 故事点
  if (draft.storyPoints !== undefined || draft.clearStoryPoints) {
    const sp = (draft.storyPoints ?? "").trim();
    if (draft.clearStoryPoints) {
      payload.clearStoryPoints = true;
    } else if (sp !== "") {
      const parsed = Number(sp);
      if (Number.isInteger(parsed) && parsed >= 0 && parsed <= 1000) {
        payload.storyPoints = parsed;
      }
    } else if (original.storyPoints != null) {
      payload.clearStoryPoints = true;
    }
  }

  return payload;
}

// ------------------------------------------------------------ 附件

/**
 * 附件大小是否超过前端兜底上限。
 *
 * **只用于提前提示**，不作为拦截依据：真正的上限在后端配置项
 * （`requirement.attachment.max-size-bytes`），前端读不到它，
 * 因此超限时仍会提交，由后端的 `REQUIREMENT_ATTACHMENT_SIZE_EXCEEDED` 兜底。
 * 前端不拦的好处是「租户把上限调大了」时不会误拦。
 */
export function exceedsAttachmentSizeLimit(fileSize: number): boolean {
  return fileSize > REQUIREMENT_LIMITS.ATTACHMENT_MAX_SIZE_BYTES;
}

// ------------------------------------------------------------ 树

/** 树的一行（节点 + 层级），供渲染与「展开全部 / 折叠全部」使用。 */
export interface FlatTreeNode {
  node: RequirementTreeNode;
  /** 相对根节点的层级（0 起）。 */
  level: number;
  /** 是否还有子节点（决定是否渲染展开箭头）。 */
  hasChildren: boolean;
}

/**
 * 按**深度优先、前序**摊平树。
 *
 * `expanded` 决定是否展开某个节点的子节点；不传表示**全部展开**。
 * 摊平而不是递归渲染的理由：`07-ui-pages.md` §4.5 要求「展开 / 折叠是前端本地状态，
 * 不重新请求」——摊平成数组后，折叠只是过滤掉一段连续区间，不需要在 JSX 里
 * 传递「第几层」的上下文。
 *
 * @param nodes    树节点
 * @param expanded 已展开的节点 id 集合；不传表示全部展开
 * @param level    当前层级（内部递归用）
 * @returns 摊平后的行
 */
export function flattenTree(
  nodes: readonly RequirementTreeNode[],
  expanded?: ReadonlySet<number>,
  level = 0,
): FlatTreeNode[] {
  const rows: FlatTreeNode[] = [];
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
 * 用途有二：① 「移动」对话框要**排除自己与自己的子树**（否则必然形成环，
 * 后端返回 `REQUIREMENT_HIERARCHY_CYCLE`）；② 折叠 / 展开的批量操作。
 *
 * @param nodes 树节点
 * @param rootId 目标节点 id
 * @returns id 列表（含 `rootId` 自身）；找不到时返回空数组
 */
export function collectSubtreeIds(nodes: readonly RequirementTreeNode[], rootId: number): number[] {
  const found = findTreeNode(nodes, rootId);
  if (found === null) {
    return [];
  }
  const ids: number[] = [];
  const walk = (node: RequirementTreeNode): void => {
    ids.push(node.id);
    node.children.forEach(walk);
  };
  walk(found);
  return ids;
}

/** 在树里按 id 查节点（深度优先）。 */
export function findTreeNode(
  nodes: readonly RequirementTreeNode[],
  id: number,
): RequirementTreeNode | null {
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
export function countTreeNodes(nodes: readonly RequirementTreeNode[]): number {
  return nodes.reduce((sum, node) => sum + 1 + countTreeNodes(node.children), 0);
}

/** 树里所有节点的 id（用于「展开全部」）。 */
export function collectAllTreeIds(nodes: readonly RequirementTreeNode[]): number[] {
  const ids: number[] = [];
  const walk = (node: RequirementTreeNode): void => {
    if (node.children.length > 0) {
      ids.push(node.id);
      node.children.forEach(walk);
    }
  };
  nodes.forEach(walk);
  return ids;
}

/**
 * 物化路径 → 祖先 id 序列（含自身），供面包屑使用。
 *
 * 后端路径形如 `/12/7/78/`。**只做 id 切分，不推断层级**——层级由 `depth` 表达。
 * 树页只拿到 `depth` 而没有 `path`（`RequirementTreeNodeResponse` 不含 `path`），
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

// ------------------------------------------------------------ 变更记录

/** 变更记录按分类分组后的一组。 */
export interface ChangeLogGroup {
  changeType: string;
  label: string;
  logs: RequirementChangeLog[];
}

/**
 * 变更记录按 `changeType` 分组。
 *
 * **分组只针对当前页**：后端不支持按 `changeType` 筛选（传了 400），
 * 因此「本页里有几组」不代表「这条需求一共有几组变更」。界面必须写清这一点，
 * 否则用户会以为「历史里只有字段变更」。
 *
 * 组内保持后端给的顺序（`changed_at DESC`），组间按 {@link CHANGE_TYPES} 的固定顺序，
 * 未知分类排在最后（原样展示，不丢弃）。
 *
 * @param logs 当前页的变更记录
 * @returns 分组（空输入返回空数组）
 */
export function groupChangeLogsByType(logs: readonly RequirementChangeLog[]): ChangeLogGroup[] {
  const buckets = new Map<string, RequirementChangeLog[]>();
  for (const log of logs) {
    const bucket = buckets.get(log.changeType);
    if (bucket === undefined) {
      buckets.set(log.changeType, [log]);
    } else {
      bucket.push(log);
    }
  }

  const known = CHANGE_TYPES.filter((type) => buckets.has(type)).map((type) => ({
    changeType: type as string,
    label: CHANGE_TYPE_LABELS[type],
    logs: buckets.get(type) ?? [],
  }));

  const unknown = [...buckets.keys()]
    .filter((type) => !(CHANGE_TYPES as readonly string[]).includes(type))
    .map((type) => ({ changeType: type, label: type, logs: buckets.get(type) ?? [] }));

  return [...known, ...unknown];
}

/**
 * 变更记录的「旧值 → 新值」文本。
 *
 * `oldValue` / `newValue` 都可能是 `null`（新增字段、或正文变更），
 * 因此必须按可空处理。空值统一显示成「（空）」而不是 `—`：
 * `—` 在表格里表示「这一列没有数据」，而这里表达的是「值被清空了」，
 * 两者含义不同。
 *
 * @param log 变更记录
 * @returns 可读文本
 */
export function describeChangeValues(log: RequirementChangeLog): string {
  const oldText = log.oldValue === null || log.oldValue === "" ? "（空）" : log.oldValue;
  const newText = log.newValue === null || log.newValue === "" ? "（空）" : log.newValue;
  return `${oldText} → ${newText}`;
}

// ------------------------------------------------------------ URL 参数

/**
 * 解析逗号分隔的多值参数（状态 / 类型 / 优先级）。
 *
 * 与后端的解析规则对齐（`RequirementWebSupport.tokensOf`）：空段被丢弃，
 * 因此 `?status=DRAFT,,SUBMITTED` 与 `?status=DRAFT,SUBMITTED` 等价。
 *
 * @param value URL 参数值
 * @returns 非空段列表
 */
export function parseMultiParam(value: string | null): string[] {
  if (value === null || value.trim() === "") {
    return [];
  }
  return value
    .split(",")
    .map((token) => token.trim())
    .filter((token) => token !== "");
}

/**
 * 序列化多值参数。
 *
 * 空数组返回 `undefined`（让 `api-client` 丢弃该参数），而不是空串——
 * 空串会被拼进 URL（`?status=`），虽然后端会归一为空，但可分享的链接会变脏。
 *
 * @param values 值列表
 * @returns 逗号分隔的字符串；空列表返回 `undefined`
 */
export function serializeMultiParam(values: readonly string[]): string | undefined {
  return values.length === 0 ? undefined : values.join(",");
}
