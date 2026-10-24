/// <reference types="node" />
/**
 * 实施文档 §34「前端页面规划」的**落地守卫**。
 *
 * <h2>⚠️ 为什么需要它</h2>
 * <p>§34 是**前端页面的权威清单**，但它与实现之间**一直没有对照机制**：
 *
 * <ul>
 *   <li>§34 出过 <b>5 次「整段缺失」</b>（日志 / 制品 / 计费 / 智能 / 插件）——
 *       每一次都是<b>某个模块写设计文档时偶然发现</b>的（`Nexora_Log/00-scope` §1.4 等）；</li>
 *   <li>M14 的「CI/CD 段缺 Repositories」是<b>第 6 次</b>同型问题；</li>
 *   <li>2026-10-24 建 `docs/UI-PAGE-INVENTORY.md` 时又发现<b>第 7 次</b>：
 *       §34 的<b>第一段「工作台」整段没有入口</b>，且<b>从未被任何文档登记</b>
 *       （其他 14 段都各有一个模块认领，只有它跨模块、无人认领）。</li>
 * </ul>
 *
 * <p>⇒ 「偶然发现」这件事本身就是问题。本守卫把它变成<b>机械判定</b>：
 * §34 的每一项，要么指向一条<b>真实存在的路由</b>，要么进登记表并写明理由。
 *
 * <h2>⚠️ 判据</h2>
 * <ol>
 *   <li>解析 §34 → 段落 + 条目（共 15 段 / 87 项）；</li>
 *   <li>解析前端真实路由（`path="…"` / `path: "…"` / `to: "…"` 三个来源）；</li>
 *   <li><b>每一条 §34 项</b>都必须在 {@link INVENTORY} 里有一条登记；</li>
 *   <li>登记值形如 `route:/xxx` 的，该路由必须<b>真实存在</b>（否则是「文档说做了、其实没做」）；</li>
 *   <li>登记值形如 `slot:【标签】…` 的，标签必须在白名单内、理由非空
 *       （「归位」是有代价的判断，不能空着）；</li>
 *   <li>反向：登记表里不许有<b>已失效</b>条目（§34 改了要同步清理）。</li>
 * </ol>
 *
 * <h2>⚠️ 它**不**检查什么</h2>
 * <ul>
 *   <li><b>页面好不好用</b> —— 它只回答「有没有落点」；</li>
 *   <li><b>后端有没有对应端点</b> —— 那是 `api-path-parity.test.ts` 的事；</li>
 *   <li><b>「未实现」的判断对不对</b> —— 它只要求「未实现必须被<b>写明</b>」，
 *       而不是「不许有未实现」。</li>
 * </ul>
 */
import { readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";
import process from "node:process";

import { describe, expect, it } from "vitest";

/** 实施文档（§34 的所在）。 */
const SPEC = "企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md";

/** 允许的「归位」标签（值必须以其中之一开头）。 */
const SLOT_TAGS = [
  "【标签】",
  "【Tab】",
  "【区块】",
  "【并页】",
  "【内嵌】",
  "【未实现】",
] as const;

/**
 * §34 每一项的落点登记：`"<段> / <项>"` → `route:<路由>` 或 `slot:<标签><理由>`。
 *
 * ⚠️ `route:` 的值会被**校验真实存在**；`slot:` 的值必须带标签 + 非空理由。
 * ⚠️ 新增 §34 项时本守卫会报红 —— 那时应**先给落点**，或在此登记理由。
 */
const INVENTORY: Readonly<Record<string, string>> = {
  // ── 工作台（⚠️ §34 第一段：唯一没有归属的段）──────────────────────
  "工作台 / Dashboard":
    "slot:【未实现】无工作台页面与路由；全仓无聚合入口（详见 UI-PAGE-INVENTORY §一）",
  "工作台 / Project Overview": "route:/projects/:id/overview",
  "工作台 / Server Overview": "route:/monitor/servers/:id",
  "工作台 / Deployment": "route:/deploy",
  "工作台 / Alerts": "route:/monitor/alerts",
  "工作台 / Todo": "slot:【未实现】无「我的待办」聚合页；/tasks 是全量列表，语义不同",
  "工作台 / Recent Activity":
    "slot:【未实现】无「最近活动」聚合；/audit/logs 是审计查询页，语义不同",

  // ── 企业（M02）─────────────────────────────────────────────────
  "企业 / Organization": "route:/organizations",
  "企业 / Department": "slot:【Tab】企业详情页四 Tab 之一（07-ui-pages §2）",
  "企业 / Team": "slot:【Tab】企业详情页四 Tab 之一（07-ui-pages §2）",
  "企业 / Employee": "route:/organizations/:orgId/employees",

  // ── 项目（M06 + 各模块 Tab）────────────────────────────────────
  "项目 / Project List": "route:/projects",
  "项目 / Project Overview": "route:/projects/:id/overview",
  "项目 / Board": "slot:【Tab】M08 贡献的 /projects/:id/board",
  "项目 / Task": "route:/projects/:id/tasks/tree",
  "项目 / Issue": "slot:【Tab】M08 贡献的 /projects/:id/issues",
  "项目 / Requirement": "slot:【Tab】M07 贡献的 /projects/:id/requirements",
  "项目 / Cycle": "route:/projects/:id/cycles",
  "项目 / Milestone": "route:/projects/:id/milestones",
  "项目 / Members": "route:/projects/:id/members",
  "项目 / Settings": "route:/projects/:id/settings",

  // ── 测试（M09）─────────────────────────────────────────────────
  "测试 / Test Projects": "route:/test-projects/:testProjectId",
  "测试 / Suites": "slot:【区块】测试项目工作区的左侧套件树（07-ui-pages :171 已登记理由）",
  "测试 / Test Cases": "route:/testcases",
  "测试 / Test Case Editor": "slot:【内嵌】编辑走用例详情页的对话框与步骤/标签编辑器，无独立路由",
  "测试 / Traceability":
    "slot:【区块】用例详情页的「跨模块关联」区块（需求/任务两个外键；08-reference-projects :160 有论证）",

  // ── 运维（M10 + M11）───────────────────────────────────────────
  "运维 / Servers": "route:/servers",
  "运维 / Server Detail": "route:/servers/:serverId",
  "运维 / Terminal": "route:/servers/:serverId/terminal",
  "运维 / Files": "route:/servers/:serverId/files",
  "运维 / Docker":
    "slot:【区块】归 M11，路由为 /resources/docker（M11 的存在理由即 Docker/Nginx/进程发现）",
  "运维 / Nginx": "slot:【区块】归 M11，路由为 /resources/nginx",
  "运维 / Processes": "slot:【区块】归 M11，路由为 /resources/processes",
  "运维 / Applications": "route:/resources/applications",
  "运维 / Resources": "route:/resources",

  // ── CI/CD（M14）────────────────────────────────────────────────
  "CI/CD / Pipelines": "route:/ci",
  "CI/CD / Pipeline Detail": "route:/ci/pipelines/:id",
  "CI/CD / Workflow Editor": "slot:【并页】与 Pipeline Detail 并页（§34 的 M14 补注已写明）",
  "CI/CD / Runs": "route:/ci/runs",
  "CI/CD / Logs": "route:/ci/runs/:id",
  "CI/CD / Runners": "route:/ci/runners",
  "CI/CD / Variables": "route:/ci/variables",
  "CI/CD / Secrets": "route:/ci/secrets",
  "CI/CD / Repositories": "route:/ci/repositories",

  // ── 部署（M15）─────────────────────────────────────────────────
  "部署 / Releases": "route:/deploy",
  "部署 / Release Detail": "route:/deploy/releases/:id",
  "部署 / Targets": "route:/deploy/targets",
  "部署 / Environments": "route:/deploy/environments",

  // ── 制品（M16）─────────────────────────────────────────────────
  "制品 / Artifacts": "route:/artifacts",
  "制品 / Artifact Detail": "route:/artifacts/:id",
  "制品 / Repositories": "route:/artifacts/repositories",

  // ── 监控（M12）─────────────────────────────────────────────────
  "监控 / Overview": "route:/monitor",
  "监控 / Server Metrics": "route:/monitor/servers/:id",
  "监控 / Network": "slot:【标签】/monitor/servers/:id 的标签（00-scope :84-91 已登记理由）",
  "监控 / Traffic": "slot:【标签】同上（§42 的展示档位挂这里）",
  "监控 / Applications": "route:/monitor/applications",
  "监控 / Containers": "route:/monitor/containers",
  "监控 / Alerts": "route:/monitor/alerts",
  "监控 / Rules": "route:/monitor/rules",

  // ── 日志（M13）─────────────────────────────────────────────────
  "日志 / Search": "route:/logs",
  "日志 / Sources": "route:/logs/sources",
  "日志 / Rules": "route:/logs/rules",

  // ── 数据（M17 + M18）───────────────────────────────────────────
  "数据 / Database Connections": "route:/database",
  "数据 / Schema": "route:/database/schema",
  "数据 / Query": "route:/database/query",
  "数据 / Query History": "route:/database/history",
  "数据 / Dataset": "route:/reports/datasets",
  "数据 / Report": "route:/reports",
  "数据 / Dashboard": "route:/reports/dashboards",

  // ── 计费（M21）─────────────────────────────────────────────────
  "计费 / Billing": "route:/billing",
  "计费 / Catalog": "route:/billing/catalog",
  "计费 / Invoices": "route:/billing/invoices",

  // ── 智能（M22）─────────────────────────────────────────────────
  "智能 / AI Overview": "route:/ai",
  "智能 / AI Ops": "route:/ai/ops",
  "智能 / AI SQL": "route:/ai/sql",

  // ── 插件（M23）─────────────────────────────────────────────────
  "插件 / Plugins": "route:/plugins",
  "插件 / Extension Points": "route:/plugins/extension-points",

  // ── 系统（M03 + M04 + M05 + M20 + M23）─────────────────────────
  "系统 / Users": "route:/system/iam/users",
  "系统 / Roles": "route:/system/iam/roles",
  "系统 / Permissions":
    "slot:【内嵌】权限点是角色详情页的内嵌组件（PermissionTree）；且「权限点只读」（07-ui-pages :169）",
  "系统 / Modules": "route:/system/modules",
  "系统 / Menus": "route:/system/menus",
  "系统 / Settings": "route:/system/configs",
  "系统 / Custom Fields": "route:/system/custom-fields",
  "系统 / Audit": "route:/audit/logs",
  "系统 / Notifications": "route:/system/notifications",
  "系统 / Plugins": "route:/plugins",
};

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

/** 解析 §34 → `段 / 项` 的有序清单。 */
function specPages(root: string): string[] {
  const lines = readFileSync(path.join(root, SPEC), "utf8").split("\n");
  const start = lines.findIndex((line) => line.startsWith("# 34."));
  const end = lines.findIndex((line, index) => index > start && line.startsWith("# 35."));
  if (start < 0 || end < 0) {
    throw new Error("在实施文档里找不到 §34 的边界（`# 34.` / `# 35.`）—— 章节号可能被改过");
  }

  const items: string[] = [];
  let section = "";
  for (const line of lines.slice(start, end)) {
    if (line.startsWith("## ")) {
      section = line.slice(3).trim();
    } else if (line.startsWith("- ") && section && !line.startsWith("> ")) {
      items.push(`${section} / ${line.slice(2).trim()}`);
    }
  }
  return items;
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
      } else if (entry.name.endsWith(".ts") || entry.name.endsWith(".tsx")) {
        out.push(full);
      }
    }
  };
  visit(dir);
  return out;
}

