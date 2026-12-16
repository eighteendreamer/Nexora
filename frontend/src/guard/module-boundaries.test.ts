/**
 * 前端模块边界的守卫（`ROADMAP` **TD-11** 的方案 ②）。
 *
 * <h2>⚠️ 为什么不是「一律禁止跨模块 import」</h2>
 * <p>后端有 `NexoraModulithTest` + ArchUnit 守着「只能通过 `api` / 事件 / 适配器通信」，
 * 而**前端的复用面天然更大** —— 一个 `useProjectMembers` 钩子被三个模块用是合理的。
 * 照搬后端规则会制造大量无意义改动（`TD-11` 的原文就写了这一点）。
 *
 * <h2>⚠️ 这个守卫做什么</h2>
 * <p>**冻结现状 + 只防新增**：把当前存在的跨模块 import 逐对登记在 {@link ALLOWED} 里，
 * 然后断言「扫到的每一对都已登记」且「登记的每一对仍然存在」。
 * → 新加一条跨模块依赖会**红**，逼人来登记并写清理由；
 * → 旧依赖被删掉后忘了清理登记表也会**红**（防止台账变成化石）。
 *
 * <h2>⚠️ 登记表是<b>债务台账</b>，不是「这些依赖是对的」</h2>
 * <p>其中大部分是历史遗留，**没有逐条核实过「为什么需要」**。要清理某一条时，
 * 把它从表里删掉、修好 import、跑一遍测试即可 —— 守卫会告诉你有没有漏改。
 */
import { readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";
import process from "node:process";

import { describe, expect, it } from "vitest";

/**
 * 已登记的跨模块 import（`<来源模块> -> <目标模块>`）。
 *
 * ⚠️ 只登记**模块级** import（`@/modules/<别的模块>/…`）；
 * 模块内自己的相对 import、以及 `@/components` / `@/lib` / `@/app` 不在范围内
 * （共享层就是用来被大家 import 的）。
 */
const ALLOWED: Readonly<Record<string, string>> = {
  "ai -> database": "智能 SQL 提案选择器与列表解析需读数据库连接目录（M22 → M17）",
  "artifact -> cicd": "制品登记选择来源构建需读 CI 运行列表（M16 → M14）",
  "artifact -> project": "制品仓库关联所属项目需读项目列表并展示名称（M16 → M06）",
  "artifact -> storage": "制品登记要读存储对象元数据（M16 → M19）",
  "audit -> iam": "审计日志要显示操作人姓名（M05 → M03）",
  "cicd -> project": "CI 流水线关联所属项目需读项目列表并展示名称（M14 → M06）",
  "database -> iam": "用认证会话的租户 ID 判断是否提供创建业务连接入口（M17 → M03）",
  "database -> project": "数据库连接关联所属项目需读项目列表并展示名称（M17 → M06）",
  "database -> server": "库连接的可达性检查复用服务器的连接能力（M17 → M10）",
  "deployment -> artifact": "新建发布单支持从制品库选择已登记制品引用（M15 → M16）",
  "deployment -> iam": "发布单要显示审批人姓名（M15 → M03）",
  "deployment -> project": "部署目标关联所属项目需读项目列表并展示名称（M15 → M06）",
  "deployment -> server": "部署目标表单选择服务器需读服务器列表（M15 → M10）",
  "iam -> organization": "用户授予企业/部门级角色与数据范围需读企业与部门目录（M03 → M02）",
  "log -> server": "日志源可绑定到服务器（M13 → M10）",
  "monitor -> project": "监控按项目过滤（M12 → M06）",
  "monitor -> server": "探测项表单选择服务器与名称解析需读服务器列表（M12 → M10）",
  "organization -> iam": "员工详情直接绑定/解绑登录账号需读取租户用户目录（M02 → M03）",
  "project -> iam": "项目成员选择要读用户目录（M06 → M03）",
  "project -> organization": "项目挂部门/企业（M06 → M02）",
  "project -> requirement": "项目概览跨模块研发统计需读项目需求总数（M06 → M07）",
  "project -> task": "项目概览跨模块研发统计需读项目任务与缺陷总数（M06 → M08）",
  "project -> testcase": "项目概览跨模块研发统计需读项目测试用例总数（M06 → M09）",
  "report -> ai": "数据集表单上的「AI 起草」按钮（M18 → M22；组件在 AI 模块，只 import 一个入口）",
  "report -> database": "数据集表单选择连接与列表解析需读数据库连接目录（M18 → M17）",
  "report -> project": "报表数据集关联所属项目需读项目列表并展示名称（M18 → M06）",
  "requirement -> organization": "需求挂部门（M07 → M02）",
  "requirement -> project": "需求属于项目（M07 → M06）",
  "requirement -> system": "需求用自定义字段（M07 → M04）",
  "requirement -> task": "需求详情支持一键拆分为研发任务并自动关联（M07 → M08）",
  "requirement -> testcase": "需求详情「关联溯源」需查询并展示关联测试用例（M07 → M09）",
  "resource -> project": "资源归属项目（M11 → M06）",
  "resource -> server": "资源发现落在服务器上（M11 → M10）",
  "system -> iam": "功能开关页读取当前会话租户上下文区分平台全局开关与租户覆盖（M04 → M03）",
  "task -> iam": "任务负责人选择要读用户目录（M08 → M03）",
  "task -> organization": "任务池快捷筛选与工时登记通过当前员工自查接口解析员工身份（M08 → M02）",
  "task -> project": "任务属于项目（M08 → M06）",
  "task -> requirement": "任务可关联需求（M08 → M07）",
  "task -> system": "任务用自定义字段（M08 → M04）",
  "tenant -> iam":
    "顶栏使用认证会话的租户 ID 确认当前上下文；开通租户时以平台级接口在该租户内建所有者账号（M01 → M03）",
  "testcase -> project": "用例属于项目（M09 → M06）",
  "testcase -> requirement": "用例可关联需求（M09 → M07）",
  "testcase -> task": "用例可关联任务（M09 → M08）",
};

/** 仓库根（从测试工作目录向上找同时含 `frontend/` 与 `backend/` 的目录）。 */
function findRepoRoot(): string {
  let dir = process.cwd();
  for (;;) {
    const hasFrontend = statSync(path.join(dir, "frontend"), {
      throwIfNoEntry: false,
    })?.isDirectory();
    const hasBackend = statSync(path.join(dir, "backend"), {
      throwIfNoEntry: false,
    })?.isDirectory();
    if (hasFrontend && hasBackend) {
      return dir;
    }
    const parent = path.dirname(dir);
    if (parent === dir) {
      throw new Error(`未找到仓库根目录（从 ${process.cwd()} 向上未找到 frontend/ 与 backend/）`);
    }
    dir = parent;
  }
}

/** 递归收集源文件（排除测试文件 —— 测试里 import 别的模块的夹具是正常的）。 */
function collectSources(dir: string, out: string[] = []): string[] {
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      collectSources(full, out);
      continue;
    }
    if (!/\.(ts|tsx)$/.test(entry.name)) {
      continue;
    }
    if (/\.test\.(ts|tsx)$/.test(entry.name)) {
      continue;
    }
    out.push(full);
  }
  return out;
}

