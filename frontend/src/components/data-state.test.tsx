import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { DataState } from "@/components/data-state";
import { ApiError } from "@/lib/api-client";

/**
 * DataState 是实施文档 §52「每个数据视图必须有 loading/error/empty/success 四态」
 * 的可执行表达。这里逐个分支验证，不测样式类名。
 */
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

  it("error 为 ApiError 时展示 message、错误码、追踪号与重试按钮", () => {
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
    expect(screen.getByText("租户不存在")).toBeInTheDocument();
    expect(screen.getByText(/TENANT_NOT_FOUND/)).toBeInTheDocument();
    expect(screen.getByText(/trace-9/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "重试" })).toBeInTheDocument();
  });

  it("error 为普通对象时使用兜底文案且不显示重试按钮", () => {
    render(
      <DataState loading={false} error={{ oops: true }} empty={false} emptyText="空">
        <div>真实内容</div>
      </DataState>,
    );
    expect(screen.getByText("请求未能完成，请稍后重试。")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "重试" })).toBeNull();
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
  });
});
