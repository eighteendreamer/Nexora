/**
 * 状态流转的**展示映射**：动作 → 按钮文案 / 图标 / 二次确认要求 / 对话框形态。
 *
 * **本文件不实现状态机**。状态机只有一份实现，在后端的 `RequirementStatusPolicy`
 * （`05-permission-matrix.md` §11.3：「前端自己维护状态机会造成两套状态机」）。
 * 本文件回答的是「后端说这个动作可以，那这个按钮长什么样、点了之后走哪个对话框」。
 *
 * 三个来源的 AND 决定按钮的**可见 / 可用**（`07-ui-pages.md` §7.2）：
 *
 * | 来源 | 由谁判定 | 不满足时 |
 * |---|---|---|
 * | ① 状态允许（`allowedActions` 含该动作） | 后端 | **不渲染**（解释它需要描述整个状态机，太长） |
 * | ② 权限点（{@link RequirementActionMeta.permission}） | `Can` / `usePermission` | **渲染为禁用 + Tooltip「需要权限『XXX』」** |
 * | ③ 项目角色（≥ `MEMBER`，治理者等同 `OWNER`） | `roleAtLeast` | **渲染为禁用 + Tooltip「需要项目成员角色」** |
 * | ④ 项目已归档 | `ProjectContext.archived` | **渲染为禁用 + Tooltip「项目已归档」** |
 *
 * ②③④ 的差异只有「为什么不能点」，因此统一由 `RequirementActionBar` 组装
 * 一个 `disabledReason`，本文件只提供 ① 的映射与文案。
 */
import {
  Ban,
  CheckCheck,
  CheckCircle2,
  Eye,
  Play,
  Send,
  Undo2,
  XCircle,
  type LucideIcon,
} from "lucide-react";

import { REQUIREMENT_PERMISSIONS } from "../permissions";
import { REQUIREMENT_ACTIONS, type RequirementAction } from "../types";

/** 按钮点击后走哪种对话框。 */
export type RequirementActionDialogKind =
  /** 直接提交（提交 / 开始评审 / 开始开发 / 完成）。 */
  | "none"
  /** 通用二次确认（重开）。 */
  | "confirm"
  /** 必填驳回理由。 */
  | "reject"
  /** 必填取消理由 + 级联开关。 */
  | "cancel";

/**
 * **不需要额外入参**的动作（`dialog === "none"`）。
 *
 * 单独列出来的理由：`useRequirementWorkflow` 的 `runSimple` 只接受这 5 个，
 * 而调用点拿到的 `action` 是 `RequirementAction`。用一个显式的谓词收窄，
 * 比在调用点写 `action as SimpleRequirementAction` 更安全——
 * 后者在「将来某个动作从 `none` 改成 `confirm`」时会静默地继续直接提交，
 * 绕过二次确认。谓词由 {@link REQUIREMENT_ACTION_METAS} 的 `dialog` 推导，
 * **不可能与映射表不一致**。
 */
export const REQUIREMENT_SIMPLE_ACTIONS = [
  "submit",
  "start-review",
  "resubmit",
  "start",
  "complete",
] as const;

/** 不需要额外入参的动作。 */
export type RequirementSimpleAction = (typeof REQUIREMENT_SIMPLE_ACTIONS)[number];

/** 判断动作是否不需要额外入参（与映射表的 `dialog === "none"` 同源）。 */
export function isRequirementSimpleAction(
  action: RequirementAction,
): action is RequirementSimpleAction {
  return REQUIREMENT_ACTION_META[action].dialog === "none";
}

/** 一个流转动作的展示元数据。 */
export interface RequirementActionMeta {
  action: RequirementAction;
  /** 按钮文案（`07-ui-pages.md` §4.2 的表格逐行对应）。 */
  label: string;
  /** 图标。 */
  icon: LucideIcon;
  /** 需要的权限点。 */
  permission: string;
  /** 需要哪个对话框。 */
  dialog: RequirementActionDialogKind;
  /** 是否为破坏性操作（决定按钮样式与确认对话框的 `destructive`）。 */
  destructive: boolean;
  /** 按钮是否为「主操作」样式。 */
  primary: boolean;
  /**
   * 按钮的 `title`（悬停说明）。
   *
   * 写「会发生什么」而不是「这是什么」：`approve` 会消耗研发资源、
   * `cancel` 可能级联、`move` 会批量改后代——这些后果必须写在用户能看见的地方。
   */
  description: string;
}

/**
 * 9 个动作的展示元数据（**顺序即按钮顺序**）。
 *
 * 顺序刻意是「正向推进在前、取消在最后」：用户扫一眼按钮组时的注意力
 * 应该先落在「继续推进」上，而不是「取消」上。
 */
