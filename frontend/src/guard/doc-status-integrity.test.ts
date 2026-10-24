import { existsSync, readFileSync } from "node:fs";
import path from "node:path";

import { describe, expect, it } from "vitest";

/**
 * 文档一致性守卫：**「待办清单」不得把 `OPEN-DECISIONS.md` 已标完成的条目再列为待办**。
 *
 * ## ⚠️⚠️ 为什么需要它（2026-10-24 实测）
 *
 * 核对 `docs/` 时发现**两份「待拍板清单」全部过期**：
 *
 * | 文档 | 最后更新 | 实际状态 |
 * |---|---|---|
 * | `DECISIONS-NEEDED.md` | 2026-09-23 | 列的 **5 项（O-21/O-14/O-16/O-19/M13）全部已解决** |
 * | `CHECKLIST.md` | 2026-09-27 | 「需要你拍板 **11 条**」→ **11 条全部已完成**，其中 **4 处勾选状态过期** |
 *
 * 具体错法（逐条对照权威表 + 实测）：
 * - `O-21` 标 `[ ]`，实为**已实现并端到端验证**；
 * - `O-22` 标「**【未修】**」，**实测已修**（`ProjectAccessGuard.java` 动态拼「员工当前状态为 X」）；
 * - `O-25 遗留` / `O-32`（标题自带「【已修】」）**却没勾选**。
 *
 * ⇒ **照着这两份清单决策，会去拍已经解决的事。**
 *
 * ## 为什么这条规则值得写成守卫
 *
 * ⚠️ **「待办清单」是最高危的过期文档** —— 它不像设计文档那样读到时会被对照代码，
 * 而是**直接被当指令执行**。而「下游清单没跟着回写」是**系统性**的：
 * 权威表（`OPEN-DECISIONS.md` 首表）当时是**准确**的，问题只在下游没同步。
 *
 * ## 判据（两条，都可机械判定）
 *
 * 1. **清单里勾选状态不得自相矛盾**：`### [ ]` 的标题里**不许**出现「已修/已完成/已实现/已解决」
 *    （那说明它做完了却没勾）。
 * 2. **不得与权威表冲突**：`OPEN-DECISIONS.md` 首表标了 ✅/已实现/已完成/已解决的编号，
 *    在 `CHECKLIST.md` 的待拍板章节里**必须是 `[x]`**。
 *
 * ⚠️ 判据只覆盖**可机械判定**的部分。像「某条其实实现了但文档没写」这种需要读代码才能判的，
 * 本守卫管不了 —— 那要靠人定期复核（已写进两份文档的头部提示）。
 */

function findRepoRoot(): string {
  let dir = process.cwd();
  for (;;) {
    if (
      existsSync(path.join(dir, "backend")) &&
      existsSync(path.join(dir, "frontend")) &&
      existsSync(path.join(dir, "docs"))
    ) {
      return dir;
    }
    const parent = path.dirname(dir);
    if (parent === dir) {
      throw new Error(
        `未找到仓库根目录（从 ${process.cwd()} 向上未发现同时含 backend/ frontend/ docs/ 的目录）`,
      );
    }
    dir = parent;
  }
}

const ROOT = findRepoRoot();
const CHECKLIST = path.join(ROOT, "docs", "CHECKLIST.md");
const DECISIONS_NEEDED = path.join(ROOT, "docs", "DECISIONS-NEEDED.md");
const OPEN_DECISIONS = path.join(ROOT, "docs", "OPEN-DECISIONS.md");

function read(file: string): string {
  return readFileSync(file, "utf8");
}

/** `OPEN-DECISIONS.md` 首表里**已标完成**的编号集合。 */
function completedCodes(): Set<string> {
  const text = read(OPEN_DECISIONS);
  // ⚠️ 权威表在「## 零、已拍板」章节内 —— 用章节边界取，
  //    不能「取第一个二级标题之前」（那是文档标题区，一条数据都没有）。
  //    实测第一版就是这么错的，被自己的「解析到 >5 条」断言拦住。
  const start = text.indexOf("## 零、");
  const nextSection = text.indexOf("\n## ", start + 4);
  const header = start < 0 ? "" : text.slice(start, nextSection < 0 ? undefined : nextSection);
  const done = new Set<string>();
  for (const line of header.split("\n")) {
    if (!line.trimStart().startsWith("|")) {
      continue;
    }
    // 形如：`| **O-21** | ... | 已实现并端到端验证 |`
    const codeMatch = line.match(/\b(O-\d+)(?:\s*遗留)?\b/);
    if (!codeMatch) {
      continue;
    }
    if (/✅|已实现|已完成|已解决/.test(line)) {
      done.add(codeMatch[1]);
    }
  }
  return done;
}

describe("文档一致性守卫（待办清单不得过期）", () => {
  it("防假绿：能解析到权威表的已完成条目", () => {
    const done = completedCodes();
    // ⚠️ 先断言「真的解析到了」—— 正则写错时 0 条，而「没有冲突」对空集合恒真
    expect(done.size, "权威表解析到 0 条已完成 —— 解析写错了？这道守卫会静默变绿").toBeGreaterThan(
      5,
    );
    expect(done.has("O-21"), "O-21 应被解析为已完成").toBe(true);
  });

  it("⚠️ CHECKLIST：未勾选的条目不许自称「已修/已完成/已实现/已解决」", () => {
    const lines = read(CHECKLIST).split("\n");
    const bad: string[] = [];
    for (const line of lines) {
      const match = line.match(/^###\s+\[( |x)\]\s+(\d+)\..*$/);
      if (!match || match[1] === "x") {
        continue;
      }
      if (/已修|已完成|已实现|已解决|✅/.test(line)) {
        bad.push(`第 ${match[2]} 项：${line.trim().slice(0, 90)}`);
      }
    }
    expect(
      bad,
      `⚠️ 这些条目**做完了却没勾选** —— 会让下一个人重复确认：\n${bad.join("\n")}`,
    ).toEqual([]);
  });

  it("⚠️ CHECKLIST：权威表已完成的编号，这里必须是 [x]", () => {
    const done = completedCodes();
    const text = read(CHECKLIST);
    // 只扫「需要你拍板」章节
    const start = text.indexOf("## 一、");
    const end = text.indexOf("\n## ", start + 4);
    const section = text.slice(start, end < 0 ? undefined : end);

    const notTicked: string[] = [];
    for (const match of section.matchAll(/^###\s+\[( |x)\]\s+(\d+)\.\s*(O-\d+)/gm)) {
      const [, tick, index, code] = match;
      if (tick !== "x" && done.has(code)) {
        notTicked.push(`第 ${index} 项 ${code}`);
      }
    }
    expect(
      notTicked,
      `⚠️ 权威表已标完成，但这份清单仍列为待拍板：${notTicked.join("、")}` +
        "\n⇒ 照着它决策会去拍**已经解决**的事。",
    ).toEqual([]);
  });

  it("⚠️ DECISIONS-NEEDED：整份文档若已全部完成，必须带头部警示", () => {
    const text = read(DECISIONS_NEEDED);
    const done = completedCodes();
    // 抓出该文档提到的 O 编号
    const mentioned = new Set([...text.matchAll(/\bO-\d+\b/g)].map((m) => m[0]));
    const allDone = mentioned.size > 0 && [...mentioned].every((code) => done.has(code));
    if (allDone) {
      expect(
        /已过期|历史存档|勿当待办/.test(text.slice(0, 1200)),
        "⚠️ 这份「待拍板清单」提到的编号**全部已完成**，但头部没有过期警示 —— " +
          "照着它决策会去拍已经解决的事",
      ).toBe(true);
    }
  });
});
