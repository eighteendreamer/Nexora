import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { DataState } from "@/components/data-state";
import { ApiError } from "@/lib/api-client";

/**
 * DataState 是实施文档 §52「每个数据视图必须有 loading/error/empty/success 四态」
 * 的可执行表达。这里逐个分支验证，不测样式类名。
 *
 * 错误分支的判据（2026-12-17 口径）：**提示只走 toast，页面上不内联错误块**，
 * 且提示必须常驻、带「重试」与 traceId —— 内联块被移除后这三样是用户唯一的抓手。
 */
const toastSpies = vi.hoisted(() => ({ error: vi.fn(), dismiss: vi.fn() }));
vi.mock("sonner", () => ({ toast: toastSpies }));

beforeEach(() => {
  toastSpies.error.mockReset();
  toastSpies.dismiss.mockReset();
  toastSpies.error.mockReturnValue("toast-1");
});

describe("DataState 四态", () => {
  it("loading 时渲染 skeletonRows 个骨架且不渲染内容", () => {
    const { container } = render(
      <DataState loading error={null} empty={false} emptyText="空" skeletonRows={3}>
        <div>真实内容</div>
      </DataState>,
    );
    expect(container.querySelectorAll('[data-slot="skeleton"]')).toHaveLength(3);
    expect(screen.queryByText("真实内容")).toBeNull();
  });

  it("error 为 ApiError 时用常驻 toast 给出 message、错误码、追踪号与重试操作", () => {
    const onRetry = vi.fn();
    render(
      <DataState
        loading={false}
        error={new ApiError("TENANT_NOT_FOUND", "租户不存在", "trace-9", 404)}
        empty={false}
        emptyText="空"
        onRetry={onRetry}
      >
        <div>真实内容</div>
      </DataState>,
    );

    expect(toastSpies.error).toHaveBeenCalledWith("租户不存在", {
      id: "data-state:TENANT_NOT_FOUND",
      duration: Infinity,
      description: "错误码 TENANT_NOT_FOUND · 追踪号 trace-9",
      action: { label: "重试", onClick: expect.any(Function) },
    });

    // 页面上不再留内联错误块，也不渲染「没有数据」这种假空态
    expect(screen.queryByText("租户不存在")).toBeNull();
    expect(screen.queryByText("空")).toBeNull();
    expect(screen.queryByText("真实内容")).toBeNull();
  });

  it("error 为普通对象时使用兜底文案且不带重试操作", () => {
    render(
      <DataState loading={false} error={{ oops: true }} empty={false} emptyText="空">
        <div>真实内容</div>
      </DataState>,
    );
    expect(toastSpies.error).toHaveBeenCalledWith("请求未能完成，请稍后重试。", {
      id: "data-state:UNKNOWN",
      duration: Infinity,
      description: undefined,
      action: undefined,
    });
  });

  it("错误消失后撤销常驻提示（重试成功不应留下过期的「加载失败」）", () => {
    const { rerender } = render(
      <DataState loading={false} error={{ oops: true }} empty={false} emptyText="空">
        <div>真实内容</div>
      </DataState>,
    );
    expect(toastSpies.dismiss).not.toHaveBeenCalled();

    rerender(
      <DataState loading={false} error={null} empty={false} emptyText="空">
        <div>真实内容</div>
      </DataState>,
    );
    expect(toastSpies.dismiss).toHaveBeenCalledWith("toast-1");
    expect(screen.getByText("真实内容")).toBeInTheDocument();
  });

  it("empty 时展示 emptyText 与 emptyAction，且不渲染内容", () => {
    render(
      <DataState
        loading={false}
        error={null}
        empty
        emptyText="暂无租户"
        emptyAction={<button>新建</button>}
      >
        <div>真实内容</div>
      </DataState>,
    );
    expect(screen.getByText("暂无租户")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "新建" })).toBeInTheDocument();
    expect(screen.queryByText("真实内容")).toBeNull();
  });

  it("成功态渲染 children", () => {
    render(
      <DataState loading={false} error={null} empty={false} emptyText="空">
        <div>真实内容</div>
      </DataState>,
    );
    expect(screen.getByText("真实内容")).toBeInTheDocument();
    expect(toastSpies.error).not.toHaveBeenCalled();
  });
});
