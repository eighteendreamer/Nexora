import { describe, expect, it } from "vitest";

import type { Degradation } from "@/lib/api-client";

import {
  formatBytes,
  formatBytesPerSecond,
  formatDateTime,
  formatPercent,
} from "./monitor-display";
import {
  describeCadvisorDegradation,
  describeMonitorError,
  MONITOR_CADVISOR_UNAVAILABLE_IMPACT,
} from "./monitor-error-messages";

/**
 * 展示层纯函数的单测（`09-test-plan` §七 的精神：null 不许补 0）。
 *
 * ## ⚠️⚠️ 本文件最要紧的一组：`null` → 「—」而**不是 0**
 *
 * 容器的速率字段（CPU% / 网络 / IO）来自**两个抓取点的差分**：
 * 「采不到 / 计数器重置 / 第二次抓取失败」与「**真的是 0**」是两件事。
 * 把 `null` 渲染成 `0%`，会让「容器空闲」与「采不到」在界面上**不可区分** ——
 * 而用户会据此判断「这个容器不忙」。这组断言守的就是这条边界。
 */
describe("null 必须渲染成「—」而不是 0", () => {
  it("formatPercent：null / undefined / NaN 全部给「—」", () => {
    expect(formatPercent(null)).toBe("—");
    expect(formatPercent(undefined)).toBe("—");
    expect(formatPercent(Number.NaN)).toBe("—");
  });

  it("formatPercent：0 是**真实值**（给 0.0%），且 >100 不截断（单核口径）", () => {
    expect(formatPercent(0)).toBe("0.0%");
    expect(formatPercent(12.34)).toBe("12.3%");
    // ⚠️ 多核容器可超 100%（与 `docker stats` 同口径）—— 不许夹到 100。
    expect(formatPercent(250)).toBe("250.0%");
  });

  it("formatBytesPerSecond：null → 「—」，0 → 「0 B/s」（两者必须分得开）", () => {
    expect(formatBytesPerSecond(null)).toBe("—");
    expect(formatBytesPerSecond(undefined)).toBe("—");
    expect(formatBytesPerSecond(Number.NaN)).toBe("—");
    expect(formatBytesPerSecond(0)).toBe("0 B/s");
    expect(formatBytesPerSecond(1536)).toBe("1.5 KiB/s");
    expect(formatBytesPerSecond(2 * 1024 * 1024)).toBe("2.0 MiB/s");
  });

  it("formatBytes：与 M10 同一口径（B / KiB / MiB / GiB，1 位小数）", () => {
    expect(formatBytes(null)).toBe("—");
    expect(formatBytes(512)).toBe("512 B");
    expect(formatBytes(1024)).toBe("1.0 KiB");
    expect(formatBytes(3 * 1024 * 1024)).toBe("3.0 MiB");
    expect(formatBytes(5 * 1024 * 1024 * 1024)).toBe("5.0 GiB");
  });

  it("formatDateTime：null / 非法值 → 「—」（不编一个 1970）", () => {
    expect(formatDateTime(null)).toBe("—");
    expect(formatDateTime("not-a-date")).toBe("—");
  });
});

describe("容器页的降级文案：只认本页的 impact（稳定标识，不是文案）", () => {
  const cadvisorDegradation: Degradation = {
    dependency: "cadvisor",
    impact: MONITOR_CADVISOR_UNAVAILABLE_IMPACT,
    hint: "在服务器「web-01」上读取 cAdvisor 失败（CONNECT_REFUSED）—— 请确认该机器已部署 cAdvisor 且端口可访问",
  };

  it("没有降级（undefined / 空数组）→ null", () => {
    expect(describeCadvisorDegradation(undefined)).toBeNull();
    expect(describeCadvisorDegradation([])).toBeNull();
  });

  it("命中 cadvisor 降级 → 用后端的 hint", () => {
    expect(describeCadvisorDegradation([cadvisorDegradation])).toBe(cadvisorDegradation.hint);
  });

  it("hint 为 null → 给兜底句（不显示 null）", () => {
    expect(describeCadvisorDegradation([{ ...cadvisorDegradation, hint: null }])).toContain(
      "cAdvisor",
    );
  });

  it("⚠️ 其它 impact（别的页面的降级）→ **不提示**（同一页最多一条，且只提示本页用到的）", () => {
    expect(
      describeCadvisorDegradation([
        { dependency: "organization", impact: "DEPENDENCY_UNAVAILABLE", hint: "企业模块不可用" },
      ]),
    ).toBeNull();
  });
});

describe("describeMonitorError：有映射用映射，没有回落后端 message", () => {
  it("容器端点的「服务器不存在」有映射，且补了「怎么办」", () => {
    const message = describeMonitorError({
      code: "MONITOR_SERVER_NOT_FOUND",
      message: "服务器不存在或不属于本租户",
    });
    expect(message).toContain("重新选择");
  });

  it("无映射的码回落后端 message（**设计内行为**）", () => {
    // ⚠️ 回落分支按 `instanceof Error` 判断 —— 用真实的 Error 实例（挂上 code）。
    const error = Object.assign(new Error("后端的新文案"), { code: "MONITOR_SOMETHING_NEW" });
    expect(describeMonitorError(error)).toBe("后端的新文案");
  });
});
