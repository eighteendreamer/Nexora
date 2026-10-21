/**
 * Nexora_Plugin_API 前端模块描述符。
 *
 * ⚠️ 三处必须与后端一致（`application.yml` 的 `nexora.modules.plugin`，**实测读出**）：
 * `name: "plugin"` / `artifact: "Nexora_Plugin_API"`（⚠️ **不是** `Nexora_Plugin`）/ `order: 240`。
 *
 * ⚠️ 侧栏注册 **2** 项（`07` §1.1）。
 */
import { Blocks, Plug } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

export const pluginModule: FrontendModule = {
  name: "plugin",
  artifact: "Nexora_Plugin_API",
  displayName: "插件",
  order: 240,
  navItems: [
    { to: "/plugins", label: "插件", icon: Blocks },
    { to: "/plugins/extension-points", label: "扩展点", icon: Plug },
  ],
};
