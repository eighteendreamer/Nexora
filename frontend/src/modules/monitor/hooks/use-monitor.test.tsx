import type { PropsWithChildren } from "react";

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { useAlerts, useContainerMetrics, useLatestSample } from "./use-monitor";

const spies = vi.hoisted(() => ({
  containers: vi.fn(),
  alerts: vi.fn(),
  poll: vi.fn(),
  latest: vi.fn(),
}));

// ⚠️ 用 `importOriginal` 保留其余 api —— 只给 `containers` 的话，
//    `useAlerts` 里的 `monitorApi.listAlerts` 会是 `undefined`（不是我们想测的东西）。
vi.mock("../api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../api")>();
  return {
    ...actual,
    monitorApi: {
      ...actual.monitorApi,
      containers: spies.containers,
      listAlerts: spies.alerts,
      latest: spies.latest,
    },
  };
});

// ⚠️ 单独 mock 轮询间隔，才能证明「**这个值真的被用上了**」而不是「用了某个数字」。
vi.mock("../lib/monitor-poll", () => ({ monitorPollIntervalMs: spies.poll }));

describe("useContainerMetrics", () => {
  beforeEach(() => {
    spies.containers.mockReset();
    spies.containers.mockImplementation(async (serverId: number) => ({
      data: { containers: [{ name: `server-${serverId}` }] },
      degradations: [],
      traceId: "trace-1",
    }));
  });

  it("按 serverId 隔离查询 key，切换服务器会请求对应数据", async () => {
    const { result, rerender } = renderHook(({ serverId }) => useContainerMetrics(serverId), {
      initialProps: { serverId: 12 as number | null },
      wrapper: createWrapper(),
    });

    await waitFor(() => expect(result.current.data?.data.containers[0]?.name).toBe("server-12"));

    rerender({ serverId: 34 });

    await waitFor(() => expect(result.current.data?.data.containers[0]?.name).toBe("server-34"));
    expect(spies.containers.mock.calls.map(([serverId]) => serverId)).toEqual([12, 34]);
  });

  it("serverId 为 null 时不发请求", () => {
    const { result } = renderHook(() => useContainerMetrics(null), {
      wrapper: createWrapper(),
    });

    expect(result.current.fetchStatus).toBe("idle");
    expect(spies.containers).not.toHaveBeenCalled();
  });
});

describe("useAlerts 的轮询（`09-test-plan` 用例 514 的**接线**那一半）", () => {
  beforeEach(() => {
    spies.alerts.mockReset();
    spies.alerts.mockImplementation(async () => ({
      data: { records: [], total: 0 },
      degradations: [],
      traceId: "trace-1",
    }));
    spies.poll.mockReset();
  });

  it("⚠️ 告警列表会按 `monitorPollIntervalMs()` 给的间隔**自动重取**", async () => {
    // ⚠️ 只断言「函数被调用过」是不够的 —— 那不能证明值真的传给了 `refetchInterval`。
    //    这里用假时钟推进，看**请求真的发生了第二次**。
    vi.useFakeTimers();
    try {
      spies.poll.mockReturnValue(12_345);
      renderHook(() => useAlerts({}, 1), { wrapper: createWrapper() });

      await vi.waitFor(() => expect(spies.alerts).toHaveBeenCalledTimes(1));
      expect(spies.poll, "`useAlerts` 没读配置 —— 用例 514 只做了函数没接线").toHaveBeenCalled();

      await vi.advanceTimersByTimeAsync(12_345 + 50);
      await vi.waitFor(() => expect(spies.alerts).toHaveBeenCalledTimes(2));
    } finally {
      vi.useRealTimers();
    }
  });

  it("⚠️ 间隔来自配置：把配置改成 60 秒，12 秒内不会重取", async () => {
    vi.useFakeTimers();
    try {
      spies.poll.mockReturnValue(60_000);
      renderHook(() => useAlerts({}, 1), { wrapper: createWrapper() });

      await vi.waitFor(() => expect(spies.alerts).toHaveBeenCalledTimes(1));
      await vi.advanceTimersByTimeAsync(12_000);
      expect(spies.alerts, "12 秒就重取了 —— 间隔没按配置走").toHaveBeenCalledTimes(1);
    } finally {
      vi.useRealTimers();
    }
  });
});

describe("useLatestSample 对「没有采样」的处理（2026-11-02 修的真实缺陷）", () => {
  beforeEach(() => {
    spies.latest.mockReset();
  });

  it("⚠️ 后端信封里没有 data 字段（api.get 得到 undefined）时，兜底成 null 而不是让 React Query 抛错", async () => {
    // 复现：`/monitor/servers/{id}/latest` 在**没有任何采样**时返回的信封
    // 里没有 `data` 字段 ⇒ `api.get` 直接取 `payload.data` 得到 `undefined`
    // ⇒ React Query 抛「Query data cannot be undefined」（浏览器 console.error）。
    spies.latest.mockResolvedValue(undefined);

    const { result } = renderHook(() => useLatestSample(1), { wrapper: createWrapper() });

    await waitFor(() => expect(result.current.isSuccess || result.current.isError).toBe(true));
    expect(result.current.data, "没有采样是**有效答案**（null），不是 undefined").toBeNull();
    expect(result.current.isError, "不该变成错误态 —— 服务器刚接入时本来就没有采样").toBe(false);
  });

  it("正常返回时原样透传（兜底不影响有数据的路径）", async () => {
    spies.latest.mockResolvedValue({
      sampledAt: "2026-11-02T00:00:00Z",
      metrics: { cpu_usage: 12 },
    });

    const { result } = renderHook(() => useLatestSample(1), { wrapper: createWrapper() });

    await waitFor(() => expect(result.current.data).not.toBeUndefined());
    expect(result.current.data?.metrics.cpu_usage).toBe(12);
  });
});

function createWrapper() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: Infinity } },
  });

  return function Wrapper({ children }: PropsWithChildren) {
    return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>;
  };
}
