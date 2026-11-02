import { afterEach, describe, expect, it, vi } from "vitest";

import { monitorPollIntervalMs } from "./monitor-poll";

/**
 * `09-test-plan` 用例 514：**轮询间隔可配**。
 *
 * ## 判据分两半
 *
 * 1. **取值**：默认 / 合法 / 非法（这条文件）
 * 2. **接线**：`useAlerts` 真的把它传给了 `refetchInterval`
 *    （`hooks/use-monitor.test.tsx`）—— ⚠️ 只有 1 没有 2 就是
 *    「函数存在、注释承诺，但没人调用」（本仓踩过多次的那种）。
 */
describe("monitorPollIntervalMs（用例 514）", () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it("未配置时回落 30 秒", () => {
    vi.stubEnv("VITE_MONITOR_POLL_MS", "");
    expect(monitorPollIntervalMs()).toBe(30_000);
  });

  it("配置了合法值就用它", () => {
    vi.stubEnv("VITE_MONITOR_POLL_MS", "60000");
    expect(monitorPollIntervalMs()).toBe(60_000);
  });

  it("⚠️ 非法值回落而不是抛错（一个环境变量写错不该让应用白屏）", () => {
    for (const bad of ["abc", "-1", "0", "4999", "NaN", "Infinity"]) {
      vi.stubEnv("VITE_MONITOR_POLL_MS", bad);
      expect(monitorPollIntervalMs(), `配置 ${bad} 时没有回落`).toBe(30_000);
    }
  });

  it("⚠️ 下限 5000ms：恰好 5000 接受，4999 回落", () => {
    vi.stubEnv("VITE_MONITOR_POLL_MS", "5000");
    expect(monitorPollIntervalMs()).toBe(5_000);
    vi.stubEnv("VITE_MONITOR_POLL_MS", "4999");
    expect(monitorPollIntervalMs()).toBe(30_000);
  });
});
