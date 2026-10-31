/// <reference types="node" />
/**
 * 「前端单码常量 ↔ 后端错误码」守卫。
 *
 * ## 为什么需要它（`error-message-parity` 覆盖不到的那一半）
 *
 * `error-message-parity.test.ts` 守的是**映射表**（`XXX_ERROR_MESSAGES`）：
 * 它导入 14 份前端映射，与后端枚举逐条比对文案差异。
 *
 * 但前端还有**另一类**错误码用法 —— **单码常量**：
 *
 * ```ts
 * export const TEST_CASE_VERSION_CONFLICT = "TEST_CASE_VERSION_CONFLICT";
 * export const SERVER_UNREACHABLE = "SERVER_UNREACHABLE";
 * ```
 *
 * 这类常量**不是**映射表的键，所以那份守卫**一条也没看过它们**。而它们的用途恰恰是
 * 「按码做分支」——例如版本冲突要弹「已被他人修改」对话框、`SERVER_UNREACHABLE`
 * 要提示「检查网络与密钥」。后端一旦改名，这些分支**静默失效**：不报错、不告警，
 * 只是那句话不再出现，用户看到的是兜底文案。
 *
 * 判据同 `degradation-impact-parity.test.ts`：**「前端认得」与「后端发得出」必须机械比对**，
 * 注释里的「与后端 `XxxErrorCode` 逐字一致」只是一句承诺（本仓已三次被这类注释骗过）。
 *
 * ## 判据（这条守卫凭什么算数）
 *
 * - **前端侧**：只认 `export const NAME = "NAME"`（**名与值相同**）的形态 ——
 *   这正是错误码常量的写法。`REQUIREMENT_PRIORITY_DICTIONARY = "PRIORITY"` 这类
 *   「名值不同」的常量自动排除（它不是码）。
 * - **后端侧**：扫 `backend` 下全部以 `ErrorCode` 命名的 `.java`（排除 `src/test` 与 `target`），
 *   取枚举常量的**构造首参**（`CODE("CODE", "默认文案", HttpStatus.X)` 的第一个字符串）。
 *   ⚠️ **必须扫全部 `*ErrorCode*.java`，不能沿用 `error-message-parity` 的那 14 个文件** ——
 *   那 14 个是「有前端映射表」的模块，M09/M10/M11 与 Core 的枚举不在里面，
 *   而它们的单码常量照样存在。实测：14 个文件解析出 **326** 个码，全量是 **588**；
 *   若按 14 个文件比对，104 条前端常量里有 **22 条**会被判成「后端不存在」
 *   （resource 10 / server 8 / testcase 3 / notification 1，最后那条是 Core 的平台码
 *   `CONFIRMATION_REQUIRED`）—— 全是假红，但**假红的另一面就是真漏**。
 * - **`*_IMPACT` 常量排除**：那是降级标识，由 `degradation-impact-parity.test.ts` 守。
 *   排除动作本身也要有断言（否则过滤条件写成恒真 = 静默把全部条数砍成 0）。
 *
 * ## 本守卫**不覆盖**什么
 *
 * - **后端有、前端没有**：这是设计内行为（前端只对需要特殊处理/解释的码建常量），
 *   不该因此失败。
 * - **常量是否真的被用到**：那是「零调用方」问题，见 `PROGRESS` 第一百五十三轮。
 * - **文案**：本守卫只比对**标识**，不比对文案（文案由 `error-message-parity` 负责）。
 */
import { existsSync, readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import process from "node:process";

import { describe, expect, it } from "vitest";

/** 后端枚举常量：`CODE("CODE", "默认文案", HttpStatus.X)`，取**构造首参**。 */
const BACKEND_CODE = /^\s*([A-Z][A-Z0-9_]*)\s*\(\s*"([A-Z][A-Z0-9_]*)"/gm;

/** 前端单码常量：`export const NAME = "NAME"`（名与值相同的才是码）。 */
const FRONTEND_CODE_CONSTANT =
  /export const ([A-Z][A-Z0-9_]+)\s*(?::\s*string\s*)?=\s*"([A-Z][A-Z0-9_]+)"/g;

/**
 * 每模块的前端码常量条数快照。
 *
 * ⚠️ 条数变少要查清是「删了常量」还是「常量被改名成非码形态」（后者会让它悄悄离开本守卫）。
 */
const EXPECTED_BY_MODULE: Readonly<Record<string, number>> = {
  cicd: 17,
  database: 16,
  deployment: 19,
  log: 11,
  monitor: 9,
  notification: 11,
  resource: 10,
  server: 8,
  testcase: 3,
};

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

/** 递归收集文件（跳过 `target` / `node_modules` / `src/test`）。 */
function walk(dir: string, accept: (full: string, name: string) => boolean, out: string[] = []) {
  if (!existsSync(dir)) {
    return out;
  }
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      if (entry.name === "target" || entry.name === "node_modules" || entry.name === "test") {
        continue;
      }
      walk(full, accept, out);
    } else if (accept(full, entry.name)) {
      out.push(full);
    }
  }
  return out;
}

