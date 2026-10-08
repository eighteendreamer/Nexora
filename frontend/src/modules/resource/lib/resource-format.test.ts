import { describe, expect, it } from "vitest";

import { ApiError, ERROR_CODE } from "@/lib/api-client";

import {
  CHANGE_TYPE_META,
  COMMAND_KEY_LABELS,
  COMMAND_STATUS_META,
  CONTAINER_STATE_META,
  FAILURE_KIND_LABELS,
  RESOURCE_DISCOVERY_IN_PROGRESS,
  RESOURCE_NOT_COMPOSE_MANAGED,
  RESOURCE_OPERATION_FAILED,
  RESOURCE_TYPE_LABELS,
  RESOURCE_VERSION_CONFLICT,
  RUN_STATUS_META,
  conflictSnapshot,
  discoveryInProgressData,
  formatDateTime,
  formatDurationMs,
  formatPercent,
  formatPort,
  formatPorts,
  isConfirmationRequired,
  isDiscoveryInProgress,
  isNotComposeManaged,
  isOperationFailed,
  isVersionConflict,
  operationFailureData,
  shortId,
} from "./resource-format";
import type { PublishedPort } from "../types";

/**
 * 格式化与错误识别的单测。
 *
 * ## ⚠️⚠️ 本文件最要紧的一组：端口的渲染规则
 *
 * 实测 `0.0.0.0:2222->22/tcp` 的**宿主端口与容器端口不相等**（2222 ≠ 22），
 * 而 `0.0.0.0:2181-2182->2181-2182/tcp` 是**端口范围** ——
 * 机器可读值只取第一个（2181），直接渲染会**丢掉范围信息**。
 *
 * 因此界面一律优先用 `rawText`。这条规则错了**不报错**，
 * 只表现为「用户看到的端口与实际的端口不是一个」。
 *
 * ## ⚠️ 第二组：错误现场的**逐字段形状校验**
 *
 * `conflictSnapshot` / `operationFailureData` / `discoveryInProgressData`
 * 在形状不符时返回 `null`，调用方退回更保守的路径。
 * ⚠️ 用类型断言代替校验，会让「后端改了形状」变成一个**不报错**的坏值。
 *
 * ## ⚠️ 第三组：状态映射表的**清单一致性**
 *
 * 后端新增一个状态而前端映射表漏了，徽章会退化成「原样显示英文枚举」——
 * 可接受，但**不报错**。这几条断言把「清单恰好是这些」固定下来。
 */
describe("⚠️⚠️ 端口渲染：宿主端口与容器端口都要给，范围要保住", () => {
  const plain: PublishedPort = {
    hostIp: "0.0.0.0",
    hostPort: 2222,
    containerPort: 22,
    protocol: "tcp",
    rawText: "0.0.0.0:2222->22/tcp",
  };

  const range: PublishedPort = {
    hostIp: "0.0.0.0",
    hostPort: 2181,
    containerPort: 2181,
    protocol: "tcp",
    rawText: "0.0.0.0:2181-2182->2181-2182/tcp",
  };

  it("普通映射：宿主端口与容器端口**都出现**（只给一个用户就不知道从外面连哪个）", () => {
    expect(formatPort(plain)).toBe("0.0.0.0:2222 → 22/tcp");
  });

  it("⚠️ 端口范围：用 rawText，**不是**「2181 → 2181」", () => {
    // 机器可读值只取第一个端口 —— 直接渲染会丢掉 2181-2182 这个范围
    expect(formatPort(range)).toBe("0.0.0.0:2181-2182->2181-2182/tcp");
    expect(formatPort(range)).not.toBe("0.0.0.0:2181 → 2181/tcp");
  });

  it("⚠️ 仅暴露未发布（hostPort 为 null）：显示 rawText，而不是「—」", () => {
    // Dockerfile 里 EXPOSE 但没配 -p —— 此时没有宿主端口，
    // 显示 `443/tcp` 比显示「—」更有信息量
    const exposedOnly: PublishedPort = {
      hostIp: null,
      hostPort: null,
      containerPort: 443,
      protocol: "tcp",
      rawText: "443/tcp",
    };
    expect(formatPort(exposedOnly)).toBe("443/tcp");
  });

  it("formatPorts：多个用「，」连接；空列表给「—」", () => {
    expect(formatPorts([plain, range])).toBe(
      "0.0.0.0:2222 → 22/tcp，0.0.0.0:2181-2182->2181-2182/tcp",
    );
    expect(formatPorts([])).toBe("—");
  });
});

