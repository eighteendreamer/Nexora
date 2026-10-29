import type { PropsWithChildren } from "react";

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { useContainerMetrics } from "./use-monitor";

const spies = vi.hoisted(() => ({ containers: vi.fn() }));

vi.mock("../api", () => ({ monitorApi: { containers: spies.containers } }));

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

function createWrapper() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: Infinity } },
  });

  return function Wrapper({ children }: PropsWithChildren) {
    return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>;
  };
}
