import { describe, expect, it } from "vitest";

import { ApiError, ERROR_CODE } from "@/lib/api-client";

import {
  SERVER_COMMAND_DENIED,
  SERVER_VERSION_CONFLICT,
  commandDeniedData,
  conflictSnapshot,
  diskUsagePercent,
  formatBytes,
  formatDateTime,
  formatKb,
  formatMetric,
  formatUptime,
  isCommandDenied,
  isConfirmationRequired,
  isVersionConflict,
  parseDiskJson,
  parseNetJson,
  parseOsInfo,
} from "./server-format";

/**
 * 格式化与错误识别的单测。
 *
 * ## ⚠️ 本文件最要紧的一组：`null` → 「—」而**不是 0**
 *
 * `03-database-design.md` §3.6：指标的数值列可为 `null`，因为
 * 「**采集不到**」与「**值是 0**」是两件事。
 * 把 `null` 渲染成 `0%`，会让「CPU 空闲」与「agent 挂了」在界面上**不可区分** ——
 * 而用户会据此判断「这台机器很闲」。
 *
 * 这组断言守的就是这条：**任何格式化函数遇到 `null` / `undefined` 都必须给「—」**。
 */
describe("null 必须渲染成「—」而不是 0", () => {
  it("formatMetric：null / undefined / NaN 全部给「—」", () => {
    expect(formatMetric(null)).toBe("—");
    expect(formatMetric(undefined)).toBe("—");
    expect(formatMetric(Number.NaN)).toBe("—");
    // 0 是**合法值**，必须原样显示 —— 否则「真的 0%」会被显示成「采不到」
    expect(formatMetric(0, "%")).toBe("0.00%");
    expect(formatMetric(12.5, "%")).toBe("12.50%");
  });

  it("formatBytes / formatKb：null 给「—」", () => {
    expect(formatBytes(null)).toBe("—");
    expect(formatKb(null)).toBe("—");
    expect(formatBytes(0)).toBe("0 B");
    expect(formatBytes(1536)).toBe("1.5 KiB");
    expect(formatKb(2048)).toBe("2.0 MiB");
  });

  it("formatUptime：null 给「—」", () => {
    expect(formatUptime(null)).toBe("—");
    expect(formatUptime(0)).toBe("0 分钟");
    expect(formatUptime(90061)).toBe("1 天 1 小时");
  });

  it("formatDateTime：null 与非法串都给「—」", () => {
    expect(formatDateTime(null)).toBe("—");
    expect(formatDateTime("not-a-date")).toBe("—");
  });

  it("diskUsagePercent：任一分量为 null 时返回 null（**不是 0**）", () => {
    expect(diskUsagePercent({ mount: "/", totalKb: null, usedKb: 100 })).toBeNull();
    expect(diskUsagePercent({ mount: "/", totalKb: 100, usedKb: null })).toBeNull();
    expect(diskUsagePercent({ mount: "/", totalKb: 0, usedKb: 0 })).toBeNull();
    expect(diskUsagePercent({ mount: "/", totalKb: 100, usedKb: 25 })).toBe(25);
  });
});

