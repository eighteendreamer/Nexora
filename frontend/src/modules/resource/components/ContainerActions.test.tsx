import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { describe, expect, it } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";

import { RESOURCE_PERMISSIONS } from "../permissions";
import type { DiscoveredContainer, ResourceContainerRef } from "../types";
import { ContainerActions } from "./ContainerActions";

/**
 * 容器操作按钮组（`09-test-plan.md` 用例 223–228）。
 *
 * ## ⚠️⚠️ 本组守的是「**权限决定看不看得见，属性决定能不能点**」（`07-ui-pages` §3.1）
 *
 * | 判据 | 决定 | 不足时 |
 * |---|---|---|
 * | **权限点**（`resource:container:rebuild` 等） | 按钮**是否存在** | **不渲染** |
 * | **资源属性**（`composeProject != null`） | 按钮**是否可点** | **渲染但禁用** |
 *
 * ⚠️ 这两件事**不能混**：
 * 把「非 Compose 容器不能重建」做成一个权限判断，会让**有权限的人看不出为什么不能点**
 * （他会以为「平台坏了」）。因此重建按钮对非 Compose 容器**照常显示但禁用**，
 * 并用 `title` 说明原因。
 *
 * ## ⚠️ 终端是**跳转**，不是组件
 *
 * `docker exec` 会**绕过 M10 的命令审计**（`00-scope` §五 第 9 条）——
 * 审计只记「在宿主机上执行了 `docker exec …`」，容器里做了什么**完全没有记录**。
 * 因此这里只有一个跳到 M10 终端页的按钮。
 */
describe("ContainerActions", () => {
  const ALL_CONTAINER_PERMISSIONS = [
    RESOURCE_PERMISSIONS.CONTAINER_START,
    RESOURCE_PERMISSIONS.CONTAINER_STOP,
    RESOURCE_PERMISSIONS.CONTAINER_RESTART,
    RESOURCE_PERMISSIONS.CONTAINER_REMOVE,
    RESOURCE_PERMISSIONS.CONTAINER_REBUILD,
    RESOURCE_PERMISSIONS.CONTAINER_LOGS,
    RESOURCE_PERMISSIONS.CONTAINER_INSPECT,
  ];

  /**
   * 渲染按钮组（需要 Router + QueryClient + 权限上下文）。
   *
   * @param container   容器
   * @param permissions 权限点
   * @returns render 结果
   */
  const renderActions = (
    container: ResourceContainerRef,
    permissions: readonly string[] = ALL_CONTAINER_PERMISSIONS,
  ) =>
    render(
      <MemoryRouter initialEntries={["/resources"]}>
        <QueryClientProvider
          client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
        >
          <PermissionProvider permissions={permissions}>
            <Routes>
              <Route path="/resources" element={<ContainerActions container={container} />} />
              {/* 终端跳转的落点（M10 的页面） */}
              <Route path="/servers/:serverId/terminal" element={<div>宿主机终端页</div>} />
            </Routes>
          </PermissionProvider>
        </QueryClientProvider>
      </MemoryRouter>,
    );

  it("有全部权限 + Compose 容器 → 七个按钮都在，且「重建」**可用**", () => {
    renderActions(containerRef("dify"));

    for (const name of ["启动", "停止", "重启", "重建", "日志", "详情", "删除", "终端"]) {
      expect(screen.getByRole("button", { name }), `按钮 ${name} 应存在`).toBeDefined();
    }
    expect(screen.getByRole("button", { name: "重建" })).toBeEnabled();
  });

  it("⚠️⚠️ 非 Compose 容器 → 「重建」**存在但禁用**（不是隐藏），且 title 说明原因", () => {
    renderActions(containerRef(null));

    const rebuild = screen.getByRole("button", { name: "重建" });

    expect(rebuild).toBeDefined();
    expect(rebuild).toBeDisabled();
    // ⚠️ 有权限的人要能看出「为什么不能点」—— 否则他会以为平台坏了
    expect(rebuild.getAttribute("title")).toContain("只有 Compose 管理的容器才能重建");
    // 其余按钮不受影响
    expect(screen.getByRole("button", { name: "停止" })).toBeEnabled();
  });

  it("⚠️ 无某权限 → 对应按钮**不渲染**（其余照常）", () => {
    renderActions(containerRef("dify"), [
      RESOURCE_PERMISSIONS.CONTAINER_START,
      RESOURCE_PERMISSIONS.CONTAINER_LOGS,
    ]);

    expect(screen.getByRole("button", { name: "启动" })).toBeDefined();
    expect(screen.getByRole("button", { name: "日志" })).toBeDefined();

    // 没给的权限 → 一个都不渲染
    expect(screen.queryByRole("button", { name: "停止" })).toBeNull();
    expect(screen.queryByRole("button", { name: "重启" })).toBeNull();
    expect(screen.queryByRole("button", { name: "重建" })).toBeNull();
    expect(screen.queryByRole("button", { name: "删除" })).toBeNull();
    expect(screen.queryByRole("button", { name: "详情" })).toBeNull();
  });

  it("⚠️⚠️ 日志与详情是**独立权限点** —— 只给「能看容器列表」不该能看日志", () => {
    // 日志可能含密码/token，inspect 的 Config.Env 经常有密码 ——
    // 因此它们与「能看容器列表」可以分开授权
    renderActions(containerRef("dify"), [RESOURCE_PERMISSIONS.VIEW]);

    expect(screen.queryByRole("button", { name: "日志" })).toBeNull();
    expect(screen.queryByRole("button", { name: "详情" })).toBeNull();
  });

  it("⚠️ 终端按钮**跳转到 M10 的宿主机终端页**（不是 docker exec）", () => {
    renderActions(containerRef("dify"));

    fireEvent.click(screen.getByRole("button", { name: "终端" }));

    expect(screen.getByText("宿主机终端页")).toBeDefined();
  });

  it("⚠️ 删除需要二次确认：点「删除」先弹确认框，**不直接执行**", () => {
    renderActions(containerRef("dify"));

    fireEvent.click(screen.getByRole("button", { name: "删除" }));

    // 确认框出现，且说明「不可逆」
    expect(screen.getByText("删除容器")).toBeDefined();
    expect(screen.getByText(/不可逆/)).toBeDefined();
    // 而「启动」这类不需要确认的动作不会弹框
    expect(screen.queryByText("重建容器")).toBeNull();
  });

  it("⚠️ 重建同样需要二次确认（它会**销毁并新建**，期间服务短暂中断）", () => {
    renderActions(containerRef("dify"));

    fireEvent.click(screen.getByRole("button", { name: "重建" }));

    expect(screen.getByText("重建容器")).toBeDefined();
    expect(screen.getByText(/销毁并新建/)).toBeDefined();
  });

  /**
   * 造一个容器引用。
   *
   * @param composeProject Compose 项目名（{@code null} = 非 Compose 容器）
   * @returns 容器引用
   */
  function containerRef(composeProject: string | null): ResourceContainerRef {
    const container: DiscoveredContainer = {
      containerId: "a".repeat(64),
      name: "dify-api-1",
      imageRef: "langgenius/dify-api:0.15.3",
      state: "RUNNING",
      statusText: "Up 2 days",
      composeProject,
      composeService: composeProject === null ? null : "api",
      composeWorkingDir: composeProject === null ? null : "/opt/dify",
      publishedPorts: [],
    };
    return { rowId: 101, serverId: 12, container };
  }
});
