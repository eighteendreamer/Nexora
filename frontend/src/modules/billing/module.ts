/**
 * Nexora_Billing 前端模块描述符。
 *
 * ⚠️ 三处必须与后端一致（`application.yml` 的 `nexora.modules.billing`，**实测读出**）：
 * `name: "billing"` / `artifact: "Nexora_Billing"` / `order: 220`
 * （⚠️ `07` 初稿写 210，实测 220 —— 已回写文档）。
 */
import { PackageSearch, ReceiptText, Wallet } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

export const billingModule: FrontendModule = {
  name: "billing",
  artifact: "Nexora_Billing",
  displayName: "计费",
  order: 220,
  navItems: [
    { to: "/billing", label: "计费", icon: Wallet },
    { to: "/billing/catalog", label: "商品与套餐", icon: PackageSearch },
    { to: "/billing/invoices", label: "账单", icon: ReceiptText },
  ],
};