/**
 * 后端全部错误码。
 *
 * ⚠️ 扫的是**全部** `*ErrorCode*.java`。若只扫 `error-message-parity` 里那 14 个文件，
 * M09/M10/M11 等模块的码会整批缺失（见文件头）。
 */
function backendCodes(): Set<string> {
  const root = findRepoRoot();
  const codes = new Set<string>();
  const files = walk(path.join(root, "backend"), (_full, name) => name.includes("ErrorCode"));
  for (const file of files) {
    const source = readFileSync(file, "utf8");
    for (const match of source.matchAll(BACKEND_CODE)) {
      codes.add(match[2]);
    }
  }
  return codes;
}

interface FrontendCodeConstant {
  readonly module: string;
  readonly name: string;
  readonly value: string;
  readonly file: string;
}

/** 前端全部「单码常量」，以及被 `*_IMPACT` 过滤掉的条数。 */
function frontendCodeConstants(): {
  constants: FrontendCodeConstant[];
  excludedImpact: number;
} {
  const root = findRepoRoot();
  const constants: FrontendCodeConstant[] = [];
  let excludedImpact = 0;
  const files = walk(
    path.join(root, "frontend", "src", "modules"),
    (_full, name) => name.endsWith(".ts") && !name.endsWith(".test.ts") && !name.endsWith(".d.ts"),
  );
  for (const file of files) {
    const source = readFileSync(file, "utf8");
    const relative = path.relative(root, file).replace(/\\/g, "/");
    const module = relative.split("/")[3] ?? "(未知)";
    for (const match of source.matchAll(FRONTEND_CODE_CONSTANT)) {
      const name = match[1];
      const value = match[2];
      if (name.endsWith("IMPACT")) {
        excludedImpact += 1;
        continue;
      }
      // 「名 = 值」才是码常量；`X = "PRIORITY"` 这类是字典键，不是码。
      if (name !== value) {
        continue;
      }
      constants.push({ module, name, value, file: relative });
    }
  }
  return { constants, excludedImpact };
}

describe("前端单码常量 ↔ 后端错误码", () => {
  const backend = backendCodes();
  const { constants, excludedImpact } = frontendCodeConstants();

  it("扫描范围非空（正则写错 = 空匹配 = 全绿但没查）", () => {
    expect(backend.size, "后端一个错误码都没解析到 —— 目录或枚举写法变了？").toBeGreaterThan(500);
    expect(
      constants.length,
      "前端一个码常量都没解析到 —— 形态变了（改成映射表？）或正则失效",
    ).toBeGreaterThan(100);
  });

  it("`*_IMPACT` 确实被过滤掉（过滤条件恒真会让条数静默归零）", () => {
    // 降级标识由 `degradation-impact-parity.test.ts` 守，本守卫不重复。
    // 恰好 5 条：M12 `MONITOR_CADVISOR_UNAVAILABLE_IMPACT`、M14 两条
    // （`CI_RUNNERS_UNAVAILABLE_IMPACT` / `CI_RUNNER_NAME_UNAVAILABLE_IMPACT`）、
    // M15 `DEPLOY_SERVER_NAME_UNAVAILABLE_IMPACT`、M13 `LOG_STORAGE_UNAVAILABLE_IMPACT`。
    // 其余模块的 impact 放在 `DEGRADATION_IMPACTS` 对象里，不是单码常量形态。
    expect(
      excludedImpact,
      "`*_IMPACT` 常量的条数变了 —— 要么新增了降级标识（同步 degradation-impact-parity 的模块表），" +
        "要么过滤条件失效（那会让 104 条里混进 impact，全部报假红）",
    ).toBe(5);
  });

  it("每模块的码常量条数符合快照（少了要查清是删了还是改名离开了守卫）", () => {
    const byModule: Record<string, number> = {};
    for (const constant of constants) {
      byModule[constant.module] = (byModule[constant.module] ?? 0) + 1;
    }
    expect(Object.fromEntries(Object.entries(byModule).sort())).toEqual(EXPECTED_BY_MODULE);
  });

  it("⚠️ 每个前端码常量都能在后端错误码里找到（改名 = 前端分支静默失效）", () => {
    const missing = constants.filter((constant) => !backend.has(constant.value));
    const detail = missing
      .map((constant) => `${constant.value}  ← ${constant.file}`)
      .sort()
      .join("\n      ");
    expect(
      missing.map((constant) => constant.value),
      `以下前端码常量在后端错误码枚举里**不存在** —— 后端改过名，或前端抄错了。\n` +
        `后果不是报错，而是那个分支永远命中不到（用户只看到兜底文案）：\n      ${detail}`,
    ).toEqual([]);
  });
});
