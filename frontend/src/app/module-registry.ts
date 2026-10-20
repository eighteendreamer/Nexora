import type { ComponentType, ReactElement } from "react";

import { auditModule } from "@/modules/audit/module";
import { cicdModule } from "@/modules/cicd/module";
import { artifactModule } from "@/modules/artifact/module";
import { reportModule } from "@/modules/report/module";
import { deploymentModule } from "@/modules/deployment/module";
import { databaseModule } from "@/modules/database/module";
import { iamModule } from "@/modules/iam/module";
import { logModule } from "@/modules/log/module";
import { monitorModule } from "@/modules/monitor/module";
import { notificationModule } from "@/modules/notification/module";
import { organizationModule } from "@/modules/organization/module";
import { projectModule } from "@/modules/project/module";
import { requirementModule } from "@/modules/requirement/module";
import { resourceModule } from "@/modules/resource/module";
import { serverModule } from "@/modules/server/module";
import { systemModule } from "@/modules/system/module";
import { taskModule } from "@/modules/task/module";
import { testcaseModule } from "@/modules/testcase/module";
import { tenantModule } from "@/modules/tenant/module";

/**
 * 前端模块注册中心。
 *
 * 解决的问题：
 * 1. 侧栏菜单从硬编码数组改为模块自注册——新增模块只需在 {@link REGISTERED_MODULES} 登记；
 * 2. 模块被后端禁用时，菜单与路由一并消失（呼应实施文档 §4.3 与后端 ModuleRegistry）；
 * 3. 为 M04 System 的菜单管理预留接入点。
 *
 * 菜单数据源是后端 {@code GET /api/v1/platform/modules}，无需新造接口。
 */

/** 侧栏导航项。 */
export interface ModuleNavItem {
  to: string;
  label: string;
  icon: ComponentType<{ className?: string }>;
}

/**
 * 项目详情页内的二级 Tab 项。
 *
 * 存在的理由（M06 引入）：`/projects/:id/board` 与 `/projects/:id/issues` 属于 M08，
 * `/projects/:id/requirements` 属于 M07，它们都挂在 `/projects/:id/*` 下、
 * **共用 M06 的项目容器**。若把 Tab 列表写死在 M06 里，M07/M08 交付时就必须改 M06 的文件
 * ——跨模块改文件是模块边界被打破的信号（与菜单贡献同一理由）。
 *
 * 因此本机制与 `navItems` **完全同构**：各模块贡献自己的 Tab，
 * 容器（`ProjectLayout`）按 `order` 排序后渲染。
 */
export interface ProjectTab {
  /** 相对路径，如 `board` → `/projects/:id/board`。 */
  path: string;
  label: string;
  /** 需要的权限点（可选）；无权限时不渲染该 Tab。 */
  permission?: string;
  /** 需要启用的模块（可选）；未启用时不渲染该 Tab。 */
  requiresModule?: string;
  /**
   * 排序。**各模块的取值留间隔**（5/10/20/25/30/…）：为将来插入留空位，
   * 不留间隔的代价是每次插入都要改所有后续模块的 order（改别人的文件）。
   */
  order: number;
}

/** 前端模块描述符。 */
export interface FrontendModule {
  /** 模块短名，必须与后端 NexoraModule.name 一致。 */
  name: string;
  /** 对外名称 Nexora_<模块名>。 */
  artifact: string;
  /** 中文显示名。 */
  displayName: string;
  /** 展示顺序。 */
  order: number;
  /** 该模块挂载的导航项。 */
  navItems: ModuleNavItem[];
  /** 该模块贡献的项目内 Tab（可选）。 */
  projectTabs?: ProjectTab[];
  /** 该模块贡献的项目详情页子路由（可选）。 */
  projectRoutes?: ProjectSubRoute[];
}

/**
 * 项目详情页（`/projects/:id/*`）的一条子路由，由模块贡献。
 *
 * 存在的理由（M06 引入）：`ProjectTab` 让别的模块能往项目详情页<strong>挂 Tab</strong>，
 * 但 Tab 的落点（子路由）此前<strong>硬编码</strong>在 M06 的 `routes.tsx` 里——
 * 结果是「Tab 能贡献，路由不能」：M07 往项目详情页挂一个新 Tab，点击会 **404**。
 * 本机制补上另一半，让 Tab 与路由<strong>同源贡献</strong>。
 *
 * 与 {@link ProjectTab} **同构**：都是「各模块贡献自己的描述符，容器统一收集渲染」。
 * 差别只在内容——Tab 是「显示什么」（`label` / `order`），路由是「点了去哪」（`element`）。
 *
 * **为什么没有 `order`**：路由由 React Router 按 `path` 匹配，与声明顺序无关；
 * 给路由加 `order` 只会制造一个「看起来有用但其实不影响行为」的字段。
 *
 * **为什么没有 `requiresModule`**：路由在编译期注册（与 `tenantRoutes` 等模块路由一致），
 * 模块被后端禁用只影响 Tab 是否显示，不影响路由是否存在。真正的拦截是页面自身的
 * `RequirePermission` 与后端权限判定——前端守卫只是体验优化。
 *
 * **权限守卫放在 `element` 里**：贡献方自己决定这一条子路由要不要
 * `RequirePermission`（例如 M07 的需求页需要 `requirement:view`），
 * 容器不替它做判定——否则会把「权限点与路由一一对应」这一可读性弄丢。
 */
