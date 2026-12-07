import { describe, expect, it } from "vitest";

import { resolveNavItems } from "@/app/module-registry";
import {
  applyDynamicMenus,
  buildNavTree,
  FALLBACK_GROUP,
  findNavTrail,
  groupKeyOf,
  groupNavItems,
  NAV_GROUP_RULES,
  type NavTreeNode,
} from "@/app/nav-groups";

/**
 * 侧栏分组的守卫。
 *
 * <h2>⚠️ 为什么这条守卫是必须的</h2>
 *
 * 分组规则按**路径前缀**推导（不改 13 个模块的 `navItems`），代价是
 * **规则与模块解耦后可能漏项**：新模块上线、路径改成 `/<新前缀>/xxx` 时，
 * 那一项会静默落进「其他」组 —— 界面上仍然能点，**没有任何报错**。
 *
 * 所以这条守卫钉两件事：
 * 1. 每个 navItem 必须被某条规则命中（落进「其他」即失败，并列出是哪几项）；
 * 2. 规则之间不得重叠（同一路径命中两条规则 ⇒ 结果取决于数组顺序，是隐式契约）。
 */
describe("侧栏分组规则", () => {
  const navItems = resolveNavItems(undefined);

  it("能取到全部导航项（防止 resolveNavItems 失效导致下面恒真）", () => {
    // ⚠️ 先钉住「扫描范围非空」：若 resolveNavItems 返回 []，下面每条断言都会空转通过
    expect(navItems.length).toBeGreaterThan(50);
  });

  it("每个导航项都能被某条分组规则命中", () => {
    const unmatched = navItems.filter((item) => groupKeyOf(item.to) === null);
    expect(
      unmatched,
      `以下路径没有被任何分组规则覆盖，会落进「${FALLBACK_GROUP}」组：\n` +
        unmatched.map((item) => `  ${item.to}（${item.label}）`).join("\n") +
        "\n请在 src/app/nav-groups.ts 的 GROUP_RULES 里补前缀。",
    ).toEqual([]);
  });

  it("分组结果里不出现兜底组（兜底组非空就说明有漏项）", () => {
    const groups = groupNavItems(navItems);
    const fallback = groups.find((group) => group.key === "other");
    expect(fallback, "有导航项落进了兜底组").toBeUndefined();
  });

  it("分组不丢项：各组项数之和 == 原导航项数", () => {
    const groups = groupNavItems(navItems);
    const total = groups.reduce((sum, group) => sum + group.items.length, 0);
    expect(total).toBe(navItems.length);
  });

  it("规则之间不重叠（同一路径不会命中两条规则）", () => {
    const overlaps: string[] = [];
    for (const item of navItems) {
      const hits = NAV_GROUP_RULES.filter((rule) =>
        rule.prefixes.some((prefix) => item.to === prefix || item.to.startsWith(`${prefix}/`)),
      );
      if (hits.length > 1) {
        overlaps.push(`${item.to} 命中 ${hits.map((rule) => rule.key).join(" / ")}`);
      }
    }
    expect(overlaps, "前缀重叠会让分组结果依赖规则数组顺序").toEqual([]);
  });

  it("前缀按路径段匹配，不是裸 startsWith（/profile 不能被 /projects 吞掉）", () => {
    // ⚠️ 这是规则实现里最容易写错的一处：`"/profile".startsWith("/projects")` 为 false，
    //    但 `"/projects".startsWith("/pro")` 之类的前缀会误伤。用一个真实存在的
    //    反例钉住语义。
    expect(groupKeyOf("/profile")).toBe("work");
    expect(groupKeyOf("/projects")).toBe("work");
    expect(groupKeyOf("/projects/1/board")).toBe("work");
  });
});

function collectFiles(nodes: readonly NavTreeNode[]): string[] {
  const result: string[] = [];
  for (const node of nodes) {
    if (node.type === "file") {
      result.push(node.item.to);
    } else {
      result.push(...collectFiles(node.children));
    }
  }
  return result;
}

