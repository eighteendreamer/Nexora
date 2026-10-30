import type { ReactNode } from "react";

import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { toLocalInputValue } from "@/components/time-range/time-range";
import type { LogLine, LogSource } from "../types";

const mocks = vi.hoisted(() => ({
  useLogLimits: vi.fn(),
  useLogSearch: vi.fn(),
  useQuery: vi.fn(),
  search: vi.fn(),
  sources: vi.fn(),
}));

vi.mock("../hooks/use-log", () => ({
  LOG_PAGE_SIZE: 20,
  useLogLimits: mocks.useLogLimits,
  useLogSearch: mocks.useLogSearch,
}));

/** 加载更多 / 跟随 / 上下文展开都直调 `logApi.search`；下拉数据来自 `logApi.sources`。 */
vi.mock("../api", () => ({
  logApi: { search: mocks.search, sources: mocks.sources },
}));

/** 源下拉的数据源走 `useQuery` —— 默认给空清单，需要筛选控件的用例自行注入。 */
vi.mock("@tanstack/react-query", () => ({
  useQuery: mocks.useQuery,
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
    mocks.useQuery.mockReturnValue(sourcesResult());
  });

  it("筛选控件来自源列表：服务器去重取 serverName，源显示「名称（类型）」", async () => {
    mocks.useQuery.mockReturnValue(
      sourcesResult([
        logSource({ id: 1, serverId: 10, serverName: "web-01", name: "syslog", kind: "SYSTEMD" }),
        logSource({
          id: 2,
          serverId: 10,
          serverName: "web-01",
          name: "nginx",
          kind: "FILE",
          enabled: false,
        }),
        // ⚠️ 服务器名缺失时退回 `#id` —— 不能渲染成空白选项
        logSource({ id: 3, serverId: 11, serverName: null, name: "docker", kind: "DOCKER" }),
      ]),
    );

    render(<SearchPage />);

    // ⚠️ 只列出「有日志源的服务器」（web-01 两条源只出现一次）
    expect(optionTexts("服务器")).toEqual(["全部服务器", "web-01", "#11"]);
    // ⚠️「名称（类型）」+ 已停用标记
    expect(optionTexts("日志源")).toEqual([
      "全部源",
      "syslog（系统单元）",
      "nginx（日志文件）（已停用）",
      "docker（容器日志）",
    ]);

    // 数据确实来自 `GET /log/sources`（一次性取 100 条做本地分组）
    const query = mocks.useQuery.mock.calls.at(-1)?.[0] as { queryFn: () => Promise<unknown> };
    await query.queryFn();
    expect(mocks.sources).toHaveBeenCalledWith(null, { page: 1, pageSize: 100 });
  });

  it("默认窗口 1 小时；切到 24 小时后检索带出对应的 from/to", () => {
    render(<SearchPage />);
    expect(screen.getByLabelText("时间范围")).toHaveValue("1h");

    fireEvent.click(screen.getByRole("button", { name: "检索" }));
    expect(spanHours(lastSearchParams())).toBeCloseTo(1, 1);

    fireEvent.change(screen.getByLabelText("时间范围"), { target: { value: "24h" } });
    fireEvent.click(screen.getByRole("button", { name: "检索" }));
    expect(spanHours(lastSearchParams())).toBeCloseTo(24, 1);
  });

  it("「正则」开关改输入框文案与占位符，并把 regex 带进请求", () => {
    render(<SearchPage />);

    expect(screen.getByLabelText("关键字（包含）")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("关键字（包含）"), { target: { value: "timeout.*" } });

    fireEvent.click(screen.getByLabelText("正则"));

    // ⚠️ 同一个输入框的两种语义要看得见 —— 否则用户以为在查包含、实际在编译正则
    expect(screen.getByLabelText("关键字（正则）")).toBeInTheDocument();
    expect(screen.getByLabelText("关键字（正则）")).toHaveAttribute(
      "placeholder",
      "例如：timeout.*(500|502)",
    );

    fireEvent.click(screen.getByRole("button", { name: "检索" }));
    expect(lastSearchParams()).toEqual(
      expect.objectContaining({ keyword: "timeout.*", regex: true }),
    );
  });

  it("结果行显示毫秒时间、源 badge 与保留空白的原文", () => {
    const raw = "  两格缩进\n第二行";
    mocks.useLogSearch.mockReturnValue(
      searchResult({ lines: [logLine("2026-10-30T10:00:00.123Z", raw)] }),
    );

    render(<SearchPage />);
    fireEvent.click(screen.getByRole("button", { name: "检索" }));

    // ⚠️ 到毫秒（日志的排序精度远高于秒）
    expect(screen.getByText(/\.123$/)).toBeInTheDocument();
    expect(screen.getByText("app.log")).toBeInTheDocument();

    const cell = screen.getByText(/两格缩进/);
    // 原文原样：前后空格与换行都没被吃掉，靠 CSS 保留（不是 HTML 结构）
    expect(cell.textContent).toBe(raw);
    expect(cell.className).toContain("whitespace-pre-wrap");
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

  it("源列表失败时两个下拉禁用并提示，检索仍然可用", () => {
    mocks.useQuery.mockReturnValue({
      data: undefined,
      isLoading: false,
      isError: true,
      error: new Error("sources down"),
    });

    render(<SearchPage />);

    expect(screen.getByText(/源列表读取失败/)).toBeInTheDocument();
    expect(screen.getByLabelText("服务器")).toBeDisabled();
    expect(screen.getByLabelText("日志源")).toBeDisabled();

    // ⚠️ 时间 + 关键字不依赖源列表 —— 不能因为「下拉没数据」把整页变成错误页
    fireEvent.click(screen.getByRole("button", { name: "检索" }));
    expect(lastSearchCall()[1]).toBe(true);
    expect(lastSearchParams()).toEqual(
      expect.objectContaining({ serverId: null, sourceId: null, direction: "BACKWARD" }),
    );
  });

  it("上下文展开用同源 ±5 分钟、limit=100，并写明这是时间窗而非相邻行", async () => {
    const hit = logLine("2026-10-30T10:00:00.000Z");
    mocks.useLogSearch.mockReturnValue(searchResult({ lines: [hit] }));
    mocks.search.mockResolvedValue({
      data: {
        lines: [logLine("2026-10-30T09:59:00.000Z", "before-hit")],
        nextFrom: null,
        hasMore: false,
      },
    });

    render(<SearchPage />);
    fireEvent.click(screen.getByRole("button", { name: "检索" }));
    fireEvent.click(screen.getByRole("button", { name: /boom/ }));

    await waitFor(() => expect(mocks.search).toHaveBeenCalled());
    // 精确断言：只带同源 + 命中时刻 ±5 分钟 + limit=100（不带关键字等检索条件）
    expect(mocks.search.mock.calls[0]?.[0]).toEqual({
      sourceId: 7,
      from: new Date(Date.parse(hit.timestamp) - 5 * 60_000).toISOString(),
      to: new Date(Date.parse(hit.timestamp) + 5 * 60_000).toISOString(),
      limit: 100,
      direction: "BACKWARD",
    });

    await waitFor(() => expect(screen.getByText("before-hit")).toBeInTheDocument());
    // ⚠️ 这句话必须写：否则「空了 3 行」会被当成日志系统丢数据
    expect(screen.getByText(/± 5 分钟的时间窗/)).toBeInTheDocument();
  });
});

/** 某个下拉的全部选项文本（顺序与数据源一致）。 */
function optionTexts(label: string): string[] {
  return within(screen.getByLabelText(label))
    .getAllByRole("option")
    .map((option) => option.textContent ?? "");
}

/** 最后一次查询的参数（`null` = 还没检索过）。 */
function lastSearchParams(): Record<string, unknown> {
  return lastSearchCall()[0] as Record<string, unknown>;
}

/** 窗口小时数。 */
function spanHours(params: Record<string, unknown>): number {
  const from = Date.parse(String(params.from));
  const to = Date.parse(String(params.to));
  return (to - from) / (60 * 60 * 1000);
}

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

/** 源列表查询的返回值（默认空清单）。 */
function sourcesResult(records: LogSource[] = []) {
  return {
    data: { records, page: 1, pageSize: 100, total: records.length },
    isLoading: false,
    isError: false,
    error: null,
  };
}

function logSource(overrides: Partial<LogSource> & { id: number }): LogSource {
  return {
    serverId: 10,
    serverName: "web-01",
    name: "syslog",
    kind: "SYSTEMD",
    unitName: null,
    logPath: null,
    containerName: null,
    intervalSeconds: 60,
    enabled: true,
    version: 1,
    cursor: null,
    ...overrides,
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
