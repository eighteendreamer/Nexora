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
