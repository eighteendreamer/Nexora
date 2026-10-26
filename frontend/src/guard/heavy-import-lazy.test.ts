/// <reference types="node" />
/**
 * **重型依赖必须懒加载**的守卫 —— 防「主 chunk 又回涨」。
 *
 * ## ⚠️⚠️ 为什么需要它（这是实测出的**回归**）
 *
 * 2026-10-03 时项目**已经**把 `server` 模块的两个重页面（`ServerDetailPage` 拖着 echarts、
 * `ServerTerminalPage` 拖着 xterm）改成 `lazy` + `Suspense`，主 chunk 从 **2,240 → 1,368 kB**。
 *
 * ⚠️ 但**其余模块没有跟上**（23 个模块里只有 `server` 做了懒加载）——
 * 2026-10-26 实测主 chunk **回涨到 2,332 kB**（**+964 kB**）。
 * ⇒ **「已经在某个模块验证过的做法，不会自动推广到其它模块」**（与 `MEMORY.md` 1.7 同族）。
 *
 * 本轮补齐了 `monitor` / `report`（**仅有的另两个带 echarts 的模块**）：
 * 主 chunk **2,332.65 → 1,640.54 kB**（−692 kB / −30%）。
 *
 * ## ⚠️ 本守卫的判据：**含重型库的「页面」必须经 `lazy(` 引入**
 *
 * 1. 扫出所有 `import … from "echarts…"` / `"@xterm/…"` / `"monaco-editor"` 的组件文件；
 * 2. 找出**使用它们的「页面」**（`pages/*.tsx`）；
 * 3. 断言**每个这样的页面在所在模块的 `routes.tsx` 里是 `lazy(` 引入的**。
 *
 * ⚠️ **只查「页面」，不查「组件」**：组件本身不接路由，懒加载它没有意义。
 * ⚠️ **只查重型库**（echarts / xterm / monaco）：它们各自 >300 kB 且**只在个别页面用到**。
 * 一般的工具库不查 —— 那会让守卫变成噪音源（**噪音会让守卫被删掉**）。
 */
import { readFileSync, readdirSync, statSync } from "node:fs";
import path from "node:path";
import process from "node:process";

import { describe, expect, it } from "vitest";

/** 重型依赖（各自 > 300 kB，且只在个别页面用到）。 */
const HEAVY_IMPORTS = /from\s+"(echarts[^"]*|@xterm\/[^"]*|monaco-editor[^"]*)"/;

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

function readIfExists(file: string): string | null {
  try {
    return readFileSync(file, "utf8");
  } catch {
    return null;
  }
}

/**
 * 页面的**一级 import** 里有没有落在「含重型库的文件」上。
 *
 * ⚠️ 只跟**一级**（页面 → 组件），不再向下递归：
 * 重型库的引入点就是那一层组件，递归会把这个守卫变成「整个依赖图分析器」（过度设计）。
 *
 * @param source  页面源码
 * @param pageDir 页面所在目录
 * @returns 通过一级 import 能到达重型库时返回 `true`
 */
function pageReachesHeavyLib(source: string, pageDir: string): boolean {
  const imported = [...source.matchAll(/from\s+"((?:\.\.?\/)[^"]+)"/g)].map((m) => m[1]);
  for (const rel of imported) {
    const base = path.resolve(pageDir, rel);
    for (const candidate of [`${base}.ts`, `${base}.tsx`, path.join(base, "index.ts")]) {
      const text = readIfExists(candidate);
      if (text !== null && HEAVY_IMPORTS.test(text)) {
        return true;
      }
    }
  }
  // ⚠️ **不做「模块根 components/ 里有重型库就认为所有页面都重型」的兜底**
  //    （2026-10-26 实测：那让 server 的**每个**页面都被判重型 —— 误报 `ServerListPage`）。
  //    只认「页面自己 import 的文件里有重型库」这一条链。
  return false;
}

