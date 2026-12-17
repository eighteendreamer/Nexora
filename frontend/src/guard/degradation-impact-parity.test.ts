/// <reference types="node" />
/**
 * 降级 `impact` 清单守卫：前端「认得的 impact」必须与后端「发得出的 impact」一致。
 *
 * ## 为什么需要它（同一类缺陷已经出现过四次）
 *
 * 2026-10-31 连续修了四遍同一个病：**前端照一份过期的 impact 清单写文案映射**。
 *
 * | 模块 | 修复前 | 后果 |
 * |---|---|---|
 * | M09 TestCase | 文档常量名**一个都没实现** | 提示条永远走兜底分支 |
 * | M08 Task | 只认 2 个（后端发 11 个） | 9 类降级把原始标识甩给用户 |
 * | M06 Project | 4 个键里 3 个后端没发过、唯一真实的那个**缺席** | 真实降级反而看不懂 |
 * | M07 Requirement | 只认 2 个（后端发 8 个） | 6 类降级走兜底 |
 *
 * 四次修法都一样：补常量、补文案分支、补一条「每个 impact 都有专属文案」的用例。
 * **但补完之后仍然没有任何东西阻止第五次** —— 各模块的单测只断言「给定这 8 个
 * impact 时有 8 条不同文案」，它不知道后端明天会不会发第 9 个。
 *
 * 本守卫补的就是这一环：**清单本身**由跨前后端的比对守着。
 *
 * ## 判据（这条守卫凭什么算数）
 *
 * - **后端侧**：扫 `backend/modules/<模块>/src/main/java/**` 里**全部** `IMPACT_*` /
 *   `*_IMPACT` 常量。两种命名形态都要认：`IMPACT_TRUNCATED = "…"`（前缀式，M06–M09）
 *   与 `CADVISOR_UNAVAILABLE_IMPACT = "…"`（后缀式，M12）。只认一种会漏掉整个模块。
 * - **前端侧**：直接 import 各模块的 `DEGRADATION_IMPACTS` 常量对象（M12 是单个常量）。
 * - **双向比对**：后端多一个 ⇒ 前端「那一类降级用户看不懂」；前端多一个 ⇒ 死分支
 *   （永远不会命中，且会让人误以为后端会发）。
 * - **数量快照**：钉住每个模块的条数。两侧同时缩水（例如后端删掉一个常量、前端也跟着删）
 *   时双向比对是绿的，只有快照能发现「能力变少了」。
 *
 * ## 本守卫**不覆盖**什么
 *
 * - **`hint` 文案**：它是后端数据，前端原样展示，不参与映射。
 * - **`dependency` 取值**：前端只按 `dependency` 做少数几处区分（如 `DEPENDENCY_UNAVAILABLE`
 *   下区分 project / system），那属于展示层判断，不在这里钉。
 * - **「后端发了但某个页面没渲染」**：那是页面级接线，由各模块的页面用例负责
 *   （见 `TaskDetailPage.test.tsx` / `ProjectListPage.test.tsx` / `RequirementDetailPage.test.tsx`）。
 */
