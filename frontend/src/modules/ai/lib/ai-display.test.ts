/**
 * M22 展示层格式化的测试（`09` 2241–2243 / 2246–2247）。
 *
 * ⚠️ 重点在两条「页面会误导用户」的地方：
 * ① 估算 token 必须带 `~`（否则会被当成实测值去对账）；
 * ② 「建议动作」必须带「不会自动执行」的标注。
 */
import { describe, expect, it } from "vitest";

import {
  actionCaveat,
  describeContextUsage,
  describeFindingKind,
  describeInvocationStatus,
  describeProposalStatus,
  describePurpose,
  formatLatency,
  formatTokens,
} from "./ai-display";

describe("formatTokens（2241）", () => {
  it("千分位", () => {
    expect(formatTokens(12345)).toBe("12,345");
  });

  it("⚠️ 估算值带 ~ 前缀（不能用来对账）", () => {
    expect(formatTokens(12345, true)).toBe("~12,345");
    expect(formatTokens(12345, false)).toBe("12,345");
  });
});

describe("formatLatency", () => {
  it("毫秒与秒", () => {
    expect(formatLatency(320)).toBe("320 ms");
    expect(formatLatency(1500)).toBe("1.5 s");
  });
});

describe("describeFindingKind（⚠️ 2242：五类必须全覆盖）", () => {
  it("五种 kind 都有文案与色调", () => {
    expect(describeFindingKind("ANOMALY").label).toBe("异常");
    expect(describeFindingKind("ROOT_CAUSE").label).toBe("根因");
    expect(describeFindingKind("RECOMMENDATION").label).toBe("建议");
    expect(describeFindingKind("RISK").label).toBe("风险");
    expect(describeFindingKind("SUGGESTED_ACTION").label).toBe("建议动作");
  });

  it("⚠️ RISK 用 danger（真的危险），ANOMALY 用 warning", () => {
    expect(describeFindingKind("RISK").tone).toBe("danger");
    expect(describeFindingKind("ANOMALY").tone).toBe("warning");
  });
});

describe("⚠️ actionCaveat（2247：建议动作必须标注不会自动执行）", () => {
  it("只有 SUGGESTED_ACTION 需要标注", () => {
    expect(actionCaveat("SUGGESTED_ACTION")).toContain("不会自动执行");
    expect(actionCaveat("ANOMALY")).toBeNull();
    expect(actionCaveat("RECOMMENDATION")).toBeNull();
  });
});

describe("describeContextUsage（2246：必须显示字符数与上限）", () => {
  it("未超限", () => {
    const usage = describeContextUsage(100, 40000);
    expect(usage.exceeded).toBe(false);
    expect(usage.text).toContain("40,000");
  });

  it("⚠️ 超限时 exceeded=true（页面据此禁用提交）", () => {
    expect(describeContextUsage(40001, 40000).exceeded).toBe(true);
  });
});

describe("状态与用途文案", () => {
  it("调用状态两态", () => {
    expect(describeInvocationStatus("SUCCEEDED").tone).toBe("success");
    expect(describeInvocationStatus("FAILED").tone).toBe("danger");
  });

  it("提案四态", () => {
    expect(describeProposalStatus("PROPOSED").label).toBe("待处置");
    expect(describeProposalStatus("EXECUTED").tone).toBe("success");
    expect(describeProposalStatus("REJECTED").tone).toBe("muted");
    expect(describeProposalStatus("FAILED").tone).toBe("danger");
  });

  it("三种用途", () => {
    expect(describePurpose("OPS_ANALYSIS")).toBe("运维分析");
    expect(describePurpose("SQL_GENERATION")).toBe("生成 SQL");
    expect(describePurpose("REPORT_DRAFT")).toBe("起草报表");
  });
});