/**
 * 前端**真实存在**的路由字面量。
 *
 * ⚠️ 三个来源都收：`path="…"`（`routes.tsx`）、`path: "…"`（项目内子路由对象）、
 * `to: "…"`（`navItems` / `projectTabs` 的贡献项）。少收一个来源就会漏判。
 *
 * ⚠️⚠️ **必须同时收「相对路径」与「多段路径」**（2026-10-24 第一次跑就栽在这）：
 * 实测两种写法都存在 —— `path="organizations/:orgId/employees"`（**不带前导斜杠**、
 * 含 `:` 参数）与 `path: "tasks/tree"`（**两段**）。
 * 我第一版只收「以 `/` 开头且不含 `/`」的字面量 ⇒ 这两条**收不到** ⇒ 守卫**误报**
 * 它们「找不到」。**误报的守卫会被删掉**（`MEMORY.md`：误报比漏报更危险），
 * 故这里收**全部**字符串字面量，再由 {@link routeExists} 做后缀匹配。
 */
function frontendRouteLiterals(root: string): Set<string> {
  const literals = new Set<string>();
  for (const file of walk(path.join(root, "frontend", "src"))) {
    const source = readFileSync(file, "utf8");
    for (const match of source.matchAll(/\b(?:path|to)\s*[:=]\s*"([^"]*)"/g)) {
      if (match[1].length > 0) {
        literals.add(match[1]);
      }
    }
  }
  return literals;
}

