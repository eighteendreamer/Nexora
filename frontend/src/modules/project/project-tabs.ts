import type { ProjectTab } from "@/app/module-registry";

import { PROJECT_PERMISSIONS } from "./permissions";

/**
 * M06 贡献的项目内 Tab。
 *
 * 由 `ProjectLayout` 通过 `REGISTERED_MODULES.flatMap(m => m.projectTabs ?? [])`
 * 收集后渲染——**与侧栏 `navItems` 的机制同构**（`07-ui-pages.md` §2.4）。
 *
 * `order` 留了间隔（10/30/40/60/70/90），给 M07 的 `requirements`(20)
 * 与 M08 的 `board`(5) / `issues`(25) 留位——它们交付时**不需要改本文件**。
 *
 * | Tab | 权限点 | 说明 |
 * |---|---|---|
 * | 概览 | `project:view` | 父路由已保证，这里再写一次是为了「Tab 与权限点一一对应」可读 |
 * | 迭代 | `project:view` | 写操作另有 `project:cycle:manage` |
 * | 里程碑 | `project:view` | 写操作另有 `project:milestone:manage` |
 * | 成员 | `project:member:view` | **唯一「读也独立」的权限点**：成员名单是敏感信息 |
 * | 视图 | `project:view` | 写操作另有 `project:view-config:manage` |
 * | 设置 | `project:update` | 以写为主；自定义字段区块与危险操作区块再各自判 |
 */
export const PROJECT_TABS: ProjectTab[] = [
  { path: "overview", label: "概览", permission: PROJECT_PERMISSIONS.VIEW, order: 10 },
  { path: "cycles", label: "迭代", permission: PROJECT_PERMISSIONS.VIEW, order: 30 },
  { path: "milestones", label: "里程碑", permission: PROJECT_PERMISSIONS.VIEW, order: 40 },
  { path: "members", label: "成员", permission: PROJECT_PERMISSIONS.MEMBER_VIEW, order: 60 },
  { path: "views", label: "视图", permission: PROJECT_PERMISSIONS.VIEW, order: 70 },
  { path: "settings", label: "设置", permission: PROJECT_PERMISSIONS.UPDATE, order: 90 },
];
