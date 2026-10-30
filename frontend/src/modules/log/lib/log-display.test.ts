import { describe, expect, it } from "vitest";

import type { Degradation } from "@/lib/api-client";

import {
  describeAlert,
  describeCollectResult,
  describeCursor,
  describeFailureKind,
  formatFailureKind,
  formatLogTime,
} from "./log-display";
import {
  describeLogError,
  describeStorageDegradation,
  LOG_SOURCE_KIND_IMMUTABLE,
  LOG_STORAGE_UNAVAILABLE_IMPACT,
} from "./log-error-messages";

/**
 * M13 展示层纯函数单测（`09-test-plan.md` §七 的三联断言）。
 *
 * ## ⚠️ 这组用例钉的是「**几句不同的话**」
 *
 * 合成一句会让「源还没启动过」与「源坏了」看起来一样、
 * 「配了但没响过」与「响过了已恢复」看起来一样 —— 而它们**处置完全不同**。
 */
describe("describeCursor（游标摘要三联）", () => {
  it("从未成功采集 ≠ 失败 ≠ 成功 —— 三句话各不相同", () => {
    const never = describeCursor({
      lastSuccessAt: null,
      consecutiveFailures: 0,
      lastFailureKind: null,
    });
    expect(never.kind).toBe("never");
    expect(never.text).toBe("从未成功采集");

    const failing = describeCursor({
      lastSuccessAt: "2026-10-12T04:00:00Z",
      consecutiveFailures: 3,
      lastFailureKind: "UNREACHABLE",
    });
    expect(failing.kind).toBe("failing");
    expect(failing.text).toContain("已连续失败 3 次");
    expect(failing.text).toContain("服务器不可达");

    const ok = describeCursor({
      lastSuccessAt: "2026-10-12T04:00:00Z",
      consecutiveFailures: 0,
      lastFailureKind: null,
    });
    expect(ok.kind).toBe("ok");
    expect(ok.text).toContain("最近成功");
  });

  it("⚠️「从未成功」但已失败过 —— 也要说出来（不是笼统的『从未』）", () => {
    const result = describeCursor({
      lastSuccessAt: null,
      consecutiveFailures: 2,
      lastFailureKind: "NO_CREDENTIAL",
    });
    expect(result.kind).toBe("failing");
    expect(result.text).toContain("尚未成功过");
    expect(result.text).toContain("未配置凭据");
  });
});

describe("describeAlert（告警状态三联）", () => {
  it("从未触发 / 正在响 / 已恢复 —— 三者必须分得开", () => {
    expect(describeAlert(null).kind).toBe("never");
    expect(describeAlert(null).text).toBe("从未触发");

    const firing = describeAlert({
      state: "FIRING",
      firedAt: "2026-10-12T04:00:00Z",
      resolvedAt: null,
      hitCount: 7,
      lastNotifiedAt: null,
    });
    expect(firing.kind).toBe("firing");
    expect(firing.text).toContain("正在响");
    expect(firing.text).toContain("7");

    const resolved = describeAlert({
      state: "RESOLVED",
      firedAt: "2026-10-12T04:00:00Z",
      resolvedAt: "2026-10-12T05:00:00Z",
      hitCount: 0,
      lastNotifiedAt: "2026-10-12T05:00:01Z",
    });
    expect(resolved.kind).toBe("resolved");
    expect(resolved.text).toContain("已恢复");
  });
});

describe("failureKind（五种 + 两种补充，每种都配「然后做什么」）", () => {
  it("每种失败都有中文名与操作建议（不是笼统的『失败了』）", () => {
    for (const kind of [
      "UNREACHABLE",
      "TIMEOUT",
      "NO_CREDENTIAL",
      "BLOCKED",
      "STORAGE_DOWN",
      "SERVER_GONE",
      "READ_FAILED",
    ]) {
      expect(formatFailureKind(kind), kind).not.toBe(kind);
      expect(describeFailureKind(kind).length, kind).toBeGreaterThan(10);
    }
  });

  it("NO_CREDENTIAL 指到 M10；STORAGE_DOWN 指到运维查 Loki", () => {
    expect(describeFailureKind("NO_CREDENTIAL")).toContain("服务器");
    expect(describeFailureKind("STORAGE_DOWN")).toContain("Loki");
  });

  it("采集结果：成功报行数；失败带原因 + 建议", () => {
    expect(
      describeCollectResult({
        success: true,
        linesRead: 10,
        linesPushed: 10,
        failureKind: null,
        detail: null,
      }),
    ).toContain("读到 10 行");

    const failed = describeCollectResult({
      success: false,
      linesRead: 0,
      linesPushed: 0,
      failureKind: "SERVER_GONE",
      detail: null,
    });
    expect(failed).toContain("服务器不存在");
    expect(failed).toContain("停用");
  });
});

describe("formatLogTime", () => {
  it("⚠️ 显示到毫秒（日志排序精度远高于秒）", () => {
    const text = formatLogTime("2026-10-12T04:05:06.789Z");
    expect(text).toMatch(/\.\d{3}$/);
  });

  it("空值给「—」；非法值原样返回", () => {
    expect(formatLogTime(null)).toBe("—");
    expect(formatLogTime("不是时间")).toBe("不是时间");
  });
});

describe("describeStorageDegradation：只认本页的 impact（不是「有降级就提示」）", () => {
  const storageDown: Degradation = {
    dependency: "loki",
    impact: LOG_STORAGE_UNAVAILABLE_IMPACT,
    hint: "Loki 不可达（CONNECT_REFUSED）—— 请确认日志存储已启动",
  };

  it("没有降级（undefined / 空数组）→ null", () => {
    expect(describeStorageDegradation(undefined)).toBeNull();
    expect(describeStorageDegradation([])).toBeNull();
  });

  it("命中 LOG_STORAGE_UNAVAILABLE → 用后端 hint", () => {
    expect(describeStorageDegradation([storageDown])).toBe(storageDown.hint);
  });

  it("hint 为 null → 兜底句说明「空结果不代表没有日志」", () => {
    const text = describeStorageDegradation([{ ...storageDown, hint: null }]);
    expect(text).toContain("Loki");
    expect(text).toContain("不代表没有日志");
  });

  it("⚠️ 别的 impact（别的页面的降级）→ 不提示", () => {
    expect(
      describeStorageDegradation([
        { dependency: "organization", impact: "DEPENDENCY_UNAVAILABLE", hint: "企业模块不可用" },
      ]),
    ).toBeNull();
  });
});

describe("describeLogError：有映射补「怎么办」，没有回落后端 message", () => {
  it("有映射的码给出可操作文案（不是后端原句的副本）", () => {
    const text = describeLogError({
      code: LOG_SOURCE_KIND_IMMUTABLE,
      message: "日志类型不可修改",
    });
    expect(text).toContain("新建");
    expect(text).toContain("停用");
  });

  it("⚠️ 无映射的码回落后端 message（设计内行为）", () => {
    const error = Object.assign(new Error("后端的新文案"), { code: "LOG_SOMETHING_NEW" });
    expect(describeLogError(error)).toBe("后端的新文案");
  });

  it("既不是已知码也不是 Error → 给通用兜底句", () => {
    expect(describeLogError("boom")).toBe("请求未能完成，请稍后重试。");
  });
});
