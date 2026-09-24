/**
 * 状态流转的**展示映射**：动作 → 按钮文案 / 图标 / 二次确认要求 / 对话框形态。
 *
 * **本文件不实现状态机**。状态机只有一份实现，在后端的 `TaskStatusPolicy`
 * （`05-permission-matrix.md` §11.3：「前端自己维护状态机会造成两套状态机」）。
 * 本文件回答的是「后端说这个动作可以，那这个按钮长什么样、点了之后走哪个对话框」。
 *
 * ## 为什么每个动作都要声明 `destructive` / `confirm`
 *
 * `05-permission-matrix.md` §9.1 的六个高危动作里，M08 的状态流转占三个：
 *
 * | 动作 | 二次确认 | 为什么 |
 * |---|---|---|
 * | `cancel` | **是**（+ 理由必填） | **终态，不可逆** |
 * | `request-changes` | **是**（+ 理由必填） | 会把任务退回「进行中」，用户需要知道 |
 * | `reopen` | **是**（+ 理由必填） | 会清空 `completedAt`，是「否定一次完成」 |
 * | `start` / `submit-review` / `complete` / `verify` | 否 | 都是正向推进，可被后续动作修正 |
 *
 * ⚠️ **`move` / `type-change` / `attachment-delete` / `worklog-delete` 不在本表**：
 * 它们**不是状态流转动作**（不出现在 `allowedActions` 里），因此各有独立的对话框
 * （`TaskMoveDialog` / `TaskTypeChangeDialog` / 附件的删除确认 / 工时的删除确认）。
 * 把它们塞进本表会让「`allowedActions` 驱动」这条规则失效——本表的键
 * **必须**是 `TaskAction` 的闭集。
 *
 * ## 与权限点的对应关系（不是 1:1）
 *
 * `task:update` 一个点覆盖 4 个动作（`start` / `submit-review` / `complete` /
 * `request-changes`），`cancel` / `reopen` / `verify` 各有自己的点。
 * 这是后端的刻意设计（`05-permission-matrix.md` §3.3：「不做『一个点管全部流转』
 * ——那会让『只能开始不能完成』无法表达」）。
 *
 * ## 但动作按钮**不用这些权限点做显隐**
 *
 * `07-ui-pages.md` §4.2.1 的规则 3：**不额外判断 `governor` / `myRole`**，
 * 因为后端已经把权限与角色算进 `allowedActions` 了。
 * 本表的 `permission` 因此**只用于 Tooltip 文案**（「这个动作需要什么权限」），
 * 不用于 `Can` 包裹——那样会让「后端放行、界面挡住」的 O-25 缺陷换个形式重演。
 */
import {
  Ban,
  CheckCheck,
  Play,
  RotateCcw,
  Send,
  ShieldCheck,
  Undo2,
  type LucideIcon,
} from "lucide-react";

import { TASK_PERMISSIONS } from "../permissions";
import { TASK_ACTIONS, type TaskAction } from "../types";

/** 按钮点击后走哪种对话框。 */
export type TaskActionDialogKind =
  /** 直接提交（`start` / `submit-review` / `complete` / `verify`）。 */
  | "none"
  /** 通用二次确认（`reopen`，理由必填）。 */
  | "confirm-reason"
  /** 打回（理由必填）。 */
  | "request-changes"
  /** 取消（理由必填 + 二次确认，`confirmed` 走请求体）。 */
  | "cancel";

/**
 * **不需要额外入参**的动作（`dialog === "none"`）。
 *
 * 单独列出来的理由：`useTaskWorkflow` 的 `runSimple` 只接受这 4 个，
 * 而调用点拿到的 `action` 是 `TaskAction`。用一个显式的谓词收窄，
 * 比在调用点写 `action as SimpleTaskAction` 更安全——后者在
 * 「将来某个动作从 `none` 改成 `confirm`」时会静默地继续直接提交，
 * 绕过二次确认。谓词由 {@link TASK_ACTION_METAS} 的 `dialog` 推导，
 * **不可能与映射表不一致**。
 */
export const TASK_SIMPLE_ACTIONS = ["start", "submit-review", "complete", "verify"] as const;

/** 不需要额外入参的动作。 */
export type TaskSimpleAction = (typeof TASK_SIMPLE_ACTIONS)[number];

/** 判断动作是否不需要额外入参（与映射表的 `dialog === "none"` 同源）。 */
export function isTaskSimpleAction(action: TaskAction): action is TaskSimpleAction {
  return TASK_ACTION_META[action].dialog === "none";
}

/** 一个流转动作的展示元数据。 */
export interface TaskActionMeta {
  action: TaskAction;
  /** 按钮文案（`07-ui-pages.md` §4.2.1 的表格逐行对应）。 */
  label: string;
  /** 图标。 */
  icon: LucideIcon;
  /** 需要的权限点（**只用于 Tooltip 文案**，不用于显隐）。 */
  permission: string;
  /** 需要哪个对话框。 */
  dialog: TaskActionDialogKind;
  /** 是否为破坏性操作（决定按钮样式与确认对话框的 `destructive`）。 */
  destructive: boolean;
  /** 按钮是否为「主操作」样式。 */
  primary: boolean;
  /**
   * 按钮的 `title`（悬停说明）。
   *
   * 写「会发生什么」而不是「这是什么」：`cancel` 不可逆、`reopen` 会清空
   * `completedAt`、`verify` 受四眼原则约束——这些后果必须写在用户能看见的地方。
   */
  description: string;
}

