/**
 * 标签多选（**M10 自己的标签**）。
 *
 * ## ⚠️⚠️ 不能复用 M06 的 `useLabelList`
 *
 * `00-scope.md` D6：M06 的标签是**项目标签**，与 M10 的 `server_tag`
 * 是**两套**。复用会让「给服务器打标签」打出项目标签，
 * 而两者的 id 空间不同 —— **不会报错**，只会显示错误的标签名。
 *
 * ## ⚠️ 为什么不用 Radix 的 `Select` 做多选
 *
 * 它**不支持多选**。常见的替代是「Checkbox 列表 + DropdownMenu」，
 * 但那样在 jsdom 里测不到（`SelectContent` 关闭时不挂载，
 * M06 的 `ProjectLeadPicker` 已记录过这个坑）。
 *
 * 这里用**可切换的徽章按钮**：
 * ① 语义直白（点一下切换）；② 全部渲染在 DOM 里，**可测**；
 * ③ 标签数量是小的配置集（一个租户通常十几个），不需要虚拟化。
 */
import { Badge } from "@/components/ui/badge";
import { cn } from "cn";

import { useServerTagList } from "../hooks/use-server-groups-tags";

export interface ServerTagSelectProps {
  /** 已选中的标签标识。 */
  value: number[];
  /** 变更回调。 */
  onChange: (tagIds: number[]) => void;
  /** 是否禁用。 */
  disabled?: boolean;
  /** 是否只读（用于详情页展示）。 */
  readOnly?: boolean;
  /** 空态文案。 */
  emptyText?: string;
}

/**
 * 标签多选。
 *
 * @param props 组件属性
 */
export function ServerTagSelect({
  value,
  onChange,
  disabled = false,
  readOnly = false,
  emptyText = "还没有标签",
}: ServerTagSelectProps) {
  const { data: tags = [] } = useServerTagList();
  const selected = new Set(value);

  if (tags.length === 0) {
    return <span className="text-sm text-muted-foreground">{emptyText}</span>;
  }

  /**
   * 切换一个标签。
   *
   * @param tagId 标签标识
   */
  const toggle = (tagId: number) => {
    if (disabled || readOnly) {
      return;
    }
    const next = new Set(selected);
    if (next.has(tagId)) {
      next.delete(tagId);
    } else {
      next.add(tagId);
    }
    onChange([...next]);
  };

  return (
    <div className="flex flex-wrap gap-1.5">
      {tags.map((tag) => {
        const active = selected.has(tag.id);
        return (
          <button
            key={tag.id}
            type="button"
            aria-pressed={active}
            disabled={disabled || readOnly}
            onClick={() => toggle(tag.id)}
            className={cn(
              "rounded-4xl transition-opacity",
              !readOnly && !disabled && "cursor-pointer hover:opacity-80",
              readOnly && "cursor-default",
            )}
          >
            <Badge
              variant="outline"
              className={cn(
                active
                  ? "border-primary bg-primary/10 text-primary"
                  : "border-border text-muted-foreground",
              )}
              style={tag.color ? { borderColor: tag.color } : undefined}
            >
              {tag.name}
            </Badge>
          </button>
        );
      })}
    </div>
  );
}
