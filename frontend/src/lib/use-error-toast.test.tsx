import { renderHook } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { useErrorToast, useQueryErrorToast } from "@/lib/use-error-toast";

/**
 * 提示通道的公共语义（2026-12-17 口径：面向用户的提示一律走 toast）。
 *
 * 守三件事，它们都是「把内联红块换成 toast」之后**不能丢**的能力：
 *
 * 1. 查询失败要**常驻**（`duration: Infinity`）：页面上的红条没了，提示再自动消失，
 *    用户就只剩一个空白页面和「刚才好像闪了一下」；
 * 2. 同一条错误重复渲染**不叠加**（稳定 `id` + effect 依赖错误对象身份）：一页上多个
 *    查询同时失败时，同文案的提示只有一条；
 * 3. 错误消失（重试成功 / 弹窗重置）要**撤销**提示：否则「加载失败」会挂在已经正常的页面上。
 */
const toastSpies = vi.hoisted(() => ({ error: vi.fn(), dismiss: vi.fn() }));
vi.mock("sonner", () => ({ toast: toastSpies }));

const describeError = (error: unknown) => (error instanceof Error ? error.message : "未知错误");

beforeEach(() => {
  toastSpies.error.mockReset();
  toastSpies.dismiss.mockReset();
  toastSpies.error.mockReturnValue("toast-1");
});

describe("useQueryErrorToast", () => {
  it("查询失败时常驻提示，并带稳定 id 方便同文案去重", () => {
    renderHook(() =>
      useQueryErrorToast({ isError: true, error: new Error("BOOM") }, describeError),
    );

    expect(toastSpies.error).toHaveBeenCalledWith("BOOM", {
      id: "query-error:BOOM",
      duration: Infinity,
      description: undefined,
      action: undefined,
    });
  });

  it("同一个错误重复渲染不再弹第二条", () => {
    const failure = new Error("BOOM");
    const { rerender } = renderHook(
      ({ isError }) => useQueryErrorToast({ isError, error: failure }, describeError),
      { initialProps: { isError: true } },
    );
    rerender({ isError: true });

    expect(toastSpies.error).toHaveBeenCalledTimes(1);
  });

  it("错误消失时撤销提示（重试成功不应留下过期的「加载失败」）", () => {
    const { rerender } = renderHook(
      ({ isError }) =>
        useQueryErrorToast({ isError, error: isError ? new Error("BOOM") : null }, describeError),
      { initialProps: { isError: true } },
    );
    expect(toastSpies.dismiss).not.toHaveBeenCalled();

    rerender({ isError: false });
    expect(toastSpies.dismiss).toHaveBeenCalledWith("toast-1");
  });
});

describe("useErrorToast", () => {
  it("写操作的失败提示按默认时长自动消失（不强制常驻）", () => {
    renderHook(() => useErrorToast(new Error("BOOM"), "保存失败"));

    expect(toastSpies.error).toHaveBeenCalledWith("保存失败", {
      id: undefined,
      duration: undefined,
      description: undefined,
      action: undefined,
    });
  });

  it("没有错误文本时不弹提示", () => {
    renderHook(() => useErrorToast(null, undefined));
    expect(toastSpies.error).not.toHaveBeenCalled();
  });
});
