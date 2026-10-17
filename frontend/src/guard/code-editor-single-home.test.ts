import { readFileSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

/**
 * ⚠️⚠️ **代码编辑器的「单一之家」守卫**（`ROADMAP` TD-15）。
 *
 * ## 它防的是什么
 *
 * 「等宽 `textarea` + 静态行号栏 + `spellCheck={false}`」这一形状在 M17（`QueryPage`
 * 的 SQL 编辑器）先有一份；M14（`PipelineDetailPage` 的 YAML 编辑器）需要**同形**的
 * 第二份 —— 按纪律上提到 `@/components/code-editor/`，而不是「复制一份改改」。
 *
 * ⚠️ 这类「上提」**不会自己保持**：下一个人完全可以再复制一份 ——
 * 编译通过、行为看起来正常、**没有任何测试会红**。
 * 因此本测试从源码层面钉住：**除共享层外，全仓不得出现这两种惯用写法**。
 *
 * ## 扫的两个模式（就是「同形」的判据）
 *
 * 1. 行号栏：**同一行**同时出现 `select-none` 与 `font-mono`
 *    （M17 的原写法：`bg-muted ... select-none px-2 py-3 text-right font-mono text-xs leading-5`）；
 * 2. `spellCheck`（`spellCheck={false}`）。
 *
 * ⚠️ **先滤注释行**：注释里提到这两个词（例如说明「守卫扫的就是这一行」）不该算命中
 * （`MEMORY.md` 5.1「守卫断言『源码里有某行』先滤注释行」）。
 *
 * ## ⚠️ 扫描的边界（如实登记 —— `MEMORY.md` 5.11）
 *
 * 本守卫覆盖的是**它扫的那些写法**，不是「代码编辑器这一类缺陷」：
 * 换一种类组合自造行号栏（例如把 `font-mono` 写在 style 里、或用 `tabular-nums`）
 * **扫不到**。它是「零误报起步」的实用守卫，不是完备性证明。
 */

/** 共享层只允许出现在这个目录下。 */
const SHARED_DIR = join("components", "code-editor");

/** 共享层必须真的定义这个形状（防「两边都空」的假绿）。 */
const SHARED_FILE = join("components", "code-editor", "code-editor.tsx");

/**
 * 去掉整行注释后的源码行。
 *
 * @param content 文件内容
 * @returns 逐行（已剔除整行注释与空行）
 */
function codeLines(content: string): string[] {
  return content
    .split("\n")
    .map((line) => line.trim())
    .filter((line) => line !== "")
    .filter(
      (line) =>
        !line.startsWith("//") &&
        !line.startsWith("*") &&
        !line.startsWith("/*") &&
        !line.startsWith("{/*"),
    );
}

/** 递归列出 `src` 下的源码文件（`.ts` / `.tsx`，排除测试文件）。 */
function sourceFiles(dir: string): string[] {
  const found: string[] = [];
  for (const entry of readdirSync(dir)) {
    const path = join(dir, entry);
    if (statSync(path).isDirectory()) {
      found.push(...sourceFiles(path));
    } else if ((entry.endsWith(".ts") || entry.endsWith(".tsx")) && !entry.includes(".test.")) {
      found.push(path);
    }
  }
  return found;
}

describe("TD-15：代码编辑器只有一个家", () => {
  const SRC_DIR = join(process.cwd(), "src");
  const files = sourceFiles(SRC_DIR);

  it("⚠️ 扫描范围非空（路径写错会让下面的断言恒为真、看起来和『很干净』一样）", () => {
    expect(files.length).toBeGreaterThan(100);
  });

  it("⚠️ 共享层确实定义了这两个形状（防上面那条因『两边都空』而假绿）", () => {
    const shared = readFileSync(join(SRC_DIR, SHARED_FILE), "utf8");
    const lines = codeLines(shared);
    expect(
      lines.some((line) => line.includes("select-none") && line.includes("font-mono")),
      "共享层应有行号栏（select-none 与 font-mono 同行）",
    ).toBe(true);
    expect(
      lines.some((line) => line.includes("spellCheck")),
      "共享层应有 spellCheck",
    ).toBe(true);
  });

  it("⚠️⚠️ 除共享层外，全仓不得出现行号栏写法或 spellCheck", () => {
    const offenders: string[] = [];
    for (const file of files) {
      const relative = file.slice(SRC_DIR.length + 1).replaceAll("\\", "/");
      if (relative.startsWith(`${SHARED_DIR.replaceAll("\\", "/")}/`)) {
        continue; // 共享层 = 家
      }
      const lines = codeLines(readFileSync(file, "utf8"));
      lines.forEach((line, index) => {
        const isGutter = line.includes("select-none") && line.includes("font-mono");
        const hasSpellCheck = line.includes("spellCheck");
        if (isGutter || hasSpellCheck) {
          offenders.push(
            `${relative}:${index + 1}（${isGutter ? "行号栏写法" : ""}${
              isGutter && hasSpellCheck ? " + " : ""
            }${hasSpellCheck ? "spellCheck" : ""}）`,
          );
        }
      });
    }

    expect(
      offenders,
      "代码编辑器的家是 @/components/code-editor/code-editor.tsx —— 不要在页面里再写一份（TD-15）",
    ).toEqual([]);
  });
});