export interface ProjectSubRoute {
  /** 相对路径，如 `requirements` → `/projects/:id/requirements`。 */
  path: string;
  /** 该子路由渲染的内容（含贡献方自己的权限守卫）。 */
  element: ReactElement;
}

/**
 * 已注册模块清单（编译期注册）。
 * 新增模块时在此登记，并保持 name 与后端 ModuleRegistry 一致。
 */
export const REGISTERED_MODULES: FrontendModule[] = [
  tenantModule,
  organizationModule,
  iamModule,
  systemModule,
  auditModule,
  projectModule,
  requirementModule,
  taskModule,
  testcaseModule,
  serverModule,
  resourceModule,
  monitorModule,
  logModule,
  cicdModule,
  deploymentModule,
  artifactModule,
  reportModule,
  notificationModule,
  databaseModule,
];

/** 后端模块描述符，对应 NexoraModule 的 JSON 形状。 */
export interface BackendModule {
  name: string;
  artifact: string;
  displayName: string;
  order: number;
  enabled: boolean;
}

/**
 * 计算最终生效的侧栏导航项。
 *
 * 降级策略：后端未返回或请求失败时（{@code backendModules} 为 undefined）
 * **默认全部模块启用**，避免侧栏空白。这与后端「未注册模块视为未启用」的语义相反，
 * 是刻意的前端体验取舍——后端接口异常时，用户至少还能看到入口。
 *
 * @param backendModules 后端返回的模块列表，undefined 表示未拿到（降级全启用）
 * @returns 按 order 升序的导航项
 */
export function resolveNavItems(backendModules: BackendModule[] | undefined): ModuleNavItem[] {
  const enabledNames =
    backendModules === undefined
      ? undefined
      : new Set(backendModules.filter((item) => item.enabled).map((item) => item.name));

  return [...REGISTERED_MODULES]
    .filter((module) => enabledNames === undefined || enabledNames.has(module.name))
    .sort((a, b) => a.order - b.order)
    .flatMap((module) => module.navItems);
}

/**
 * 计算最终生效的项目内 Tab。
 *
 * 与 {@link resolveNavItems} **完全同构**（收集 → 过滤 → 排序 → 摊平），
 * 因此不引入新概念。当前 M06 贡献 6 个 Tab，M07 贡献 `requirements`，
 * M08 贡献 `board` / `issues`。
 *
 * 权限过滤不在这里做：权限是运行时的（`Can` 判定），而本函数只回答
 * 「哪些 Tab 在当前启用的模块里存在」。`ProjectLayout` 再用 `Can` 逐项判权限。
 *
 * @param backendModules 后端返回的模块列表，undefined 表示未拿到（降级为全部启用）
 * @returns 按 order 升序的 Tab 项
 */
export function resolveProjectTabs(backendModules: BackendModule[] | undefined): ProjectTab[] {
  const enabledNames =
    backendModules === undefined
      ? undefined
      : new Set(backendModules.filter((item) => item.enabled).map((item) => item.name));

  return REGISTERED_MODULES.flatMap((module) => module.projectTabs ?? [])
    .filter(
      (tab) =>
        tab.requiresModule === undefined ||
        enabledNames === undefined ||
        enabledNames.has(tab.requiresModule),
    )
    .sort((a, b) => a.order - b.order);
}

/**
 * 收集各模块贡献的项目详情页子路由。
 *
 * 与 {@link resolveProjectTabs} **同构**（收集 → 摊平），差别只在两处：
 *
 * 1. **不做启用过滤**：路由在编译期注册，与 `tenantRoutes` 等模块路由一致。
 *    模块被后端禁用只影响 Tab 是否显示，不影响路由是否存在——真正的门是页面自身的
 *    `RequirePermission` 与后端权限判定；
 * 2. **不排序**：React Router 按 `path` 匹配，声明顺序不影响行为。
 *
 * `modules` 参数默认取真实注册表，单测可传入「注入了一个新模块」的清单，
 * 验证「注册一个新子路由后它能被解析到」。
 *
 * @param modules 模块清单，默认 {@link REGISTERED_MODULES}
 * @returns 所有模块贡献的子路由（按模块登记顺序）
 */
export function resolveProjectSubRoutes(
  modules: FrontendModule[] = REGISTERED_MODULES,
): ProjectSubRoute[] {
  return modules.flatMap((module) => module.projectRoutes ?? []);
}
