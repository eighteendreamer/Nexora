import { describe, expect, it } from "vitest";

import {
  PIPELINE_TEMPLATE,
  RUNS_REFETCH_MS,
  RUN_STATUS_OPTIONS,
  TRIGGER_KIND_OPTIONS,
  describeLimits,
  describePipelineTriggers,
  describeStepFinished,
  describeTriggeredBy,
  describeUsedBy,
  formatCiTime,
  formatDuration,
  formatLogKind,
  formatProviderKind,
  formatRelativeTime,
  formatRunStatus,
  formatScope,
  formatTriggerKind,
  isRunActive,
  runStatusTone,
} from "@/modules/cicd/lib/ci-display";
import type { PipelineTriggers, RunStatus } from "@/modules/cicd/types";

/**
 * M14 的展示层派生（`07-ui-pages.md` §12.3 的 `ci-display`）。
 *
 * 这里测的是**契约**（中文映射 / 时长 / 相对时间 / 派生），不是样式。
 *
 * ⚠️ 时间类函数**一律注入 `now`**（不依赖真实时钟）—— 否则用例在跨日 / 跨时区时会假红。
 */

/** 五态全集（用于「穷举」断言 —— 漏一态会让 switch 落到 default）。 */
const ALL_STATUS: RunStatus[] = ["PENDING", "RUNNING", "SUCCEEDED", "FAILED", "CANCELLED"];

/** 构造触发配置。 */
function triggers(partial: Partial<PipelineTriggers>): PipelineTriggers {
  return { manual: false, webhook: null, schedule: null, ...partial };
}

describe("运行状态映射（五态穷举）", () => {
  it("formatRunStatus 覆盖五态且互不相同", () => {
    const labels = ALL_STATUS.map(formatRunStatus);
    expect(labels).toEqual(["已排队", "执行中", "成功", "失败", "已取消"]);
    expect(new Set(labels).size).toBe(5);
  });

  it("runStatusTone 覆盖五态；失败是 danger、成功是 ok", () => {
    expect(runStatusTone("SUCCEEDED")).toBe("ok");
    expect(runStatusTone("FAILED")).toBe("danger");
    expect(runStatusTone("RUNNING")).toBe("info");
    expect(runStatusTone("PENDING")).toBe("muted");
    expect(runStatusTone("CANCELLED")).toBe("muted");
  });

  it("isRunActive 只对 PENDING / RUNNING 为真", () => {
    expect(ALL_STATUS.filter(isRunActive)).toEqual(["PENDING", "RUNNING"]);
  });

  it("⚠️ 下拉选项与 formatter 同源（改一个必须改另一个 —— 这里钉住一致性）", () => {
    expect(RUN_STATUS_OPTIONS.map((option) => option.value)).toEqual(ALL_STATUS);
    expect(RUN_STATUS_OPTIONS.map((option) => option.label)).toEqual(
      ALL_STATUS.map(formatRunStatus),
    );
  });

  it("触发来源映射与下拉同源", () => {
    expect(formatTriggerKind("MANUAL")).toBe("手动");
    expect(formatTriggerKind("WEBHOOK")).toBe("Webhook");
    expect(formatTriggerKind("SCHEDULE")).toBe("定时");
    expect(TRIGGER_KIND_OPTIONS.map((option) => option.value)).toEqual([
      "MANUAL",
      "WEBHOOK",
      "SCHEDULE",
    ]);
    expect(TRIGGER_KIND_OPTIONS.map((option) => option.label)).toEqual([
      formatTriggerKind("MANUAL"),
      formatTriggerKind("WEBHOOK"),
      formatTriggerKind("SCHEDULE"),
    ]);
  });

  it("⚠️ 手动触发的 triggeredBy 是操作人 id —— 不显示（e2e 抓到「手动 · 2」）", () => {
    expect(describeTriggeredBy("MANUAL", "2")).toBeNull();
    expect(describeTriggeredBy("MANUAL", null)).toBeNull();
  });

  it("webhook 的 triggeredBy 翻译成「仓库 #N 的 webhook」，定时显示「定时扫描」", () => {
    expect(describeTriggeredBy("WEBHOOK", "webhook:7")).toBe("仓库 #7 的 webhook");
    expect(describeTriggeredBy("SCHEDULE", "scheduler")).toBe("定时扫描");
    // 兜底：不认识的形态原样显示（不吞掉信息）
    expect(describeTriggeredBy("WEBHOOK", "unknown-shape")).toBe("unknown-shape");
    expect(describeTriggeredBy("WEBHOOK", null)).toBeNull();
  });
});