describe("jsonb 字符串的解析", () => {
  it("parseDiskJson：正常数组", () => {
    expect(parseDiskJson('[{"mount":"/","totalKb":100,"usedKb":25}]')).toEqual([
      { mount: "/", totalKb: 100, usedKb: 25 },
    ]);
  });

  it("parseDiskJson：null / 空串 / 坏 JSON 都给空数组（**不抛错**）", () => {
    expect(parseDiskJson(null)).toEqual([]);
    expect(parseDiskJson("")).toEqual([]);
    expect(parseDiskJson("{not json")).toEqual([]);
    expect(parseDiskJson('{"mount":"/"}')).toEqual([]);
  });

  it("parseDiskJson：坏元素被丢掉，好元素保留", () => {
    expect(parseDiskJson('[{"mount":"/"},{"nope":1},{"mount":"/data"}]')).toEqual([
      { mount: "/", totalKb: null, usedKb: null },
      { mount: "/data", totalKb: null, usedKb: null },
    ]);
  });

  it("parseNetJson：正常数组与坏输入", () => {
    expect(parseNetJson('[{"iface":"eth0","rxBytes":1,"txBytes":2}]')).toEqual([
      { iface: "eth0", rxBytes: 1, txBytes: 2 },
    ]);
    expect(parseNetJson(null)).toEqual([]);
    expect(parseNetJson("[]")).toEqual([]);
  });

  it("parseOsInfo：把数组值拼成串；非对象返回 null", () => {
    expect(parseOsInfo('{"hostname":"web-01","ips":["10.0.0.1","10.0.0.2"]}')).toEqual({
      hostname: "web-01",
      ips: "10.0.0.1, 10.0.0.2",
    });
    expect(parseOsInfo(null)).toBeNull();
    expect(parseOsInfo("[1,2]")).toBeNull();
    expect(parseOsInfo("{bad")).toBeNull();
  });
});

describe("错误识别", () => {
  const apiError = (code: string, data?: unknown) =>
    new ApiError(code, "boom", "trace-1", 409, data);

  it("isVersionConflict / conflictSnapshot", () => {
    expect(isVersionConflict(apiError(SERVER_VERSION_CONFLICT))).toBe(true);
    expect(isVersionConflict(apiError("OTHER"))).toBe(false);
    expect(isVersionConflict(new Error("x"))).toBe(false);

    expect(
      conflictSnapshot(apiError(SERVER_VERSION_CONFLICT, { version: 3, status: "ONLINE" })),
    ).toEqual({ version: 3, status: "ONLINE" });
  });

  it("conflictSnapshot：形状不符时返回 null（**不用类型断言**）", () => {
    expect(conflictSnapshot(apiError(SERVER_VERSION_CONFLICT))).toBeNull();
    expect(conflictSnapshot(apiError(SERVER_VERSION_CONFLICT, { version: "3" }))).toBeNull();
    expect(conflictSnapshot(apiError(SERVER_VERSION_CONFLICT, null))).toBeNull();
  });

  it("⚠️ 428 用**平台**的 CONFIRMATION_REQUIRED，不是 SERVER_ 前缀", () => {
    // 契约 §2.6 原写 SERVER_CONFIRMATION_REQUIRED，那是我新造的重复码，已更正
    expect(isConfirmationRequired(apiError(ERROR_CODE.CONFIRMATION_REQUIRED))).toBe(true);
    expect(isConfirmationRequired(apiError("SERVER_CONFIRMATION_REQUIRED"))).toBe(false);
  });

  it("commandDeniedData：从 403 / 428 的 data 里取规则", () => {
    const denied = apiError(SERVER_COMMAND_DENIED, {
      ruleId: "RM_RECURSIVE_ROOT",
      mode: "DENY",
      digest: "rm -rf /",
    });
    expect(isCommandDenied(denied)).toBe(true);
    expect(commandDeniedData(denied)).toEqual({
      ruleId: "RM_RECURSIVE_ROOT",
      mode: "DENY",
      digest: "rm -rf /",
    });

    const confirm = apiError(ERROR_CODE.CONFIRMATION_REQUIRED, {
      ruleId: "SHUTDOWN",
      mode: "CONFIRM",
    });
    expect(commandDeniedData(confirm)).toEqual({
      ruleId: "SHUTDOWN",
      mode: "CONFIRM",
      digest: null,
    });
  });

  it("commandDeniedData：形状不符或错误码不对时返回 null", () => {
    expect(commandDeniedData(apiError(SERVER_COMMAND_DENIED))).toBeNull();
    expect(commandDeniedData(apiError(SERVER_COMMAND_DENIED, { ruleId: "X" }))).toBeNull();
    expect(commandDeniedData(apiError("OTHER", { mode: "DENY" }))).toBeNull();
  });
});
