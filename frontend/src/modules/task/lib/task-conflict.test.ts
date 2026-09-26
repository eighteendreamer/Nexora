import { describe, expect, it } from "vitest";

import { ApiError } from "@/lib/api-client";
import { conflictSnapshot, isVersionConflict } from "@/modules/task/lib/task-format";

/**
 * O-16：版本冲突响应带回服务端现状快照，前端据此可以就地重试。
 *
 * 这里重点测**形状校验**：跨进程契约的边界上不能用类型断言，
 * 否则后端改了形状前端会静默拿到坏值——而坏值不会报错，
 * 只表现为「重试一直失败」。
 */
describe("conflictSnapshot", () => {
  it("应在版本冲突且快照完整时返回 version 与 status", () => {
    const error = new ApiError("TASK_VERSION_CONFLICT", "已被他人修改", "t-1", 409, {
      version: 7,
      status: "IN_PROGRESS",
    });

    expect(conflictSnapshot(error)).toEqual({ version: 7, status: "IN_PROGRESS" });
  });

  it("应识别版本冲突错误码", () => {
    const error = new ApiError("TASK_VERSION_CONFLICT", "冲突", "t-1", 409);

    expect(isVersionConflict(error)).toBe(true);
  });

  it("快照缺失时应返回 null（调用方退回刷新详情）", () => {
    // 后端 concurrent() 不带数据的那条路径（版本条件 UPDATE 影响 0 行），
    // 此时拿不到最新状态，编一个比不给更糟
    const error = new ApiError("TASK_VERSION_CONFLICT", "冲突", "t-1", 409);

    expect(conflictSnapshot(error)).toBeNull();
  });

  it("快照形状不对时应返回 null，而不是把坏值当版本号", () => {
    const 坏形状 = [
      { version: "7", status: "IN_PROGRESS" },
      { version: 7 },
      { status: "IN_PROGRESS" },
      { version: 7, status: 123 },
      {},
      "not-an-object",
      42,
      null,
    ];

    for (const data of 坏形状) {
      const error = new ApiError("TASK_VERSION_CONFLICT", "冲突", "t-1", 409, data);
      expect(conflictSnapshot(error), `应拒绝 ${JSON.stringify(data)}`).toBeNull();
    }
  });

  it("非版本冲突的错误即使带 data 也应返回 null", () => {
    // 这条守的是「不要顺手把别的错误的 data 也当快照读」
    const error = new ApiError("TASK_STATUS_TRANSITION_INVALID", "状态不允许", "t-1", 409, {
      version: 7,
      status: "DONE",
    });

    expect(conflictSnapshot(error)).toBeNull();
  });

  it("非 ApiError 的错误应返回 null", () => {
    expect(conflictSnapshot(new Error("boom"))).toBeNull();
    expect(conflictSnapshot(null)).toBeNull();
    expect(conflictSnapshot(undefined)).toBeNull();
  });
});