describe("触发配置的徽标派生", () => {
  it("只有手动 → 单项", () => {
    expect(describePipelineTriggers(triggers({ manual: true }))).toEqual(["手动"]);
  });

  it("webhook 带事件数与分支", () => {
    expect(
      describePipelineTriggers(
        triggers({
          webhook: { events: ["push", "tag"], branches: ["main", "release"] },
        }),
      ),
    ).toEqual(["Webhook · 2 种事件 · main, release"]);
  });

  it("⚠️ branches 为空 = 全部分支（不是「没有分支」）", () => {
    expect(
      describePipelineTriggers(triggers({ webhook: { events: ["push"], branches: [] } })),
    ).toEqual(["Webhook · 1 种事件 · 全部分支"]);
  });

  it("三种同时启用 → 三项且顺序稳定（手动 / Webhook / 定时）", () => {
    expect(
      describePipelineTriggers(
        triggers({
          manual: true,
          webhook: { events: ["push"], branches: [] },
          schedule: { cron: "0 2 * * *" },
        }),
      ),
    ).toEqual(["手动", "Webhook · 1 种事件 · 全部分支", "定时 0 2 * * *"]);
  });
});

describe("时长与时间", () => {
  const now = new Date("2026-10-14T12:00:00Z");

  it("未开始 → 破折号", () => {
    expect(formatDuration(null, null, now)).toBe("—");
  });

  it("< 60 秒 → 秒", () => {
    expect(formatDuration("2026-10-14T11:59:48Z", "2026-10-14T12:00:00Z", now)).toBe("12s");
  });

  it("分钟级", () => {
    expect(formatDuration("2026-10-14T11:56:00Z", "2026-10-14T12:00:00Z", now)).toBe("4m");
    expect(formatDuration("2026-10-14T11:55:48Z", "2026-10-14T12:00:00Z", now)).toBe("4m 12s");
  });

  it("小时级", () => {
    expect(formatDuration("2026-10-14T10:00:00Z", "2026-10-14T12:00:00Z", now)).toBe("2h");
    expect(formatDuration("2026-10-14T10:30:00Z", "2026-10-14T12:00:00Z", now)).toBe("1h 30m");
  });

  it("⚠️ 活跃运行（finishedAt 为 null）算到「现在」", () => {
    expect(formatDuration("2026-10-14T11:59:30Z", null, now)).toBe("30s");
  });

  it("相对时间：刚刚 / 分钟 / 小时 / 天", () => {
    expect(formatRelativeTime("2026-10-14T11:59:40Z", now)).toBe("刚刚");
    expect(formatRelativeTime("2026-10-14T11:30:00Z", now)).toBe("30 分钟前");
    expect(formatRelativeTime("2026-10-14T09:00:00Z", now)).toBe("3 小时前");
    expect(formatRelativeTime("2026-10-11T12:00:00Z", now)).toBe("3 天前");
  });

  it("null → 破折号；未来时间回落成绝对时间（不显示「-3 分钟前」）", () => {
    expect(formatRelativeTime(null, now)).toBe("—");
    expect(formatRelativeTime("2026-10-15T12:00:00Z", now)).toBe(
      formatCiTime("2026-10-15T12:00:00Z"),
    );
  });

  it("绝对时间：24 小时制且 null 安全", () => {
    expect(formatCiTime(null)).toBe("—");
    expect(formatCiTime("2026-10-14T12:00:00Z")).not.toContain("AM");
    expect(formatCiTime("2026-10-14T12:00:00Z")).not.toContain("PM");
  });
});