import { existsSync, readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import process from "node:process";

import { describe, expect, it } from "vitest";

import {
  CI_RUNNER_NAME_UNAVAILABLE_IMPACT,
  CI_RUNNERS_UNAVAILABLE_IMPACT,
} from "@/modules/cicd/lib/ci-error-messages";
import { DEPLOY_SERVER_NAME_UNAVAILABLE_IMPACT } from "@/modules/deployment/lib/deploy-error-messages";
import { LOG_STORAGE_UNAVAILABLE_IMPACT } from "@/modules/log/lib/log-error-messages";
import { MONITOR_CADVISOR_UNAVAILABLE_IMPACT } from "@/modules/monitor/lib/monitor-error-messages";
import { DEGRADATION_IMPACTS as PROJECT_IMPACTS } from "@/modules/project/types";
import { DEGRADATION_IMPACTS as REQUIREMENT_IMPACTS } from "@/modules/requirement/types";
import { DEGRADATION_IMPACTS as TASK_IMPACTS } from "@/modules/task/types";
import { DEGRADATION_IMPACTS as TESTCASE_IMPACTS } from "@/modules/testcase/types";

/**
 * 后端 `impact` 常量的两种命名形态。
 *
 * - 前缀式：`IMPACT_TRUNCATED = "VISIBLE_SCOPE_TRUNCATED"`
 * - 后缀式：`CADVISOR_UNAVAILABLE_IMPACT = "MONITOR_CADVISOR_UNAVAILABLE"`
 *
 * 值必须是全大写标识（`[A-Z][A-Z0-9_]*`）—— 这一条同时把 `DEPENDENCY = "project"`
 * 这类小写值的常量排除在外（它们不是 impact）。
 */
const IMPACT_CONSTANT = /(?:IMPACT_[A-Z0-9_]+|[A-Z0-9_]+_IMPACT)\s*=\s*"([A-Z][A-Z0-9_]*)"/g;

/**
 * **第三种形态：控制器里直接写死的 impact 字面量**。
 *
 * M13 Log / M14 CI-CD / M15 Deployment 的控制器**没有** `IMPACT_*` 常量，
 * 而是就地写 `Degradation.of("server", "CI_RUNNERS_UNAVAILABLE", "…")`。
 * 只扫常量声明会让这三个模块**整个落在守卫视野之外**（2026-10-31 实测：
 * 后端降级端点从 36 个变成 40 个，多出来的 4 个全是这种形态）。
 *
 * 只认 `Degradation.of(` 的**第二个实参是字面量**——第一个实参是 `dependency`
 * （小写，如 `"server"`），不会被这条正则命中。
 */
const IMPACT_INLINE_LITERAL = /Degradation\.of\(\s*"[^"]*"\s*,\s*"([A-Z][A-Z0-9_]*)"/g;

interface ModuleUnderGuard {
  /** 后端模块目录名（`backend/modules/<name>`）。 */
  readonly backend: string;
  /** 前端模块名（仅用于报错信息）。 */
  readonly frontend: string;
  /** 前端「认得的」impact 清单。 */
  readonly declared: readonly string[];
  /** 钉住的后端 impact 条数（快照）。 */
  readonly expectedCount: number;
}

const MODULES: readonly ModuleUnderGuard[] = [
  {
    backend: "Nexora_Project",
    frontend: "project",
    declared: Object.values(PROJECT_IMPACTS),
    expectedCount: 2,
  },
  {
    backend: "Nexora_Requirement",
    frontend: "requirement",
    declared: Object.values(REQUIREMENT_IMPACTS),
    // O-67：8 → 9（新增 TREE_TRUNCATED —— 需求树节点数超限，与「可见项目过多」分开）。
    expectedCount: 9,
  },
  {
    backend: "Nexora_Task",
    frontend: "task",
    declared: Object.values(TASK_IMPACTS),
    expectedCount: 11,
  },
  {
    backend: "Nexora_TestCase",
    frontend: "testcase",
    declared: Object.values(TESTCASE_IMPACTS),
    expectedCount: 10,
  },
  {
    backend: "Nexora_Monitor",
    frontend: "monitor",
    // M12 只有一个 impact，前端也只声明了一个常量（不是一个映射表）。
    declared: [MONITOR_CADVISOR_UNAVAILABLE_IMPACT],
    expectedCount: 1,
  },
  {
    backend: "Nexora_CICD",
    frontend: "cicd",
    // M14 的 impact 是**控制器里的字面量**，前端同样是零散常量而不是映射表。
    // ⚠️ 两个 impact 同因（M10 不可用）但**后果不同**：runners 是「下拉框选不了」，
    //    runner-name 是「每行名称显示成 `#id（名称不可用）`」。少一个就少一类提示。
    declared: [CI_RUNNERS_UNAVAILABLE_IMPACT, CI_RUNNER_NAME_UNAVAILABLE_IMPACT],
    expectedCount: 2,
  },
  {
    backend: "Nexora_Deployment",
    frontend: "deployment",
    declared: [DEPLOY_SERVER_NAME_UNAVAILABLE_IMPACT],
    expectedCount: 1,
  },
  {
    backend: "Nexora_Log",
    frontend: "log",
    declared: [LOG_STORAGE_UNAVAILABLE_IMPACT],
    expectedCount: 1,
  },
];

/** 从测试文件位置向上找到同时含 `backend/` 与 `frontend/` 的目录（仓库根）。 */
function findRepoRoot(): string {
  let dir = process.cwd();
  for (;;) {
    if (existsSync(path.join(dir, "backend")) && existsSync(path.join(dir, "frontend"))) {
      return dir;
    }
    const parent = path.dirname(dir);
    if (parent === dir) {
      throw new Error(
        `未找到仓库根目录（从 ${process.cwd()} 向上未发现同时含 backend/ 与 frontend/ 的目录）`,
      );
    }
    dir = parent;
  }
}

/** 递归收集目录下所有 `.java` 文件（只看 `src/main/java`，测试代码不算「发得出」）。 */
function collectJavaFiles(dir: string, out: string[] = []): string[] {
  if (!existsSync(dir)) {
    return out;
  }
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      collectJavaFiles(full, out);
    } else if (entry.name.endsWith(".java")) {
      out.push(full);
    }
  }
  return out;
}

