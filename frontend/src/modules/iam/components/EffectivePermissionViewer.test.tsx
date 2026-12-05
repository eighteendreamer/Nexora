import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { buildPermissionTree, groupEffectivePermissions } from "../lib/permission-format";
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

describe("EffectivePermissionViewer（权限树）", () => {
  it("buildPermissionTree 按业务域 → 模块 → 子资源（≥2项）→ 权限点构建四级树", () => {
    const groups = groupEffectivePermissions(SAMPLE_CODES, SAMPLE_CATALOG);
    expect(groups.map((g) => g.moduleKey)).toEqual(["iam", "server", "testcase"]);

    const tree = buildPermissionTree(SAMPLE_CODES, SAMPLE_CATALOG);
    expect(tree.map((d) => d.id)).toEqual(["domain:work", "domain:ops", "domain:platform"]);

    const opsDomain = tree.find((d) => d.id === "domain:ops")!;
    const serverNode = opsDomain.children[0];
    expect(serverNode.type).toBe("folder");
    if (serverNode.type === "folder") {
      expect(serverNode.label).toBe("服务器");
      expect(serverNode.totalCount).toBe(4);
      expect(serverNode.highRiskCount).toBe(2);
      // 2 个基础权限直接为叶子，credential 有 2 项折叠为三级子目录
      expect(serverNode.children.map((c) => c.type)).toEqual([
        "permission",
        "permission",
        "folder",
      ]);
    }

    // iam 下 user 与 role 各只有 1 项，不包单节点冗余目录，直接作为叶子
    const platformDomain = tree.find((d) => d.id === "domain:platform")!;
    const iamNode = platformDomain.children[0];
    expect(iamNode.type).toBe("folder");
    if (iamNode.type === "folder") {
      expect(iamNode.children.every((c) => c.type === "permission")).toBe(true);
    }
  });

  it("直属权限统一排在子目录之前，且折叠态子节点箭头不随父目录展开误旋转", () => {
    const codes = [
      "project:archive",
      "project:member:view",
      "project:member:manage",
      "project:milestone:manage",
      "project:view-config:manage",
    ];
    const tree = buildPermissionTree(codes);
    const projectNode = tree[0].children[0];
    expect(projectNode.type).toBe("folder");
    if (projectNode.type === "folder") {
      // 所有直属权限在最前，子目录「成员」在最后
      expect(projectNode.children.map((c) => c.type)).toEqual([
        "permission",
        "permission",
        "permission",
        "folder",
      ]);
    }

    render(<EffectivePermissionViewer permissions={codes} />);
    // 顶层「我的工作」默认展开，其下「项目」默认收起：验证「项目」的箭头不含 rotate-90
    const projectTrigger = screen.getByRole("treeitem", { name: /项目/ });
    expect(projectTrigger.getAttribute("aria-expanded")).toBe("false");
    const chevron = projectTrigger.querySelector("svg");
    expect(chevron?.getAttribute("class") ?? "").not.toContain("rotate-90");
  });

  it("支持折叠展开、全部展开/收起、关键词自动展开和高危筛选", () => {
    render(<EffectivePermissionViewer permissions={SAMPLE_CODES} catalog={SAMPLE_CATALOG} />);

    // 汇总信息与顶层业务域展示（默认仅展开第一个业务域「我的工作」）
    expect(screen.getByText("共 7 项 · 3 个模块")).toBeTruthy();
    expect(screen.getByText("我的工作")).toBeTruthy();
    expect(screen.getByText("运维观测")).toBeTruthy();
    expect(screen.queryByText("server:terminal")).toBeNull();

    // 点击「全部展开」后各级权限与说明全部可见
    fireEvent.click(screen.getByRole("button", { name: /全部展开/ }));
    expect(screen.getByText("server:terminal")).toBeTruthy();
    expect(screen.getByText("打开交互式 SSH 终端")).toBeTruthy();
    expect(screen.getByText("server:credential:rotate")).toBeTruthy();

    // 点击「全部收起」收起全部树节点
    fireEvent.click(screen.getByRole("button", { name: /全部收起/ }));
    expect(screen.queryByText("server:terminal")).toBeNull();

    // 开启「仅看高危」自动展开命中分支且过滤掉非高危项
    fireEvent.click(screen.getByRole("button", { name: /仅看高危/ }));
    expect(screen.getByText("server:terminal")).toBeTruthy();
    expect(screen.getByText("iam:role:manage")).toBeTruthy();
    expect(screen.queryByText("server:view")).toBeNull();

    // 关闭高危筛选并用中文说明搜索，自动展开对应分支
    fireEvent.click(screen.getByRole("button", { name: /仅看高危/ }));
    fireEvent.change(screen.getByLabelText("搜索生效权限点"), { target: { value: "管理角色" } });
    expect(screen.getByText("iam:role:manage")).toBeTruthy();
    expect(screen.queryByText("server:terminal")).toBeNull();
  });

  it("无后端权限目录时仍能展示权限树，不渲染高危筛选按钮", () => {
    render(<EffectivePermissionViewer permissions={["project:view", "project:create"]} />);

    expect(screen.getByText("共 2 项 · 1 个模块")).toBeTruthy();
    expect(screen.queryByRole("button", { name: /仅看高危/ })).toBeNull();

    // 默认展开「我的工作」，点开「项目」即可看到权限叶子
    fireEvent.click(screen.getByRole("treeitem", { name: /项目/ }));
    expect(screen.getByText("project:view")).toBeTruthy();
  });
});
