/**
 * 权限点树（按资源分组的多选）。
 *
 * <p>权限点由后端从各模块的 {@code @RequiresPermission} 扫描注册，数量会随模块增加，
 * 平铺列表很快就会难以使用，因此按 {@code resource} 分组并支持整组勾选。
 *
 * <p>高危权限点单独标注：它们的授予会影响所有持有该角色的用户，是需要额外确认的操作。
 */
import { useMemo } from "react";

import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

import type { Permission } from "../types";

interface PermissionTreeProps {
  permissions: Permission[];
  /** 当前已选中的权限点编码。 */
  selected: readonly string[];
  onChange: (next: string[]) => void;
  disabled?: boolean;
}

export function PermissionTree({
  permissions,
  selected,
  onChange,
  disabled = false,
}: PermissionTreeProps) {
  const selectedSet = useMemo(() => new Set(selected), [selected]);

  const groups = useMemo(() => {
    const map = new Map<string, Permission[]>();
    for (const permission of permissions) {
      const list = map.get(permission.resource) ?? [];
      list.push(permission);
      map.set(permission.resource, list);
    }
    return [...map.entries()].sort((a, b) => a[0].localeCompare(b[0]));
  }, [permissions]);

  const toggle = (code: string, checked: boolean) => {
    if (disabled) {
      return;
    }
    const next = new Set(selectedSet);
    if (checked) {
      next.add(code);
    } else {
      next.delete(code);
    }
    onChange([...next]);
  };

  const toggleGroup = (group: Permission[], checked: boolean) => {
    if (disabled) {
      return;
    }
    const next = new Set(selectedSet);
    for (const permission of group) {
      if (checked) {
        next.add(permission.code);
      } else {
        next.delete(permission.code);
      }
    }
    onChange([...next]);
  };

  if (permissions.length === 0) {
    return (
      <p className="text-sm text-muted-foreground">
        权限点尚未注册。请检查各模块是否正常启动——权限点在应用启动时扫描注册。
      </p>
    );
  }

  return (
    <div className="space-y-4">
      {groups.map(([resource, group]) => {
        const selectedCount = group.filter((item) => selectedSet.has(item.code)).length;
        const allSelected = selectedCount === group.length;
        return (
          <div key={resource} className="space-y-2">
            <label className="flex items-center gap-2 text-sm font-medium">
              <input
                type="checkbox"
                className="size-4"
                checked={allSelected}
                disabled={disabled}
                onChange={(event) => toggleGroup(group, event.target.checked)}
              />
              <span className="font-mono">{resource}</span>
              <span className="text-xs text-muted-foreground">
                {selectedCount}/{group.length}
              </span>
            </label>

            <div className="ml-6 grid grid-cols-1 gap-1 lg:grid-cols-2">
              {group.map((permission) => (
                <label
                  key={permission.code}
                  className={cn(
                    "flex items-start gap-2 rounded-md px-2 py-1 text-sm",
                    disabled ? "opacity-60" : "hover:bg-accent/50",
                  )}
                >
                  <input
                    type="checkbox"
                    className="mt-0.5 size-4"
                    checked={selectedSet.has(permission.code)}
                    disabled={disabled}
                    onChange={(event) => toggle(permission.code, event.target.checked)}
                  />
                  <span className="min-w-0">
                    <span className="flex items-center gap-2">
                      <span className="font-mono text-xs">{permission.code}</span>
                      {permission.highRisk ? (
                        <Badge variant="destructive" className="text-[10px]">
                          高危
                        </Badge>
                      ) : null}
                    </span>
                    <span className="block text-xs text-muted-foreground">
                      {permission.description}
                    </span>
                  </span>
                </label>
              ))}
            </div>
          </div>
        );
      })}
    </div>
  );
}
