import { describe, expect, it } from "vitest";

import { describeDegradations } from "./task-format";

/**
 * 降级文案表（`04-api-contract.md` §1.7）。
 *
 * ## 这个文件在补什么
 *
 * `DEGRADATION_IMPACTS` 原先只定义了两个常量（`VISIBLE_SCOPE_TRUNCATED` /
 * `DEPENDENCY_UNAVAILABLE`），而 M08 的**后端适配器实际会发 11 个** ——
 * 其中 9 个是 `*_READ_FAILED` / `*_UNRESOLVED` 这类「运行期读库失败」的标识。
 *
 * 后果不是报错，而是**把原始标识直接给用户看**：
 * 「依赖「organization」发生了降级（影响标识 EMPLOYEE_READ_FAILED），含义请咨询管理员。」
 * ——用户既不知道发生了什么，也不知道自己能做什么。
 *
 * ## 判据（每个 impact 两条）
 *
 * 1. 文案里含**该列的名字**（姓名 / 标签 / 优先级 / 成员 …）—— 用户要知道看哪一列；
 * 2. 文案里**不含** `影响标识` 这个兜底措辞 —— 兜底一旦命中，说明这一类没被翻译。
 *
 * ⚠️ 第 2 条是关键：只断言「文案非空」时，兜底分支也能通过。
 */
describe("describeDegradations 覆盖后端全部 impact", () => {
  const degradation = (dependency: string, impact: string, hint: string | null = null) => ({
    dependency,
    impact,
    hint,
  });

  const cases: Array<[string, string, string]> = [
    // [dependency, impact, 文案里必须出现的关键词]
    ["organization", "EMPLOYEE_READ_FAILED", "姓名"],
    ["project", "PROJECT_READ_FAILED", "项目"],
    ["project", "PROJECT_MEMBER_READ_FAILED", "成员"],
    ["project", "PROJECT_ROLE_READ_FAILED", "角色"],
    ["project", "LINK_METADATA_UNRESOLVED", "标签"],
    ["project", "VISIBLE_SCOPE_UNAVAILABLE", "可见"],
    ["requirement", "REQUIREMENT_READ_FAILED", "需求"],
    ["system", "PRIORITY_LABEL_READ_FAILED", "优先级"],
    ["system", "CUSTOM_FIELD_READ_FAILED", "自定义字段"],
  ];

  it.each(cases)("%s / %s 有专属文案，不走兜底", (dependency, impact, keyword) => {
    const text = describeDegradations([degradation(dependency, impact)]);

    expect(text).not.toBeNull();
    expect(text).toContain(keyword);
    expect(text).not.toContain("影响标识");
  });

  it("每一类的文案互不相同，且都不是兜底", () => {
    const texts = cases.map(
      ([dependency, impact]) => describeDegradations([degradation(dependency, impact)]) as string,
    );

    expect(new Set(texts).size).toBe(cases.length);
    // ⚠️ 只比「互不相同」是**假绿**：兜底文案里带着 dependency 名，
    //    9 条兜底彼此也互不相同。必须同时断言没有一条走兜底。
    expect(texts.filter((text) => text.includes("影响标识"))).toEqual([]);
  });

  it("同一 dependency + impact 只提示一次", () => {
    const text = describeDegradations([
      degradation("organization", "EMPLOYEE_READ_FAILED"),
      degradation("organization", "EMPLOYEE_READ_FAILED"),
    ]);

    expect(text).not.toBeNull();
    expect((text as string).match(/姓名/g)?.length).toBe(1);
  });

  it("未知 impact 仍走兜底并保留原始标识（不猜含义）", () => {
    const text = describeDegradations([degradation("mystery", "SOMETHING_NEW")]);

    expect(text).toContain("SOMETHING_NEW");
  });

  it("无降级时返回 null", () => {
    expect(describeDegradations(undefined)).toBeNull();
    expect(describeDegradations([])).toBeNull();
  });
});
