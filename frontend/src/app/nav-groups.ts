import type { ModuleNavItem } from "./module-registry";

/**
 * 侧栏分组。
 *
 * <h2>18 个业务分类（2026-12-16 按项目方要求重排）</h2>
 *
 * 侧栏顶层从「4 个大域」改为按业务语义划分的 18 类：项目管理 / 企业组织与人员 /
 * 权限与租户 / 服务器管理 / 资源发现 / 监控 / 日志与告警 / AI 运维 / CI/CD /
 * 制品与分发 / 对象存储 / 数据库 / 报表 / 需求 / 用例 / 通知与计费 / 系统自定义 / 审计。
 *
 * <h2>⚠️ 为什么用「路径前缀推导」而不是给 {@link ModuleNavItem} 加 `group` 字段</h2>
 *
 * 加字段要改 **13 个模块的 `navItems`（60+ 处）**，而且新模块上线时「忘了填 group」
 * 不会有任何报错 —— 它会静默落进一个没人注意的分组。
 *
 * 按路径前缀推导的代价是：**规则与模块解耦后可能漏项**。所以配了两条守卫
 * （`nav-groups.test.ts`）：任何 navItem 没被任何规则命中就报红，
 * 落到 {@link FALLBACK_GROUP} 的项也会被点名；规则之间重叠同样报红。
 * 这比「靠人记得加字段」可靠。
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
    key: "project",
    label: "项目管理",
    // 任务不是独立的业务域：它是项目下的执行单元，与项目同一个侧栏分类
    prefixes: ["/projects", "/tasks"],
  },
  {
    key: "organization",
    label: "企业组织与人员",
    prefixes: ["/organizations"],
  },
  {
    key: "access",
    label: "权限与租户",
    // `/profile` 是当前登录者自己的账号资料，与账号体系同组
    prefixes: ["/system/tenants", "/system/iam", "/profile"],
  },
  {
    key: "server",
    label: "服务器管理",
    prefixes: ["/servers"],
  },
  {
    key: "resource",
    label: "服务器资源发现与可视化管理",
    prefixes: ["/resources"],
  },
  {
    key: "monitor",
    label: "服务器流量/性能监控",
    prefixes: ["/monitor"],
  },
  {
    key: "log",
    label: "日志与告警",
    prefixes: ["/logs"],
  },
  {
    key: "ai",
    label: "AI 运维分析",
    prefixes: ["/ai"],
  },
  {
    key: "cicd",
    label: "CI/CD",
    prefixes: ["/ci"],
  },
  {
    key: "delivery",
    label: "制品与安装包分发",
    // 制品库 + 部署目标/环境：合起来才是「构建产物怎么发出去」这条链路
    prefixes: ["/artifacts", "/deploy"],
  },
  {
    key: "storage",
    label: "对象存储",
    prefixes: ["/storage"],
  },
  {
    key: "database",
    label: "数据库连接与只读查询",
    prefixes: ["/database"],
  },
  {
    key: "report",
    label: "自定义数据报表",
    prefixes: ["/reports"],
  },
  {
    key: "requirement",
    label: "企业内部需求发布",
    prefixes: ["/requirements"],
  },
  {
    key: "testcase",
    label: "测试用例管理",
    prefixes: ["/testcases"],
  },
  {
    key: "notify-billing",
    label: "邮件、短信、支付",
    // 通知渠道配置（邮件/短信）与计费（支付）同属「对外触达」
    prefixes: ["/system/notifications", "/billing"],
  },
  {
    key: "system",
    label: "系统自定义",
    // ⚠️ 这里**不能**写裸 `/system` —— 那会把 /system/tenants、/system/iam、
    //    /system/notifications 一并吞掉。逐条列出具体前缀，让「谁归谁」一目了然。
    prefixes: [
      "/system/menus",
      "/system/modules",
      "/system/configs",
      "/system/feature-flags",
      "/system/dictionaries",
      "/system/custom-fields",
      "/system/themes",
      "/plugins",
    ],
  },
  {
    key: "audit",
    label: "审计与安全",
    prefixes: ["/audit"],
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

/** 路径在规则前缀里的声明序号；决定同组内的展示顺序（未命中排最后）。 */
function prefixRankOf(rule: GroupRule, to: string): number {
  const index = rule.prefixes.findIndex((prefix) => matchesPrefix(to, prefix));
  return index < 0 ? Number.MAX_SAFE_INTEGER : index;
}

/**
 * 把扁平的导航项按规则分组。
 *
 * <p><strong>同组内的顺序由 `prefixes` 的声明顺序决定</strong>，不依赖模块注册顺序：
 * 否则「制品与安装包分发」里谁在前面，取决于 `REGISTERED_MODULES` 里
 * deployment 与 artifact 谁先登记 —— 那是一个**看不见的隐式契约**，
 * 调模块顺序会悄悄改变侧栏，且没有任何报错。
 *
 * <p>同一条前缀下的多个页面保持模块自身的声明顺序（`Array#sort` 是稳定排序）。
 *
 * @param items 已按模块启用 + 用户权限过滤后的导航项
 * @returns 分组列表；空分组会被剔除（没有可见项的组不显示标题）
 */
export function groupNavItems(items: ModuleNavItem[]): NavGroup[] {
  const buckets = new Map<string, NavGroup>();
  const rules = new Map<string, GroupRule>();
  for (const rule of GROUP_RULES) {
    buckets.set(rule.key, { key: rule.key, label: rule.label, items: [] });
    rules.set(rule.key, rule);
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

  for (const group of buckets.values()) {
    const rule = rules.get(group.key);
    if (rule) {
      group.items.sort((a, b) => prefixRankOf(rule, a.to) - prefixRankOf(rule, b.to));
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
  /** 顶栏面包屑展示路径（分组 → 页面）。 */
  breadcrumbs: string[];
}

/**
 * 把扁平的导航项构建为「顶层分组 → 页面」两级树结构。
 *
 * ⚠️ 2026-12-16 起顶层分组是 **18 个业务分类**，每类下的页面数量都很少（1–9 个），
 * 因此**不再需要二级子模块目录** —— 多一层只会让「点开文件夹里面只有一项」成为常态。
 *
 * @param items 已按模块启用 + 用户权限过滤后的导航项
 */
export function buildNavTree(items: ModuleNavItem[]): NavTreeFolderNode[] {
  return groupNavItems(items).map((group) => ({
    type: "folder",
    key: group.key,
    label: group.label,
    count: group.items.length,
    children: group.items.map((item) => ({
      type: "file",
      key: item.to,
      label: item.label,
      item,
    })),
  }));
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
