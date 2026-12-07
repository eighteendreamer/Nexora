import type { ModuleNavItem } from "./module-registry";

/**
 * 侧栏分组。
 *
 * <h2>⚠️ 为什么用「路径前缀推导」而不是给 {@link ModuleNavItem} 加 `group` 字段</h2>
 *
 * 加字段要改 **13 个模块的 `navItems`（25+ 处）**，而且新模块上线时「忘了填 group」
 * 不会有任何报错 —— 它会静默落进一个没人注意的分组。
 *
 * 按路径前缀推导的代价是：**规则与模块解耦后可能漏项**。所以配了一条守卫
 * （`nav-group-coverage.test.ts`）：任何 navItem 没被任何规则命中就报红，
 * 落到 {@link FALLBACK_GROUP} 的项也会被点名。这比「靠人记得加字段」可靠。
 */
export interface NavGroup {
  /** 分组标识（用于折叠状态的存储键）。 */
  key: string;
  label: string;
  items: ModuleNavItem[];
}

/** 未被任何规则命中时的兜底分组。守卫会把落进这里的项列为失败。 */
export const FALLBACK_GROUP = "其他";

interface GroupRule {
  key: string;
  label: string;
  prefixes: string[];
}

/**
 * 分组规则。**顺序即侧栏顺序**。
 *
 * ⚠️ 前缀按「路径段」匹配（`to === prefix || to.startsWith(prefix + "/")`），
 * 不是裸 `startsWith` —— 否则 `/profile`（我的资料）会被 `/projects` 的前缀吞掉。
 */
const GROUP_RULES: GroupRule[] = [
  {
    key: "work",
    label: "我的工作",
    prefixes: ["/projects", "/requirements", "/tasks", "/testcases", "/profile"],
  },
  {
    key: "delivery",
    label: "研发交付",
    prefixes: ["/ci", "/deploy", "/artifacts", "/database", "/reports"],
  },
  {
    key: "ops",
    label: "运维观测",
    prefixes: ["/servers", "/resources", "/monitor", "/logs"],
  },
  {
    key: "platform",
    label: "平台管理",
    prefixes: [
      "/tenants",
      "/organizations",
      "/system",
      "/storage",
      "/billing",
      "/ai",
      "/plugins",
      "/audit",
    ],
  },
];

/** 路径段匹配：`/projects` 命中 `/projects` 与 `/projects/x`，不命中 `/profile`。 */
function matchesPrefix(to: string, prefix: string): boolean {
  return to === prefix || to.startsWith(`${prefix}/`);
}

/** 找出某个路径所属的分组 key；未命中返回 `null`（交给调用方兜底）。 */
export function groupKeyOf(to: string): string | null {
  const rule = GROUP_RULES.find((candidate) =>
    candidate.prefixes.some((prefix) => matchesPrefix(to, prefix)),
  );
  return rule ? rule.key : null;
}

/**
 * 把扁平的导航项按规则分组。
 *
 * @param items 已按模块启用 + 用户权限过滤后的导航项
 * @returns 分组列表；空分组会被剔除（没有可见项的组不显示标题）
 */
export function groupNavItems(items: ModuleNavItem[]): NavGroup[] {
  const buckets = new Map<string, NavGroup>();
  for (const rule of GROUP_RULES) {
    buckets.set(rule.key, { key: rule.key, label: rule.label, items: [] });
  }

  const fallback: NavGroup = { key: "other", label: FALLBACK_GROUP, items: [] };
  for (const item of items) {
    const key = groupKeyOf(item.to);
    const bucket = key ? buckets.get(key) : undefined;
    if (bucket) {
      bucket.items.push(item);
    } else {
      fallback.items.push(item);
    }
  }

  const groups = [...buckets.values()].filter((group) => group.items.length > 0);
  if (fallback.items.length > 0) {
    groups.push(fallback);
  }
  return groups;
}

export interface NavTreeFileNode {
  type: "file";
  key: string;
  label: string;
  item: ModuleNavItem;
}

export interface NavTreeFolderNode {
  type: "folder";
  key: string;
  label: string;
  /** 该文件夹下包含的全部页面总数（含子目录内页面）。 */
  count: number;
  children: NavTreeNode[];
}

