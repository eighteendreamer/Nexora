/**
 * 权限码格式化与分层归组（模块 → 子资源 → 权限点）。
 */
import type { Permission } from "../types";

const MODULE_LABELS: Readonly<Record<string, string>> = {
  ai: "人工智能",
  artifact: "制品",
  audit: "审计日志",
  billing: "计费",
  ci: "CI / CD",
  database: "数据库",
  deployment: "部署发布",
  iam: "身份与权限",
  log: "日志",
  monitor: "监控",
  notification: "通知",
  organization: "企业组织",
  plugin: "插件",
  project: "项目",
  report: "报表",
  requirement: "需求",
  resource: "资源发现",
  server: "服务器",
  storage: "对象存储",
  system: "系统配置",
  task: "任务",
  tenant: "租户",
  testcase: "测试用例",
};

const SUB_RESOURCE_LABELS: Readonly<Record<string, string>> = {
  alert: "告警",
  archive: "归档",
  attachment: "附件",
  command: "命令",
  comment: "评论",
  config: "配置",
  connection: "连接",
  container: "容器",
  credential: "凭据",
  "custom-field": "自定义字段",
  cycle: "迭代",
  department: "部门",
  dictionary: "字典",
  employee: "员工",
  feature: "功能开关",
  file: "文件",
  group: "分组",
  hostkey: "主机指纹",
  invitation: "邀请",
  label: "标签",
  link: "关联",
  log: "日志",
  member: "成员",
  menu: "菜单",
  milestone: "里程碑",
  module: "模块",
  pipeline: "流水线",
  platform: "平台管理",
  position: "岗位",
  probe: "应用探测",
  project: "项目",
  provider: "渠道",
  query: "查询",
  release: "发布",
  repository: "仓库",
  role: "角色",
  rule: "规则",
  run: "运行",
  secret: "密钥",
  setting: "设置",
  source: "日志源",
  sql: "SQL",
  status: "状态",
  suite: "用例集",
  tag: "标签",
  team: "团队",
  template: "模板",
  user: "用户",
  "view-config": "视图配置",
};

export interface FormattedPermissionItem {
  code: string;
  moduleKey: string;
  moduleLabel: string;
  subResource: string | null;
  subResourceLabel: string;
  action: string;
  description: string | null;
  highRisk: boolean;
}

export interface PermissionSubGroup {
  key: string;
  label: string;
  rawKey: string | null;
  items: FormattedPermissionItem[];
}

export interface PermissionModuleGroup {
  moduleKey: string;
  moduleLabel: string;
  totalCount: number;
  highRiskCount: number;
  subGroups: PermissionSubGroup[];
}

export interface PermissionTreeLeafNode {
  type: "permission";
  id: string;
  item: FormattedPermissionItem;
}

export interface PermissionTreeFolderNode {
  type: "folder";
  id: string;
  kind: "domain" | "module" | "subResource";
  label: string;
  code?: string;
  totalCount: number;
  highRiskCount: number;
  children: PermissionTreeNode[];
}

export type PermissionTreeNode = PermissionTreeFolderNode | PermissionTreeLeafNode;

interface DomainRule {
  key: string;
  label: string;
  modules: readonly string[];
}

/** 业务域归类（顺序与侧边栏导航树保持一致）。 */
const DOMAIN_RULES: readonly DomainRule[] = [
  {
    key: "work",
    label: "我的工作",
    modules: ["project", "requirement", "task", "testcase"],
  },
  {
    key: "delivery",
    label: "研发交付",
    modules: ["ci", "deployment", "artifact", "database", "report"],
  },
  {
    key: "ops",
    label: "运维观测",
    modules: ["server", "resource", "monitor", "log"],
  },
  {
    key: "platform",
    label: "平台管理",
    modules: [
      "tenant",
      "organization",
      "iam",
      "system",
      "audit",
      "notification",
      "storage",
      "billing",
      "ai",
      "plugin",
    ],
  },
];

function domainKeyOfModule(moduleKey: string): string {
  const hit = DOMAIN_RULES.find((rule) => rule.modules.includes(moduleKey));
  return hit ? hit.key : "other";
}