describe("null 必须渲染成「—」而不是 0", () => {
  it("formatPercent：null / undefined / NaN 全部给「—」", () => {
    expect(formatPercent(null)).toBe("—");
    expect(formatPercent(undefined)).toBe("—");
    expect(formatPercent(Number.NaN)).toBe("—");
    // ⚠️ 0 是**合法值** —— 「真的 0%」与「采不到」在界面上必须可区分
    expect(formatPercent(0)).toBe("0.0%");
    expect(formatPercent(2.14)).toBe("2.1%");
  });

  it("formatDurationMs：null 给「—」；小于 1 秒用毫秒，否则用秒", () => {
    expect(formatDurationMs(null)).toBe("—");
    expect(formatDurationMs(0)).toBe("0 ms");
    expect(formatDurationMs(812)).toBe("812 ms");
    expect(formatDurationMs(1234)).toBe("1.23 s");
  });

  it("formatDateTime：null 与非法串都给「—」", () => {
    expect(formatDateTime(null)).toBe("—");
    expect(formatDateTime(undefined)).toBe("—");
    expect(formatDateTime("not-a-date")).toBe("—");
    expect(formatDateTime("2026-10-05T04:00:00Z")).not.toBe("—");
  });
});

describe("shortId：保留头尾，明确表示中间被省掉了", () => {
  const id = "a".repeat(60) + "bcd";

  it("长 id 截成「头 12 … 尾 4」", () => {
    expect(shortId(id)).toBe(`${"a".repeat(12)}…abcd`);
  });

  it("短 id 原样返回（不画蛇添足）", () => {
    expect(shortId("abc")).toBe("abc");
  });
});

describe("错误识别：模块错误码用字面量，428 用平台码", () => {
  const conflict = new ApiError(RESOURCE_VERSION_CONFLICT, "冲突", "t", 409, { version: 4 });
  const failed = new ApiError(RESOURCE_OPERATION_FAILED, "失败", "t", 502, {
    exitCode: 1,
    stderrExcerpt: "No such container",
  });
  const inProgress = new ApiError(RESOURCE_DISCOVERY_IN_PROGRESS, "进行中", "t", 409, {
    runId: 991,
    startedAt: "2026-10-05T04:00:00Z",
  });
  const confirmation = new ApiError(ERROR_CODE.CONFIRMATION_REQUIRED, "需确认", "t", 428);
  const notCompose = new ApiError(RESOURCE_NOT_COMPOSE_MANAGED, "非 Compose", "t", 400);

  it("各类错误被正确识别，且互不误判", () => {
    expect(isVersionConflict(conflict)).toBe(true);
    expect(isVersionConflict(failed)).toBe(false);

    expect(isOperationFailed(failed)).toBe(true);
    expect(isOperationFailed(conflict)).toBe(false);

    expect(isDiscoveryInProgress(inProgress)).toBe(true);
    expect(isNotComposeManaged(notCompose)).toBe(true);

    // ⚠️ 428 用**平台**的 CONFIRMATION_REQUIRED，不是模块自造的前缀
    expect(isConfirmationRequired(confirmation)).toBe(true);
    expect(isConfirmationRequired(conflict)).toBe(false);
  });

  it("非 ApiError 一律不误判", () => {
    expect(isVersionConflict(new Error("boom"))).toBe(false);
    expect(isOperationFailed(null)).toBe(false);
    expect(isConfirmationRequired("428")).toBe(false);
  });

  it("⚠️ conflictSnapshot：**逐字段**校验形状，不符就返回 null", () => {
    expect(conflictSnapshot(conflict)).toEqual({ version: 4 });

    // ⚠️ 这条是重点：**有一条路径不带 data**（更新时才发现版本被改掉，
    //    那时服务端并不知道新版本）。调用方必须能区分「有版本」与「没有」
    const withoutData = new ApiError(RESOURCE_VERSION_CONFLICT, "冲突", "t", 409);
    expect(conflictSnapshot(withoutData)).toBeNull();

    const badShape = new ApiError(RESOURCE_VERSION_CONFLICT, "冲突", "t", 409, {
      version: "4",
    });
    expect(conflictSnapshot(badShape)).toBeNull();

    // 不是版本冲突 → 即使形状对也不认
    expect(conflictSnapshot(failed)).toBeNull();
  });

  it("⚠️ operationFailureData：exitCode 必须是数字，否则 null", () => {
    expect(operationFailureData(failed)).toEqual({
      exitCode: 1,
      stderrExcerpt: "No such container",
    });
    expect(
      operationFailureData(new ApiError(RESOURCE_OPERATION_FAILED, "x", "t", 502, {})),
    ).toBeNull();
    expect(operationFailureData(conflict)).toBeNull();
  });

  it("⚠️ discoveryInProgressData：runId 必须是数字（前端据此开始轮询那一次）", () => {
    expect(discoveryInProgressData(inProgress)).toEqual({
      runId: 991,
      startedAt: "2026-10-05T04:00:00Z",
    });
    expect(
      discoveryInProgressData(new ApiError(RESOURCE_DISCOVERY_IN_PROGRESS, "x", "t", 409, {})),
    ).toBeNull();
  });
});

