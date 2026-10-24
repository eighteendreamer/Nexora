/// <reference types="node" />
/**
 * **参考项目 License 登记**的守卫（实施文档 §52 `License Review` + §53「开发前必须记录」）。
 *
 * <h2>⚠️ 为什么需要它</h2>
 * <p>§52 的 Definition of Done 里有一项 <b>{@code License Review}</b>，§53 更给了模板 ——
 * 模板的**第一项**就是 {@code License：}。而实测（2026-10-25）：
 *
 * <ul>
 *   <li><b>§54</b>（主要开源参考项目的权威清单）<b>有 2 条缺 License 字段</b>：
 *       {@code QA Studio}（连字段都没有）与 {@code ToolJet}（只写在「注意：」行里、
 *       没有规范的 <code>License：</code> 字段）；</li>
 *   <li>模块级 <code>08-reference-projects.md</code> 里，<b>{@code Nexora_IAM} 与
 *       {@code Nexora_System} 列了参考项目却<b>零 License 记录</b></b>
 *       （其余 20 个模块都有）。</li>
 * </ul>
 *
 * <p>⚠️ 更值得注意的是**这个缺口是怎么被发现的**：§54 里 Coolify / Woodpecker / Loki / QA Studio
 * 都出现过「<b>缺 License 字段</b>」，而且是**每次做到某个模块时才偶然发现一条**
 * （M13 发现 Loki、M14 发现 Woodpecker、M15 发现 Coolify……）。§54 的 M14 补充甚至
 * 逐字写了「⚠️ §54 里另有 Coolify / QA Studio 两条同样缺 License 字段 … 到那时照同一手法补」
 * —— 也就是说**那个待办被写下了，但没有机制保证它被执行**。
 *
 * <p>⇒ 本守卫把「License 必须登记」变成机械判定。
 *
 * <h2>⚠️ 它**不**核验 License 内容对不对</h2>
 * <p>那是人的事（且必须**一手核验** —— 见 §54 的 M14/M15 补充：预判 AGPL 实测却是 Apache-2.0）。
 * 本守卫只回答「<b>有没有登记这一栏</b>」。
 * ⚠️ 这也意味着：**填一个错的值它能过** —— 故断言文案里写明「须一手核验」。
 */
import { readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";
import process from "node:process";

import { describe, expect, it } from "vitest";

/** 实施文档（§54 的所在）。 */
const SPEC = "企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md";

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

/** §54 的条目名 → 正文（有序）。 */
function specSections(root: string): Array<{ name: string; body: string }> {
  const lines = readFileSync(path.join(root, SPEC), "utf8").split("\n");
  const start = lines.findIndex((line) => line.startsWith("# 54."));
  const end = lines.findIndex((line, index) => index > start && line.startsWith("# 55."));
  if (start < 0 || end < 0) {
    throw new Error("在实施文档里找不到 §54 的边界（`# 54.` / `# 55.`）—— 章节号可能被改过");
  }

  const out: Array<{ name: string; body: string }> = [];
  let name: string | null = null;
  let body: string[] = [];
  const flush = (): void => {
    if (name !== null) {
      out.push({ name, body: body.join("\n") });
    }
  };
  for (const line of lines.slice(start, end)) {
    if (line.startsWith("## ")) {
      flush();
      name = line.slice(3).trim();
      body = [];
    } else {
      body.push(line);
    }
  }
  flush();
  return out;
}

/**
 * 条目名去掉「补充」后缀 —— 如 `Grafana Loki（**M13 补充，2026-10-12**）` → `Grafana Loki`。
 *
 * @param name §54 的小节标题
 * @returns 纯名字
 */
function plainName(name: string): string {
  return name.replace(/（[^）]*补充[^）]*）/g, "").trim();
}

/** 模块级 `08-reference-projects.md` 的清单（有文件即算）。 */
function moduleDocs(root: string): string[] {
  const dir = path.join(root, "docs", "modules");
  return readdirSync(dir, { withFileTypes: true })
    .filter((entry) => entry.isDirectory())
    .map((entry) => path.join(dir, entry.name, "08-reference-projects.md"))
    .filter((file) => {
      try {
        statSync(file);
        return true;
      } catch {
        return false;
      }
    });
}

describe("参考项目 License 登记（§52 / §53）", () => {
  const root = repoRoot();
  const sections = specSections(root);
  const docs = moduleDocs(root);

  it("扫描范围非空（章节边界写错 = 空匹配 = 全绿但没查）", () => {
    expect(sections.length, "§54 一个小节都没解析到 —— 标题格式或章节号变了").toBeGreaterThan(10);
    expect(docs.length, "一个模块的 08-reference-projects.md 都没找到").toBeGreaterThan(20);
  });

  it("⚠️ §54 的每个参考项目都必须有 License 字段（§52 DoD 的第一道）", () => {
    const missing = sections
      .filter((section) => !/License\s*[：:]/.test(section.body))
      .map((section) => section.name);
    expect(
      missing,
      `以下 §54 条目**没有规范的 \`License：\` 字段** —— §53 的模板第一项就是它。\n` +
        `请**一手核验**（拉仓库 LICENSE 正文，勿从别处转抄）后补上：\n      ${missing.join("\n      ")}`,
    ).toEqual([]);
  });

  it("⚠️ 每个模块的 08-reference-projects.md 都必须有一张 License 登记表", () => {
    const missing: string[] = [];
    for (const file of docs) {
      const source = readFileSync(file, "utf8");
      // ⚠️⚠️ 判据必须是「**有一栏** License 登记」，不是「文件里出现过这个词」
      //    （2026-10-25 红验证发现：第一版用 `/License|许可证|许可协议/i` ——
      //     而正文里常出现 `LICENSE` 正文引用、`Apache License` 等**顺带提及**，
      //     于是「把登记栏整段删掉」它**仍然全绿**。这正是守卫最该防的那类假绿。）
      // ⚠️ 也不能只认一种格式：实测仓库里有**三种**真实写法，全都要收
      //    （只收一种 → 误报 15 个模块 → 守卫会被删掉）：
      //    ① `License：   Apache-2.0`（键值行式，M01/M02/M03 用）
      //    ② `| 项目 | License | …` / `#### 1.1 License Review`（表格/小节式，M05/M07/M08 用）
      //    ③ `| 项目 | GitHub | License（实测） | 核实方式 |`（列名**带后缀**，M22/M23 用）
      //    ④ `## License 登记（§52 …）`（本轮新补的两份用）
      const hasValueRow = /^\s*License\s*[：:]\s*\S/m.test(source);
      const hasLicenseColumn = /^\|.*\|\s*License[^|]*\|/im.test(source);
      const hasSection = /^##+\s*[0-9.]*\s*License\s*(登记|Review|审查)/im.test(source);
      if (!hasValueRow && !hasLicenseColumn && !hasSection) {
        missing.push(path.relative(root, file).replace(/\\/g, "/"));
      }
    }
    expect(
      missing,
      `以下模块的参考项目清单**没有 License 登记栏**（§52 \`License Review\` / §53「开发前必须记录」）：\n` +
        `      ${missing.join("\n      ")}`,
    ).toEqual([]);
  });

  it("⚠️ §54 里 §53 要求的四项（项目 / GitHub / License）不得缺项", () => {
    const bad: string[] = [];
    for (const section of sections) {
      const hasGithub = /github\.com/.test(section.body);
      if (!hasGithub) {
        bad.push(`${plainName(section.name)} → 缺 GitHub 地址`);
      }
    }
    expect(
      bad,
      `以下 §54 条目缺 GitHub 地址（§53 模板要求）：\n      ${bad.join("\n      ")}`,
    ).toEqual([]);
  });
});
