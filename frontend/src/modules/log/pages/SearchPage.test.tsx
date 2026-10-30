import type { ReactNode } from "react";

import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { toLocalInputValue } from "@/components/time-range/time-range";
import type { LogLine } from "../types";

const mocks = vi.hoisted(() => ({
  useLogLimits: vi.fn(),
  useLogSearch: vi.fn(),
}));

vi.mock("../hooks/use-log", () => ({
  LOG_PAGE_SIZE: 20,
  useLogLimits: mocks.useLogLimits,
  useLogSearch: mocks.useLogSearch,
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
  degradations = undefined as
    Array<{ dependency: string; impact: string; hint: string | null }> | undefined,
} = {}) {
  return {
    data: { data: { lines, nextFrom: null, hasMore: false }, degradations },
    isLoading: false,
    isError: false,
    error: null,
    refetch: vi.fn(),
  };
}
