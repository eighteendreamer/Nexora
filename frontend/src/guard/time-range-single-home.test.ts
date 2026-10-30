import { existsSync, readFileSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

import * as shared from "@/components/time-range/time-range";
import * as auditQuery from "@/modules/audit/lib/audit-query";

/**
 * ⚠️⚠️ **时间范围选择器的「单一之家」守卫**（`ROADMAP` TD-14）。
 *
 * ## 它防的是什么
 *
 * 「预设 + 自定义 + 上限校验」这组规则在 M05（audit）一份、M12（监控）内联过一份
 * 「档位型」（**刻意不合并**——它的档位连着 `maxPoints`，是另一种概念）。
 * M13（日志）需要与 audit **同形**的一份 → 按纪律**上提到共享层**
 * （`@/components/time-range/`），而不是写第三份。
 *
 * ⚠️ 这类「上提」**不会自己保持**：下一个人完全可以「复制一份改改」——
 * 编译通过、行为看起来正常、**没有任何测试会红**。
 * 因此本测试从两个方向钉住：
 *
 * 1. **同一性**：audit 转发的必须是共享层的**同一批函数对象**（`toBe`）——
 *    防「转发被换成包装/副本」（TD-3 的 `role-levels.test.ts` 同一手法）；
 * 2. **源码扫描**：除共享层外，**全仓不得<u>定义</u>**这五个函数
 *    —— 防「第三份在别处长出来」。
 *
 * ## ⚠️ 扫描的边界（如实说明）
 *
 * - 扫的是「函数**定义**」（`function X` / `const X = (` 形态），不是「名字出现」——
 *   注释、import、调用**都会出现名字**，扫「出现」会全量误报；
 * - ⚠️ **monitor 的 `RANGE_PRESETS`（档位型）不在扫描范围** —— 它不定义这五个函数，
 *    且**刻意不合并**（形状相同 ≠ 概念相同）。**不要**把它改成「也扫掉」——
 *    那会误伤一个正确的设计（误报的守卫会被删掉）。
 */

/** 共享层只允许出现在这个目录下。 */
const SHARED_DIR = join("components", "time-range");

/** 这五个函数是「形状」——只能在共享层定义。 */
const SHAPE_FUNCTIONS = [
  "validateTimeRange",
  "rangeSpanDays",
  "presetRange",
  "toLocalInputValue",
  "fromLocalInputValue",
];

describe("TD-14：时间范围选择器只有一个家", () => {
  it("⚠️ audit 转发的就是共享层的同一批函数对象（不是包装、不是副本）", () => {
    // `toBe`（而不是 `toEqual`）：语义等价但**不是同一个对象**会在 TD-3 的
    // 「复制一份」事故里照样绿 —— 只有同一性断言能红。
    expect(auditQuery.presetRange).toBe(shared.presetRange);
    expect(auditQuery.validateTimeRange).toBe(shared.validateTimeRange);
    expect(auditQuery.rangeSpanDays).toBe(shared.rangeSpanDays);
    expect(auditQuery.toLocalInputValue).toBe(shared.toLocalInputValue);
    expect(auditQuery.fromLocalInputValue).toBe(shared.fromLocalInputValue);
  });

  it("⚠️ 共享层确实定义了这五个函数（防上面那条因『两边都空』而假绿）", () => {
    for (const name of SHAPE_FUNCTIONS) {
      expect(shared, `共享层应导出 ${name}`).toHaveProperty(name);
      expect(typeof (shared as Record<string, unknown>)[name]).toBe("function");
    }
  });

  it("⚠️⚠️ 除共享层外，modules/ 与其余组件**不得定义**这五个函数", () => {
    const SRC_DIR = join(process.cwd(), "src");
    const files = sourceFiles(SRC_DIR);

    // ⚠️ 非空守卫：路径写错会让下面那条断言**恒为真**，而看起来和「很干净」一样
    expect(files.length, "扫描范围不应为空（路径写错会假绿）").toBeGreaterThan(100);

    const offenders: string[] = [];
    for (const file of files) {
      const relative = file.slice(SRC_DIR.length + 1).replaceAll("\\", "/");
      if (relative.startsWith(`${SHARED_DIR.replaceAll("\\", "/")}/`)) {
        continue; // 共享层 = 家
      }
      const content = readFileSync(file, "utf8");
      for (const name of SHAPE_FUNCTIONS) {
        // 定义形态：`function X` / `const X = (` / `const X = function` / `const X = async`
        const definition = new RegExp(
          `(?:^|\\n)\\s*(?:export\\s+)?(?:async\\s+)?function\\s+${name}\\b` +
            `|(?:^|\\n)\\s*(?:export\\s+)?const\\s+${name}\\s*=\\s*(?:\\(|async|function)`,
        );
        if (definition.test(content)) {
          offenders.push(`${relative}（定义了 ${name}）`);
        }
      }
    }

    expect(
      offenders,
      `这五个函数的家是 @/components/time-range/time-range.ts —— 不要在模块里再定义一份（TD-14）`,
    ).toEqual([]);
  });

  /**
   * ⚠️ **组件本身也要同源**（用例 799）。
   *
   * 上面三条只钉住「五个纯函数」—— 一个**复制粘贴的 `TimeRangePicker` 组件**
   * （同样的 JSX、自己再实现一遍校验）能全部通过：它不定义那五个函数，
   * 只是从共享层 import 几个工具函数。
   * ⇒ 这里补两条：两侧都从共享层 import 组件 + 全仓只有共享层定义它。
   */
  it("⚠️ audit 与 log 两侧都从共享层 import TimeRangePicker（不是各写一份）", () => {
    const SRC_DIR = join(process.cwd(), "src");
    const consumers = [
      join("modules", "audit", "components", "AuditFilterBar.tsx"),
      join("modules", "log", "pages", "SearchPage.tsx"),
    ];

    for (const relative of consumers) {
      const file = join(SRC_DIR, relative);
      // ⚠️ 非空守卫：路径写错会让下面的断言**恒为真**
      expect(existsSync(file), `${relative} 应存在（路径写错会假绿）`).toBe(true);
      const content = readFileSync(file, "utf8");
      expect(
        content,
        `${relative} 应从 @/components/time-range/time-range-picker 引入 TimeRangePicker`,
      ).toMatch(
        /import\s*\{[^}]*\bTimeRangePicker\b[^}]*\}\s*from\s*"@\/components\/time-range\/time-range-picker"/,
      );
    }
  });

  it("⚠️ 除共享层外，没有第二处定义 TimeRangePicker 组件", () => {
    const SRC_DIR = join(process.cwd(), "src");
    const files = sourceFiles(SRC_DIR);
    expect(files.length, "扫描范围不应为空（路径写错会假绿）").toBeGreaterThan(100);

    const offenders: string[] = [];
    for (const file of files) {
      const relative = file.slice(SRC_DIR.length + 1).replaceAll("\\", "/");
      if (relative.startsWith(`${SHARED_DIR.replaceAll("\\", "/")}/`)) {
        continue; // 共享层 = 家
      }
      const content = readFileSync(file, "utf8");
      // 定义形态：`function TimeRangePicker`（含 `export` / `async`）
      if (/(?:^|\n)\s*(?:export\s+)?(?:async\s+)?function\s+TimeRangePicker\b/.test(content)) {
        offenders.push(relative);
      }
    }

    expect(
      offenders,
      "TimeRangePicker 的家是 @/components/time-range/time-range-picker.tsx —— 不要在模块里复制一份（TD-14 / 用例 799）",
    ).toEqual([]);
  });
});

/**
 * 递归列出 `src` 下的源码文件（`.ts` / `.tsx`，排除测试文件本身）。
 *
 * @param dir 目录
 * @returns 文件绝对路径
 */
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
