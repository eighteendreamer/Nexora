import type { ReactNode } from "react";

import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { toLocalInputValue } from "@/components/time-range/time-range";
import type { LogLine } from "../types";

const mocks = vi.hoisted(() => ({
  useLogLimits: vi.fn(),
  useLogSearch: vi.fn(),
  search: vi.fn(),
}));

vi.mock("../hooks/use-log", () => ({
  LOG_PAGE_SIZE: 20,
  useLogLimits: mocks.useLogLimits,
  useLogSearch: mocks.useLogSearch,
}));

/** 加载更多 / 跟随 / 上下文展开都直调 `logApi.search`。 */
vi.mock("../api", () => ({
  logApi: { search: mocks.search, sources: vi.fn() },
}));

/** 源下拉的数据源走 `useQuery` —— 这里只给它一个空清单（本组用例不关心筛选控件）。 */
vi.mock("@tanstack/react-query", () => ({
  useQuery: () => ({ data: { records: [] }, isLoading: false, isError: false, error: null }),
}));

vi.mock("@/components/ui/select", async () => {
  const React = await vi.importActual<typeof import("react")>("react");
  const SelectTrigger = () => null;
  const SelectContent = () => null;
  const SelectItem = ({ children, value }: { children: ReactNode; value: string }) => (
    <option value={value}>{children}</option>
  );

  return {
    Select: ({
      children,
      value,
      disabled,
      onValueChange,
    }: {
      children: ReactNode;
      value: string;
      disabled?: boolean;
      onValueChange: (value: string) => void;
    }) => {
      const items = React.Children.toArray(children).filter(React.isValidElement);
      const trigger = items.find((child) => child.type === SelectTrigger);
      const content = items.find((child) => child.type === SelectContent);
      const triggerProps = trigger?.props as { id?: string } | undefined;
      const contentProps = content?.props as { children?: ReactNode } | undefined;

      return (
        <select
          id={triggerProps?.id}
          value={value}
          disabled={disabled}
          onChange={(event) => onValueChange(event.target.value)}
        >
          {contentProps?.children}
        </select>
      );
    },
    SelectContent,
    SelectItem,
    SelectTrigger,
    SelectValue: () => null,
  };
});

import { SearchPage } from "./SearchPage";

