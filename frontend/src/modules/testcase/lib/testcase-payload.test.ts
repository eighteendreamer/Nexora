import { describe, expect, it } from "vitest";

import type { TestCaseDetail } from "../types";

import { buildUpdatePayload } from "./testcase-payload";

/**
 * `PATCH` 请求体的构造（**`clearXxx` 规则的守门用例**）。
 *
 * 这条规则的两个错误方向**都不报错**：
 * - 把「没动」当成「清空」→ 用户只改标题，描述被静默删掉
 * - 把「清空」当成「没动」→ 用户删掉描述后保存，描述又回来了
 *
 * 因此逐分支断言，而不是只测「改了标题」这一条顺路径。
 */
describe("buildUpdatePayload", () => {
  /**
   * 造一条现有用例。
   *
   * @param overrides 要覆盖的字段
   * @returns 用例详情
   */
  const existing = (overrides: Partial<TestCaseDetail> = {}): TestCaseDetail =>
    ({
      id: 1,
      code: "TC000001",
      projectId: 34,
      testProjectId: 12,
      testProjectName: "登录模块测试",
      testSuiteId: null,
      testSuiteName: null,
      title: "登录失败三次后账号锁定",
      status: "DRAFT",
      priority: null,
      priorityLabel: null,
      requirementId: null,
      taskId: null,
      versionNo: 0,
      version: 5,
      governor: false,
      updatedAt: "2026-10-01T02:00:00Z",
      description: "原描述",
      precondition: "原前置条件",
      expectedResult: "原预期结果",
      requirementTitle: null,
      taskTitle: null,
      steps: { items: [], total: 0 },
      labelIds: [],
      allowedActions: ["update"],
      createdByName: null,
      updatedByName: null,
      ...overrides,
    }) as TestCaseDetail;

  /** 与 `existing()` 一致的「什么都没改」的表单值。 */
  const unchanged = {
    title: "登录失败三次后账号锁定",
    description: "原描述",
    precondition: "原前置条件",
    expectedResult: "原预期结果",
  };

  /**
   * 造表单值。
   *
   * @param overrides 要覆盖的字段
   * @returns 表单值
   */
  const values = (overrides: Partial<typeof unchanged> = {}) => ({
    ...unchanged,
    ...overrides,
  });

  it("什么都没改时只发 version", () => {
    const payload = buildUpdatePayload(existing(), values());

    // ⚠️ 这一条守的是「未改动的字段不该出现在请求里」——
    //    它让「我改了什么」在请求体里一眼可见（排障时极有价值）
    expect(payload).toEqual({ version: 5 });
  });

  it("只改标题时不带 description（不会静默清空描述）", () => {
    const payload = buildUpdatePayload(existing(), values({ title: "新标题" }));

    expect(payload.title).toBe("新标题");
    expect(payload).not.toHaveProperty("description");
    expect(payload).not.toHaveProperty("clearDescription");
  });

  it("把描述改成别的文字时发新值、不发 clearXxx", () => {
    const payload = buildUpdatePayload(existing(), values({ description: "新描述" }));

    expect(payload.description).toBe("新描述");
    expect(payload).not.toHaveProperty("clearDescription");
  });

  it("把描述清空时发 clearDescription: true（而不是 description: null）", () => {
    const payload = buildUpdatePayload(existing(), values({ description: "" }));

    // ⚠️ 发 `description: null` 后端会当成「不修改」——用户会发现描述又回来了
    expect(payload.clearDescription).toBe(true);
    expect(payload).not.toHaveProperty("description");
  });

  it("全空白与空串等价（都表示清空）", () => {
    const payload = buildUpdatePayload(existing(), values({ description: "   " }));

    expect(payload.clearDescription).toBe(true);
  });

  it("原本为空、现在填上内容时发新值", () => {
    const payload = buildUpdatePayload(
      existing({ description: null }),
      values({ description: "填上了" }),
    );

    expect(payload.description).toBe("填上了");
    expect(payload).not.toHaveProperty("clearDescription");
  });

  it("原本为空、现在仍为空时不发任何字段（幂等）", () => {
    const payload = buildUpdatePayload(
      existing({ description: null, precondition: null, expectedResult: null }),
      values({ description: "", precondition: "", expectedResult: "" }),
    );

    expect(payload).toEqual({ version: 5 });
  });

  it("三个可清空字段各自独立（只清一个不影响另两个）", () => {
    const payload = buildUpdatePayload(
      existing(),
      values({ precondition: "" }),
    );

    expect(payload.clearPrecondition).toBe(true);
    expect(payload).not.toHaveProperty("clearDescription");
    expect(payload).not.toHaveProperty("clearExpectedResult");
    expect(payload).not.toHaveProperty("description");
    expect(payload).not.toHaveProperty("expectedResult");
  });

  it("多个字段同时改动时全部带上", () => {
    const payload = buildUpdatePayload(
      existing(),
      values({ title: "新标题", description: "", expectedResult: "新预期" }),
    );

    expect(payload).toEqual({
      version: 5,
      title: "新标题",
      clearDescription: true,
      expectedResult: "新预期",
    });
  });

  it("version 必须来自现有用例（缺了后端会跳过乐观锁校验）", () => {
    const payload = buildUpdatePayload(existing({ version: 42 }), values({ title: "x" }));

    expect(payload.version).toBe(42);
  });
});
