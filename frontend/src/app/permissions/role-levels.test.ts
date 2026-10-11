import { describe, expect, it } from "vitest";

import {
  PROJECT_ROLE_LEVELS,
  roleAtLeast,
  roleAtLeastOrGovernor,
} from "@/app/permissions/role-levels";
// ⚠️ 这三个 import 是**守卫的一部分**：它们证明各模块只是**转发**同一份实现，
//    而不是各写一份（见下面的「同一份实现」用例）。
import { PROJECT_ROLE_LEVELS as PROJECT_LEVELS_VIA_M06 } from "@/modules/project/permissions";
import {
  REQUIREMENT_ROLE_LEVELS,
  roleAtLeast as requirementRoleAtLeast,
} from "@/modules/requirement/permissions";
import { TASK_ROLE_LEVELS, roleAtLeast as taskRoleAtLeast } from "@/modules/task/permissions";

/**
 * 项目角色等级比较（`ROADMAP.md` §5.5 的 **TD-3**）。
 *
 * ⚠️ 这些用例**原来住在** `modules/project/api.test.ts`（`describe("权限点与角色等级…")`）
 * —— 2026-10-11 随实现一起搬到本文件：**实现的家在哪里，用例就在哪里**。
 * 留在原处会给人「它属于 M06」的错觉，而它其实是**平台级**的
 * （需求 / 任务 / 测试套件都在用）。
 *
 * 本文件承担两件事：
 * 1. 等级比较的**语义**（与后端 `ProjectRole` 同序、`null` 恒不足、治理者等同 OWNER）；
 * 2. ⚠️ **「只有一份实现」的守卫** —— 三个模块的转发必须指向**同一个函数对象**。
 *    没有这一条，将来有人把某个模块的 re-export 改成「复制一份」时，
 *    所有用例**仍然全绿**（因为两份实现此时行为相同），
 *    直到后端加了第四个角色才分叉。
 */
describe("项目角色等级（app/permissions/role-levels）", () => {
  it("等级顺序与后端 ProjectRole 枚举同序（VIEWER < MEMBER < OWNER）", () => {
    expect(PROJECT_ROLE_LEVELS.VIEWER).toBeLessThan(PROJECT_ROLE_LEVELS.MEMBER);
    expect(PROJECT_ROLE_LEVELS.MEMBER).toBeLessThan(PROJECT_ROLE_LEVELS.OWNER);
  });

  it("非成员（null / undefined / 未知角色）恒判定为不足，不抛错", () => {
    expect(roleAtLeast(null, "MEMBER")).toBe(false);
    expect(roleAtLeast(undefined, "MEMBER")).toBe(false);
    // ⚠️ 不认识的角色值（后端将来新增）→ 保守判定为不足，而不是抛错
    expect(roleAtLeast("GOVERNOR", "MEMBER")).toBe(false);
    expect(roleAtLeast("", "VIEWER")).toBe(false);
  });

  it("等级比较按「达到即通过」，与后端 requireAtLeast 一致", () => {
    expect(roleAtLeast("VIEWER", "VIEWER")).toBe(true);
    expect(roleAtLeast("VIEWER", "MEMBER")).toBe(false);
    expect(roleAtLeast("MEMBER", "MEMBER")).toBe(true);
    expect(roleAtLeast("MEMBER", "OWNER")).toBe(false);
    expect(roleAtLeast("OWNER", "OWNER")).toBe(true);
    expect(roleAtLeast("OWNER", "MEMBER")).toBe(true);
  });

  it("治理者（数据范围为全部）等同 OWNER，且不改动 roleAtLeast 本身", () => {
    // 治理者不是成员：roleAtLeast 仍如实为 false，两者不纠缠
    expect(roleAtLeast(null, "OWNER")).toBe(false);
    expect(roleAtLeastOrGovernor(null, "OWNER", true)).toBe(true);
    expect(roleAtLeastOrGovernor(null, "MEMBER", true)).toBe(true);
    // 非治理者时完全等于 roleAtLeast（逐项比对，防止 helper 悄悄放宽）
    for (const role of [null, "VIEWER", "MEMBER", "OWNER", "UNKNOWN"]) {
      for (const required of ["VIEWER", "MEMBER", "OWNER"] as const) {
        expect(roleAtLeastOrGovernor(role, required, false)).toBe(roleAtLeast(role, required));
      }
    }
  });

  it("⚠️⚠️ 「同一份实现」：三个模块的转发必须指向<u>同一个函数对象</u>", () => {
    // 若有人把 re-export 改成「复制一份到本模块」，下面的 `toBe` 会立刻红 ——
    // 而其它用例此时**仍然全绿**（两份实现行为相同），直到后端加第四个角色才分叉。
    expect(requirementRoleAtLeast).toBe(roleAtLeast);
    expect(taskRoleAtLeast).toBe(roleAtLeast);
    expect(PROJECT_LEVELS_VIA_M06).toBe(PROJECT_ROLE_LEVELS);
    expect(REQUIREMENT_ROLE_LEVELS).toBe(PROJECT_ROLE_LEVELS);
    expect(TASK_ROLE_LEVELS).toBe(PROJECT_ROLE_LEVELS);
  });

  it("⚠️ 三个模块的别名是同一套值（不是「恰好相等」的两份常量）", () => {
    expect(Object.keys(REQUIREMENT_ROLE_LEVELS)).toEqual(Object.keys(PROJECT_ROLE_LEVELS));
    expect(Object.keys(TASK_ROLE_LEVELS)).toEqual(Object.keys(PROJECT_ROLE_LEVELS));
  });
});