/** 解析一个后端模块的全部 impact（常量声明 + 控制器内联字面量，去重、排序）。 */
function parseBackendImpacts(moduleName: string): string[] {
  const root = findRepoRoot();
  const sourceRoot = path.join(root, "backend", "modules", moduleName, "src", "main", "java");
  const found = new Set<string>();
  for (const file of collectJavaFiles(sourceRoot)) {
    const source = readFileSync(file, "utf8");
    for (const match of source.matchAll(IMPACT_CONSTANT)) {
      found.add(match[1]);
    }
    for (const match of source.matchAll(IMPACT_INLINE_LITERAL)) {
      found.add(match[1]);
    }
  }
  return [...found].sort();
}

describe("降级 impact 清单守卫：前端认得的 == 后端发得出的", () => {
  // ⚠️ 显式放宽超时（默认 5s）：本条会逐个遍历 8 个后端模块的 Java 目录树，
  //    而全量套件同时起 143 个 jsdom 环境、磁盘被打满时实测可到 10s+。
  //    单独跑只需约 200ms —— 卡的是 I/O 争用，不是断言本身。
  //    若不放宽，表现是随机一条守卫超时变红，而**断言一条都没失败**。
  it(
    "后端 impact 解析有效（防止解析失效导致的假绿）",
    () => {
      // 解析失效（目录改名 / 常量改成另一种写法）会让下面的比对「无差异可报」而假绿。
      // 这里钉住两条下限：每个模块至少 1 条、八个模块合计 37 条。
      let total = 0;
      for (const module of MODULES) {
        const impacts = parseBackendImpacts(module.backend);
        expect(
          impacts.length,
          `${module.backend} 的 impact 解析结果为 0 —— 要么目录/命名变了，要么本守卫的正则失效`,
        ).toBeGreaterThan(0);
        total += impacts.length;
      }
      expect(total).toBe(37);
    },
    30_000,
  );

  it.each(MODULES.map((module) => [module.backend, module] as const))(
    "%s：后端与前端双向一致",
    (_name, module) => {
      const backendImpacts = parseBackendImpacts(module.backend);
      const declared = [...new Set(module.declared)].sort();

      // 方向一：后端发了、前端不认得 ⇒ 那一类降级只能显示兜底句
      //（「依赖 X 发生了降级（影响标识 Y），含义请咨询管理员」）。
      const missing = backendImpacts.filter((impact) => !declared.includes(impact));
      expect(
        missing,
        `${module.backend} 会下发这些 impact，而前端 ${module.frontend} 的清单里没有：` +
          `${missing.join("、")} —— 补常量 + 文案分支（判据：以后端源码 grep 为准，文档只做转述）`,
      ).toEqual([]);

      // 方向二：前端认得、后端从不发 ⇒ 死分支（会让人误以为已经处理过）。
      const extra = declared.filter((impact) => !backendImpacts.includes(impact));
      expect(
        extra,
        `前端 ${module.frontend} 声明了这些 impact，而后端 ${module.backend} 从不发送：` +
          `${extra.join("、")} —— 要么后端删过常量，要么名字写错了`,
      ).toEqual([]);

      // 数量快照：两侧同时缩水时上面两条都是绿的，只有它能发现「能力变少了」。
      expect(
        backendImpacts.length,
        `${module.backend} 的 impact 条数变了（快照 ${module.expectedCount}，现在 ${backendImpacts.length}）：` +
          `${backendImpacts.join("、")}`,
      ).toBe(module.expectedCount);
    },
  );
});
