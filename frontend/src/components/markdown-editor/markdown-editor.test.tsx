import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { MarkdownEditor } from "./markdown-editor";

describe("MarkdownEditor", () => {
  it("支持编辑、快捷插入与安全预览渲染", () => {
    const onChange = vi.fn();
    const { rerender } = render(
      <MarkdownEditor
        id="md-test"
        value={"## 验收目标\n- [x] 已完成\n- [ ] 待验证\n\n普通段落与 **粗体** 和 `code`"}
        onChange={onChange}
      />,
    );

    fireEvent.click(screen.getByRole("tab", { name: "预览" }));
    expect(screen.getByText("验收目标")).toBeInTheDocument();
    expect(screen.getByText("已完成")).toBeInTheDocument();
    expect(screen.getByText("粗体").tagName).toBe("STRONG");
    expect(screen.getByText("code").tagName).toBe("CODE");

    fireEvent.click(screen.getByRole("tab", { name: "编辑" }));
    fireEvent.click(screen.getByRole("button", { name: "清单" }));
    expect(onChange).toHaveBeenCalled();

    rerender(<MarkdownEditor id="md-test" value="" onChange={onChange} />);
    fireEvent.click(screen.getByRole("tab", { name: "预览" }));
    expect(screen.getByText("暂无内容可预览")).toBeInTheDocument();
  });
});
