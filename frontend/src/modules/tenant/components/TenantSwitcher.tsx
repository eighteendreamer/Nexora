/**
 * 租户切换器。
 *
 * 位置：顶栏右侧。数据来自 `GET /tenants/mine`（当前用户可访问的租户）。
 *
 * 只有一个租户时不展示下拉，直接显示租户名——避免给用户一个点了没反应的控件。
 */
import { Building2, Check, ChevronsUpDown } from "lucide-react";

import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { cn } from "@/lib/utils";

import { useMyTenants, useSwitchTenant } from "../hooks/use-tenants";
import type { Tenant } from "../types";

interface TenantSwitcherProps {
  currentTenantId?: number;
}

export function TenantSwitcher({ currentTenantId }: TenantSwitcherProps) {
  const { data: tenants, isLoading } = useMyTenants();
  const switchTenant = useSwitchTenant();

  if (isLoading) {
    return <div className="h-8 w-40 animate-pulse rounded-md bg-muted" />;
  }

  const list: Tenant[] = tenants ?? [];
  if (list.length === 0) {
    return null;
  }

  const current = list.find((item) => item.id === currentTenantId) ?? list[0];

  if (list.length === 1) {
    return (
      <div className="flex items-center gap-2 px-2 text-sm">
        <Building2 className="size-4 text-muted-foreground" />
        <span>{current.name}</span>
      </div>
    );
  }

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button variant="outline" size="sm" className="gap-2">
          <Building2 className="size-4" />
          <span className="max-w-40 truncate">{current.name}</span>
          <ChevronsUpDown className="size-3.5 text-muted-foreground" />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-64">
        <DropdownMenuLabel>切换租户</DropdownMenuLabel>
        <DropdownMenuSeparator />
        {list.map((tenant) => (
          <DropdownMenuItem
            key={tenant.id}
            disabled={tenant.id === current.id || switchTenant.isPending}
            onSelect={() => switchTenant.mutate(tenant.id)}
            className="flex items-center justify-between gap-2"
          >
            <span className="flex flex-col">
              <span className="text-sm">{tenant.name}</span>
              <span className="font-mono text-xs text-muted-foreground">{tenant.code}</span>
            </span>
            <Check
              className={cn("size-4", tenant.id === current.id ? "opacity-100" : "opacity-0")}
            />
          </DropdownMenuItem>
        ))}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
