import { useState } from "react";

import { cn } from "@/lib/utils";

import {
  MARKDOWN_SNIPPETS,
  parseMarkdownBlocks,
  type MarkdownInlineToken,
} from "./markdown-parser";

export interface MarkdownEditorProps {
  id?: string;
  value: string;
  onChange: (next: string) => void;
  placeholder?: string;
  disabled?: boolean;
  className?: string;
  minHeightClass?: string;
}

/**
 * 共享 Markdown 编辑器（编辑 / 预览双模式 + 常用语法快捷插入）。
 *
 * 预览采用纯 React 节点渲染（不使用 dangerouslySetInnerHTML），避免 XSS 风险。
 */
export function MarkdownEditor({
  id,
  value,
  onChange,
  placeholder,
  disabled = false,
  className,
  minHeightClass = "min-h-28",
}: MarkdownEditorProps) {
  const [mode, setMode] = useState<"write" | "preview">("write");

  const insertSnippet = (template: string) => {
    if (disabled) {
      return;
    }
    const next = value ? `${value}${template}` : template.trimStart();
    onChange(next);
    setMode("write");
  };

  return (
    <div className={cn("overflow-hidden rounded-md border border-input bg-background", className)}>
      <div className="flex flex-wrap items-center justify-between gap-2 border-b bg-muted/40 px-2 py-1.5">
        <div className="flex items-center gap-1" role="tablist" aria-label="Markdown 模式">
          <button
            type="button"
            role="tab"
            aria-selected={mode === "write"}
            onClick={() => setMode("write")}
            className={cn(
              "rounded px-2 py-0.5 text-xs transition-colors",
              mode === "write"
                ? "bg-background font-medium text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
          >
            编辑
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={mode === "preview"}
            onClick={() => setMode("preview")}
            className={cn(
              "rounded px-2 py-0.5 text-xs transition-colors",
              mode === "preview"
                ? "bg-background font-medium text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
          >
            预览
          </button>
        </div>

        {mode === "write" && !disabled ? (
          <div className="flex flex-wrap items-center gap-1">
            {MARKDOWN_SNIPPETS.map((snippet) => (
              <button
                key={snippet.key}
                type="button"
                onClick={() => insertSnippet(snippet.template)}
                className="rounded px-1.5 py-0.5 text-xs text-muted-foreground hover:bg-accent hover:text-foreground"
              >
                {snippet.label}
              </button>
            ))}
          </div>
        ) : null}
      </div>

      {mode === "write" ? (
        <textarea
          id={id}
          value={value}
          disabled={disabled}
          placeholder={placeholder}
          onChange={(event) => onChange(event.target.value)}
          className={cn(
            "w-full resize-y bg-transparent px-3 py-2 text-sm outline-none placeholder:text-muted-foreground disabled:cursor-not-allowed disabled:opacity-50",
            minHeightClass,
          )}
        />
      ) : (
        <div className={cn("space-y-2 px-3 py-2 text-sm", minHeightClass)}>
          {value.trim() === "" ? (
            <p className="text-xs text-muted-foreground">暂无内容可预览</p>
          ) : (
            <MarkdownPreview content={value} />
          )}
        </div>
      )}
    </div>
  );
}

function renderInline(tokens: MarkdownInlineToken[]) {
  return tokens.map((token, idx) => {
    if (token.type === "strong") {
      return <strong key={idx}>{token.value}</strong>;
    }
    if (token.type === "code") {
      return (
        <code key={idx} className="rounded bg-muted px-1 py-0.5 font-mono text-xs">
          {token.value}
        </code>
      );
    }
    return <span key={idx}>{token.value}</span>;
  });
}

export function MarkdownPreview({ content }: { content: string }) {
  const blocks = parseMarkdownBlocks(content);
  return (
    <div className="space-y-2 leading-relaxed">
      {blocks.map((block, index) => {
        if (block.type === "heading") {
          const sizeClass =
            block.level === 1
              ? "text-base font-semibold"
              : block.level === 2
                ? "text-sm font-semibold"
                : "text-sm font-medium";
          return (
            <p key={index} className={sizeClass}>
              {renderInline(block.tokens)}
            </p>
          );
        }
        if (block.type === "code") {
          return (
            <pre key={index} className="overflow-x-auto rounded-md bg-muted p-2 font-mono text-xs">
              <code>{block.content}</code>
            </pre>
          );
        }
        if (block.type === "quote") {
          return (
            <blockquote
              key={index}
              className="border-l-2 border-muted-foreground/40 pl-3 text-muted-foreground"
            >
              {renderInline(block.tokens)}
            </blockquote>
          );
        }
        if (block.type === "checklist") {
          return (
            <ul key={index} className="space-y-1">
              {block.items.map((item, itemIdx) => (
                <li key={itemIdx} className="flex items-start gap-2">
                  <input type="checkbox" readOnly checked={item.checked} className="mt-1" />
                  <span className={item.checked ? "line-through text-muted-foreground" : undefined}>
                    {renderInline(item.tokens)}
                  </span>
                </li>
              ))}
            </ul>
          );
        }
        if (block.type === "ul") {
          return (
            <ul key={index} className="list-disc space-y-1 pl-5">
              {block.items.map((item, itemIdx) => (
                <li key={itemIdx}>{renderInline(item)}</li>
              ))}
            </ul>
          );
        }
        if (block.type === "ol") {
          return (
            <ol key={index} className="list-decimal space-y-1 pl-5">
              {block.items.map((item, itemIdx) => (
                <li key={itemIdx}>{renderInline(item)}</li>
              ))}
            </ol>
          );
        }
        return (
          <p key={index} className="whitespace-pre-wrap">
            {renderInline(block.tokens)}
          </p>
        );
      })}
    </div>
  );
}