/** 路由登记是否真的存在（允许 `/projects/:id/board` 对上子路由字面量 `board`）。 */
function routeExists(declared: string, literals: ReadonlySet<string>): boolean {
  if (literals.has(declared)) {
    return true;
  }
  const bare = declared.replace(/^\//, "");
  if (literals.has(bare)) {
    return true;
  }
  for (const literal of literals) {
    if (literal !== "/" && (declared === literal || declared.endsWith(literal))) {
      return true;
    }
  }
  return false;
}

describe("实施文档 §34 → 前端页面落地", () => {
  const root = repoRoot();
  const pages = specPages(root);
  const literals = frontendRouteLiterals(root);

  it("扫描范围非空（路径/正则写错 = 空匹配 = 全绿但没查）", () => {
    expect(pages.length, "§34 一项都没解析到 —— 章节边界或列表格式变了").toBeGreaterThan(80);
    expect(literals.size, "前端一条路由字面量都没扫到 —— 过滤器写错了").toBeGreaterThan(50);
  });

  it("⚠️ §34 的每一项都有落点登记（没有落点也没登记 = 交付物不完整且无现象）", () => {
    const unregistered = pages.filter((page) => INVENTORY[page] === undefined);
    expect(
      unregistered,
      `以下 §34 页面既没有落点、也没有登记 —— 这正是「§34 缺整段」那类问题的形态：\n` +
        `  请给落点，或在 docs/UI-PAGE-INVENTORY.md 与 INVENTORY 里写明理由：\n      ${unregistered.join("\n      ")}`,
    ).toEqual([]);
  });

  it("⚠️ 登记为「路由」的，该路由必须真实存在（防「文档说做了、其实没做」）", () => {
    const broken: string[] = [];
    for (const [page, entry] of Object.entries(INVENTORY)) {
      if (!entry.startsWith("route:")) {
        continue;
      }
      const declared = entry.slice("route:".length);
      if (!routeExists(declared, literals)) {
        broken.push(`${page} → ${declared}`);
      }
    }
    expect(
      broken,
      `以下登记的路由在前端**找不到**（路由被改/删，或登记写错了）：\n      ${broken.join("\n      ")}`,
    ).toEqual([]);
  });

  it("⚠️ 「归位」登记必须带白名单标签 + 非空理由（归位是有代价的判断，不能空着）", () => {
    const bad: string[] = [];
    for (const [page, entry] of Object.entries(INVENTORY)) {
      if (!entry.startsWith("slot:")) {
        continue;
      }
      const body = entry.slice("slot:".length);
      const tag = SLOT_TAGS.find((candidate) => body.startsWith(candidate));
      if (tag === undefined) {
        bad.push(`${page} → 标签不合法：${body.slice(0, 20)}`);
      } else if (body.slice(tag.length).trim().length < 6) {
        bad.push(`${page} → 理由太短（等于没登记）`);
      }
    }
    expect(bad, `以下登记不合格：\n      ${bad.join("\n      ")}`).toEqual([]);
  });

  it("⚠️ 登记表里没有失效条目（§34 删了项要同步清理）", () => {
    const known = new Set(pages);
    const stale = Object.keys(INVENTORY)
      .filter((page) => !known.has(page))
      .sort();
    expect(stale, `以下登记已不在 §34 里，请从 INVENTORY 删除：${stale.join("、")}`).toEqual([]);
  });

  it("⚠️「未实现」的条目必须被显式列出（不许静默消失，也不许静默变多）", () => {
    const notImplemented = Object.entries(INVENTORY)
      .filter(([, entry]) => entry.startsWith("slot:【未实现】"))
      .map(([page]) => page)
      .sort();
    // ⚠️ 这条断言的作用：若有人「顺手」把工作台做了一半，或把某个「未实现」
    //    改成「已实现」却不填真实路由，这里会逼他显式改这条清单。
    expect(
      notImplemented,
      "「未实现」清单变了 —— 若是做了，请改成 route: 或其它标签；若是新增，请同步 docs/UI-PAGE-INVENTORY.md §八",
    ).toEqual(["工作台 / Dashboard", "工作台 / Recent Activity", "工作台 / Todo"]);
  });
});
