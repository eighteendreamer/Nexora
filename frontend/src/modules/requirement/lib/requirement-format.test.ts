import { describe, expect, it } from "vitest";

import { describeDegradations } from "./requirement-format";
import type { Degradation } from "../types";

/**
 * 降级文案（`07-ui-pages.md` §6.2 / `04-api-contract.md` §1.7）。
 *
 * ## 为什么这个文件在 2026-10-31 才出现
 *
 * `describeDegradations` 此前只认 **2 个** `impact`（`VISIBLE_SCOPE_TRUNCATED` /
 * `DEPENDENCY_UNAVAILABLE`），而 M07 的适配器实际发 **8 个**。
 * 其余 6 个（`VISIBLE_SCOPE_UNAVAILABLE` / `PROJECT_READ_FAILED` /
 * `PROJECT_ROLE_READ_FAILED` / `EMPLOYEE_READ_FAILED` / `PRIORITY_LABEL_READ_FAILED` /
 * `CUSTOM_FIELD_READ_FAILED`）全部落到兜底分支：
 *
 * > 依赖「project」发生了降级（影响标识 PROJECT_READ_FAILED），含义请咨询管理员。
 *
 * **不报错、不崩溃，只是把内部标识甩给用户。** 这与 M08 第一百五十轮是同一个病，
 * 而 M07 的文案函数**一条测试都没有**——所以它一直没人发现。
 *
 * ## 断言为什么这么写
 *
 * 「每条文案互不相同」**不够**：兜底文案里带 `dependency` 名，多条兜底彼此也不相同。
 * 必须同时断言**没有一条是兜底**（兜底的特征串是「影响标识」）。
 * 否则「impact 全部落进 else 分支」也会通过。
 */
function degradation(
  impact: string,
  dependency = "project",
  hint: string | null = null,
): Degradation {
  return { dependency, impact, hint };
}

/** 后端实发的 9 个 `impact`（`grep 'IMPACT_[A-Z_]* = "'` 实测结果）。 */
const REAL_IMPACTS = [
  "VISIBLE_SCOPE_TRUNCATED",
  "TREE_TRUNCATED",
  "DEPENDENCY_UNAVAILABLE",
  "VISIBLE_SCOPE_UNAVAILABLE",
  "PROJECT_READ_FAILED",
  "PROJECT_ROLE_READ_FAILED",
  "EMPLOYEE_READ_FAILED",
  "PRIORITY_LABEL_READ_FAILED",
  "CUSTOM_FIELD_READ_FAILED",
] as const;

describe("describeDegradations", () => {
  it("没有降级时返回 null", () => {
    expect(describeDegradations(undefined)).toBeNull();
    expect(describeDegradations([])).toBeNull();
  });

  it.each([
    ["VISIBLE_SCOPE_TRUNCATED", "已收窄为「与我相关的需求」"],
    ["TREE_TRUNCATED", "只返回顶层"],
    ["DEPENDENCY_UNAVAILABLE", "暂时不可用"],
    ["VISIBLE_SCOPE_UNAVAILABLE", "可能不完整"],
    ["PROJECT_READ_FAILED", "项目名称无法解析"],
    ["PROJECT_ROLE_READ_FAILED", "项目角色暂时无法读取"],
    ["EMPLOYEE_READ_FAILED", "姓名无法解析"],
    ["PRIORITY_LABEL_READ_FAILED", "优先级显示原始编码"],
    ["CUSTOM_FIELD_READ_FAILED", "自定义字段区域暂不渲染"],
  ])("%s 有专属文案（含「%s」的关键词）", (impact, keyword) => {
    const text = describeDegradations([degradation(impact)]);

    expect(text).toContain(keyword);
  });

  it("9 条文案互不相同", () => {
    const texts = REAL_IMPACTS.map((impact) => describeDegradations([degradation(impact)]));

    expect(new Set(texts).size).toBe(REAL_IMPACTS.length);
  });

  it("★ 9 条都不是兜底文案（没有一条含「影响标识」）", () => {
    const texts = REAL_IMPACTS.map((impact) => describeDegradations([degradation(impact)]));

    expect(texts.filter((text) => text !== null && text.includes("影响标识"))).toEqual([]);
  });

  it("同一 dependency + impact 只出一句（降级收集可能重复上报）", () => {
    const text = describeDegradations([
      degradation("EMPLOYEE_READ_FAILED", "organization"),
      degradation("EMPLOYEE_READ_FAILED", "organization"),
    ]);

    expect(text?.match(/姓名无法解析/g)).toHaveLength(1);
  });

  it("去重键是 `dependency|impact` 而不是单独的 `impact`", () => {
    // 后端按 `dependency + impact` 去重（同一个 impact 可能来自不同模块），
    // 前端如果只按 `impact` 去重，会把两条不同来源的降级吞掉一条。
    const text = describeDegradations([
      degradation("PROJECT_READ_FAILED", "project"),
      degradation("PROJECT_READ_FAILED", "system"),
    ]);

    expect(text?.match(/项目名称无法解析/g)).toHaveLength(2);
  });

  it("不认识的 impact 保留原始标识，不猜它的含义", () => {
    const text = describeDegradations([degradation("SOMETHING_NEW")]);

    expect(text).toContain("SOMETHING_NEW");
    expect(text).toContain("影响标识");
  });

  it("★ O-67：两个「截断」来源的文案必须各说各的，不能互相串", () => {
    // 缺陷形态：两处截断（可见项目过多 / 需求树节点过多）共用 VISIBLE_SCOPE_TRUNCATED，
    // 于是在需求树页面上，系统对用户说「你可见的项目过多」——一件没有发生的事，
    // 而且给出的下一步动作（按项目筛选）在该页面没有指涉对象（本页已在一个项目内）。
    const treeText = describeDegradations([degradation("TREE_TRUNCATED", "requirement")]);
    const scopeText = describeDegradations([degradation("VISIBLE_SCOPE_TRUNCATED")]);

    expect(treeText).toContain("只返回顶层");
    expect(treeText).toContain("逐层展开");
    expect(treeText).not.toContain("可见的项目过多");

    expect(scopeText).toContain("可见的项目过多");
    expect(scopeText).not.toContain("只返回顶层");
  });

  it("hint 非空时附在句末（后端给的排查指引不能丢）", () => {
    const text = describeDegradations([
      degradation("EMPLOYEE_READ_FAILED", "organization", "请稍后重试"),
    ]);

    expect(text).toContain("（请稍后重试）");
  });

  it("hint 为空串时不渲染空括号", () => {
    const text = describeDegradations([degradation("EMPLOYEE_READ_FAILED", "organization", "")]);

    expect(text).not.toContain("（）");
  });

  it("多条降级按顺序拼接", () => {
    const text = describeDegradations([
      degradation("VISIBLE_SCOPE_UNAVAILABLE"),
      degradation("EMPLOYEE_READ_FAILED", "organization"),
    ]);

    expect(text).toContain("可能不完整");
    expect(text).toContain("姓名无法解析");
  });
});