export const REQUIREMENT_ACTION_METAS: RequirementActionMeta[] = [
  {
    action: "submit",
    label: "提交",
    icon: Send,
    permission: REQUIREMENT_PERMISSIONS.SUBMIT,
    dialog: "none",
    destructive: false,
    primary: true,
    description: "提交后进入待评审。提交前必须关联项目——没有项目的需求提交后没人看得见。",
  },
  {
    action: "start-review",
    label: "开始评审",
    icon: Eye,
    permission: REQUIREMENT_PERMISSIONS.REVIEW,
    dialog: "none",
    destructive: false,
    primary: false,
    description: "表示你已接单、正在评审。这是一个过程状态，不是必经过的关卡。",
  },
  {
    action: "approve",
    label: "批准",
    icon: CheckCircle2,
    permission: REQUIREMENT_PERMISSIONS.APPROVE,
    dialog: "none",
    destructive: false,
    primary: true,
    description: "批准后需求可以开始开发。注意：批准会消耗研发资源，且不能批准自己创建的需求。",
  },
  {
    action: "reject",
    label: "驳回",
    icon: XCircle,
    permission: REQUIREMENT_PERMISSIONS.REJECT,
    dialog: "reject",
    destructive: true,
    primary: false,
    description: "驳回必须填写理由：创建者会看到它，并据此修改后重新提交。",
  },
  {
    action: "resubmit",
    label: "重新提交",
    icon: Send,
    permission: REQUIREMENT_PERMISSIONS.SUBMIT,
    dialog: "none",
    destructive: false,
    primary: true,
    description: "修改后重新提交，回到待评审。",
  },
  {
    action: "start",
    label: "开始开发",
    icon: Play,
    permission: REQUIREMENT_PERMISSIONS.UPDATE,
    dialog: "none",
    destructive: false,
    primary: true,
    description: "把需求推进到开发中。",
  },
  {
    action: "complete",
    label: "完成",
    icon: CheckCheck,
    permission: REQUIREMENT_PERMISSIONS.UPDATE,
    dialog: "none",
    destructive: false,
    primary: true,
    description: "所有子需求都已完成或取消时才能完成本需求；否则后端会列出未完成的子需求。",
  },
  {
    action: "reopen",
    label: "重开",
    icon: Undo2,
    permission: REQUIREMENT_PERMISSIONS.UPDATE,
    dialog: "confirm",
    destructive: false,
    primary: false,
    description: "把已完成的需求退回开发中。需要二次确认：重开会丢掉「已完成」这个事实。",
  },
  {
    action: "cancel",
    label: "取消",
    icon: Ban,
    permission: REQUIREMENT_PERMISSIONS.CANCEL,
    dialog: "cancel",
    destructive: true,
    primary: false,
    description: "取消是终态且不可逆。可以选择同时取消未完成的子需求（级联）。",
  },
];

/** 动作 → 元数据。 */
export const REQUIREMENT_ACTION_META: Record<RequirementAction, RequirementActionMeta> =
  Object.fromEntries(REQUIREMENT_ACTION_METAS.map((meta) => [meta.action, meta])) as Record<
    RequirementAction,
    RequirementActionMeta
  >;

/**
 * 把后端返回的 `allowedActions` 归一成**有序、已知**的动作列表。
 *
 * 两件事：
 * 1. **过滤未知动作**：后端将来新增动作时，前端不该渲染一个没有文案的按钮
 *    （会显示成空按钮），而是忽略它——同时不影响已知动作的显示。
 *    这是「不认识的值原样展示」规则的例外：状态徽标可以原样展示，
 *    但**按钮没有文案就没法展示**，忽略是唯一不产生坏界面的选择。
 * 2. **按固定顺序排序**：后端返回的是 `Set`，顺序不稳定（`Set.of` 的迭代顺序
 *    取决于哈希）。直接渲染会让按钮顺序随机变化——同一个页面刷新两次
 *    按钮位置不同，用户会以为点错了。
 *
 * @param allowedActions 后端返回的动作名数组
 * @returns 已知动作，按 {@link REQUIREMENT_ACTION_METAS} 的顺序
 */
export function orderAllowedActions(
  allowedActions: readonly string[] | undefined,
): RequirementAction[] {
  if (allowedActions === undefined || allowedActions.length === 0) {
    return [];
  }
  const allowed = new Set(allowedActions);
  return REQUIREMENT_ACTIONS.filter((action) => allowed.has(action));
}
