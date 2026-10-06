import { describe, expect, it } from "vitest";

import { ApiError } from "@/lib/api-client";

import {
  conflictSnapshot,
  describeChange,
  formatDateTime,
  formatFileSize,
  isVersionConflict,
} from "./testcase-format";

/**
 * 版本冲突快照的**形状校验**（O-16 的同一形态）。
 *
 * 跨进程契约的边界上**不能用类型断言**：后端改了形状前端会静默拿到坏值，
 * 而坏值不会报错——只表现为「重试一直失败」，
 * 排查时先怀疑乐观锁，方向完全错。
 */
describe("conflictSnapshot", () => {
  it("应在版本冲突且快照完整时返回 version 与 status", () => {
    const error = new ApiError("TEST_CASE_VERSION_CONFLICT", "已被他人修改", "t-1", 409, {
      version: 7,
      status: "ACTIVE",
    });

    expect(conflictSnapshot(error)).toEqual({ version: 7, status: "ACTIVE" });
  });

  it("应识别版本冲突错误码", () => {
    const error = new ApiError("TEST_CASE_VERSION_CONFLICT", "冲突", "t-1", 409);

    expect(isVersionConflict(error)).toBe(true);
  });

  it("快照缺失时应返回 null（调用方退回刷新详情）", () => {
    // 后端 concurrent() 不带数据的那条路径：版本条件 UPDATE 影响 0 行时，
    // 冲突行已被别人改成什么样，本连接并不知道。编一个比不给更糟。
    const error = new ApiError("TEST_CASE_VERSION_CONFLICT", "冲突", "t-1", 409);

    expect(conflictSnapshot(error)).toBeNull();
  });

  it("快照形状不对时应返回 null，而不是把坏值当版本号", () => {
    const badShapes = [
      { version: "7", status: "ACTIVE" },
      { version: 7 },
      { status: "ACTIVE" },
      { version: 7, status: 123 },
      {},
      "not-an-object",
      42,
      null,
    ];

    for (const data of badShapes) {
      const error = new ApiError("TEST_CASE_VERSION_CONFLICT", "冲突", "t-1", 409, data);
      expect(conflictSnapshot(error), `应拒绝 ${JSON.stringify(data)}`).toBeNull();
    }
  });

  it("非版本冲突的错误即使带 data 也应返回 null", () => {
    // 这条守的是「不要顺手把别的错误的 data 也当快照读」
    const error = new ApiError("TEST_CASE_STATUS_TRANSITION_INVALID", "状态不允许", "t-1", 409, {
      version: 7,
      status: "ARCHIVED",
    });

    expect(conflictSnapshot(error)).toBeNull();
  });
});

describe("formatFileSize", () => {
  it("按 1024 进制显示（与文件管理器一致）", () => {
    expect(formatFileSize(0)).toBe("0 B");
    expect(formatFileSize(1023)).toBe("1023 B");
    expect(formatFileSize(1024)).toBe("1.0 KiB");
    expect(formatFileSize(1536)).toBe("1.5 KiB");
    expect(formatFileSize(1048576)).toBe("1.0 MiB");
    expect(formatFileSize(20971520)).toBe("20.0 MiB");
  });

  it("非法输入返回占位符而不是 NaN", () => {
    expect(formatFileSize(-1)).toBe("—");
    expect(formatFileSize(Number.NaN)).toBe("—");
  });
});

describe("formatDateTime", () => {
  it("空值返回占位符", () => {
    expect(formatDateTime(null)).toBe("—");
    expect(formatDateTime(undefined)).toBe("—");
    expect(formatDateTime("")).toBe("—");
  });

  it("不可解析的输入原样返回（而不是 Invalid Date）", () => {
    expect(formatDateTime("not-a-date")).toBe("not-a-date");
  });
});

describe("describeChange", () => {
  it("创建事件不显示字段名", () => {
    expect(describeChange("CREATED", null, null, null)).toBe("创建了用例");
  });

  it("字段名映射成中文标签", () => {
    expect(describeChange("UPDATED", "title", "旧标题", "新标题")).toBe(
      "标题：旧标题 → 新标题",
    );
    expect(describeChange("STEPS", "steps", "3 个", "5 个")).toBe("测试步骤：3 个 → 5 个");
  });

  it("未知字段名原样显示（后端加字段时不应显示空白）", () => {
    expect(describeChange("UPDATED", "brandNewField", "a", "b")).toBe(
      "brandNewField：a → b",
    );
  });

  it("清空与设置分别有专门文案", () => {
    expect(describeChange("UPDATED", "description", "<已填写>", null)).toBe(
      "描述：从 <已填写> 清空",
    );
    expect(describeChange("UPDATED", "description", null, "<已填写>")).toBe(
      "描述：设置为 <已填写>",
    );
  });
});