describe("⚠️ 状态映射表的清单一致性（漏一项只会静默退化成英文）", () => {
  it("容器状态恰好 8 个（与后端 ContainerState 一致）", () => {
    expect(Object.keys(CONTAINER_STATE_META).sort()).toEqual(
      [
        "CREATED",
        "DEAD",
        "EXITED",
        "PAUSED",
        "REMOVING",
        "RESTARTING",
        "RUNNING",
        "UNKNOWN",
      ].sort(),
    );
  });

  it("⚠️ UNKNOWN 的文案**不能**说成「已停止」—— 它是「Docker 报了个我们不认识的状态」", () => {
    expect(CONTAINER_STATE_META.UNKNOWN.label).not.toContain("停止");
    expect(CONTAINER_STATE_META.EXITED.label).toContain("退出");
  });

  it("轮次状态恰好 4 个（RUNNING / SUCCEEDED / PARTIAL / FAILED）", () => {
    expect(Object.keys(RUN_STATUS_META).sort()).toEqual(
      ["FAILED", "PARTIAL", "RUNNING", "SUCCEEDED"].sort(),
    );
  });

  it("逐条命令状态恰好 4 个（**SKIPPED 与 UNPARSEABLE 不是失败**）", () => {
    expect(Object.keys(COMMAND_STATUS_META).sort()).toEqual(
      ["FAILED", "OK", "SKIPPED", "UNPARSEABLE"].sort(),
    );
    expect(COMMAND_STATUS_META.SKIPPED.label).toBe("未执行");
    expect(COMMAND_STATUS_META.UNPARSEABLE.label).toContain("解析");
  });

  it("失败分类恰好 5 个", () => {
    expect(Object.keys(FAILURE_KIND_LABELS).sort()).toEqual(
      ["DAEMON_NOT_RUNNING", "NOT_INSTALLED", "OTHER", "PERMISSION_DENIED", "TIMEOUT"].sort(),
    );
  });

  it("资源类型恰好 6 个", () => {
    expect(Object.keys(RESOURCE_TYPE_LABELS).sort()).toEqual(
      ["COMPOSE", "CONTAINER", "IMAGE", "NETWORK", "NGINX_SITE", "VOLUME"].sort(),
    );
  });

  it("差异类型恰好 3 个", () => {
    expect(Object.keys(CHANGE_TYPE_META).sort()).toEqual(["ADDED", "CHANGED", "REMOVED"].sort());
  });

  it("⚠️ 发现脚本的 9 个分节都有中文名（漏一个界面会显示英文键）", () => {
    expect(Object.keys(COMMAND_KEY_LABELS).sort()).toEqual(
      [
        "COMPOSE_PROJECTS",
        "CONTAINERS",
        "IMAGES",
        "LISTENING_PORTS",
        "NETWORKS",
        "NGINX_SITES",
        "PROCESSES",
        "SERVICES",
        "VOLUMES",
      ].sort(),
    );
  });
});
