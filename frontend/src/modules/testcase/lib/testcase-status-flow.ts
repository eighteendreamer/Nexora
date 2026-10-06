/**
 * 用例状态与 `allowedActions` 的展示辅助。
 *
 * ## ⚠️ 本文件**不判定**任何业务规则
 *
 * 状态机的唯一可信实现在**后端**（`TestCaseStatusPolicy`，6 条合法边 / 10 种非法组合）。
 * 本文件只做两件事：
 *
 * 1. 把状态与动作名映射成**显示文案与颜色**；
 * 2. 把后端返回的 `allowedActions` 翻译成**按钮清单**。
 *
 * **前端不重算「哪些动作合法」**——若在这里写一份状态机，
 * 它会与后端分叉，而分叉的表现是「界面显示了按钮、点下去 409」
 * （`00-scope.md` §5 坑 #9 的形态）。
 *
 * ## `allowedActions` 与权限点是**两件事**
 *
 * | 来源 | 回答的问题 | 用途 |
 * |---|---|---|
 * | `allowedActions`（后端按状态算） | 当前状态下**业务上允许什么** | 决定**显示哪些按钮** |
 * | 权限点（`can()`） | 当前用户**有没有权限点** | 决定**显示哪些菜单** |
 *
 * 两者**都不能省**：只判权限会让「0 步的草稿」显示「提交生效」按钮，
 * 而点下去 409（因为不满足「至少 1 步」）；只判 `allowedActions`
 * 会让「没有 `testcase:archive` 权限的人」看到归档按钮。
 */

import type { TestCaseStatus } from "../types";

/**
 * 后端 `allowedActions` 里的动作名（与 `04-api-contract.md` §4.4.1 逐字一致）。
 *
 * ⚠️ **它们是字符串而不是枚举**：后端返回的是 `string[]`，
 * 前端做一次映射即可。声明成联合类型能让拼写错误在编译期暴露。
 */
export type TestCaseAction =
  | "update"
  | "replaceSteps"
  | "addAttachment"
  | "replaceTags"
  | "replaceLinks"
  | "activate"
  | "deprecate"
  | "archive"
  | "linkRequirement"
  | "unlinkRequirement"
  | "linkTask"
  | "unlinkTask"
  | "viewVersions";

/** 状态 → 显示文案。 */
const STATUS_LABELS: Record<TestCaseStatus, string> = {
  DRAFT: "草稿",
  ACTIVE: "生效",
  DEPRECATED: "已过时",
  ARCHIVED: "已归档",
};

/**
 * 状态 → Tailwind 类名。
 *
 * ⚠️ **不使用涨跌红绿约定**：那是金融场景的约定（本项目 `regional_conventions`
 * 只在股票/投资相关界面适用）。用例状态表达的是「生命周期阶段」，
 * 用中性色 + 语义色（草稿灰 / 生效绿 / 过时黄 / 归档灰）。
 */
const STATUS_CLASSES: Record<TestCaseStatus, string> = {
  DRAFT: "bg-slate-100 text-slate-700 border-slate-200",
  ACTIVE: "bg-emerald-50 text-emerald-700 border-emerald-200",
  DEPRECATED: "bg-amber-50 text-amber-700 border-amber-200",
  ARCHIVED: "bg-slate-200 text-slate-500 border-slate-300",
};

/**
 * 状态 → 显示文案。
 *
 * @param status 用例状态
 * @returns 中文文案
 */
export function statusLabel(status: TestCaseStatus): string {
  return STATUS_LABELS[status] ?? status;
}

/**
 * 状态 → 徽章类名。
 *
 * @param status 用例状态
 * @returns Tailwind 类名
 */
export function statusClassName(status: TestCaseStatus): string {
  return STATUS_CLASSES[status] ?? STATUS_CLASSES.DRAFT;
}

/** 动作 → 按钮文案。 */
const ACTION_LABELS: Record<TestCaseAction, string> = {
  update: "编辑",
  replaceSteps: "编辑步骤",
  addAttachment: "添加附件",
  replaceTags: "编辑标签",
  replaceLinks: "编辑链接",
  activate: "提交生效",
  deprecate: "标记过时",
  archive: "归档",
  linkRequirement: "关联需求",
  unlinkRequirement: "解除需求关联",
  linkTask: "关联任务",
  unlinkTask: "解除任务关联",
  viewVersions: "版本历史",
};

/**
 * 动作 → 按钮文案。
 *
 * @param action 动作名
 * @returns 中文文案；未知动作返回原值（而不是抛错——后端加一个新动作不应让前端白屏）
 */
export function actionLabel(action: string): string {
  return ACTION_LABELS[action as TestCaseAction] ?? action;
}

/**
 * 需要**二次确认**的动作。
 *
 * ⚠️ **归档是唯一不可逆的状态流转**（终态，没有「取消归档」）。
 * 它在前端必须走确认对话框，且后端也要求 `confirmed: true`
 * ——**前端确认框不是安全边界**，它只是让用户意识到后果。
 */
const HIGH_RISK_ACTIONS: ReadonlySet<string> = new Set(["archive"]);

/**
 * 判断一个动作是否需要二次确认。
 *
 * @param action 动作名
 * @returns 需要二次确认返回 `true`
 */
export function isHighRiskAction(action: string): boolean {
  return HIGH_RISK_ACTIONS.has(action);
}

/**
 * 判断后端是否允许某个动作。
 *
 * @param allowedActions 后端返回的动作清单（可能为 `undefined`——降级或旧版响应）
 * @param action         要检查的动作
 * @returns 允许返回 `true`
 */
export function isActionAllowed(
  allowedActions: readonly string[] | undefined,
  action: TestCaseAction,
): boolean {
  return allowedActions?.includes(action) ?? false;
}
