/**
 * 轻量安全 Markdown 解析器（纯 TypeScript，零外部依赖，零 dangerouslySetInnerHTML）。
 */

export type MarkdownInlineToken =
  | { type: "text"; value: string }
  | { type: "strong"; value: string }
  | { type: "code"; value: string };

export type MarkdownBlock =
  | { type: "heading"; level: 1 | 2 | 3; tokens: MarkdownInlineToken[] }
  | { type: "code"; language: string; content: string }
  | { type: "quote"; tokens: MarkdownInlineToken[] }
  | { type: "checklist"; items: Array<{ checked: boolean; tokens: MarkdownInlineToken[] }> }
  | { type: "ul"; items: MarkdownInlineToken[][] }
  | { type: "ol"; items: MarkdownInlineToken[][] }
  | { type: "paragraph"; tokens: MarkdownInlineToken[] };

export interface MarkdownSnippet {
  key: string;
  label: string;
  template: string;
}

export const MARKDOWN_SNIPPETS: readonly MarkdownSnippet[] = [
  { key: "heading", label: "标题", template: "\n## 标题\n" },
  { key: "bold", label: "粗体", template: "**重点内容**" },
  { key: "list", label: "列表", template: "\n- 条目一\n- 条目二\n" },
  { key: "checklist", label: "清单", template: "\n- [ ] 待验收项\n" },
  { key: "code", label: "代码块", template: "\n```\n代码或命令\n```\n" },
];

export function parseInlineMarkdown(line: string): MarkdownInlineToken[] {
  const tokens: MarkdownInlineToken[] = [];
  const pattern = /(\*\*[^*]+\*\*|`[^`]+`)/g;
  let lastIndex = 0;
  let match: RegExpExecArray | null;

  while ((match = pattern.exec(line)) !== null) {
    if (match.index > lastIndex) {
      tokens.push({ type: "text", value: line.slice(lastIndex, match.index) });
    }
    const raw = match[0];
    if (raw.startsWith("**") && raw.endsWith("**")) {
      tokens.push({ type: "strong", value: raw.slice(2, -2) });
    } else if (raw.startsWith("`") && raw.endsWith("`")) {
      tokens.push({ type: "code", value: raw.slice(1, -1) });
    }
    lastIndex = match.index + raw.length;
  }

  if (lastIndex < line.length) {
    tokens.push({ type: "text", value: line.slice(lastIndex) });
  }
  return tokens.length === 0 ? [{ type: "text", value: line }] : tokens;
}

export function parseMarkdownBlocks(source: string): MarkdownBlock[] {
  const lines = source.replace(/\r\n/g, "\n").split("\n");
  const blocks: MarkdownBlock[] = [];
  let i = 0;

  while (i < lines.length) {
    const raw = lines[i];
    const trimmed = raw.trim();

    if (trimmed === "") {
      i++;
      continue;
    }

    if (trimmed.startsWith("```")) {
      const language = trimmed.slice(3).trim();
      const codeLines: string[] = [];
      i++;
      while (i < lines.length && !lines[i].trim().startsWith("```")) {
        codeLines.push(lines[i]);
        i++;
      }
      if (i < lines.length) {
        i++;
      }
      blocks.push({ type: "code", language, content: codeLines.join("\n") });
      continue;
    }

    const headingMatch = /^(#{1,3})\s+(.+)$/.exec(trimmed);
    if (headingMatch) {
      blocks.push({
        type: "heading",
        level: headingMatch[1].length as 1 | 2 | 3,
        tokens: parseInlineMarkdown(headingMatch[2]),
      });
      i++;
      continue;
    }

    if (trimmed.startsWith("> ")) {
      const quoteLines: string[] = [];
      while (i < lines.length && lines[i].trim().startsWith("> ")) {
        quoteLines.push(lines[i].trim().slice(2));
        i++;
      }
      blocks.push({ type: "quote", tokens: parseInlineMarkdown(quoteLines.join(" ")) });
      continue;
    }

    if (/^- \[[ xX]\] /.test(trimmed)) {
      const items: Array<{ checked: boolean; tokens: MarkdownInlineToken[] }> = [];
      while (i < lines.length && /^- \[[ xX]\] /.test(lines[i].trim())) {
        const line = lines[i].trim();
        items.push({
          checked: line[3].toLowerCase() === "x",
          tokens: parseInlineMarkdown(line.slice(6)),
        });
        i++;
      }
      blocks.push({ type: "checklist", items });
      continue;
    }

    if (/^[-*]\s+/.test(trimmed)) {
      const items: MarkdownInlineToken[][] = [];
      while (i < lines.length && /^[-*]\s+/.test(lines[i].trim())) {
        items.push(parseInlineMarkdown(lines[i].trim().replace(/^[-*]\s+/, "")));
        i++;
      }
      blocks.push({ type: "ul", items });
      continue;
    }

    if (/^\d+\.\s+/.test(trimmed)) {
      const items: MarkdownInlineToken[][] = [];
      while (i < lines.length && /^\d+\.\s+/.test(lines[i].trim())) {
        items.push(parseInlineMarkdown(lines[i].trim().replace(/^\d+\.\s+/, "")));
        i++;
      }
      blocks.push({ type: "ol", items });
      continue;
    }

    const paraLines: string[] = [];
    while (
      i < lines.length &&
      lines[i].trim() !== "" &&
      !lines[i].trim().startsWith("```") &&
      !/^(#{1,3})\s+/.test(lines[i].trim()) &&
      !lines[i].trim().startsWith("> ") &&
      !/^[-*]\s+/.test(lines[i].trim()) &&
      !/^\d+\.\s+/.test(lines[i].trim())
    ) {
      paraLines.push(lines[i].trim());
      i++;
    }
    blocks.push({ type: "paragraph", tokens: parseInlineMarkdown(paraLines.join("\n")) });
  }

  return blocks;
}
