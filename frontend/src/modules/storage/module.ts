import { HardDrive } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_Storage 前端模块描述符。
 *
 * 与 `backend/Nexora_App/src/main/resources/application.yml` 中的 `nexora.modules.storage` 一致：
 * `name: "storage"`, `artifact: "Nexora_Storage"`, `displayName: "对象存储"`, `order: 200`。
 */
export const storageModule: FrontendModule = {
  name: "storage",
  artifact: "Nexora_Storage",
  displayName: "对象存储",
  order: 200,
  navItems: [{ to: "/storage", label: "对象存储", icon: HardDrive }],
};
