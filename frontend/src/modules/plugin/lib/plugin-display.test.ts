/**
 * M23 展示层格式化（`09` 2330）。
 *
 * ⚠️ 重点在两条「会误导用户」的地方：
 * ① 「登记为可用」不能写成「已启用」（`01` D2308）；
 * ② 「声明的权限」不能省掉「声明」两个字（`01` D2304）。
 */
import { describe, expect, it } from "vitest";

import {
  describeApiVersion,
  describeDeclaredPermissions,
  describeDependencies,
  describeExtensionPointUsage,
  describeRegistrationState,
  describeValidation,
  validationStateOf,
} from "./plugin-display";
import type { PluginRegistration } from "../types";

const base: PluginRegistration = {
  id: 1,
  pluginId: "stripe-adapter",
  name: "Stripe 适配器",
  version: "1.0.0",
  author: "nexora",
  apiVersion: "1",
  extensionPoint: "payment.provider",
  implementationClass: "com.a.B",
  dependencies: [],
  declaredPermissions: [],
  enabled: false,
  validatedAt: null,
  validationMessage: null,
  lockVersion: 0,
  createdAt: "2026-10-20T07:00:00Z",
};

describe("validationStateOf（三态）", () => {
  it("从未校验", () => {
    expect(validationStateOf(base)).toBe("NEVER");
  });

  it("通过（validatedAt 非空）", () => {
    expect(validationStateOf({ ...base, validatedAt: "2026-10-20T07:00:00Z" })).toBe("PASSED");
  });

  it("不通过（有原因、无时间）", () => {
    expect(validationStateOf({ ...base, validationMessage: "实现类不存在" })).toBe("FAILED");
  });
});

describe("describeValidation", () => {
  it("三态都有文案与色调", () => {
    expect(describeValidation("NEVER").label).toBe("未校验");
    expect(describeValidation("PASSED").tone).toBe("success");
    expect(describeValidation("FAILED").tone).toBe("danger");
  });
});

describe("⚠️ describeRegistrationState（文案不能写「已启用」）", () => {
  it("已登记为可用", () => {
    const described = describeRegistrationState(true);
    expect(described.label).toBe("已登记为可用");
    expect(described.label).not.toContain("启用");
  });

  it("未登记为可用", () => {
    expect(describeRegistrationState(false).tone).toBe("muted");
  });
});

describe("依赖与权限文案", () => {
  it("空依赖显示「无」（不是空字符串）", () => {
    expect(describeDependencies([])).toBe("无");
    expect(describeDependencies(["a", "b"])).toBe("a、b");
  });

  it("⚠️ 声明的权限为空时显示「未声明」，不显示「无」", () => {
    // 「无」会被读成「不需要权限」，「未声明」才是事实
    expect(describeDeclaredPermissions([])).toBe("未声明");
    expect(describeDeclaredPermissions(["billing:payment"])).toBe("billing:payment");
  });

  it("apiVersion 带前缀", () => {
    expect(describeApiVersion("1")).toBe("契约 v1");
  });
});

describe("扩展点统计文案", () => {
  it("⚠️ 0 个时给的是有信息量的话，不是「暂无数据」", () => {
    expect(describeExtensionPointUsage(0, 0)).toBe("还没有插件登记到这个扩展点");
  });

  it("有登记时给两个数", () => {
    expect(describeExtensionPointUsage(3, 1)).toContain("已登记 3 个");
    expect(describeExtensionPointUsage(3, 1)).toContain("可用 1 个");
  });
});