describe("侧栏三级导航树（buildNavTree / findNavTrail）", () => {
  const navItems = resolveNavItems(undefined);
  const tree = buildNavTree(navItems);

  it("树形构建不丢项、不重项", () => {
    const flattened = collectFiles(tree);
    expect(flattened.length).toBe(navItems.length);
    expect(new Set(flattened).size).toBe(navItems.length);
  });

  it("研发交付按子模块折叠成二级目录，而非平铺成 18 条同级项", () => {
    const delivery = tree.find((group) => group.key === "delivery");
    expect(delivery).toBeDefined();
    const subFolderKeys = delivery!.children
      .filter((child) => child.type === "folder")
      .map((child) => child.key);
    expect(subFolderKeys).toEqual([
      "delivery/ci",
      "delivery/deploy",
      "delivery/artifacts",
      "delivery/database",
      "delivery/reports",
    ]);
  });

  it("平台管理按最长前缀区分租户管理（叶子）、身份与权限（二级）和系统配置（二级）", () => {
    const platform = tree.find((group) => group.key === "platform");
    expect(platform).toBeDefined();

    // 租户管理只有 1 项，不包多余文件夹，直接作为二级叶子，且不能被 /system 吞进系统配置
    const tenantLeaf = platform!.children.find(
      (child) => child.type === "file" && child.item.to === "/system/tenants",
    );
    expect(tenantLeaf).toBeDefined();

    const iamFolder = platform!.children.find(
      (child) => child.type === "folder" && child.key === "platform/iam",
    );
    expect(iamFolder?.type === "folder" ? collectFiles(iamFolder.children) : []).toEqual([
      "/system/iam/users",
      "/system/iam/roles",
    ]);

    const systemFolder = platform!.children.find(
      (child) => child.type === "folder" && child.key === "platform/system",
    );
    expect(systemFolder?.type).toBe("folder");
    const systemPaths = systemFolder?.type === "folder" ? collectFiles(systemFolder.children) : [];
    expect(systemPaths).toContain("/system/menus");
    expect(systemPaths).toContain("/system/notifications");
    expect(systemPaths).not.toContain("/system/tenants");
    expect(systemPaths).not.toContain("/system/iam/users");
  });

  it("findNavTrail 能返回完整的祖先目录键与多级面包屑", () => {
    expect(findNavTrail(tree, "/ci/runs")).toEqual({
      folderKeys: ["delivery", "delivery/ci"],
      breadcrumbs: ["研发交付", "CI / CD", "运行"],
    });
    expect(findNavTrail(tree, "/testcases")).toEqual({
      folderKeys: ["work"],
      breadcrumbs: ["我的工作", "测试用例"],
    });
    expect(findNavTrail(tree, "/system/tenants")).toEqual({
      folderKeys: ["platform"],
      breadcrumbs: ["平台管理", "租户管理"],
    });
    expect(findNavTrail(tree, "/system/iam/users")).toEqual({
      folderKeys: ["platform", "platform/iam"],
      breadcrumbs: ["平台管理", "身份与权限", "用户账号"],
    });
  });

  it("applyDynamicMenus 融合后端动态菜单名称与顺序，同时保留未配置模块页", () => {
    const sample = navItems.slice(0, 4);
    expect(applyDynamicMenus(sample, [])).toEqual(sample);

    const fused = applyDynamicMenus(sample, [
      {
        name: "目录",
        path: null,
        children: [
          { name: "自定义入口A", path: `${sample[2].to}/` },
          { name: "自定义入口B", path: sample[0].to },
        ],
      },
    ]);
    expect(fused.map((item) => item.to)).toEqual([
      sample[2].to,
      sample[0].to,
      sample[1].to,
      sample[3].to,
    ]);
    expect(fused[0].label).toBe("自定义入口A");
    expect(fused[1].label).toBe("自定义入口B");
    expect(fused[2].label).toBe(sample[1].label);
  });
});