/**
 * 将模块分组整理为「业务域 → 模块 → 子资源（≥2项）→ 权限点」权限树。
 *
 * 只有 1 条权限的子资源直接拍平到所属模块下，避免出现「点开目录里面只有一项」的冗余层级。
 */
export function buildPermissionTree(
  codes: readonly string[],
  catalog?: readonly Permission[],
): PermissionTreeFolderNode[] {
  const moduleGroups = groupEffectivePermissions(codes, catalog);
  const byDomain = new Map<string, PermissionModuleGroup[]>();

  for (const group of moduleGroups) {
    const domainKey = domainKeyOfModule(group.moduleKey);
    const list = byDomain.get(domainKey) ?? [];
    list.push(group);
    byDomain.set(domainKey, list);
  }

  const orderedDomains: Array<{ key: string; label: string; moduleOrder?: readonly string[] }> = [
    ...DOMAIN_RULES.map((rule) => ({
      key: rule.key,
      label: rule.label,
      moduleOrder: rule.modules,
    })),
    { key: "other", label: "其他" },
  ];

  const roots: PermissionTreeFolderNode[] = [];

  for (const domain of orderedDomains) {
    const groups = byDomain.get(domain.key);
    if (!groups || groups.length === 0) {
      continue;
    }

    const sortedGroups = domain.moduleOrder
      ? [...groups].sort((a, b) => {
          const ia = domain.moduleOrder!.indexOf(a.moduleKey);
          const ib = domain.moduleOrder!.indexOf(b.moduleKey);
          return ia - ib;
        })
      : groups;

    const moduleNodes: PermissionTreeFolderNode[] = sortedGroups.map((group) => {
      const directLeaves: PermissionTreeLeafNode[] = [];
      const subFolders: PermissionTreeFolderNode[] = [];

      for (const sub of group.subGroups) {
        if (sub.rawKey !== null && sub.items.length >= 2) {
          subFolders.push({
            type: "folder",
            id: `sub:${group.moduleKey}:${sub.rawKey}`,
            kind: "subResource",
            label: sub.label,
            code: sub.rawKey,
            totalCount: sub.items.length,
            highRiskCount: sub.items.filter((item) => item.highRisk).length,
            children: sub.items.map((item) => ({
              type: "permission",
              id: `perm:${item.code}`,
              item,
            })),
          });
        } else {
          for (const item of sub.items) {
            directLeaves.push({
              type: "permission",
              id: `perm:${item.code}`,
              item,
            });
          }
        }
      }

      // 直属权限统一排在前面、二级子目录统一排在后面，避免收起子目录后其下方兄弟权限看起来像子项
      const children: PermissionTreeNode[] = [...directLeaves, ...subFolders];

      return {
        type: "folder",
        id: `module:${group.moduleKey}`,
        kind: "module",
        label: group.moduleLabel,
        code: group.moduleKey,
        totalCount: group.totalCount,
        highRiskCount: group.highRiskCount,
        children,
      };
    });

    roots.push({
      type: "folder",
      id: `domain:${domain.key}`,
      kind: "domain",
      label: domain.label,
      totalCount: moduleNodes.reduce((sum, node) => sum + node.totalCount, 0),
      highRiskCount: moduleNodes.reduce((sum, node) => sum + node.highRiskCount, 0),
      children: moduleNodes,
    });
  }

  return roots;
}

/** 收集树中所有文件夹节点 ID（用于全部展开与搜索命中自动展开）。 */
export function collectPermissionFolderIds(nodes: readonly PermissionTreeNode[]): string[] {
  const ids: string[] = [];
  for (const node of nodes) {
    if (node.type === "folder") {
      ids.push(node.id);
      ids.push(...collectPermissionFolderIds(node.children));
    }
  }
  return ids;
}

