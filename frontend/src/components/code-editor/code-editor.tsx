/**
 * 共享代码编辑器（等宽 `textarea` + 静态行号栏）。
 *
 * ## ⚠️⚠️ 它是「代码编辑器」这一形状的**唯一之家**（`ROADMAP` TD-15）
 *
 * 上提的由来：M17（`QueryPage` 的 SQL 编辑器）先有了一份，M14（`PipelineDetailPage`
 * 的 YAML 编辑器）需要**同形**的第二份 —— 按纪律趁第 2 份还没写出来时上提
 * （TD-12/13/14 的同款处置），而不是复制一份改改。
 *
 * 「同形」的判据就是本文件里的三样东西（`frontend/src/guard/code-editor-single-home.test.ts`
 * 逐条钉住，任何模块里再长出一份都会红）：
 * 1. 行号栏（`select-none` + `font-mono` 同行）；
 * 2. `spellCheck={false}`（代码不是自然语言，拼写红线是噪声）；
 * 3. 等宽字体 + 固定行高（`leading-5` = 20px）—— 行号与文本必须对齐。
 *
 * ## ⚠️ 只做「编辑」，不做「校验」
 *
 * 本组件**不知道** YAML / SQL 的语法，也不做任何客户端预检：
 * 语法校验是**第二份实现**（必然与后端漂移）—— 后端失败时把 message（含行 / 列）直出，
 * 由调用方渲染（`07-ui-pages.md` §4.2 逐字）。
 *
 * ## ⚠️ 行号栏随滚动同步（上提时顺手修的既有缺陷）
 *
 * M17 的原始写法把行号栏与 textarea 并排放在 `overflow-hidden` 的容器里，
 * 但**没有监听 textarea 的滚动** —— 长文滚动后行号就错位了（行号停在原地）。
 * 这里用 `transform: translateY(-scrollTop)` 让行号栏跟随（比 `scrollTop` 赋值更可靠：
 * 不依赖「`overflow: hidden` 元素能否被程序化滚动」这一浏览器细节）。
 *
 * ⚠️ 行号栏的**内边距放在被平移的内层**（不是外层）：外层的裁剪发生在 padding 边
 * —— 若 padding 留在外层，平移后第一行会从 padding 区域漏出来。
 */
import { useMemo, useRef, useState, type CSSProperties, type KeyboardEvent } from "react";

/** 行高（px）—— 行号栏与 textarea 必须同值（Tailwind `leading-5` = 1.25rem = 20px）。 */
const LINE_HEIGHT_PX = 20;

/** 默认最小高度（px）—— M17 的 SQL 编辑器用 160；M14 的 YAML 用 480。 */
const DEFAULT_MIN_HEIGHT = 160;

export interface CodeEditorProps {
  /** 受控值。 */
  value: string;
  /** 变更回调。 */
  onChange: (value: string) => void;
  /**
   * 最小高度（px）。
   *
   * ⚠️ 用**数字**而不是 Tailwind 类：M17 是 160、M14 是 480，
   * 传类名会让「谁是默认值」变得不可知（且类名无法拼接）。
   */
  minHeight?: number;
  /** 占位文案（可含换行 —— 与原生 textarea 一致）。 */
  placeholder?: string;
  /**
   * 只读档。
   *
   * ⚠️ 「禁用 + 说明」的场景用它（`07-ui-pages.md` §4.3：用户**看得见**内容、
   * 但不该动它）——「不渲染」是另一回事（内容本身是必要的可见事实）。
   */
  disabled?: boolean;
  /** textarea 的 id（配合 `<Label htmlFor>`）。 */
  id?: string;
  /** 无障碍标签（无可见 label 时给）。 */
  ariaLabel?: string;
  /** 外层容器类名。 */
  className?: string;
  /** 额外样式（外层容器）。 */
  style?: CSSProperties;
}

/**
 * 等宽代码编辑器（等宽 `textarea` + 静态行号栏，行号随滚动同步）。
 *
 * @param props 见 {@link CodeEditorProps}
 * @returns 编辑器
 */
export function CodeEditor({
  value,
  onChange,
  minHeight = DEFAULT_MIN_HEIGHT,
  placeholder,
  disabled = false,
  id,
  ariaLabel,
  className,
  style,
}: CodeEditorProps) {
  const gutterRef = useRef<HTMLDivElement>(null);
  /** textarea 的滚动位置（行号栏据此平移）。 */
  const [scrollTop, setScrollTop] = useState(0);

  const lineCount = useMemo(() => value.split("\n").length, [value]);

  const handleKeyDown = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    if (event.key !== "Tab" || disabled) {
      return;
    }
    event.preventDefault();
    const target = event.currentTarget;
    const start = target.selectionStart;
    const end = target.selectionEnd;
    if (!event.shiftKey) {
      const next = `${value.slice(0, start)}  ${value.slice(end)}`;
      onChange(next);
      requestAnimationFrame(() => {
        target.selectionStart = start + 2;
        target.selectionEnd = start + 2;
      });
      return;
    }
    const lineStart = value.lastIndexOf("\n", start - 1) + 1;
    if (value.slice(lineStart, lineStart + 2) === "  ") {
      const next = `${value.slice(0, lineStart)}${value.slice(lineStart + 2)}`;
      onChange(next);
      requestAnimationFrame(() => {
        target.selectionStart = Math.max(lineStart, start - 2);
        target.selectionEnd = Math.max(lineStart, end - 2);
      });
    }
  };

  return (
    <div className={`flex overflow-hidden rounded-md border ${className ?? ""}`} style={style}>
      {/* 行号栏（⚠️ `select-none` + `font-mono` 同行 —— TD-15 守卫扫的就是这一行） */}
      <div
        aria-hidden
        className="bg-muted text-muted-foreground select-none overflow-hidden font-mono text-xs leading-5"
      >
        <div
          ref={gutterRef}
          className="px-2 py-3 text-right"
          style={{ transform: `translateY(${-scrollTop}px)` }}
        >
          {Array.from({ length: lineCount }, (_, index) => (
            <div key={index} style={{ height: LINE_HEIGHT_PX }}>
              {index + 1}
            </div>
          ))}
        </div>
      </div>
      <textarea
        id={id}
        aria-label={ariaLabel}
        className="flex-1 resize-y px-3 py-3 font-mono text-sm leading-5 outline-none disabled:opacity-70"
        style={{ minHeight }}
        placeholder={placeholder}
        spellCheck={false}
        disabled={disabled}
        value={value}
        onChange={(event) => onChange(event.target.value)}
        onKeyDown={handleKeyDown}
        onScroll={(event) => setScrollTop(event.currentTarget.scrollTop)}
      />
    </div>
  );
}
