/** 显示服务端会话的当前租户。 */
import { Building2 } from "lucide-react";

import { useAuthStore } from "@/modules/iam/auth/auth-store";

import { useCurrentTenant } from "../hooks/use-tenants";

export function TenantSwitcher() {
  const tenantId = useAuthStore((state) => state.tenantId);
  const { data: tenant } = useCurrentTenant(tenantId);
  const label =
    tenantId === 0 ? "平台管理" : tenant && tenant.id === tenantId ? tenant.name : "当前租户未知";

  return (
    <div
      className="flex items-center gap-2 px-2 text-sm"
      title="访问其他租户请使用目标租户账号登录"
    >
      <Building2 className="size-4 text-muted-foreground" />
      <span>{label}</span>
    </div>
  );
}
