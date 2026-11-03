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
    prefixes: ["/tenants", "/organizations", "/system", "/billing", "/ai", "/plugins", "/audit"],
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

/** 供守卫测试使用的规则快照（避免测试自己抄一份规则）。 */
export const NAV_GROUP_RULES: readonly GroupRule[] = GROUP_RULES;
