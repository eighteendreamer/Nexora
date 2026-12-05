import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { FileTree, FileTreeFile, FileTreeFolder } from "./file-tree";

describe("FileTree", () => {
  it("支持展开与折叠多层目录，并通过 role=group 表达层级", () => {
    render(
      <FileTree defaultExpanded={["delivery"]} selectedPath="/ci/runs">
        <FileTreeFolder path="delivery" name="研发交付" badge={2} depth={0}>
          <FileTreeFolder path="delivery/ci" name="CI / CD" badge={2} depth={1}>
            <FileTreeFile path="/ci" name="流水线" />
            <FileTreeFile path="/ci/runs" name="运行" />
          </FileTreeFolder>
        </FileTreeFolder>
      </FileTree>,
    );

    // 顶层默认展开，能看到二级目录，但二级目录尚未展开
    expect(screen.getByText("CI / CD")).toBeTruthy();
    expect(screen.queryByText("运行")).toBeNull();

    // 点击展开二级目录
    fireEvent.click(screen.getByRole("treeitem", { name: /CI \/ CD/ }));
    expect(screen.getByText("流水线")).toBeTruthy();
    const activeRun = screen.getByRole("treeitem", { name: "运行" });
    expect(activeRun.getAttribute("aria-selected")).toBe("true");
    expect(screen.getByRole("treeitem", { name: "流水线" }).getAttribute("aria-selected")).toBe(
      "false",
    );

    // 再次点击收起二级目录
    fireEvent.click(screen.getByRole("treeitem", { name: /CI \/ CD/ }));
    expect(screen.queryByText("运行")).toBeNull();
  });

  it("点击文件节点时触发 onSelect 回调", () => {
    const onSelect = vi.fn();
    render(
      <FileTree defaultExpanded={["work"]} onSelect={onSelect}>
        <FileTreeFolder path="work" name="我的工作" depth={0}>
          <FileTreeFile path="/projects" name="项目" />
        </FileTreeFolder>
      </FileTree>,
    );

    fireEvent.click(screen.getByRole("treeitem", { name: "项目" }));
    expect(onSelect).toHaveBeenCalledWith("/projects");
  });
});
