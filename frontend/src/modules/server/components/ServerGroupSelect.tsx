/**
 * 分组下拉。
 *
 * ## ⚠️ 为什么用一个 `__all__` 哨兵值而不是空串
 *
 * Radix 的 `SelectItem` **不接受空字符串的 `value`**（空串被保留给
 * 「清空选择」的语义，会抛运行时错误）。
 * 因此「全部分组」用一个显式哨兵，并在 `onChange` 里映射回 `null`。
 *
 * ## ⚠️ 分组**不是**权限维度
 *
 * `01-module-design.md` §2.8：可见性只有**两层**（租户 + 权限点）。
 * 因此这个下拉只影响**筛选**，不影响「能看到哪些服务器」。
 */
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { useServerGroups } from "../hooks/use-server-groups-tags";

/** 「全部」的哨兵值（Radix 不接受空串）。 */
export const ALL_GROUPS = "__all__";
/** 「未分组」的哨兵值（新建 / 编辑时允许取消分组）。 */
export const NO_GROUP = "__none__";

export interface ServerGroupSelectProps {
  /** 当前值（`null` 表示「全部」）。 */
  value: number | null;
  /** 变更回调。 */
  onChange: (groupId: number | null) => void;
  /** 控件 id（与 `Label` 的 `htmlFor` 对应）。 */
  id?: string;
  /** 是否显示「全部分组」（筛选用）；新建 / 编辑时传 `false`。 */
  includeAll?: boolean;
  /** 是否禁用。 */
  disabled?: boolean;
  /** 宽度类名。 */
  className?: string;
}

/**
 * 分组下拉。
 *
 * @param props 组件属性
 */
export function ServerGroupSelect({
  value,
  onChange,
  id,
  includeAll = true,
  disabled = false,
  className = "w-44",
}: ServerGroupSelectProps) {
  const { data: groups = [] } = useServerGroups();

  return (
    <Select
      value={value === null ? (includeAll ? ALL_GROUPS : NO_GROUP) : String(value)}
      onValueChange={(next) =>
        onChange(next === ALL_GROUPS || next === NO_GROUP ? null : Number(next))
      }
      disabled={disabled}
    >
      <SelectTrigger id={id} className={className}>
        <SelectValue placeholder="未分组" />
      </SelectTrigger>
      <SelectContent>
        {includeAll ? (
          <SelectItem value={ALL_GROUPS}>全部分组</SelectItem>
        ) : (
          <SelectItem value={NO_GROUP}>未分组</SelectItem>
        )}
        {groups.map((group) => (
          <SelectItem key={group.id} value={String(group.id)}>
            {group.name}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}