describe("重型依赖必须懒加载（防主 chunk 回涨）", () => {
  const root = repoRoot();
  const modulesDir = path.join(root, "frontend/src/modules");

  /** 每个含重型依赖的「页面」：`模块名 → 页面文件名（不含扩展名）列表`。 */
  const heavyPages = (() => {
    const result = new Map<string, string[]>();
    for (const mod of readdirSync(modulesDir, { withFileTypes: true })) {
      if (!mod.isDirectory()) {
        continue;
      }
      const pagesDir = path.join(modulesDir, mod.name, "pages");
      let entries: string[];
      try {
        entries = readdirSync(pagesDir);
      } catch {
        continue;
      }
      const pages: string[] = [];
      for (const file of entries) {
        if (!file.endsWith(".tsx") || file.endsWith(".test.tsx")) {
          continue;
        }
        const source = readIfExists(path.join(pagesDir, file));
        if (source === null) {
          continue;
        }
        // ⚠️⚠️ **必须跟随一级 import**（2026-10-26 实测踩到）：
        //    重型库**在「组件」里**（`components/MetricSeriesChart.tsx` 才是 `import echarts` 的地方），
        //    页面只写 `import { MetricSeriesChart } from "../components/..."`。
        //    ⇒ 第一版判据只看页面自身的 import ⇒ **扫到 0 个页面**（锚点当场报红，救了一次）。
        if (
          HEAVY_IMPORTS.test(source) ||
          pageReachesHeavyLib(source, path.dirname(path.join(pagesDir, file)))
        ) {
          pages.push(file.replace(/\.tsx$/, ""));
        }
      }
      if (pages.length > 0) {
        result.set(mod.name, pages.sort());
      }
    }
    return result;
  })();

  it("扫描范围非空（正则写错 = 空匹配 = 全绿但没查）", () => {
    const total = [...heavyPages.values()].reduce((sum, pages) => sum + pages.length, 0);
    expect(
      total,
      "一个含重型依赖的页面都没扫到 —— `HEAVY_IMPORTS` 正则或目录路径失效了",
    ).toBeGreaterThan(2);
  });

  it("⚠️ 含 echarts / xterm / monaco 的页面，必须经 lazy( 引入（否则进主 chunk）", () => {
    const offenders: string[] = [];

    for (const [mod, pages] of heavyPages) {
      const routesFile = path.join(modulesDir, mod, "routes.tsx");
      const routes = readIfExists(routesFile);
      if (routes === null) {
        offenders.push(`${mod}：含重型页面但没有 routes.tsx（页面怎么挂上去的？）`);
        continue;
      }
      for (const page of pages) {
        // 判据：该页在 routes 里必须出现在 `lazy(` 的 import 里
        const lazyPattern = new RegExp(`lazy\\([\\s\\S]{0,200}?import\\("\\./pages/${page}"\\)`);
        if (!lazyPattern.test(routes)) {
          // 也可能是**根本没用**（那不算缺陷，只是没接线）——但要能区分
          const used = routes.includes(`<${page} />`) || routes.includes(`<${page}`);
          if (used) {
            offenders.push(
              `${mod}/pages/${page}.tsx：含重型依赖却**静态引入**（应照 modules/server/routes.tsx 用 lazy + Suspense）`,
            );
          }
        }
      }
    }

    expect(
      offenders,
      `以下页面拖着重型库（echarts / xterm / monaco）却被**静态引入** ——\n` +
        `它们会被打进**主 chunk**，让所有用户付首屏代价（实测过：主 chunk 曾因这个回涨 +964 kB）。\n` +
        `改法照 \`frontend/src/modules/server/routes.tsx\`：\n` +
        `  const X = lazy(() => import("./pages/X").then((m) => ({ default: m.X })));\n` +
        `  <Suspense fallback={LAZY_FALLBACK}><X /></Suspense>   ← Suspense 包在**元素层**\n      ` +
        offenders.join("\n      "),
    ).toEqual([]);
  });

  it("⚠️ 反向锚点：已懒加载的页面仍在 lazy(（防「扫描失效 → 上一条恒真」）", () => {
    // server 模块是**最早做懒加载的**（2026-10-03），若它也查不到，说明判据坏了
    const serverRoutes = readIfExists(path.join(modulesDir, "server/routes.tsx")) ?? "";
    expect(serverRoutes).toContain("lazy(");
    expect(serverRoutes).toContain('import("./pages/ServerDetailPage")');
  });
});
