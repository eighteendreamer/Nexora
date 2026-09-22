import { ChevronRight } from "lucide-react";
import { Link } from "react-router-dom";

import { parsePathIds } from "../lib/requirement-format";

/**
 * 需求祖先路径的面包屑（详情页用）。
 *
 * ## 为什么只显示 id 而不是祖先标题
 *
 * 详情响应里只有**物化路径**（`/12/7/78/`）与 `depth`，**没有祖先的标题**。
 * 要显示「史诗 A / 需求 B」就必须为每个祖先各发一次详情请求——`depth` 最多 3，
 * 也就是最多 2 次额外请求，但那是「为了一个面包屑而放大请求量」，
 * 且每一层都可能 404（祖先不可见时）。
 *
 * 因此这里**如实显示 id**（`需求 #12`），并在 `title` 里说明原因。
 * 有标题时（调用方从树数据里解析出了标题）就显示标题——树页有整棵树，
 * 那里能免费拿到标题。
 *
 * ## 当前节点不可点
 *
 * 末节点是当前页面，渲染成不可点的文本并加粗：让它可点会导致「点了没反应」，
 * 而用户会以为链接坏了。
 */
export interface RequirementPathBreadcrumbProps {
  /** 物化路径（详情响应的 `path`）；为空时整块不渲染。 */
  path: string | null;
  /** 当前需求 id（会被排除出可点祖先列表）。 */
  currentId: number;
  /** 当前需求标题。 */
  currentTitle: string;
  /** 祖先 id → 标题（可选，来自树数据）。 */
  titles?: ReadonlyMap<number, string>;
}

export function RequirementPathBreadcrumb({
  path,
  currentId,
  currentTitle,
  titles,
}: RequirementPathBreadcrumbProps) {
  const ids = parsePathIds(path).filter((id) => id !== currentId);
  if (ids.length === 0) {
    return null;
  }

  return (
    <nav
      className="flex flex-wrap items-center gap-1 text-xs text-muted-foreground"
      aria-label="需求层级"
    >
      <span className="shrink-0">层级：</span>
      {ids.map((id) => {
        const title = titles?.get(id);
        return (
          <span key={id} className="flex items-center gap-1">
            <Link to={`/requirements/${id}`} className="hover:underline" title={`需求标识 ${id}`}>
              {title ?? `需求 #${id}`}
            </Link>
            <ChevronRight className="size-3" aria-hidden />
          </span>
        );
      })}
      <span className="font-medium text-foreground">{currentTitle}</span>
      {ids.some((id) => titles?.get(id) === undefined) ? (
        <span className="ml-1 text-[11px]">
          （祖先标题未解析：详情响应只带层级路径的标识，不带祖先标题）
        </span>
      ) : null}
    </nav>
  );
}