/**
 * 7 个动作的展示元数据（**顺序即按钮顺序**）。
 *
 * 顺序刻意是「正向推进在前、破坏性动作在最后」：用户扫一眼按钮组时的注意力
 * 应该先落在「继续推进」上，而不是「取消」上。
 * 与后端 `TaskStatusPolicy` 的 `Transition` 声明顺序也基本一致。
 */
export const TASK_ACTION_METAS: TaskActionMeta[] = [
  {
    action: "start",
    label: "开始",
    icon: Play,
    permission: TASK_PERMISSIONS.UPDATE,
    dialog: "none",
    destructive: false,
    primary: true,
    description: "把任务从「待办」推进到「进行中」。",
  },
  {
    action: "submit-review",
    label: "提交复核",
    icon: Send,
    permission: TASK_PERMISSIONS.UPDATE,
    dialog: "none",
    destructive: false,
    primary: true,
    description: "表示已完成开发，等待复核。复核不通过时会被打回「进行中」。",
  },
  {
    action: "complete",
    label: "完成",
    icon: CheckCheck,
    permission: TASK_PERMISSIONS.UPDATE,
    dialog: "none",
    destructive: false,
    primary: true,
    description: "把任务标记为已完成。对缺陷而言这不是终点——还需要有人「确认修复」。",
  },
  {
    action: "request-changes",
    label: "打回",
    icon: RotateCcw,
    permission: TASK_PERMISSIONS.UPDATE,
    dialog: "request-changes",
    destructive: true,
    primary: false,
    description: "把任务退回「进行中」。必须填写理由：执行人会看到它，并据此继续。",
  },
  {
    action: "verify",
    label: "确认修复",
    icon: ShieldCheck,
    permission: TASK_PERMISSIONS.VERIFY,
    dialog: "none",
    destructive: false,
    primary: true,
    description: "仅缺陷有这一步。受四眼原则约束：确认修复的人不能是负责人本人（治理者也不豁免）。",
  },
  {
    action: "reopen",
    label: "重新打开",
    icon: Undo2,
    permission: TASK_PERMISSIONS.REOPEN,
    dialog: "confirm-reason",
    destructive: true,
    primary: false,
    description: "仅缺陷可用。会把任务从「已完成」退回「重新打开」，并清空完成时间——需要二次确认。",
  },
  {
    action: "cancel",
    label: "取消",
    icon: Ban,
    permission: TASK_PERMISSIONS.CANCEL,
    dialog: "cancel",
    destructive: true,
    primary: false,
    description: "取消是终态且不可逆。必须填写理由，且需要二次确认。",
  },
];

/** 动作 → 元数据。 */
export const TASK_ACTION_META: Record<TaskAction, TaskActionMeta> = Object.fromEntries(
  TASK_ACTION_METAS.map((meta) => [meta.action, meta]),
) as Record<TaskAction, TaskActionMeta>;

/**
 * 把后端返回的 `allowedActions` 归一成**有序、已知**的动作列表。
 *
 * 两件事：
 * 1. **过滤未知动作**：后端将来新增动作时，前端不该渲染一个没有文案的按钮
 *    （会显示成空按钮），而是忽略它——同时不影响已知动作的显示。
 *    这是「不认识的值原样展示」规则的例外：状态徽标可以原样展示，
 *    但**按钮没有文案就没法展示**，忽略是唯一不产生坏界面的选择。
 * 2. **按固定顺序排序**：后端返回的是 `List<String>`（由 `Set` 转来），
 *    顺序不稳定。直接渲染会让按钮顺序随机变化——同一个页面刷新两次
 *    按钮位置不同，用户会以为点错了。
 *
 * ## ⚠️ 排序依据是**本文件的展示顺序**，不是 `TASK_ACTIONS` 的顺序
 *
 * `TASK_ACTIONS`（`types.ts`）的顺序刻意与**后端 `TaskStatusPolicy` 的
 * `Transition` 声明顺序**一致（那是领域枚举顺序），而按钮的显示顺序是**UI 决策**：
 * 正向推进在前、破坏性动作在最后。两者不等价——`TASK_ACTIONS` 里 `cancel`
 * 排在 `verify` 之前，直接照它渲染会让「取消」出现在「确认修复」左边。
 *
 * 因此这里用 {@link TASK_ACTION_METAS}（「顺序即按钮顺序」，其注释已写明）
 * 作为排序依据。两个数组的**集合**必须一致，由
 * `task-status-flow.test.ts` 守住。
 *
 * @param allowedActions 后端返回的动作名数组
 * @returns 已知动作，按 {@link TASK_ACTION_METAS} 的顺序
 */
export function orderAllowedActions(allowedActions: readonly string[] | undefined): TaskAction[] {
  if (allowedActions === undefined || allowedActions.length === 0) {
    return [];
  }
  const allowed = new Set(allowedActions);
  return TASK_ACTION_METAS.map((meta) => meta.action).filter((action) => allowed.has(action));
}

/**
 * `allowedActions` 里是否有本模块**不认识**的动作。
 *
 * 与 {@link orderAllowedActions} 配套：它负责过滤，本函数负责**如实告知**。
 * 界面据此显示一句「后端提供了 N 个前端不认识的动作」——静默丢弃会让
 * 「后端已交付新动作、前端还没跟上」这件事完全不可见。
 *
 * @param allowedActions 后端返回的动作名数组
 */
export function countUnknownActions(allowedActions: readonly string[] | undefined): number {
  if (allowedActions === undefined) {
    return 0;
  }
  return allowedActions.filter((action) => !(TASK_ACTIONS as readonly string[]).includes(action))
    .length;
}
