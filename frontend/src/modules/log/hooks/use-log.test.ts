/**
 * `use-log` 的**失效范围**回归（用例 787）。
 *
 * ## ⚠️ 为什么这组必须单独测
 *
 * 「立即采集后游标摘要要变」这件事在页面上**看不出来**：页面拿到的
 * `useCollectLogSource` 是 hook 的返回值，而「采集完要重取列表」写在
 * `onSuccess` 里。页面级测试只能看到信息条，看不到失效 —— 这条链路断了的表现是
 * 「刚采成功的源仍显示连续失败 3 次」，**不报错**。
 *
 * 这里把 `useMutation` / `useQuery` 换成捕获参数的桩，直接检查：
 * 1. 每个 mutation 只失效**它影响的那一组** key（一次「立即采集」不该把规则列表也重拉）；
 * 2. 采集失效的是 `sources` 前缀（页面用 `(serverId, page, pageSize)` 的具体 key，只有前缀能覆盖）。
 */
import { beforeEach, describe, expect, it, vi } from "vitest";

import { logKeys } from "../lib/log-keys";

const mocks = vi.hoisted(() => ({
  invalidateQueries: vi.fn(),
  /** 最近一次 `useMutation` 收到的配置。 */
  mutation: { current: undefined as unknown },
  /** 最近一次 `useQuery` 收到的配置。 */
  query: { current: undefined as unknown },
}));

vi.mock("@tanstack/react-query", () => ({
  useQueryClient: () => ({ invalidateQueries: mocks.invalidateQueries }),
  useMutation: (options: unknown) => {
    mocks.mutation.current = options;
    return { mutate: vi.fn(), mutateAsync: vi.fn() };
  },
  useQuery: (options: unknown) => {
    mocks.query.current = options;
    return { data: undefined, isLoading: false, isError: false, error: null };
  },
}));

vi.mock("../api", () => ({
  logApi: {
    limits: vi.fn(),
    sources: vi.fn(),
    rules: vi.fn(),
    search: vi.fn(),
    createSource: vi.fn(),
    updateSource: vi.fn(),
    collect: vi.fn(),
    createRule: vi.fn(),
    updateRule: vi.fn(),
  },
}));

import {
  useCollectLogSource,
  useCreateLogRule,
  useCreateLogSource,
  useLogLimits,
  useLogSearch,
  useUpdateLogRule,
  useUpdateLogSource,
} from "./use-log";

/** 触发最近一次 mutation 的 `onSuccess`。 */
function succeed(): void {
  (mocks.mutation.current as { onSuccess: () => void }).onSuccess();
}

describe("use-log 的失效范围", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.mutation.current = undefined;
    mocks.query.current = undefined;
  });

  it("立即采集成功后失效源列表 —— 否则刚采成功的源仍显示「连续失败 3 次」", () => {
    useCollectLogSource();
    succeed();

    expect(mocks.invalidateQueries).toHaveBeenCalledTimes(1);
    expect(mocks.invalidateQueries).toHaveBeenCalledWith({
      queryKey: [...logKeys.all, "sources"],
    });
  });

  it("源的增改只失效源列表，规则的增改只失效规则列表", () => {
    useCreateLogSource();
    succeed();
    expect(mocks.invalidateQueries).toHaveBeenLastCalledWith({
      queryKey: [...logKeys.all, "sources"],
    });

    useUpdateLogSource();
    succeed();
    expect(mocks.invalidateQueries).toHaveBeenLastCalledWith({
      queryKey: [...logKeys.all, "sources"],
    });

    useCreateLogRule();
    succeed();
    expect(mocks.invalidateQueries).toHaveBeenLastCalledWith({
      queryKey: [...logKeys.all, "rules"],
    });

    useUpdateLogRule();
    succeed();
    expect(mocks.invalidateQueries).toHaveBeenLastCalledWith({
      queryKey: [...logKeys.all, "rules"],
    });

    // 四次各一次，没有一次是「失效整个模块」（`[...logKeys.all]`）
    expect(mocks.invalidateQueries).toHaveBeenCalledTimes(4);
    expect(mocks.invalidateQueries).not.toHaveBeenCalledWith({ queryKey: [...logKeys.all] });
  });

  it("上限久缓存、检索结果不自动重取（翻页与跟随由页面显式驱动）", () => {
    useLogLimits();
    expect((mocks.query.current as { staleTime: number }).staleTime).toBe(30 * 60_000);

    useLogSearch(null, true);
    const search = mocks.query.current as {
      staleTime: number;
      retry: boolean;
      refetchOnWindowFocus: boolean;
      enabled: boolean;
    };
    expect(search.staleTime).toBe(Number.POSITIVE_INFINITY);
    expect(search.retry).toBe(false);
    expect(search.refetchOnWindowFocus).toBe(false);
    // ⚠️ 参数为 null（还没点检索）时不发请求
    expect(search.enabled).toBe(false);
  });
});
