import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { groupEffectivePermissions } from "../lib/permission-format";
import type { Permission } from "../types";
import { EffectivePermissionViewer } from "./EffectivePermissionViewer";

const SAMPLE_CODES = [
  "server:view",
  "server:terminal",
  "server:credential:view",
  "server:credential:rotate",
  "iam:user:view",
  "iam:role:manage",
  "testcase:view",
];

const SAMPLE_CATALOG: Permission[] = [
  {
    code: "server:view",
    resource: "server",
    action: "view",
    description: "查看服务器",
    highRisk: false,
  },
  {
    code: "server:terminal",
    resource: "server",
    action: "terminal",
    description: "打开交互式 SSH 终端",
    highRisk: true,
  },
  {
    code: "server:credential:view",
    resource: "server:credential",
    action: "view",
    description: "查看服务器凭据",
    highRisk: false,
  },
  {
    code: "server:credential:rotate",
    resource: "server:credential",
    action: "rotate",
    description: "轮换服务器凭据",
    highRisk: true,
  },
  {
    code: "iam:user:view",
    resource: "iam:user",
    action: "view",
    description: "查看用户",
    highRisk: false,
  },
  {
    code: "iam:role:manage",
    resource: "iam:role",
    action: "manage",
    description: "管理角色",
    highRisk: true,
  },
];

describe("EffectivePermissionViewer", () => {
  it("groupEffectivePermissions 按模块与子资源正确分层，基础权限排在最前", () => {
    const groups = groupEffectivePermissions(SAMPLE_CODES, SAMPLE_CATALOG);
    expect(groups.map((g) => g.moduleKey)).toEqual(["iam", "server", "testcase"]);

    const server = groups.find((g) => g.moduleKey === "server")!;
    expect(server.moduleLabel).toBe("服务器");
    expect(server.totalCount).toBe(4);
    expect(server.highRiskCount).toBe(2);
    expect(server.subGroups.map((s) => s.rawKey)).toEqual([null, "credential"]);
    expect(server.subGroups[0].items.map((i) => i.code)).toEqual([
      "server:terminal",
      "server:view",
    ]);
    expect(server.subGroups[1].label).toBe("凭据");
  });

  it("支持按左侧模块切换、关键字检索和高危筛选", () => {
    render(<EffectivePermissionViewer permissions={SAMPLE_CODES} catalog={SAMPLE_CATALOG} />);

    // 汇总信息与中文说明展示
    expect(screen.getByText("共 7 项 · 3 个模块")).toBeTruthy();
    expect(screen.getByText("打开交互式 SSH 终端")).toBeTruthy();

    // 切换到「服务器」模块后仅显示服务器权限
    fireEvent.click(screen.getByRole("tab", { name: /服务器/ }));
    expect(screen.getByText("server:terminal")).toBeTruthy();
    expect(screen.queryByText("iam:role:manage")).toBeNull();

    // 开启「仅看高危」过滤
    fireEvent.click(screen.getByRole("button", { name: /仅看高危/ }));
    expect(screen.getByText("server:terminal")).toBeTruthy();
    expect(screen.queryByText("server:view")).toBeNull();

    // 关闭高危筛选并用中文说明检索其他模块（自动回退展示命中结果）
    fireEvent.click(screen.getByRole("button", { name: /仅看高危/ }));
    fireEvent.change(screen.getByLabelText("搜索生效权限点"), { target: { value: "管理角色" } });
    expect(screen.getByText("iam:role:manage")).toBeTruthy();
    expect(screen.queryByText("server:terminal")).toBeNull();
  });

  it("无后端权限目录时仍能按模块结构化展示，不渲染高危筛选按钮", () => {
    render(<EffectivePermissionViewer permissions={["project:view", "project:create"]} />);

    expect(screen.getByText("共 2 项 · 1 个模块")).toBeTruthy();
    expect(screen.getByText("project:view")).toBeTruthy();
    expect(screen.queryByRole("button", { name: /仅看高危/ })).toBeNull();
  });
});
