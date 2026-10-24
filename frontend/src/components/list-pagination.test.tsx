import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { ListPagination } from "./list-pagination";

/**
 * `ListPagination` 的边界与文案（上提 `Pagination` 时钉死的那几条语义）。
 *
 * ## 为什么这几条要单独测
 *
 * 上提之前，13 处各自实现，**边界判据已经分叉**（见组件注释里的表）：
 * - 上一页一半用 `Math.max(1, page - 1)`、一半直接 `page - 1`；
 * - 下一页有三种来源，其中一种在数据未加载时**恒为 disabled**。
 *
 * 这些差异**没有测试覆盖**（实测这 13 处所属的文件里，无一个 `.test.tsx`；
 * e2e 脚本里也没有「上一页」字样）。因此本文件的目的不只是「测这个组件」，
 * 而是**把三条边界语义写下来**，让接线时「行为一字不变」有判据可依。
 *
 * ## ⚠️ 与老实现的**有意差异**（接线时要知道）
 *
 * `loading=true` 时两个按钮都禁用 —— 老实现里只有少数几处这么做。
 * 这不是行为回归，而是把「加载中」与「没有下一页」**分开表达**（注释里的第 3 条）。
 */
describe("ListPagination", () => {
  const base = { page: 2, pageSize: 20, total: 100, onChange: () => {} };

  it("文案：共 N <单位> · 第 P 页", () => {
    render(<ListPagination {...base} />);
    expect(screen.getByText("共 100 条 · 第 2 页")).toBeTruthy();
  });

  it("文案：showTotalPages 时附加总页数（第 P / T 页）", () => {
    render(<ListPagination {...base} showTotalPages />);
    // 100 / 20 = 5
    expect(screen.getByText("共 100 条 · 第 2 / 5 页")).toBeTruthy();
  });

  it("文案：总页数向上取整（不截断）", () => {
    render(<ListPagination {...base} total={101} showTotalPages />);
    // 101 / 20 = 5.05 → 6
    expect(screen.getByText("共 101 条 · 第 2 / 6 页")).toBeTruthy();
  });

  it("单位可改（服务器列表用「台」）", () => {
    render(<ListPagination {...base} unit="台" />);
    expect(screen.getByText("共 100 台 · 第 2 页")).toBeTruthy();
  });

  it("showPage=false：只显示「共 N <单位>」（服务器列表的老句式）", () => {
    render(<ListPagination {...base} unit="台" showPage={false} />);
    expect(screen.getByText("共 100 台")).toBeTruthy();
  });

  it("第一页：上一页禁用、下一页可点", () => {
    render(<ListPagination {...base} page={1} />);
    expect(screen.getByRole("button", { name: "上一页" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "下一页" })).toBeEnabled();
  });

  it("最后一页：下一页禁用（判据是「本页末尾已覆盖 total」）", () => {
    // 第 5 页 × 20 = 100 = total ⇒ 到底
    render(<ListPagination {...base} page={5} />);
    expect(screen.getByRole("button", { name: "下一页" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "上一页" })).toBeEnabled();
  });

  it("⚠️ total 恰好整除时不会多给一页（page*pageSize >= total 的边界）", () => {
    render(<ListPagination {...base} page={5} pageSize={20} total={100} />);
    expect(screen.getByRole("button", { name: "下一页" })).toBeDisabled();
  });

  it("total=0：两个按钮都禁用（空列表不该能翻）", () => {
    render(<ListPagination {...base} page={1} total={0} />);
    expect(screen.getByRole("button", { name: "上一页" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "下一页" })).toBeDisabled();
  });

  it("loading：两个按钮都禁用（与「没有下一页」分开表达）", () => {
    render(<ListPagination {...base} page={1} loading />);
    expect(screen.getByRole("button", { name: "上一页" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "下一页" })).toBeDisabled();
  });

  it("点下一页回调目标页（+1）", () => {
    const onChange = vi.fn();
    render(<ListPagination {...base} onChange={onChange} />);
    fireEvent.click(screen.getByRole("button", { name: "下一页" }));
    expect(onChange).toHaveBeenCalledWith(3);
  });

  it("点上一页回调目标页（-1）", () => {
    const onChange = vi.fn();
    render(<ListPagination {...base} onChange={onChange} />);
    fireEvent.click(screen.getByRole("button", { name: "上一页" }));
    expect(onChange).toHaveBeenCalledWith(1);
  });
});
