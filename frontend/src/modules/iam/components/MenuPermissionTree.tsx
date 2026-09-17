/**
 * 菜单权限树（多选）。
 *
 * <p>菜单只决定「谁能看见」，不决定能做什么——能力仍由权限点决定。
 * 勾选结果是菜单 **code** 集合，对应后端 `PUT /roles/{id}/menus` 的全量替换语义。
 *
 * <p>刻意不用菜单 id：id 会随菜单重建变化，用它保存的角色配置会在重建后静默失效。
 *
 * <p>父节点勾选不会自动勾选子节点：菜单的可见性是逐项的，目录可见但子项不可见
 * 是合法配置（例如只放行「组织人员」下的企业列表，不放行员工页）。
 */
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

import type { MenuNode } from "../types";

interface MenuPermissionTreeProps {
  nodes: MenuNode[];
  selected: ReadonlySet<string>;
  onChange: (next: string[]) => void;
  disabled?: boolean;
  depth?: number;
}

export function MenuPermissionTree({
  nodes,
  selected,
  onChange,
  disabled = false,
  depth = 0,
}: MenuPermissionTreeProps) {
  const toggle = (code: string, checked: boolean) => {
    if (disabled) {
      return;
    }
    const next = new Set(selected);
    if (checked) {
      next.add(code);
    } else {
      next.delete(code);
    }
    onChange([...next]);
  };

  return (
    <ul className="space-y-1">
      {nodes.map((node) => (
        <li key={node.code}>
          <label
            className={cn(
              "flex items-center gap-2 rounded-md py-1 pr-2 text-sm",
              disabled ? "opacity-60" : "hover:bg-accent/50",
            )}
            style={{ paddingLeft: `${depth * 20 + 8}px` }}
          >
            <input
              type="checkbox"
              className="size-4"
              checked={selected.has(node.code)}
              disabled={disabled}
              onChange={(event) => toggle(node.code, event.target.checked)}
            />
            <span>{node.name}</span>
            <span className="font-mono text-xs text-muted-foreground">{node.code}</span>
            {node.path === null ? <Badge variant="outline">目录</Badge> : null}
          </label>

          {node.children.length > 0 ? (
            <MenuPermissionTree
              nodes={node.children}
              selected={selected}
              onChange={onChange}
              disabled={disabled}
              depth={depth + 1}
            />
          ) : null}
        </li>
      ))}
    </ul>
  );
}