/** 按关键词与高危条件过滤权限树，自动剪枝空目录并重算计数。 */
export function filterPermissionTree(
  roots: readonly PermissionTreeFolderNode[],
  keyword: string,
  highRiskOnly: boolean,
): PermissionTreeFolderNode[] {
  const normalized = keyword.trim().toLowerCase();

  function filterFolder(
    folder: PermissionTreeFolderNode,
    ancestorMatched: boolean,
  ): PermissionTreeFolderNode | null {
    const selfMatched =
      normalized.length > 0 &&
      (folder.label.toLowerCase().includes(normalized) ||
        (folder.code?.toLowerCase().includes(normalized) ?? false));
    const branchMatched = ancestorMatched || selfMatched;

    const nextChildren: PermissionTreeNode[] = [];
    for (const child of folder.children) {
      if (child.type === "folder") {
        const filteredChild = filterFolder(child, branchMatched);
        if (filteredChild) {
          nextChildren.push(filteredChild);
        }
      } else {
        const item = child.item;
        if (highRiskOnly && !item.highRisk) {
          continue;
        }
        if (
          !normalized ||
          branchMatched ||
          item.code.toLowerCase().includes(normalized) ||
          item.subResourceLabel.toLowerCase().includes(normalized) ||
          (item.description?.toLowerCase().includes(normalized) ?? false)
        ) {
          nextChildren.push(child);
        }
      }
    }

    if (nextChildren.length === 0) {
      return null;
    }

    let totalCount = 0;
    let highRiskCount = 0;
    for (const child of nextChildren) {
      if (child.type === "folder") {
        totalCount += child.totalCount;
        highRiskCount += child.highRiskCount;
      } else {
        totalCount += 1;
        if (child.item.highRisk) {
          highRiskCount += 1;
        }
      }
    }

    return {
      ...folder,
      totalCount,
      highRiskCount,
      children: nextChildren,
    };
  }

  const result: PermissionTreeFolderNode[] = [];
  for (const root of roots) {
    const filtered = filterFolder(root, false);
    if (filtered) {
      result.push(filtered);
    }
  }
  return result;
}

/** 将扁平权限码列表整理为「模块 → 子资源 → 权限点」结构。 */
export function groupEffectivePermissions(
  codes: readonly string[],
  catalog?: readonly Permission[],
): PermissionModuleGroup[] {
  const catalogMap = new Map<string, Permission>();
  if (catalog) {
    for (const item of catalog) {
      catalogMap.set(item.code, item);
    }
  }

  const uniqueCodes = [...new Set(codes)].sort((a, b) => a.localeCompare(b));
  const moduleMap = new Map<string, FormattedPermissionItem[]>();

  for (const code of uniqueCodes) {
    const parts = code.split(":");
    const moduleKey = parts[0] || "other";
    const subResource = parts.length >= 3 ? parts.slice(1, -1).join(":") : null;
    const action = parts.length >= 2 ? parts[parts.length - 1] : code;
    const meta = catalogMap.get(code);

    const formatted: FormattedPermissionItem = {
      code,
      moduleKey,
      moduleLabel: MODULE_LABELS[moduleKey] ?? moduleKey,
      subResource,
      subResourceLabel: subResource ? (SUB_RESOURCE_LABELS[subResource] ?? subResource) : "基础",
      action,
      description: meta?.description ?? null,
      highRisk: meta?.highRisk ?? false,
    };

    const list = moduleMap.get(moduleKey) ?? [];
    list.push(formatted);
    moduleMap.set(moduleKey, list);
  }

  return [...moduleMap.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([moduleKey, items]) => {
      const subMap = new Map<string, FormattedPermissionItem[]>();
      for (const item of items) {
        const subKey = item.subResource ?? "";
        const subList = subMap.get(subKey) ?? [];
        subList.push(item);
        subMap.set(subKey, subList);
      }

      const subGroups: PermissionSubGroup[] = [...subMap.entries()]
        .sort(([a], [b]) => {
          // 基础权限（无子资源段）始终排在该模块最前面
          if (a === "") return -1;
          if (b === "") return 1;
          return a.localeCompare(b);
        })
        .map(([subKey, subItems]) => ({
          key: subKey || "__base__",
          rawKey: subKey || null,
          label: subKey ? (SUB_RESOURCE_LABELS[subKey] ?? subKey) : "基础",
          items: subItems,
        }));

      return {
        moduleKey,
        moduleLabel: MODULE_LABELS[moduleKey] ?? moduleKey,
        totalCount: items.length,
        highRiskCount: items.filter((item) => item.highRisk).length,
        subGroups,
      };
    });
}
