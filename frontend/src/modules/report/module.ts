/**
 * Nexora_Report 前端模块描述符。
 *
 * ⚠️ 三处必须与后端一致（`application.yml` 的 `nexora.modules.report`，**实测读出**）：
 * `name: "report"` / `artifact: "Nexora_Report"` / `order: 190`。
 *
 * ⚠️ 侧栏注册 **3** 项（§34 的 `## 数据` 段给了 Dataset / Report / Dashboard 三项，
 * 而 M17 已占 Connections / Schema / Query / History）。
 */
import { BarChart3, Database, LayoutDashboard } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

export const reportModule: FrontendModule = {
  name: "report",
  artifact: "Nexora_Report",
  displayName: "报表",
  order: 190,
  navItems: [
    { to: "/reports", label: "报表", icon: BarChart3 },
    { to: "/reports/datasets", label: "数据集", icon: Database },
    { to: "/reports/dashboards", label: "看板", icon: LayoutDashboard },
  ],
};