describe("SearchPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useLogLimits.mockReturnValue(limitsResult());
    mocks.useLogSearch.mockReturnValue(searchResult());
  });

  it("时间范围超上限时拦住不发请求，并给出跨度与上限文案", () => {
    render(<SearchPage />);

    // 切到「自定义」，把起点拉到 10 天前（上限是 7 天）
    fireEvent.change(screen.getByLabelText("时间范围"), { target: { value: "custom" } });
    const tenDaysAgo = new Date(Date.now() - 10 * 24 * 60 * 60 * 1000);
    fireEvent.change(screen.getByLabelText("起始时间"), {
      target: { value: toLocalInputValue(tenDaysAgo.toISOString()) },
    });

    expect(screen.getByText(/时间范围上限 7 天/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "检索" })).toBeDisabled();
    expect(lastSearchCall()).toEqual([null, false]);

    // ⚠️ 回车键也走同一个提交函数 —— 只禁用按钮挡不住它
    fireEvent.change(screen.getByLabelText(/关键字/), { target: { value: "timeout" } });
    fireEvent.keyDown(screen.getByLabelText(/关键字/), { key: "Enter" });

    expect(lastSearchCall()).toEqual([null, false]);
  });

  it("降级时的空结果说「未取得日志」，与「没有匹配」是两句不同的话", () => {
    mocks.useLogSearch.mockReturnValue(
      searchResult({
        degradations: [
          {
            dependency: "loki",
            impact: "LOG_STORAGE_UNAVAILABLE",
            hint: "Loki 不可达 —— 请确认日志存储已启动",
          },
        ],
      }),
    );

    render(<SearchPage />);
    fireEvent.click(screen.getByRole("button", { name: "检索" }));

    expect(screen.getByText("未取得日志（见上方说明）")).toBeInTheDocument();
    expect(screen.getByText("Loki 不可达 —— 请确认日志存储已启动")).toBeInTheDocument();
    expect(screen.queryByText("这个范围内没有匹配的日志")).not.toBeInTheDocument();
  });

  it("没有降级且结果为空时说「这个范围内没有匹配的日志」", () => {
    render(<SearchPage />);
    fireEvent.click(screen.getByRole("button", { name: "检索" }));

    expect(screen.getByText("这个范围内没有匹配的日志")).toBeInTheDocument();
    expect(screen.queryByText("未取得日志（见上方说明）")).not.toBeInTheDocument();
  });

  it("hasMore=false 时不渲染「加载更多」，只说明没有更多了", () => {
    mocks.useLogSearch.mockReturnValue(
      searchResult({ lines: [logLine("2026-10-30T10:00:00.000Z")] }),
    );

    render(<SearchPage />);
    fireEvent.click(screen.getByRole("button", { name: "检索" }));

    expect(screen.queryByRole("button", { name: "加载更多" })).not.toBeInTheDocument();
    expect(screen.getByText(/没有更多了/)).toBeInTheDocument();
  });

  it("加载更多把 nextFrom 原样作为 to，翻到末页后按钮消失", async () => {
    const cursor = "2026-10-30T09:00:00.000Z|k";
    mocks.useLogSearch.mockReturnValue(
      searchResult({
        lines: [logLine("2026-10-30T10:00:00.000Z")],
        nextFrom: cursor,
        hasMore: true,
      }),
    );
    mocks.search.mockResolvedValue({
      data: {
        lines: [logLine("2026-10-30T09:00:00.000Z", "older")],
        nextFrom: null,
        hasMore: false,
      },
    });

    render(<SearchPage />);
    fireEvent.click(screen.getByRole("button", { name: "检索" }));

    const more = await screen.findByRole("button", { name: "加载更多" });
    fireEvent.click(more);

    await waitFor(() => expect(mocks.search).toHaveBeenCalled());
    expect(mocks.search.mock.calls[0]?.[0]).toEqual(
      expect.objectContaining({ to: cursor, direction: "BACKWARD" }),
    );

    // 追加了一行，且末页 → 按钮不再渲染
    await waitFor(() => expect(screen.getByText("older")).toBeInTheDocument());
    await waitFor(() =>
      expect(screen.queryByRole("button", { name: "加载更多" })).not.toBeInTheDocument(),
    );
  });

  it("实时跟随用 FORWARD + 最后一行时间戳轮询，卸载时清理定时器", async () => {
    vi.useFakeTimers();
    try {
      const latest = logLine("2026-10-30T10:00:00.000Z");
      mocks.useLogSearch.mockReturnValue(searchResult({ lines: [latest] }));
      mocks.search.mockResolvedValue({ data: { lines: [], nextFrom: null, hasMore: false } });

      const view = render(<SearchPage />);
      fireEvent.click(screen.getByRole("button", { name: "检索" }));
      fireEvent.click(screen.getByRole("button", { name: "实时跟随" }));

      await act(async () => {
        await vi.advanceTimersByTimeAsync(3000);
      });

      expect(mocks.search).toHaveBeenCalled();
      expect(mocks.search.mock.calls[0]?.[0]).toEqual(
        expect.objectContaining({ direction: "FORWARD", from: latest.timestamp }),
      );

      // ⚠️ 卸载必须停掉定时器 —— 否则返回上一页还在后台打接口
      const callsBeforeUnmount = mocks.search.mock.calls.length;
      view.unmount();
      await act(async () => {
        await vi.advanceTimersByTimeAsync(9000);
      });
      expect(mocks.search.mock.calls.length).toBe(callsBeforeUnmount);
    } finally {
      vi.useRealTimers();
    }
  });

  it("跟随中即使已有新行也不渲染「加载更多」（两种 direction 不能同时用）", async () => {
    vi.useFakeTimers();
    try {
      mocks.useLogSearch.mockReturnValue(
        searchResult({
          lines: [logLine("2026-10-30T10:00:00.000Z")],
          nextFrom: "2026-10-30T09:00:00.000Z|k",
          hasMore: true,
        }),
      );
      mocks.search.mockResolvedValue({
        data: {
          lines: [logLine("2026-10-30T10:00:05.000Z", "fresh")],
          nextFrom: null,
          hasMore: false,
        },
      });

      render(<SearchPage />);
      fireEvent.click(screen.getByRole("button", { name: "检索" }));
      fireEvent.click(screen.getByRole("button", { name: "实时跟随" }));

      // 让跟随真的追加一行 —— 否则「底部条不渲染」只是因为列表为空，测不到门控
      await act(async () => {
        await vi.advanceTimersByTimeAsync(3000);
      });
      expect(screen.getByText("fresh")).toBeInTheDocument();
      expect(screen.queryByRole("button", { name: "加载更多" })).not.toBeInTheDocument();

      // 暂停后回到浏览模式，底部条随之回来
      fireEvent.click(screen.getByRole("button", { name: "暂停跟随" }));
      expect(screen.getByRole("button", { name: "加载更多" })).toBeInTheDocument();
    } finally {
      vi.useRealTimers();
    }
  });
});

/** 最后一次查询的 `[参数, enabled]` —— 参数为 `null` 即「没有发请求」。 */
function lastSearchCall(): [unknown, boolean] {
  return mocks.useLogSearch.mock.calls.at(-1) as [unknown, boolean];
}

function limitsResult() {
  return {
    data: { retentionDays: 30, maxSpanHours: 168, maxLimit: 1000 },
    isLoading: false,
    isError: false,
    error: null,
  };
}

function searchResult({
  lines = [] as LogLine[],
  nextFrom = null as string | null,
  hasMore = false,
  degradations = undefined as
    Array<{ dependency: string; impact: string; hint: string | null }> | undefined,
} = {}) {
  return {
    data: { data: { lines, nextFrom, hasMore }, degradations },
    isLoading: false,
    isError: false,
    error: null,
    refetch: vi.fn(),
  };
}

function logLine(timestamp: string, text = "boom"): LogLine {
  return { timestamp, sourceId: 7, sourceName: "app.log", line: text };
}
