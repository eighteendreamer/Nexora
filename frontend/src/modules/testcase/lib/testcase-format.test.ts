import { describe, expect, it } from "vitest";

import { ApiError } from "@/lib/api-client";

import {
  conflictSnapshot,
  describeChange,
  describeDegradations,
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
    expect(describeChange("UPDATED", "title", "旧标题", "新标题")).toBe("标题：旧标题 → 新标题");
    expect(describeChange("STEPS", "steps", "3 个", "5 个")).toBe("测试步骤：3 个 → 5 个");
  });

  it("未知字段名原样显示（后端加字段时不应显示空白）", () => {
    expect(describeChange("UPDATED", "brandNewField", "a", "b")).toBe("brandNewField：a → b");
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

/**
 * 降级文案（`04-api-contract.md` §1.7）。
 *
 * ## 为什么必须有这个函数
 *
 * 后端的 `hint` 是**面向调用方开发者**的短句（「需求模块当前不可用，关联需求标题
 * 暂时无法显示」），直接丢进界面会让用户读到「模块」「关联」这类内部词汇，
 * 却不知道**自己该看哪一列**。因此每一类降级都要有一句**说明「哪一列现在是原始值」**
 * 的文案，`hint` 只作为补充。
 *
 * ## 判据
 *
 * 1. 无降级 → `null`（调用方据此不渲染提示条）；
 * 2. 同一 `dependency|impact` **只出现一次**（后端可能因多次解析重复记录）；
 * 3. 每一类影响的文案**互不相同**，且都不等于兜底文案 —— 否则「文案表」退化成
 *    「一句话」，用户仍分不清是哪一列坏了；
 * 4. 未知 `impact` 不得抛异常、不得返回空串。
 */
describe("describeDegradations", () => {
  const degradation = (dependency: string, impact: string, hint: string | null = null) => ({
    dependency,
    impact,
    hint,
  });

  it("无降级时返回 null", () => {
    expect(describeDegradations(undefined)).toBeNull();
    expect(describeDegradations([])).toBeNull();
  });

  it("每一类影响都有各自专属的文案，且互不相同", () => {
    const cases: Array<[string, string, string]> = [
      ["organization", "EMPLOYEE_READ_FAILED", "姓名"],
      ["project", "LINK_METADATA_UNRESOLVED", "标签"],
      ["requirement", "REQUIREMENT_READ_FAILED", "需求"],
      ["task", "TASK_READ_FAILED", "任务"],
      ["system", "PRIORITY_LABEL_READ_FAILED", "优先级"],
      ["project", "VISIBLE_SCOPE_UNAVAILABLE", "可见"],
      ["project", "VISIBLE_SCOPE_TRUNCATED", "可见的项目过多"],
    ];

    const texts = cases.map(([dependency, impact, keyword]) => {
      const text = describeDegradations([degradation(dependency, impact)]);
      expect(text).not.toBeNull();
      expect(text).toContain(keyword);
      return text as string;
    });

    expect(new Set(texts).size).toBe(cases.length);
  });

  it("同一 dependency + impact 只提示一次", () => {
    const text = describeDegradations([
      degradation("task", "TASK_READ_FAILED"),
      degradation("task", "TASK_READ_FAILED"),
    ]);

    expect(text).not.toBeNull();
    expect((text as string).match(/任务/g)?.length).toBe(1);
  });

  it("不同影响同时出现时全部保留", () => {
    const text = describeDegradations([
      degradation("organization", "EMPLOYEE_READ_FAILED"),
      degradation("system", "PRIORITY_LABEL_READ_FAILED"),
    ]);

    expect(text).toContain("姓名");
    expect(text).toContain("优先级");
  });

  it("项目角色降级刻意不提示（§6.3 第 2 条：allowedActions 已由后端算出）", () => {
    expect(describeDegradations([degradation("project", "PROJECT_ROLE_READ_FAILED")])).toBeNull();
  });

  /**
   * 「可见项目被截断」的文案必须**如实**描述本模块的行为。
   *
   * 后端 `hint` 写的是「已按「与我相关」过滤」—— 那是 M08 任务池的做法
   * （`TaskVisibility.truncatedToSelf`），M09 **没有**这一步：它只是拿 M06 给的
   * **部分**项目集合做 `IN` 过滤。照抄那句 `hint` 会让用户以为「看不到的用例
   * 都是别人的」，从而**漏测**。
   */
  it("可见项目被截断：说清「只覆盖一部分项目」并给出下一步，不复述「与我相关」", () => {
    const text = describeDegradations([
      degradation(
        "project",
        "VISIBLE_SCOPE_TRUNCATED",
        "可见项目过多，已按「与我相关」过滤，列表可能不完整。",
      ),
    ]);

    expect(text).not.toBeNull();
    // ① 说清发生了什么
    expect(text).toContain("只覆盖其中一部分项目");
    // ② 给出下一步（否则用户只能刷新）
    expect(text).toContain("「项目」筛选器");
    // ③ 不得复述后端那句与事实不符的「与我相关」
    expect(text).not.toContain("与我相关");
  });

  it("角色降级与其他降级同时出现时，只提示后者", () => {
    const text = describeDegradations([
      degradation("project", "PROJECT_ROLE_READ_FAILED"),
      degradation("task", "TASK_READ_FAILED"),
    ]);

    expect(text).toContain("关联任务的标题");
    expect(text).not.toContain("角色");
  });

  it("未知影响退回 hint，没有 hint 时给兜底文案（不抛、不空）", () => {
    const withHint = describeDegradations([degradation("mystery", "SOMETHING_NEW", "自定义说明")]);
    expect(withHint).toContain("自定义说明");

    const withoutHint = describeDegradations([degradation("mystery", "SOMETHING_NEW")]);
    expect(withoutHint).not.toBeNull();
    expect((withoutHint as string).trim().length).toBeGreaterThan(0);
  });
});