export type NavTreeNode = NavTreeFolderNode | NavTreeFileNode;

export interface NavTrail {
  /** 从顶层到当前项父目录的文件夹 key 列表，用于自动展开树节点。 */
  folderKeys: string[];
  /** 顶栏面包屑展示路径（分组 → 子模块 → 页面）。 */
  breadcrumbs: string[];
}

interface SubGroupRule {
  key: string;
  label: string;
  prefixes: string[];
}

/**
 * 二级子模块归类规则（按顶层分组 key 索引）。
 *
 * - 使用「最长前缀优先」匹配，因此 `/system/tenants`、`/system/iam/*` 不会被 `/system` 吞掉；
 * - 命中同一子模块且可见页面 ≥ 2 个时折叠成二级文件夹，只有 1 个页面时直接平铺为叶子，
 *   避免出现「点开文件夹里面只有一项」的冗余层级。
 */
const SUBGROUP_RULES: Readonly<Record<string, readonly SubGroupRule[]>> = {
  delivery: [
    { key: "delivery/ci", label: "CI / CD", prefixes: ["/ci"] },
    { key: "delivery/deploy", label: "部署", prefixes: ["/deploy"] },
    { key: "delivery/artifacts", label: "制品", prefixes: ["/artifacts"] },
    { key: "delivery/database", label: "数据库", prefixes: ["/database"] },
    { key: "delivery/reports", label: "报表", prefixes: ["/reports"] },
  ],
  ops: [
    { key: "ops/resources", label: "资源发现", prefixes: ["/resources"] },
    { key: "ops/monitor", label: "监控", prefixes: ["/monitor"] },
    { key: "ops/logs", label: "日志", prefixes: ["/logs"] },
  ],
  platform: [
    { key: "platform/tenants", label: "租户管理", prefixes: ["/system/tenants", "/tenants"] },
    { key: "platform/iam", label: "身份与权限", prefixes: ["/system/iam"] },
    { key: "platform/system", label: "系统配置", prefixes: ["/system"] },
    { key: "platform/audit", label: "审计日志", prefixes: ["/audit"] },
    { key: "platform/billing", label: "计费", prefixes: ["/billing"] },
    { key: "platform/ai", label: "人工智能", prefixes: ["/ai"] },
    { key: "platform/plugins", label: "插件", prefixes: ["/plugins"] },
  ],
};

/** 在指定分组的二级规则中按最长前缀匹配子模块。 */
function matchSubGroup(groupKey: string, to: string): SubGroupRule | null {
  const rules = SUBGROUP_RULES[groupKey];
  if (!rules) {
    return null;
  }
  let bestRule: SubGroupRule | null = null;
  let bestLen = -1;
  for (const rule of rules) {
    for (const prefix of rule.prefixes) {
      if (matchesPrefix(to, prefix) && prefix.length > bestLen) {
        bestRule = rule;
        bestLen = prefix.length;
      }
    }
  }
  return bestRule;
}

/**
 * 把扁平的导航项构建为「顶层分组 → 子模块文件夹（多页面模块）→ 页面」三级树结构。
 *
 * @param items 已按模块启用 + 用户权限过滤后的导航项
 */
export function buildNavTree(items: ModuleNavItem[]): NavTreeFolderNode[] {
  const groups = groupNavItems(items);

  return groups.map((group) => {
    const subBuckets = new Map<string, { rule: SubGroupRule; items: ModuleNavItem[] }>();
    const orderedSlots: Array<
      { kind: "sub"; key: string } | { kind: "leaf"; item: ModuleNavItem }
    > = [];

    for (const item of group.items) {
      const subRule = matchSubGroup(group.key, item.to);
      if (!subRule) {
        orderedSlots.push({ kind: "leaf", item });
        continue;
      }
      let bucket = subBuckets.get(subRule.key);
      if (!bucket) {
        bucket = { rule: subRule, items: [] };
        subBuckets.set(subRule.key, bucket);
        orderedSlots.push({ kind: "sub", key: subRule.key });
      }
      bucket.items.push(item);
    }

    const children: NavTreeNode[] = [];
    for (const slot of orderedSlots) {
      if (slot.kind === "leaf") {
        children.push({
          type: "file",
          key: slot.item.to,
          label: slot.item.label,
          item: slot.item,
        });
        continue;
      }
      const bucket = subBuckets.get(slot.key);
      if (!bucket || bucket.items.length === 0) {
        continue;
      }
      if (bucket.items.length === 1) {
        const only = bucket.items[0];
        children.push({
          type: "file",
          key: only.to,
          label: only.label,
          item: only,
        });
      } else {
        children.push({
          type: "folder",
          key: bucket.rule.key,
          label: bucket.rule.label,
          count: bucket.items.length,
          children: bucket.items.map((item) => ({
            type: "file",
            key: item.to,
            label: item.label,
            item,
          })),
        });
      }
    }

    return {
      type: "folder",
      key: group.key,
      label: group.label,
      count: group.items.length,
      children,
    };
  });
}

