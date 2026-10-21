/**
 * Nexora_AI 前端模块描述符。
 *
 * ⚠️ 三处必须与后端一致（`application.yml` 的 `nexora.modules.ai`，**实测读出**）：
 * `name: "ai"` / `artifact: "Nexora_AI"` / `order: 230`。
 *
 * ⚠️ 侧栏注册 **3** 项（`07` §1.1）—— ⚠️ **AI Report 没有独立页面**：
 * 它是 M18 新建数据集对话框上的一个「AI 起草」按钮。
 */
import { Activity, Sparkles, Terminal } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

export const aiModule: FrontendModule = {
  name: "ai",
  artifact: "Nexora_AI",
  displayName: "人工智能",
  order: 230,
  navItems: [
    { to: "/ai", label: "人工智能", icon: Sparkles },
    { to: "/ai/ops", label: "智能分析", icon: Activity },
    { to: "/ai/sql", label: "智能 SQL", icon: Terminal },
  ],
};
