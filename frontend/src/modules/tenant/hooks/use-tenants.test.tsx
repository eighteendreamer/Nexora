import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { renderHook, waitFor } from "@testing-library/react";
import type { PropsWithChildren } from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { useCurrentTenant } from "./use-tenants";

const spies = vi.hoisted(() => ({ current: vi.fn() }));
vi.mock("../api", () => ({ tenantApi: { current: spies.current } }));
beforeEach(() => spies.current.mockReset());

function createWrapper() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: PropsWithChildren) {
    return <QueryClientProvider client={client}>{children}</QueryClientProvider>;
  };
}

describe("当前租户名称查询", () => {
  it("平台或未引导会话不请求业务租户详情", () => {
    const { rerender } = renderHook(({ id }) => useCurrentTenant(id), {
      wrapper: createWrapper(),
      initialProps: { id: null as number | null },
    });
    rerender({ id: 0 });
    expect(spies.current).not.toHaveBeenCalled();
  });

  it("更换认证租户后不沿用前一租户的名称缓存", async () => {
    spies.current.mockResolvedValueOnce({ id: 1, name: "甲租户" });
    const { result, rerender } = renderHook(({ id }) => useCurrentTenant(id), {
      wrapper: createWrapper(),
      initialProps: { id: 1 },
    });
    await waitFor(() => expect(result.current.data?.name).toBe("甲租户"));
    spies.current.mockResolvedValueOnce({ id: 2, name: "乙租户" });
    rerender({ id: 2 });
    expect(result.current.data?.name).not.toBe("甲租户");
    await waitFor(() => expect(result.current.data?.name).toBe("乙租户"));
    expect(spies.current).toHaveBeenCalledTimes(2);
  });
});
