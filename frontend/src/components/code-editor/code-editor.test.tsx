import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { CodeEditor } from "@/components/code-editor/code-editor";

/**
 * `CodeEditor` 是「代码编辑器」这一形状的**唯一之家**（`ROADMAP` TD-15）。
 *
 * 这里只测**行为与契约**（行号数量、受控值、`spellCheck`、只读、最小高度、滚动同步），
 * 不测样式类名 —— 类名是「形状」，由 `code-editor-single-home.test.ts` 从源码层面钉住。
 */
describe("CodeEditor（TD-15 共享层）", () => {
  it("行号栏的行数等于文本行数（含空行与末尾换行）", () => {
    const { container, rerender } = render(<CodeEditor value={"a\nb\nc"} onChange={() => {}} />);
    const gutter = container.querySelector("[aria-hidden]") as HTMLElement;
    expect(gutter.textContent).toBe("123");

    // ⚠️ 末尾换行会产生一个空行 —— 行号必须跟着长（否则最后一行没有行号）
    rerender(<CodeEditor value={"a\nb\nc\n"} onChange={() => {}} />);
    expect(gutter.textContent).toBe("1234");
  });

  it("受控值：输入触发 onChange，值本身不由组件持有", () => {
    const onChange = vi.fn();
    render(<CodeEditor value="x" onChange={onChange} />);
    const textarea = screen.getByRole("textbox") as HTMLTextAreaElement;

    fireEvent.change(textarea, { target: { value: "xy" } });
    expect(onChange).toHaveBeenCalledWith("xy");
    // 受控 —— 没有外部更新时仍是原值（不是「自己变了」）
    expect(textarea.value).toBe("x");
  });

  it("⚠️ spellCheck 恒为 false（代码不是自然语言）", () => {
    render(<CodeEditor value="" onChange={() => {}} />);
    expect(screen.getByRole("textbox")).toHaveAttribute("spellcheck", "false");
  });

  it("disabled 时 textarea 只读档（内容仍可见 —— 「禁用 + 说明」的落点）", () => {
    render(<CodeEditor value="stages: []" onChange={() => {}} disabled />);
    const textarea = screen.getByRole("textbox") as HTMLTextAreaElement;
    expect(textarea).toBeDisabled();
    expect(textarea.value).toBe("stages: []");
  });

  it("最小高度按调用方传入（M17 = 160、M14 = 480）", () => {
    render(<CodeEditor value="" onChange={() => {}} minHeight={480} />);
    expect(screen.getByRole("textbox")).toHaveStyle({ minHeight: "480px" });
  });

  it("⚠️ 行号栏随 textarea 滚动同步（上提时修掉的既有缺陷）", () => {
    const { container } = render(<CodeEditor value={"a\nb\nc\nd"} onChange={() => {}} />);
    const textarea = screen.getByRole("textbox") as HTMLTextAreaElement;
    const gutterContent = container.querySelector("[aria-hidden] > div") as HTMLElement;

    // 初始：不平移
    expect(gutterContent.style.transform).toBe("translateY(0px)");

    // jsdom 不会因为 fireEvent.scroll 自动更新 scrollTop —— 显式设置后再触发
    Object.defineProperty(textarea, "scrollTop", { value: 40, configurable: true });
    fireEvent.scroll(textarea);

    expect(gutterContent.style.transform).toBe("translateY(-40px)");
  });

  it("无障碍标签透传（无可见 label 时供屏幕阅读器使用）", () => {
    render(<CodeEditor value="" onChange={() => {}} ariaLabel="流水线定义（YAML）" />);
    expect(screen.getByLabelText("流水线定义（YAML）")).toBeInTheDocument();
  });
});
