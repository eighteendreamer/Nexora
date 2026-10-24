import { Button } from "@/components/ui/button";

/**
 * 列表页统一翻页控件（实施文档 §35 `Pagination` 的实际落点）。
 *
 * <h2>⚠️ 它解决的问题（2026-10-25）</h2>
 * <p>§35 把 {@code Pagination} 列进「优先使用 shadcn/ui」的清单，但仓库里没有它，
 * 于是 **13 处各自实现**了「上一页 / 下一页」（9 个模块），且**已经分叉**：
 *
 * <table border="1">
 *   <caption>实测到的分叉</caption>
 *   <tr><th>维度</th><th>分叉</th></tr>
 *   <tr><td>上一页的下限兜底</td>
 *       <td>一半用 {@code Math.max(1, page - 1)}，另一半直接 {@code page - 1}
 *           —— 后者在 {@code page} 已为 1 时（理论上被 {@code disabled} 挡住）
 *           会先算出 0 再被 clamp，**两种写法的「谁负责不越界」不一致**</td></tr>
 *   <tr><td>下一页的边界判据</td>
 *       <td>{@code page * pageSize >= total} / {@code pageNumber * data.pageSize >= data.total}
 *           / 依赖 {@code totalPages} —— 三种来源，其中一种在 {@code data} 未加载时
 *           **恒为 disabled**（表达的是「还没拿到数据」而不是「没有下一页」）</td></tr>
 *   <tr><td>视觉</td>
 *       <td>多数用 shadcn {@code Button}，**两处（testcase）手写**
 *           {@code className="rounded border px-3 py-1 disabled:opacity-50"}</td></tr>
 *   <tr><td>文案</td><td>{@code 共 N 条 · 第 P 页} / {@code 共 N 条 · 第 P / T 页} / {@code 共 N 台}</td></tr>
 * </table>
 *
 * <p>⇒ 违反 `AGENTS.md`「同一规则 … 只能有一个可信实现」。
 * 本组件把这些语义收成一处：**边界由本组件自己按 {@code total} 判**，
 * 调用方只交「当前页 / 每页条数 / 总数 / 翻页回调」。
 *
 * <h2>⚠️ 为什么不用 {@code components/ui/pagination.tsx} 的 {@code PaginationLink} 当按钮</h2>
 * <p>官方那套是 {@code <a>}（配合路由跳转）。本平台的翻页是**受控 state**
 * （页码在 React state 里，不是 URL），因此这里用 {@link Button} —— 语义正确优先于形状统一。
 * 两者都保留（原语在 {@code ui/}，受控控件在本文件）。
 *
 * <h2>⚠️ 边界语义（三条，与老实现对齐）</h2>
 * <ol>
 *   <li><b>第一页不可再上一页</b>：{@code page <= 1} ⇒ 禁用；</li>
 *   <li><b>最后一页不可再下一页</b>：{@code page * pageSize >= total} ⇒ 禁用。
 *       ⚠️ 判据用「本页末尾是否已覆盖 total」而**不是** {@code totalPages}：
 *       前者在 {@code total} 变化（如删除了一行）时**立刻**正确，
 *       后者依赖调用方先算对 {@code totalPages}（两者不一致时表现为「能点但翻不动」）；</li>
 *   <li>⚠️ <b>数据未加载时不假装「有下一页」</b>：{@code loading=true} ⇒ 下一页禁用
 *       （老实现里有几处把 {@code !data} 折进同一条判据，结果「加载中」与
 *       「没有下一页」不可区分 —— 用户看到按钮灰着却不知道在等谁）。</li>
 * </ol>
 *
 * @param props 见 {@link ListPaginationProps}
 */
export interface ListPaginationProps {
  /** 当前页，**从 1 开始**（与 §45 的 `PageResult.page` 一致）。 */
  page: number;
  /** 每页条数（与 §45 的 `PageResult.pageSize` 一致）。 */
  pageSize: number;
  /** 总条数（与 §45 的 `PageResult.total` 一致）。 */
  total: number;
  /** 翻页回调，参数是**目标页**（已做过下限保护）。 */
  onChange: (page: number) => void;
  /** 数据是否在加载；为 `true` 时两个按钮都禁用。 */
  loading?: boolean;
  /**
   * 计数单位，默认「条」。
   *
   * ⚠️ 老实现里出现过「台」（服务器列表）与「条」两种 —— 故保留这一个可调项，
   * 但**只允许改单位**（文案结构固定为「共 N <单位> · 第 P 页」，
   * 避免又长出三种句式）。
   */
  unit?: string;
  /**
   * 是否在页码后附加总页数（「第 P / T 页」）。
   *
   * ⚠️ 老实现里两种句式都有（{@code · 第 P 页} 与 {@code · 第 P / T 页}）。
   * 总页数由 {@code total / pageSize} **在本组件内推导**，不让调用方各算一遍
   * —— 否则「向上取整」这件事又会有多份实现（老实现里确实有调用方把
   * {@code totalPages} 自己算出来传进来）。
   */
  showTotalPages?: boolean;
  /**
   * 是否显示「第 P 页」。
   *
   * ⚠️ 老实现里有两种：多数显示页号，**服务器列表只显示「共 N 台」**。
   * 为让迁移「行为一字不变」而保留此项（默认 {@code true}）。
   */
  showPage?: boolean;
  /** 统计文本是否附加在控件左侧之外的位置（默认附在控件内，右对齐）。 */
  className?: string;
}

/**
 * 统一翻页控件。
 *
 * @param props 见 {@link ListPaginationProps}
 */
export function ListPagination({
  page,
  pageSize,
  total,
  onChange,
  loading = false,
  unit = "条",
  showTotalPages = false,
  showPage = true,
  className,
}: ListPaginationProps) {
  const atFirst = page <= 1;
  // ⚠️ 下一页的判据：本页末尾是否已覆盖 total（见类注释第 2 条）
  const atLast = page * pageSize >= total;
  const disabled = loading;
  // 总页数在此推导（见 `showTotalPages` 的说明：不让调用方各算一遍）
  const totalPages = pageSize > 0 ? Math.ceil(total / pageSize) : 0;

  return (
    <div className={className ?? "flex items-center justify-between"}>
      <span className="text-xs text-muted-foreground">
        共 {total} {unit}
        {showPage ? ` · 第 ${page}${showTotalPages ? ` / ${totalPages}` : ""} 页` : ""}
      </span>
      <div className="flex gap-2">
        <Button
          size="sm"
          variant="outline"
          // ⚠️ 边界由本组件负责（老实现里一半靠 `Math.max` 兜底、一半靠 `disabled`）
          disabled={disabled || atFirst}
          onClick={() => onChange(Math.max(1, page - 1))}
        >
          上一页
        </Button>
        <Button
          size="sm"
          variant="outline"
          disabled={disabled || atLast}
          onClick={() => onChange(page + 1)}
        >
          下一页
        </Button>
      </div>
    </div>
  );
}
