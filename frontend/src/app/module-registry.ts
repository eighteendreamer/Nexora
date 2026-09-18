import type { ComponentType } from "react";

import { auditModule } from "@/modules/audit/module";
import { iamModule } from "@/modules/iam/module";
import { organizationModule } from "@/modules/organization/module";
import { systemModule } from "@/modules/system/module";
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
