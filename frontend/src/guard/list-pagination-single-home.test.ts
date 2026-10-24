/// <reference types="node" />
/**
 * **列表页翻页控件**的守卫（实施文档 §35 `Pagination` + `AGENTS.md`「同一规则只能有一个可信实现」）。
 *
 * <h2>⚠️ 为什么需要它</h2>
 * <p>§35「页面组件统一规则」把 {@code Pagination} 列在**优先使用 shadcn/ui** 的清单里，
 * 但仓库的 {@code components/ui/} 此前**没有它**，于是 **13 处各自实现**了
 * 「上一页 / 下一页」（涉及 9 个模块），且**已经分叉**（实测 2026-10-25）：
 *
 * <ul>
 *   <li>上一页的下限兜底：一半 {@code Math.max(1, page - 1)}、一半 {@code page - 1}；</li>
 *   <li>下一页的边界判据：{@code page * pageSize >= total} / {@code pageNumber * data.pageSize >= data.total}
 *       / 依赖调用方自算的 {@code totalPages} —— 三种来源；</li>
 *   <li>视觉：多数用 shadcn {@code Button}，**两处（testcase）手写**
 *       {@code className="rounded border px-3 py-1 disabled:opacity-50"}；</li>
 *   <li>文案标点：{@code 共 N 条 · 第 P 页} 与 {@code 共 N 条，第 P 页} 两种。</li>
 * </ul>
 *
 * <h2>⚠️ 它守的判据（照 {@code module-boundaries.test.ts} / TD-11 的范式）</h2>
 * <p><b>冻结现状 + 只防新增</b>：把当前尚存的重复实现逐条登记在 {@link REMAINING} 里，
 * 断言「扫到的每一处都已登记」且「登记的每一处仍然存在」。
 * <ul>
 *   <li>新增第 14 份翻页控件 ⇒ <b>红</b>（逼人改用 {@code @/components/list-pagination}）；</li>
 *   <li>某处迁移到共享组件后忘了清理登记 ⇒ <b>红</b>（防止台账变成化石）。</li>
 * </ul>
 *
 * <h2>⚠️ 为什么没有一次全改（如实说明）</h2>
 * <p>13 处里的**文案标点与边界写法各不相同**，而这些页面**零测试覆盖**
 * （实测：所属文件无一个 {@code .test.tsx}；e2e 脚本里也没有「上一页」字样）。
 * 一次性统一会**改动用户可见文案**且无法验证 ⇒ 采用 TD-11 的处置：
 * **上提共享组件 + 冻结台账 + 守卫防新增**，逐处按需迁移。
 * 已迁移的那处（{@code ServerListPage}，文案与语义可逐字保真）从台账里删掉即可。
 */
import { readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";
import process from "node:process";

import { describe, expect, it } from "vitest";

/**
 * 尚存的重复翻页实现（`AGENTS.md`「同一规则只能有一个可信实现」的债务台账）。
 *
 * ⚠️ **这是债务台账，不是「这些实现是对的」**。要清理某一条时：
 * 把它改用 {@code @/components/list-pagination}、从本表删掉、跑一遍测试
 * —— 守卫会告诉你有没有漏改。
 * ⚠️ 但**迁移前先确认文案能逐字保真**（这些页面没有测试，改文案是静默的行为变更）。
 */
const REMAINING: Readonly<Record<string, string>> = {
  "modules/database/pages/ConnectionsPage.tsx": "文案「共 N 条 · 第 P 页」；改文案需先补测试",
  "modules/database/pages/HistoryPage.tsx": "文案「共 N 条 · 第 P 页」；改文案需先补测试",
  "modules/requirement/components/RequirementChangeLogList.tsx": "文案带总页数「· 第 P / T 页」",
  "modules/requirement/components/RequirementCommentList.tsx": "文案带总页数「· 第 P / T 页」",
  "modules/resource/pages/ApplicationsPage.tsx": "文案「共 N 条，第 P 页」用**逗号**（不是 ·）",
  "modules/resource/pages/ProjectApplicationListPage.tsx": "文案「共 N 条，第 P 页」用**逗号**",
  "modules/resource/pages/ResourcesPage.tsx": "文案「共 N 条，第 P 页」用**逗号**",
  "modules/server/components/ServerCommandPanel.tsx": "只显示「共 N 条」，**无页号**",
  "modules/task/components/TaskChangeLogList.tsx": "文案带总页数「· 第 P / T 页」",
  "modules/task/components/TaskCommentList.tsx": "文案带总页数「· 第 P / T 页」",
  "modules/task/components/TaskWorkLogPanel.tsx": "文案带总页数「· 第 P / T 页」",
  "modules/testcase/pages/TestCasePoolPage.tsx": "⚠️ 手写 `<button>`（未用 shadcn）+ 逗号文案",
  "modules/testcase/pages/TestProjectDetailPage.tsx": "⚠️ 手写 `<button>`（未用 shadcn）+ 逗号文案",
};

/** 从 `frontend/src` 向上找仓库根。 */
function repoRoot(): string {
  let dir = process.cwd();
  for (let i = 0; i < 6; i += 1) {
    try {
      statSync(path.join(dir, "backend"));
      statSync(path.join(dir, "frontend"));
      return dir;
    } catch {
      dir = path.dirname(dir);
    }
  }
  throw new Error(`未找到仓库根目录（从 ${process.cwd()} 向上未找到 frontend/ 与 backend/）`);
}

function walk(dir: string): string[] {
  const out: string[] = [];
  const visit = (current: string): void => {
    for (const entry of readdirSync(current, { withFileTypes: true })) {
      const full = path.join(current, entry.name);
      if (entry.isDirectory()) {
        if (entry.name === "node_modules" || entry.name === "dist") {
          continue;
        }
        visit(full);
      } else if (entry.name.endsWith(".tsx") || entry.name.endsWith(".ts")) {
        if (entry.name.endsWith(".test.ts") || entry.name.endsWith(".test.tsx")) {
          continue;
        }
        out.push(full);
      }
    }
  };
  visit(dir);
  return out;
}

/** 带「上一页 / 下一页」的模块文件（相对路径，已排序）。 */
function filesWithPager(root: string): string[] {
  const src = path.join(root, "frontend", "src");
  return walk(path.join(src, "modules"))
    .filter((file) => {
      const source = readFileSync(file, "utf8");
      return source.includes("上一页") && source.includes("下一页");
    })
    .map((file) => path.relative(src, file).replace(/\\/g, "/"))
    .sort();
}

describe("列表页翻页控件（§35 Pagination）", () => {
  const root = repoRoot();
  const found = filesWithPager(root);

  it("扫描范围非空（路径写错 = 空匹配 = 全绿但没查）", () => {
    expect(found.length, "一个带翻页的模块文件都没扫到 —— 扫描路径写错了").toBeGreaterThan(3);
  });

  it("⚠️ 新增的翻页实现必须先接入共享组件（不许长第 15 份）", () => {
    const unregistered = found.filter((file) => REMAINING[file] === undefined);
    expect(
      unregistered,
      `以下文件自己实现了「上一页 / 下一页」但**没有登记** —— \n` +
        `请改用 \`@/components/list-pagination\`；若因文案无法逐字保真而暂缓，\n` +
        `把它登记进 REMAINING 并写明理由（须一手核实文案差异）：\n      ${unregistered.join("\n      ")}`,
    ).toEqual([]);
  });

  it("⚠️ 台账里没有失效条目（迁移完要同步清理，防台账变化石）", () => {
    const stale = Object.keys(REMAINING)
      .filter((file) => !found.includes(file))
      .sort();
    expect(
      stale,
      `以下登记已不再出现（可能已迁移到共享组件）—— 请从 REMAINING 删掉：${stale.join("、")}`,
    ).toEqual([]);
  });

  it("⚠️ 每条登记都必须写明理由（空理由等于没登记）", () => {
    const bad = Object.entries(REMAINING)
      .filter(([, reason]) => reason.trim().length < 6)
      .map(([file]) => file);
    expect(bad, `以下登记理由太短：${bad.join("、")}`).toEqual([]);
  });

  it("⚠️ 共享组件本身必须存在且导出 ListPagination（防「都空」假绿）", () => {
    const shared = readFileSync(
      path.join(root, "frontend", "src", "components", "list-pagination.tsx"),
      "utf8",
    );
    expect(shared).toContain("export function ListPagination");
    // 且必须真的按「本页末尾是否覆盖 total」判下一页（判据不是 totalPages）
    expect(shared).toContain("page * pageSize >= total");
  });
});
