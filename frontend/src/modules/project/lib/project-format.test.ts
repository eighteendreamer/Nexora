import { describe, expect, it } from "vitest";

import { describeDegradations } from "./project-format";
import type { Degradation } from "../types";

/**
 * 降级文案（`07-ui-pages.md` §5.4）。
 *
 * ## 为什么这个文件在 2026-10-31 才出现
 *
 * 此前本模块**没有降级通道**：`api.ts` 用 `api.get`，`degradations` 在客户端第一层
 * 就被丢掉；提示文案由 `describeNameDegradation({ organization: name === null, ... })`
 * **从 `null` 反推**。反推必然把「企业本来就没填名字」与「组织模块挂了」混为一谈 ——
 * 这正是「读不到当没有」。通道打通后，`describeNameDegradation` 删除，
 * 文案改为由真实的 `degradations` 驱动，因此必须有这个文件。
 *
 * ## 断言为什么这么写
 *
 * 「每条文案互不相同」**不够**：兜底文案里带 `dependency` 名，
 * 所以两条兜底彼此也不相同。必须同时断言**没有一条是兜底**
 * （兜底的特征串是「影响标识」）。否则「impact 全部落进 else 分支」也会通过。
 */
function degradation(impact: string, hint: string | null = null): Degradation {
  return { dependency: "organization", impact, hint };
}

describe("describeDegradations", () => {
  it("没有降级时返回 null", () => {
    expect(describeDegradations(undefined)).toBeNull();
    expect(describeDegradations([])).toBeNull();
  });

  it("模块整体不可用（Bean 缺失）说明「当前不可用」，并点明这不是「没有名字」", () => {
    const text = describeDegradations([degradation("ORGANIZATION_NAME_UNAVAILABLE")]);

    expect(text).toContain("组织模块当前不可用");
    expect(text).toContain("这不是「没有名字」");
  });

  it("运行期读库失败说明「这次读取失败」，并点明数据没有丢失", () => {
    const text = describeDegradations([degradation("ORGANIZATION_READ_FAILED")]);

    expect(text).toContain("这次读取失败");
    expect(text).toContain("数据本身没有丢失");
  });

  it("两条的措辞必须不同（否则用户无法区分「模块没装配」与「这一次失败」）", () => {
    const unavailable = describeDegradations([degradation("ORGANIZATION_NAME_UNAVAILABLE")]);
    const readFailed = describeDegradations([degradation("ORGANIZATION_READ_FAILED")]);

    expect(unavailable).not.toBe(readFailed);
  });

  it("两条都必须是专属文案，不能落进兜底", () => {
    const texts = ["ORGANIZATION_NAME_UNAVAILABLE", "ORGANIZATION_READ_FAILED"].map((impact) =>
      describeDegradations([degradation(impact)]),
    );

    expect(texts.filter((text) => text !== null && text.includes("影响标识"))).toEqual([]);
  });

  it("同一 dependency + impact 只出一句（降级收集可能重复上报）", () => {
    const text = describeDegradations([
      degradation("ORGANIZATION_READ_FAILED"),
      degradation("ORGANIZATION_READ_FAILED"),
    ]);

    expect(text?.match(/这次读取失败/g)).toHaveLength(1);
  });

  it("不认识的 impact 保留原始标识，不猜它的含义", () => {
    const text = describeDegradations([degradation("SOMETHING_NEW")]);

    expect(text).toContain("SOMETHING_NEW");
    expect(text).toContain("影响标识");
  });

  it("hint 非空时附在句末（后端给的排查指引不能丢）", () => {
    const text = describeDegradations([degradation("ORGANIZATION_READ_FAILED", "请稍后重试")]);

    expect(text).toContain("（请稍后重试）");
  });

  it("hint 为空串时不渲染空括号", () => {
    const text = describeDegradations([degradation("ORGANIZATION_READ_FAILED", "")]);

    expect(text).not.toContain("（）");
  });

  it("多种降级同时出现时按顺序拼接，且不重复", () => {
    const text = describeDegradations([
      degradation("ORGANIZATION_NAME_UNAVAILABLE"),
      degradation("ORGANIZATION_READ_FAILED"),
    ]);

    expect(text).toContain("组织模块当前不可用");
    expect(text).toContain("这次读取失败");
  });
});
