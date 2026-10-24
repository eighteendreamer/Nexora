/// <reference types="node" />
/**
 * **前端权限点常量 ↔ 后端端点权限点** 的对账守卫。
 *
 * <h2>⚠️ 为什么需要它（这是 `HANDOFF.md` §五「同一事实两份来源」的第三个方向）</h2>
 * <p>{@code HANDOFF.md} 明确建议扫三个方向：<b>状态枚举</b>（已做 → TD-20）、
 * <b>权限点列表</b>（本守卫）、<b>配置默认值</b>。
 *
 * <p>「权限点」天然是<b>两份来源</b>：
 * <ul>
 *   <li><b>后端</b>：{@code @RequiresPermission("task:cancel")} —— 真正的拦截，在端点注解上；</li>
 *   <li><b>前端</b>：23 个 {@code modules/<x>/permissions.ts} 里的常量 —— 只做展示层显隐。</li>
 * </ul>
 * <p>两者是<b>手写对齐</b>的。前端拼错一个字母（{@code request:approve} vs
 * {@code requirement:approve}）**不会报错、不会崩** —— 只是那个按钮**永远不显示**
 * （`Can` 判 false），而用户以为「我没有这个功能」。**这是静默故障**。
 *
 * <h2>⚠️ 判据的参照物必须是「端点的 {@code @RequiresPermission}」，不是权限点目录</h2>
 * <p>⚠️⚠️ 实测（2026-10-25）第一版**用错了参照物**：拿 {@code IamPermissionCatalog}
 * 的 {@code PERMISSION_POINTS} 那 75 条去比，得出「**113 处前端权限点后端没有**」——
 * <b>那是假缺陷</b>。真实情况是：{@code PERMISSION_POINTS} 只是**目录的一部分**，
 * 权限点的**权威来源是「扫描 {@code @RequiresPermission}」**（{@code MEMORY.md} 4.11b
 * 逐字写着这条）。改用正确参照物后：**191 个后端权限点 vs 186 个前端权限点，0 处漂移**。
 *
 * <h2>⚠️ 它只查一个方向</h2>
 * <p><b>前端 → 后端</b>：前端写的每个权限点，后端端点必须真的要它（否则前端写错了）。
 * <p>⚠️ <b>不查反向</b>（后端有、前端没写）—— 那是<b>进度</b>不是缺陷：
 * 很多端点还没有对应的前端入口，或前端入口不需要常量（如导航权限映射用的是字面量）。
 * 查反向会制造大量噪音，而<b>噪音会让守卫被删掉</b>。
 */
import { readFileSync, readdirSync, statSync } from "node:fs";
import path from "node:path";
import process from "node:process";

import { describe, expect, it } from "vitest";

/** 从 `frontend/src` 向上找仓库根（含 `frontend/` 与 `backend/` 的那一层）。 */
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
        if (entry.name === "node_modules" || entry.name === "target") {
          continue;
        }
        visit(full);
      } else if (entry.name.endsWith(".java")) {
        out.push(full);
      }
    }
  };
  visit(dir);
  return out;
}

/** 权限点形态：`资源:动作` 或 `资源:子资源:动作`。 */
const PERMISSION_CODE = /"([a-z][a-z0-9-]*(?::[a-z0-9-]+)+)"/g;

describe("前端权限点常量 ↔ 后端端点权限点", () => {
  const root = repoRoot();

  /** 后端真值：`@RequiresPermission("...")` 扫出来的集合。 */
  const backendCodes = (() => {
    const codes = new Set<string>();
    for (const scope of ["backend/modules", "backend/plugins"]) {
      for (const file of walk(path.join(root, scope))) {
        const source = readFileSync(file, "utf8");
        for (const match of source.matchAll(/@RequiresPermission\(\s*"([^"]+)"/g)) {
          codes.add(match[1]);
        }
      }
    }
    return codes;
  })();

  /** 前端各模块 `permissions.ts` 里的权限点字面量（带来源文件，便于报错定位）。 */
  const frontendCodes = (() => {
    const map = new Map<string, string[]>();
    const dir = path.join(root, "frontend/src/modules");
    for (const entry of readdirSync(dir, { withFileTypes: true })) {
      if (!entry.isDirectory()) {
        continue;
      }
      const file = path.join(dir, entry.name, "permissions.ts");
      let source: string;
      try {
        source = readFileSync(file, "utf8");
      } catch {
        continue;
      }
      for (const match of source.matchAll(PERMISSION_CODE)) {
        const list = map.get(match[1]) ?? [];
        list.push(`modules/${entry.name}/permissions.ts`);
        map.set(match[1], list);
      }
    }
    return map;
  })();

  it("扫描范围非空（路径/正则写错 = 空匹配 = 全绿但没查）", () => {
    expect(
      backendCodes.size,
      "后端一个权限点都没扫到 —— `@RequiresPermission` 的路径或正则写错了",
    ).toBeGreaterThan(100);
    expect(frontendCodes.size, "前端一个权限点都没扫到 —— 路径写错了").toBeGreaterThan(100);
  });

  it("⚠️ 前端写的每个权限点，后端端点都必须真的要它（否则按钮永远不显示）", () => {
    const missing: string[] = [];
    for (const [code, files] of frontendCodes) {
      if (!backendCodes.has(code)) {
        missing.push(`${code}  ← ${[...new Set(files)].join("、")}`);
      }
    }
    expect(
      missing.sort(),
      `以下**前端权限点在后端没有任何端点要求它** —— 前端拼错一个字母不会报错，\n` +
        `只会让那个按钮永远不显示（而用户以为「我没有这个功能」）。\n` +
        `要么修前端的拼写，要么后端确实缺这个权限点：\n      ${missing.join("\n      ")}`,
    ).toEqual([]);
  });

  it("⚠️ 反向登记：后端确有该权限点（防「后端整体扫不到 → 上面那条恒真」）", () => {
    // ⚠️ 这条是**防假绿锚点**：若 `backendCodes` 为空集，上一条对任何前端权限点都「通过」。
    //    用三个**已知存在**的权限点钉住「扫描真的在工作」。
    for (const known of ["task:cancel", "requirement:approve", "server:restart"]) {
      expect(
        backendCodes.has(known),
        `后端扫不到 ${known} —— 扫描逻辑失效了，上面那条「0 漂移」是假的`,
      ).toBe(true);
    }
  });
});