/** 扫出的 `<来源> -> <目标>` 集合。 */
function scanPairs(): Map<string, string[]> {
  const modulesRoot = path.join(findRepoRoot(), "frontend", "src", "modules");
  const pairs = new Map<string, string[]>();
  for (const file of collectSources(modulesRoot)) {
    const relative = path.relative(modulesRoot, file);
    const owner = relative.split(path.sep)[0];
    const source = readFileSync(file, "utf8");
    for (const match of source.matchAll(/from\s+["']@\/modules\/([^/"']+)\//g)) {
      const target = match[1];
      if (target === owner) {
        continue;
      }
      const key = `${owner} -> ${target}`;
      const files = pairs.get(key) ?? [];
      files.push(relative);
      pairs.set(key, files);
    }
  }
  return pairs;
}

describe("前端模块边界（TD-11 方案②：冻结现状 + 只防新增）", () => {
  const pairs = scanPairs();

  it("扫描范围非空（路径写错 = 空匹配 = 全绿但没查）", () => {
    expect(pairs.size).toBeGreaterThan(10);
  });

  it("⚠️ 扫到的跨模块 import 每一对都已登记（新增依赖必须写清理由）", () => {
    const unregistered = [...pairs.keys()].filter((key) => ALLOWED[key] === undefined).sort();
    const detail = unregistered
      .map((key) => `${key}（出现在 ${pairs.get(key)?.join("、")}）`)
      .join("\n      ");
    expect(
      unregistered,
      `以下跨模块 import 没有登记 —— 要么改成从共享层（@/components、@/lib、@/app）引用，` +
        `要么在本测试的 ALLOWED 里登记并写清理由：\n      ${detail}`,
    ).toEqual([]);
  });

  it("⚠️ 登记表里没有失效条目（依赖删了要同步清理台账）", () => {
    const stale = Object.keys(ALLOWED)
      .filter((key) => !pairs.has(key))
      .sort();
    expect(stale, `以下登记已不再出现，请从 ALLOWED 里删掉：${stale.join("、")}`).toEqual([]);
  });

  it("⚠️ 每条登记都必须有理由（空理由等于没登记）", () => {
    for (const [key, reason] of Object.entries(ALLOWED)) {
      expect(reason.length, `${key} 的理由太短`).toBeGreaterThan(6);
    }
  });
});
