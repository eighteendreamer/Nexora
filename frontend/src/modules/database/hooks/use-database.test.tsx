import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { renderHook, waitFor } from "@testing-library/react";
import type { PropsWithChildren } from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import {
  CONNECTION_OPTION_PAGE_SIZE,
  DATABASE_PAGE_SIZE,
  useConnectionOptions,
} from "./use-database";

/**
 * 连接**下拉选项**的取数（2026-11-02 修的真实缺陷）。
 *
 * ## 缺陷形态
 *
 * Schema 浏览页的连接下拉原先复用 `useDatabaseConnections(1)` —— **只取 20 条**
 * （`DATABASE_PAGE_SIZE`）。而各模块列表按 **id 升序** ⇒ **新建的连接在最后一页**：
 * e2e 库里有 40+ 条连接时，刚建的连接**根本不出现在下拉里**，
 * 用户会以为「建失败了」（实测 e2e 报「下拉里没有 e2e-db-885960，共 20 个」）。
 *
 * ⚠️ 与 M13 规则页的「源下拉取 `pageSize: 100`」是**同一个问题、同一个手法**。
 */

const spies = vi.hoisted(() => ({ connections: vi.fn() }));

vi.mock("../api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../api")>();
  return {
    ...actual,
    databaseApi: { ...actual.databaseApi, connections: spies.connections },
  };
});

function createWrapper() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: Infinity } },
  });
  return function Wrapper({ children }: PropsWithChildren) {
    return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>;
  };
}

describe("useConnectionOptions", () => {
  beforeEach(() => {
    spies.connections.mockReset();
    spies.connections.mockResolvedValue({ records: [], total: 0, page: 1, pageSize: 100 });
  });

  it("⚠️ 取数用的是**选择器上限**，不是列表页的 20 条", async () => {
    const { result } = renderHook(() => useConnectionOptions(), { wrapper: createWrapper() });

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(spies.connections, "必须请求过").toHaveBeenCalledTimes(1);
    const arg = spies.connections.mock.calls[0][0];
    expect(arg.pageSize).toBe(CONNECTION_OPTION_PAGE_SIZE);
    expect(arg.pageSize, "用列表页的 20 条会让新建的连接落在最后一页、下拉里看不到").not.toBe(
      DATABASE_PAGE_SIZE,
    );
    expect(arg.pageSize).toBeGreaterThan(DATABASE_PAGE_SIZE);
  });

  it("⚠️ 选择器上限必须**大于**列表页大小（否则这条修复没有意义）", () => {
    expect(CONNECTION_OPTION_PAGE_SIZE).toBeGreaterThan(DATABASE_PAGE_SIZE);
  });
});
