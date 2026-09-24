import { describe, expect, it } from "vitest";

import {
  countUnknownActions,
  orderAllowedActions,
  TASK_ACTION_META,
  TASK_ACTION_METAS,
  TASK_SIMPLE_ACTIONS,
} from "./task-status-flow";
import { TASK_ACTIONS } from "../types";

/**
 * 「**只渲染 `allowedActions` 里有的动作**」这条硬规则的纯逻辑守门。
 *
 * `07-ui-pages.md` §4.2.1 的三条硬规则里，前两条都是关于「渲染哪些动作」：
 *
 * | # | 规则 | 本文件怎么守 |
 * |---|---|---|
 * | 1 | 只渲染 `allowedActions` 里的动作 | `orderAllowedActions` 的输出必须是入参的**子集**，且不得凭空多出动作 |
 * | 2 | 不渲染「禁用」的动作 | 不在入参里的动作**不会**出现在输出里——因此界面上不存在「灰着的按钮 + 需要解释」这种形态 |
 *
 * 第三条（不额外判断 `governor` / `myRole`）由 `TaskActionButtons` 的**结构**
 * 保证：它不包 `Can`、不包 `TaskRoleGuard`。这一点无法用纯函数断言，
 * 因此写在组件的注释里并由 `TaskRoleGuard.test.tsx` 从反面钉住
 * （治理者必须被放行——若有人给动作按钮加上角色门禁，就会造出 O-25）。
 *
 * ## 为什么顺序也要断言
 *
 * 后端返回的是 `List<String>`（由 `Set` 转来），**顺序不稳定**。直接渲染会让
 * 「同一个页面刷新两次，按钮位置不同」——用户会以为点错了。
 * 因此输出必须按 `TASK_ACTION_METAS` 的固定顺序。
 */
describe("orderAllowedActions 只放行后端给的动作", () => {
  it("输出是入参的子集（不会凭空多出动作）", () => {
    const allowed = ["start", "cancel"];

    const result = orderAllowedActions(allowed);

    expect(result).toEqual(["start", "cancel"]);
    expect(result.every((action) => allowed.includes(action))).toBe(true);
  });

  it("入参里没有的动作不会出现（规则 2：不渲染禁用态）", () => {
    const result = orderAllowedActions(["complete"]);

    expect(result).toEqual(["complete"]);
    expect(result).not.toContain("cancel");
    expect(result).not.toContain("verify");
  });

  it("按固定顺序排序，与后端给的顺序无关", () => {
    // 后端顺序（`Set` 转 `List`）可能任意；正向推进必须排在破坏性动作之前
    expect(orderAllowedActions(["cancel", "verify", "start"])).toEqual([
      "start",
      "verify",
      "cancel",
    ]);
  });

  it("空数组 / undefined → 空列表（终态或项目归档）", () => {
    expect(orderAllowedActions([])).toEqual([]);
    expect(orderAllowedActions(undefined)).toEqual([]);
  });

  it("未知动作被过滤（按钮没有文案就没法渲染）", () => {
    expect(orderAllowedActions(["start", "future-action"])).toEqual(["start"]);
  });

  it("countUnknownActions 如实统计未知动作（不静默丢弃）", () => {
    expect(countUnknownActions(["start", "future-action", "another"])).toBe(2);
    expect(countUnknownActions(["start"])).toBe(0);
    expect(countUnknownActions(undefined)).toBe(0);
  });
});

describe("TASK_ACTION_META 与动作全集一一对应", () => {
  it("7 个动作都有展示元数据（否则会渲染出空按钮）", () => {
    for (const action of TASK_ACTIONS) {
      expect(TASK_ACTION_META[action]).toBeDefined();
      expect(TASK_ACTION_META[action].label.length).toBeGreaterThan(0);
      expect(TASK_ACTION_META[action].description.length).toBeGreaterThan(0);
    }
  });

  it("两个数组的**集合**一致（只有顺序不同：一个是后端枚举序，一个是按钮序）", () => {
    const fromMetas = TASK_ACTION_METAS.map((meta) => meta.action);
    expect(new Set(fromMetas)).toEqual(new Set(TASK_ACTIONS));
    expect(fromMetas).toHaveLength(TASK_ACTIONS.length);
  });

  it("按钮顺序与后端枚举顺序**刻意不同**（否则取消会排在确认修复左边）", () => {
    const displayOrder = TASK_ACTION_METAS.map((meta) => meta.action);
    // 展示顺序：正向推进 → 确认修复 → 重新打开 → 取消（破坏性在最后）
    expect(displayOrder.indexOf("verify")).toBeLessThan(displayOrder.indexOf("cancel"));
    // 后端枚举顺序里 cancel 在 verify 之前——这正是不能直接照它渲染的原因
    expect(TASK_ACTIONS.indexOf("cancel")).toBeLessThan(TASK_ACTIONS.indexOf("verify"));
  });

  it("四个简单动作不需要对话框，另外三个需要", () => {
    for (const action of TASK_SIMPLE_ACTIONS) {
      expect(TASK_ACTION_META[action].dialog).toBe("none");
    }
    // 理由必填的三个动作（打回 / 重新打开 / 取消）都走对话框
    for (const action of ["request-changes", "reopen", "cancel"] as const) {
      expect(TASK_ACTION_META[action].dialog).not.toBe("none");
    }
  });

  it("破坏性动作的样式标记与实际风险一致", () => {
    // 取消是终态且不可逆；打回与重新打开都会否定一次已完成
    expect(TASK_ACTION_META.cancel.destructive).toBe(true);
    expect(TASK_ACTION_META["request-changes"].destructive).toBe(true);
    expect(TASK_ACTION_META.reopen.destructive).toBe(true);
    // 正向推进不是破坏性动作
    expect(TASK_ACTION_META.start.destructive).toBe(false);
    expect(TASK_ACTION_META.complete.destructive).toBe(false);
  });
});