describe("步骤结束行的图标派生（⚠️ 仅图标 —— 文本始终是原文）", () => {
  it("成功文案以「结束」开头 → ok", () => {
    const result = describeStepFinished("结束 · 退出码 0 · 超时上限 600s");
    expect(result.ok).toBe(true);
    expect(result.text).toBe("结束 · 退出码 0 · 超时上限 600s");
  });

  it("失败文案 → 非 ok，且**原文不裁剪**", () => {
    const payload = "失败：退出码 1";
    const result = describeStepFinished(payload);
    expect(result.ok).toBe(false);
    expect(result.text).toBe(payload);
  });

  it("危险命令被拒 → 非 ok，且文本原样（前端不做错误码再解释）", () => {
    const payload =
      "步骤被平台拒绝：命中危险命令规则 RM_RECURSIVE_ROOT（CI_STEP_DANGEROUS_COMMAND）——请改写或拆掉该步骤";
    const result = describeStepFinished(payload);
    expect(result.ok).toBe(false);
    expect(result.text).toBe(payload);
  });
});

describe("其余映射", () => {
  it("日志种类与提供商", () => {
    expect(formatLogKind("RUN_META")).toBe("运行");
    expect(formatLogKind("STEP_OUTPUT")).toBe("输出");
    expect(formatProviderKind("GITEA")).toBe("Gitea");
    expect(formatProviderKind("GITHUB")).toBe("GitHub");
  });

  it("作用域：null = 租户级；有 id 时用流水线名（拿不到则回落 #id）", () => {
    expect(formatScope(null)).toBe("租户级");
    expect(formatScope(7, "主应用")).toBe("主应用");
    expect(formatScope(7, null)).toBe("流水线 #7");
  });

  it("被引用：0 条是可行动的信息（不是空字符串）", () => {
    expect(describeUsedBy([])).toBe("未被任何流水线使用");
    expect(describeUsedBy([{ id: 1, name: "a" }])).toBe("1 条");
  });

  it("上限摘要：未取到时不渲染内容（而不是编一个默认值）", () => {
    expect(describeLimits(undefined)).toBe("");
    expect(
      describeLimits({ stepTimeoutSeconds: 600, runRetentionDays: 30, logSegmentMaxKb: 64 }),
    ).toContain("600");
  });

  it("自动刷新间隔是 5 秒（`07` §5.2）", () => {
    expect(RUNS_REFETCH_MS).toBe(5000);
  });
});

describe("脚手架模板（⚠️ 必须能被后端的预检与不变式接受）", () => {
  it("含 stages / steps / name / run", () => {
    expect(PIPELINE_TEMPLATE).toContain("stages:");
    expect(PIPELINE_TEMPLATE).toContain("steps:");
    expect(PIPELINE_TEMPLATE).toContain("name: build");
    expect(PIPELINE_TEMPLATE).toContain("run: echo");
  });

  it("⚠️ 不含后端禁止的三种语法（锚点 / 别名 / 类型标签）", () => {
    // 与 `PipelineYamlParser.FORBIDDEN` 同一条判据：`*字母` / `&字母` / `!!`
    expect(PIPELINE_TEMPLATE).not.toMatch(/\*[A-Za-z_]/);
    expect(PIPELINE_TEMPLATE).not.toMatch(/&[A-Za-z_]/);
    expect(PIPELINE_TEMPLATE).not.toContain("!!");
  });

  it("⚠️ 不含 markdown 强调标记（它是给人编辑的 YAML，不是渲染目标）", () => {
    expect(PIPELINE_TEMPLATE).not.toMatch(/\*\*[^*]+\*\*/);
  });
});