/**
 * 查找当前激活路由在导航树中的祖先文件夹 key 和完整面包屑标签。
 */
export function findNavTrail(
  tree: readonly NavTreeFolderNode[],
  activeTo: string | undefined,
): NavTrail {
  if (!activeTo) {
    return { folderKeys: [], breadcrumbs: [] };
  }

  function walk(
    nodes: readonly NavTreeNode[],
    folderKeys: string[],
    labels: string[],
  ): NavTrail | null {
    for (const node of nodes) {
      if (node.type === "file") {
        if (node.item.to === activeTo) {
          return {
            folderKeys,
            breadcrumbs: [...labels, node.label],
          };
        }
      } else {
        const found = walk(node.children, [...folderKeys, node.key], [...labels, node.label]);
        if (found) {
          return found;
        }
      }
    }
    return null;
  }

  return walk(tree, [], []) ?? { folderKeys: [], breadcrumbs: [] };
}

/** 供守卫测试使用的规则快照（避免测试自己抄一份规则）。 */
export const NAV_GROUP_RULES: readonly GroupRule[] = GROUP_RULES;

/** `/auth/me` 返回的动态菜单树节点最小结构（避免 `src/app/` 耦合 IAM 模块）。 */
export interface DynamicMenuNode {
  name: string;
  path: string | null;
  children?: readonly DynamicMenuNode[];
}

function normalizeNavPath(raw: string): string {
  const trimmed = raw.trim();
  if (trimmed === "" || trimmed === "/") {
    return trimmed;
  }
  return trimmed.replace(/\/+$/, "");
}

/**
 * 将 `/auth/me` 返回的后端动态菜单树融合进前端已注册导航项：
 *
 * - 当后端菜单树为空或不含任何路径节点时，原样返回 `items`（无侵入降级）；
 * - 路径命中的导航项采用后端菜单配置的展示名（`name`）并按后端树顺序优先排列；
 * - 未登记在 `sys_menu` 的模块页面保留在后，避免部分配置菜单表时隐藏其他有权限的模块页面。
 */
export function applyDynamicMenus(
  items: readonly ModuleNavItem[],
  menus: readonly DynamicMenuNode[] | undefined,
): ModuleNavItem[] {
  if (!menus || menus.length === 0) {
    return [...items];
  }
  const byPath = new Map<string, { name: string; order: number }>();
  let order = 0;

  function visit(nodes: readonly DynamicMenuNode[]) {
    for (const node of nodes) {
      if (node.path) {
        const normalized = normalizeNavPath(node.path);
        if (normalized !== "" && !byPath.has(normalized)) {
          byPath.set(normalized, { name: node.name.trim(), order: order++ });
        }
      }
      if (node.children && node.children.length > 0) {
        visit(node.children);
      }
    }
  }

  visit(menus);
  if (byPath.size === 0) {
    return [...items];
  }

  return items
    .map((item, originalIndex) => {
      const matched = byPath.get(normalizeNavPath(item.to));
      const fused: ModuleNavItem =
        matched && matched.name !== "" ? { ...item, label: matched.name } : item;
      return {
        item: fused,
        order: matched ? matched.order : Number.MAX_SAFE_INTEGER,
        originalIndex,
      };
    })
    .sort((a, b) => a.order - b.order || a.originalIndex - b.originalIndex)
    .map((entry) => entry.item);
}
