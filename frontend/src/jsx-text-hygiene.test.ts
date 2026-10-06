import { readFileSync, readdirSync, statSync } from "node:fs";
import { join, relative } from "node:path";
import { describe, expect, it } from "vitest";

/**
 * ⚠️ 一行的反引号是不是「JSX 文本 / 字符串里的字面反引号」（而不是模板字面量）。
 *
 * 判据（**启发式，但保守**）：一行里有成对的 `` `…` ``，且
 * - 不含 `${`（模板字面量的插值）；
 * - 第一个反引号**不是**被 `=` / `(` / `,` / `return` / `{` 直接引出
 *   （那些位置的反引号是模板字面量或 JSX 表达式里的模板字面量，**会正常求值**）。
 *
 * ⚠️ 保守方向的代价是**漏报**（假阴性）—— 那比误报可接受：
 * 误报的守卫会被加豁免或被删掉。
 *
 * @param line 一行
 * @returns 是字面反引号返回 {@code true}
 */
function hasLiteralBacktick(line: string): boolean {
  if (!/`[^`\n]+`/.test(line) || line.includes("${")) {
    return false;
  }
  const first = line.indexOf("`");
  const before = line.slice(0, first);
  return !/[=(,{]|\breturn\b/.test(before);
}

/**
 * ⚠️⚠️ **JSX 文本里不得出现 markdown 强调标记**（全仓守卫）。
 *
 * ## 为什么这条值得写成守卫测试
 *
 * JSX 的文本节点是**字面量** —— `<p>删除后**不可逆**</p>` 会**原样渲染**，
 * 用户看到的是 `删除后**不可逆**`（带星号），而不是加粗的「不可逆」。
 *
 * ⚠️ **它不报错**：编译通过、测试通过、界面也不崩 —— 只是文案里多了几个星号。
 * 因此**只能靠守卫测试或人眼发现**。
 *
 * ## ⚠️ 正确写法
 *
 * | 场景 | 写法 |
 * |---|---|
 * | JSX 文本 | `<strong>X</strong>`（**本仓库既有约定**） |
 * | **字符串表达式 / 字符串常量** | 只能**去掉**标记 —— 那里写不了 JSX（要写成 JSX 元素才行） |
 * | 命令 / 代码 | `<code className="font-mono">…</code>`，不是反引号 |
 *
 * ## ⚠️⚠️ 三处**刻意保留**的例外（**逐条说明，不要「顺手」改掉**）
 *
 * 1. **`已替换为 ***`**（`audit/RedactedHint.tsx`）——
 *    那是**脱敏占位符**（三个星号），不是 markdown。
 *    本测试的匹配式要求「`**` + 非星号内容 + `**`」，因此它**天然不匹配**；
 * 2. **`<code>**加粗**</code>`**（M07 / M08 的评论编辑器各一处）——
 *    它在**告诉用户「这里不支持 Markdown」**，因此**必须**显示字面上的 `**加粗**`。
 *    ⚠️ 把它「修」成 `<strong>` 会**改变语义**（从「展示语法」变成「应用语法」）；
 * 3. **多行 JSX 注释**（花括号里的块注释）—— 注释不渲染，改它没有意义。
 *    ⚠️ 本条**不能**把标记原样写进本注释 —— 块注释以「星号 + 斜杠」结尾，
 *    原样写出会**提前终止注释**，让整个文件变成语法错误（已踩过一次）。
 *
 * ⚠️ 因此**不要**把本测试的检查简化成「文件里不许出现 `**`」——
 * 那会误报上面三处，而「误报的守卫」会被加 `@SuppressWarnings` 或被删掉。
 *
 * ## 来历
 *
 * M11 交付时发现**自己模块 10 处 + 其余 5 个模块 24 处**（全仓 34 处）——
 * 属**既有缺陷**，已一并修掉，并把守卫从「只扫 M11」提升为**全仓**。
 */
describe("JSX 文本卫生：不得出现 markdown 强调标记", () => {
  const SRC_DIR = join(process.cwd(), "src");

  it("⚠️ 全仓 .tsx 的非注释行不得含 `**非星号**` 形态，也不得含**字面反引号**", () => {
    const offenders: string[] = [];

    for (const file of tsxFiles(SRC_DIR)) {
      if (file.endsWith(".test.tsx")) {
        continue;
      }
      let insideComment = false;

      readFileSync(file, "utf8")
        .split("\n")
        .forEach((line, index) => {
          const trimmed = line.trim();
          const opensComment = line.includes("{/*");
          const closesComment = line.includes("*/}");

          // 多行 JSX 注释 `{/* … */}` —— 里面的内容不渲染
          if (insideComment) {
            if (closesComment) {
              insideComment = false;
            }
            return;
          }
          if (opensComment) {
            if (!closesComment) {
              insideComment = true;
            }
            return;
          }

          // JSDoc 的 `*` / `/**`、行注释 `//`、单行 JSX 注释
          if (
            trimmed.startsWith("*") ||
            trimmed.startsWith("//") ||
            trimmed.startsWith("/*")
          ) {
            return;
          }
          // ⚠️ 例外 2：`<code>**加粗**</code>` 是**刻意展示 markdown 语法**
          if (line.includes("<code")) {
            return;
          }
          // ⚠️ 匹配式要求「** + 非星号内容 + **」——
          //    因此例外 1（脱敏占位符 `***`）天然不匹配
          // ⚠️ 反引号同理：JSX 文本与**字符串 prop** 里的反引号会**原样渲染**，
          //    用户看到的是 `` `nginx -T` ``（带反引号）。
          //    ⚠️ 它是**端到端联调**在真实浏览器里发现的（单测与类型检查都拦不住）。
          if (/\*\*[^*]+\*\*/.test(line) || hasLiteralBacktick(line)) {
            offenders.push(`${relative(process.cwd(), file)}:${index + 1}: ${trimmed}`);
          }
        });
    }

    expect(
      offenders,
      "JSX 文本用 <strong>X</strong>；字符串里只能去掉标记（写不了 JSX）",
    ).toEqual([]);
  });

  it("⚠️ 守卫本身要能发现东西（防「扫了个空目录所以永远绿」）", () => {
    // ⚠️ 与 `ResourceArchitectureTest` 的「目标包必须非空」自检同源：
    //    路径写错会让上面那条断言**恒为真**，而看起来和「很干净」一模一样
    expect(tsxFiles(SRC_DIR).length).toBeGreaterThan(50);
  });
});

/**
 * 递归列出目录下的 `.tsx` 文件。
 *
 * @param dir 目录
 * @returns 文件绝对路径
 */
function tsxFiles(dir: string): string[] {
  const found: string[] = [];
  for (const entry of readdirSync(dir)) {
    const path = join(dir, entry);
    if (statSync(path).isDirectory()) {
      found.push(...tsxFiles(path));
    } else if (entry.endsWith(".tsx")) {
      found.push(path);
    }
  }
  return found;
}
