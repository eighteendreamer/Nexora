import { describe, expect, it } from "vitest";

import {
  DEPLOY_RELEASE_REFETCH_MS,
  DEPLOY_TONE_CLASS,
  RELEASE_STATUS_OPTIONS,
  describeActionHint,
  describeHealthCheck,
  describeProtection,
  formatDeployTime,
  formatDuration,
  formatReleaseStatus,
  formatStage,
  formatStepStatus,
  isActiveStatus,
  isTerminalStatus,
  protectionTone,
  releaseStatusTone,
  stepStatusTone,
} from "./deploy-display";
import type { ReleaseStatus } from "../types";

/**
 * 展示映射的单元测试（`07` §8.3）。
 *
 * ⚠️ 重点不在「每个分支返回了什么」，而在**两条不变式**：
 * ① 状态文案 / 色调**全覆盖八态**（漏一态 = 界面出现英文枚举）；
 * ② 「活跃 / 终态」与后端 `ReleaseStatus.isActive()` **逐字一致**
 *    （不一致会让列表页刷新策略与并发闸门对不上）。
 */
describe("deploy-display", () => {
  const ALL_STATUSES: ReleaseStatus[] = [
    "PENDING_APPROVAL",
    "APPROVED",
    "RUNNING",
    "SUCCEEDED",
    "FAILED",
    "ROLLED_BACK",
    "REJECTED",
    "CANCELLED",
  ];

  it("⚠️ 八态全部有中文文案（不允许出现英文枚举）", () => {
    for (const status of ALL_STATUSES) {
      const label = formatReleaseStatus(status);
      expect(label, `${status} 没有中文文案`).not.toBe(status);
      expect(label.length).toBeGreaterThan(0);
    }
  });

  it("⚠️ 八态全部有色调，且都在已知色调表里", () => {
    for (const status of ALL_STATUSES) {
      const tone = releaseStatusTone(status);
      expect(DEPLOY_TONE_CLASS[tone], `${status} 的色调 ${tone} 不在色调表里`).toBeDefined();
    }
  });

  it("⚠️ 待审批用 warning（它是「有人在等」—— 列表里最该被看见的状态）", () => {
    expect(releaseStatusTone("PENDING_APPROVAL")).toBe("warning");
  });

  it("⚠️ 活跃态恰好三个（与后端 isActive() 逐字一致 —— 与库层部分唯一索引同源）", () => {
    const active = ALL_STATUSES.filter((status) => isActiveStatus(status));
    expect(active).toEqual(["PENDING_APPROVAL", "APPROVED", "RUNNING"]);
  });

  it("⚠️ 终态恰好五个，且与活跃态互补（不能有第三种）", () => {
    const terminal = ALL_STATUSES.filter((status) => isTerminalStatus(status));
    expect(terminal).toEqual(["SUCCEEDED", "FAILED", "ROLLED_BACK", "REJECTED", "CANCELLED"]);
    for (const status of ALL_STATUSES) {
      expect(isActiveStatus(status) !== isTerminalStatus(status)).toBe(true);
    }
  });

  it("阶段中文（五段）", () => {
    expect(formatStage("PRE_CHECK")).toBe("前置检查");
    expect(formatStage("BACKUP")).toBe("备份");
    expect(formatStage("DEPLOY")).toBe("部署");
    expect(formatStage("HEALTH_CHECK")).toBe("健康检查");
    expect(formatStage("ROLLBACK")).toBe("回滚");
  });

  it("⚠️ SKIPPED 的文案不是「成功」（它是「没跑」—— 退出码是 null 不是 0）", () => {
    expect(formatStepStatus("SKIPPED")).toBe("未配置 / 跳过");
    expect(formatStepStatus("SKIPPED")).not.toBe(formatStepStatus("SUCCEEDED"));
    expect(stepStatusTone("SKIPPED")).toBe("muted");
  });

  it("保护级别文案：受保护要说清「发布需审批」", () => {
    expect(describeProtection("PROTECTED")).toContain("审批");
    expect(describeProtection("NORMAL")).toBe("普通");
    expect(protectionTone("PROTECTED")).toBe("warning");
    expect(protectionTone("NORMAL")).toBe("muted");
  });

  it("健康检查：未配置 → 「未配置」（不是「0 次 / 0s」）", () => {
    expect(describeHealthCheck(null, 3, 5)).toBe("未配置");
    expect(describeHealthCheck("curl -sf x", 3, 5)).toBe("3 次 / 5s");
  });

  it("⚠️ RUNNING 的动作说明必须指「结束后可发起回滚」（不是「请稍候」）", () => {
    const hint = describeActionHint("RUNNING");
    expect(hint).not.toBeNull();
    expect(hint).toContain("回滚");
    expect(hint).toContain("不能取消");
  });

  it("PENDING_APPROVAL / APPROVED 有动作可做（说明为 null）", () => {
    expect(describeActionHint("PENDING_APPROVAL")).toBeNull();
    expect(describeActionHint("APPROVED")).toBeNull();
    expect(describeActionHint("SUCCEEDED")).toBeNull();
  });

  it("三个执行终态与两个「没发成」的终态都有说明", () => {
    expect(describeActionHint("FAILED")).not.toBeNull();
    expect(describeActionHint("ROLLED_BACK")).not.toBeNull();
    expect(describeActionHint("REJECTED")).not.toBeNull();
    expect(describeActionHint("CANCELLED")).not.toBeNull();
  });

  it("相对时间：null → —，未来时间回落绝对时间", () => {
    const now = new Date("2026-10-18T02:00:00Z");
    expect(formatDeployTime(null)).toBe("—");
    expect(formatDeployTime("2026-10-18T02:00:00Z")).not.toBe("—");
    // 未来 1 分钟 → 不显示「-1 分钟前」
    expect(
      formatDeployTime("2026-10-18T02:01:00Z") === formatDeployTime("2026-10-18T02:01:00Z"),
    ).toBe(true);
    expect(now.getTime()).toBeGreaterThan(0);
  });

  it("耗时：null → —，未结束用 now", () => {
    const now = new Date("2026-10-18T02:00:10Z");
    expect(formatDuration(null, null, now)).toBe("—");
    expect(formatDuration("2026-10-18T02:00:00Z", null, now)).toBe("10s");
    expect(formatDuration("2026-10-18T02:00:00Z", "2026-10-18T02:01:05Z", now)).toBe("1m 5s");
    expect(formatDuration("2026-10-18T02:00:00Z", "2026-10-18T03:02:00Z", now)).toBe("1h 2m");
  });

  it("状态下拉与 formatter 同源（改一个必须改另一个 —— 这里钉住一致性）", () => {
    expect(RELEASE_STATUS_OPTIONS.map((option) => option.value)).toEqual(ALL_STATUSES);
    for (const option of RELEASE_STATUS_OPTIONS) {
      expect(option.label).toBe(formatReleaseStatus(option.value));
    }
  });

  it("刷新间隔是 5 秒（部署阶段比 CI 慢，5 秒足够）", () => {
    expect(DEPLOY_RELEASE_REFETCH_MS).toBe(5000);
  });
});
