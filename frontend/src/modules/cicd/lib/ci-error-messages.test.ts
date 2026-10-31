import { describe, expect, it } from "vitest";

import type { Degradation } from "@/lib/api-client";

import {
  CI_RUNNER_NAME_UNAVAILABLE_IMPACT,
  CI_RUNNERS_UNAVAILABLE_IMPACT,
  describeRunnerNameDegradation,
  describeRunnersDegradation,
} from "./ci-error-messages";

/**
 * M14 两条降级的文案映射。
 *
 * ## 为什么这两个 impact 要分开测
 *
 * 它们**同因**（M10 不可用）但**后果不同**：
 * - `CI_RUNNERS_UNAVAILABLE` → 新建对话框里的执行器下拉框选不了；
 * - `CI_RUNNER_NAME_UNAVAILABLE` → 列表每行的执行器名称显示成 `#id（名称不可用）`。
 *
 * 2026-10-31 之前前端**只有前者的常量**，后者后端一直在发、前端一个分支也没有。
 * `degradation-impact-parity.test.ts` 现在守着这条；本文件守的是**文案本身**
 * （识别到 impact 之后确实产出一句人话，而不是把 `hint` 原样甩出去或返回 null）。
 */
const degradation = (impact: string, hint: string | null = null): Degradation => ({
  dependency: "server",
  impact,
  hint,
});

describe("describeRunnersDegradation", () => {
  it("认得 CI_RUNNERS_UNAVAILABLE，且优先用后端 hint", () => {
    expect(
      describeRunnersDegradation([degradation(CI_RUNNERS_UNAVAILABLE_IMPACT, "后端说明")]),
    ).toBe("后端说明");
  });

  it("hint 为 null 时给本地兜底句，且说清「不代表没有服务器」", () => {
    const text = describeRunnersDegradation([degradation(CI_RUNNERS_UNAVAILABLE_IMPACT)]);
    expect(text).not.toBeNull();
    expect(text).toContain("执行器");
    // 空列表 + 降级 ≠ 真的没有执行器 —— 这句话是这条提示存在的理由。
    expect(text).toContain("不代表");
  });

  it("不认识的 impact 静默跳过（只认本页用到的，不是「有降级就提示」）", () => {
    expect(describeRunnersDegradation([degradation(CI_RUNNER_NAME_UNAVAILABLE_IMPACT)])).toBeNull();
  });

  it("空 / 缺省输入返回 null", () => {
    expect(describeRunnersDegradation([])).toBeNull();
    expect(describeRunnersDegradation(undefined)).toBeNull();
    expect(describeRunnersDegradation(null)).toBeNull();
  });
});

describe("describeRunnerNameDegradation", () => {
  it("认得 CI_RUNNER_NAME_UNAVAILABLE，且优先用后端 hint", () => {
    expect(
      describeRunnerNameDegradation([degradation(CI_RUNNER_NAME_UNAVAILABLE_IMPACT, "后端说明")]),
    ).toBe("后端说明");
  });

  it("hint 为 null 时给本地兜底句，且说明「不影响流水线本身」", () => {
    const text = describeRunnerNameDegradation([degradation(CI_RUNNER_NAME_UNAVAILABLE_IMPACT)]);
    expect(text).not.toBeNull();
    expect(text).toContain("执行器名称");
    // 行内已经写了「（名称不可用）」—— 提示条补的是原因，不是重复结果。
    expect(text).toContain("不影响");
  });

  it("不认识的 impact 静默跳过", () => {
    expect(describeRunnerNameDegradation([degradation(CI_RUNNERS_UNAVAILABLE_IMPACT)])).toBeNull();
  });

  it("两个 impact 的兜底文案互不相同（否则「认得了」和「认错了」看起来一样）", () => {
    const runners = describeRunnersDegradation([degradation(CI_RUNNERS_UNAVAILABLE_IMPACT)]);
    const runnerName = describeRunnerNameDegradation([
      degradation(CI_RUNNER_NAME_UNAVAILABLE_IMPACT),
    ]);
    expect(runners).not.toBe(runnerName);
  });

  it("空 / 缺省输入返回 null", () => {
    expect(describeRunnerNameDegradation([])).toBeNull();
    expect(describeRunnerNameDegradation(undefined)).toBeNull();
  });
});
