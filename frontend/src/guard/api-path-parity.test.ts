/// <reference types="node" />
/**
 * 前端 → 后端 **路径** 的守卫：`api.get/post/...` 里的每个路径都必须能在后端找到对应的映射。
 *
 * <h2>⚠️ 为什么需要它</h2>
 * <p>前端 24 个模块共 ~400 处 API 调用，后端 26 个模块共 ~500 条路由。
 * 两边是**手写对齐**的，而**没有任何东西**在检查它们还对得上：
 *
 * <ul>
 *   <li>后端改了路径（例如把 `/test-suites` 改成 `/test-suite`）→ 前端不知道 → <b>运行时 404</b>；</li>
 *   <li>前端手滑写错一段（`/ai/limit` vs `/ai/limits`）→ 类型系统看不出来（路径是字符串）→ <b>运行时 404</b>；</li>
 *   <li>后端删了一个端点，前端那个按钮就成了<b>死按钮</b>。</li>
 * </ul>
 *
 * <p>这三类**都不是**编译错误、也不是单测能发现的 —— 只有真点到那个按钮才会 404。
 * 本守卫用**纯文本比对**（不启后端、不连库）把它们挡在提交前。
 *
 * <h2>⚠️ 为什么放在前端</h2>
 * <p>同 {@code error-message-parity.test.ts} 的三条理由：失败方通常是前端、CI 里跑得快、
 * 不需要 Spring 上下文。它只读两边的源码。
 *
 * <h2>⚠️ 它**不**检查什么</h2>
 * <ul>
 *   <li><b>字段</b>（前端读的 key 与后端 DTO 是否一致）—— 静态做不了：序列化、可选字段、
 *       别名（`@JsonProperty`）都会让文本比对失真；这类靠集成测试。</li>
 *   <li><b>后端有但前端没调</b> —— 不算失败：很多端点前端还没做（这是进度，不是缺陷）。</li>
 *   <li><b>权限点</b> —— 由 `EndpointPermissionCoverageTest`（后端）负责。</li>
 *   <li><b>首参是 `import` 进来的常量</b>（`api.get(SOME_BASE, …)`）—— 静态拿不到取值，
 *       这类调用**直接跳过而不是猜**。猜出来的路径会让守卫报假红，登记进 `KNOWN_DYNAMIC`
 *       则会让它报假绿；跳过至少是诚实的。</li>
 *   <li><b>该用 `getEnvelope` 却用了 `api.get`</b> —— 那是降级通道的缺口（后端发了
 *       `degradations` 前端丢掉），不是路径缺口，见 `degradation-impact-parity.test.ts`
 *       与各模块 `api.ts` 文件头的「哪几个读接口会带 degradations」表。</li>
 * </ul>
 *
 * <h2>⚠️ 覆盖度本身也有断言</h2>
 * <p>2026-10-31 之前本守卫**只认** `api.get|post|put|patch|delete` 且首参必须是字面量，
 * 于是 `api.getEnvelope`（25 处，降级通道唯一入口）、`api.upload`（2 处）与
 * 「首参是模块内常量」（15 处）**三类调用一处也没扫到**，而「扫描范围非空」那条用例
 * 靠**别的**调用照样能过 —— 全绿。现在每种调用形态各有一条用例钉住处数，
 * 少扫一处就红。**凡是靠正则扫描的守卫，都要问一句「它认得每一种形态吗」。**
 */
import { readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";
import process from "node:process";

import { describe, expect, it } from "vitest";

/**
 * 无法静态确定的路径（逐条带理由）。
 *
 * ⚠️ 只收「路径段由**运行时参数**决定、且取值受后端枚举约束」的情况。
 * 任何「写错了但想蒙过去」的路径**不许**进这张表 —— 那等于关掉守卫。
 */
const KNOWN_DYNAMIC: Readonly<Record<string, string>> = {
  "POST /api/v1/tenants/*/*":
    "动作名（enable / disable / archive）由参数决定，取值来自后端 TenantStatusAction 枚举",
};

/** 后端注解 → HTTP 方法。 */
const MAPPING_ANNOTATIONS: Readonly<Record<string, string>> = {
  GetMapping: "GET",
  PostMapping: "POST",
  PutMapping: "PUT",
  PatchMapping: "PATCH",
  DeleteMapping: "DELETE",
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

function walk(dir: string, accept: (name: string) => boolean): string[] {
  const out: string[] = [];
  const visit = (current: string): void => {
    for (const entry of readdirSync(current, { withFileTypes: true })) {
      const full = path.join(current, entry.name);
      if (entry.isDirectory()) {
        if (entry.name === "node_modules" || entry.name === "target") {
          continue;
        }
        visit(full);
      } else if (accept(entry.name)) {
        out.push(full);
      }
    }
  };
  visit(dir);
  return out;
}

/**
 * 归一化：把路径参数抹平成 `*`，让两边的写法可比。
 *
 * ⚠️ 顺序有讲究：
 * 1. 先去掉 `toQueryString(...)` 这类**查询串助手**（它内部有 `}`，会让后面的规则提前截断）；
 * 2. 再把其余**函数型**插值当作路径参数（如 `${encodeURIComponent(eventCode)}`）；
 * 3. 最后处理普通插值与 Java 的 `{id}`。
 */
function normalize(raw: string): string {
  let value = raw.split("?")[0];
  value = value.replace(/\$\{toQueryString\([^`]*?\)\}/g, "");
  value = value.replace(/\$\{[^}]*?\([^`]*?\)\}/g, "*");
  value = value.replace(/\$\{[^}]*\}/g, "*");
  value = value.replace(/\{[^}]*\}/g, "*");
  value = value.replace(/\/+/g, "/");
  return value.replace(/\/+$/, "") || "/";
}

/** 后端：类级前缀 + 方法级映射 → `METHOD /api/v1/...`。 */
function backendRoutes(): Set<string> {
  const root = repoRoot();
  const routes = new Set<string>();
  const controllers = walk(path.join(root, "backend"), (name) => name.endsWith("Controller.java"));

  for (const file of controllers) {
    const source = readFileSync(file, "utf8");
    // ⚠️ 只在 `class` 声明**之前**找类级前缀：否则会把某个方法上的
    //    `@RequestMapping` 误当成类前缀，后续拼出来的路径全错。
    const classAt = source.search(/public\s+(?:final\s+)?class\s+\w+Controller/);
    const head = classAt >= 0 ? source.slice(0, classAt) : "";
    const prefixMatch = /@RequestMapping\(\s*(?:value\s*=\s*)?"([^"]+)"/.exec(head);
    const prefix = prefixMatch ? prefixMatch[1] : "";

    for (const [annotation, method] of Object.entries(MAPPING_ANNOTATIONS)) {
      const pattern = new RegExp(
        `@${annotation}(?:\\(\\s*(?:value\\s*=\\s*)?"([^"]*)"\\s*\\))?`,
        "g",
      );
      for (const match of source.matchAll(pattern)) {
        routes.add(`${method} ${normalize(prefix + (match[1] ?? ""))}`);
      }
    }
  }
  return routes;
}

/** 前端一处调用：归一化后的 `METHOD /path`、来源文件、用的是哪个 `api.*` 方法。 */
interface FrontendCall {
  key: string;
  file: string;
  /** `api.*` 的方法名（`get` / `getEnvelope` / `post` / …），用于核对扫描覆盖面。 */
  api: string;
  /** 路径首参的形态：字面量/模板串，还是模块内常量（`api.getEnvelope(BASE, …)`）。 */
  pathSource: "literal" | "constant";
}

/**
 * `api.*` 方法 → HTTP 方法。
 *
 * ⚠️ `getEnvelope` 与 `get` 走**同一条**请求路径（只是把 `degradations` 一并交回），
 * `upload` 是 `POST` 的 multipart 变体。两者都必须在这里登记，否则会被漏扫。
 */
const API_METHODS: Readonly<Record<string, string>> = {
  getEnvelope: "GET",
  get: "GET",
  post: "POST",
  put: "PUT",
  patch: "PATCH",
  delete: "DELETE",
  upload: "POST",
};

/** 前端：`api.get/post/put/patch/delete(<字面量或模板串>, ...)` → `METHOD /api/v1/...`。 */
function frontendCalls(): FrontendCall[] {
  const root = repoRoot();
  const calls: FrontendCall[] = [];
  const sources = walk(
    path.join(root, "frontend", "src"),
    (name) => name.endsWith(".ts") && !name.endsWith(".test.ts") && !name.endsWith(".d.ts"),
  );

  for (const file of sources) {
    const source = readFileSync(file, "utf8");
    // 模块内定义的路径前缀常量（`const BASE = "/organizations"`）
    const constants = new Map<string, string>();
    for (const match of source.matchAll(/const\s+(\w+)\s*=\s*"([^"]*)"/g)) {
      constants.set(match[1], match[2]);
    }
    // ⚠️ 这一行的三处细节都不能省，每一处都曾让一整类调用**静默漏扫**：
    //  1. `getEnvelope` 必须排在 `get` 前面、并以 `\b` 收尾 —— 否则
    //     `api.getEnvelope(…)` 会被截成 `get` + `Envelope`，整类漏掉
    //     （2026-10-31 实测：源码里 49 处 `api.getEnvelope`，本守卫一处也没扫到）；
    //  2. 泛型用 `[^()]*` 而不是 `[^>]*` —— `api.getEnvelope<PageResult<X>>(…)` 有两层尖括号，
    //     `[^>]*` 会在第一个 `>` 停住，整条调用同样漏掉；
    //  3. 首参除了字面量/模板串，还要认**模块内常量**（`api.getEnvelope(BASE, …)`），
    //     列表类调用普遍是这个形状（实测 15 处）。
    const pattern =
      /api\.(getEnvelope|upload|get|post|put|patch|delete)\b\s*(?:<[^()]*>)?\(\s*(`[^`]*`|"[^"]*"|[A-Za-z_$][\w$]*)/g;
    for (const match of source.matchAll(pattern)) {
      const apiName = match[1];
      const httpMethod = API_METHODS[apiName];
      if (httpMethod === undefined) {
        continue;
      }
      const arg = match[2];
      let raw: string;
      let pathSource: FrontendCall["pathSource"];
      if (arg.startsWith("`") || arg.startsWith('"')) {
        raw = arg.slice(1, -1);
        pathSource = "literal";
      } else {
        const resolved = constants.get(arg);
        if (resolved === undefined) {
          // 常量来自别的模块（`import` 进来的）—— 静态拿不到就**不猜**，跳过。
          // 这类调用确实不在本守卫的覆盖范围内，别把它登记成「已检查」制造假绿。
          continue;
        }
        raw = resolved;
        pathSource = "constant";
      }
      for (const [name, value] of constants) {
        raw = raw.split(`\${${name}}`).join(value);
      }
      calls.push({
        key: `${httpMethod} ${normalize("/api/v1" + raw)}`,
        file: path.relative(root, file).replace(/\\/g, "/"),
        api: apiName,
        pathSource,
      });
    }
  }
  return calls;
}

describe("前端 → 后端 路径一致性", () => {
  const backend = backendRoutes();
  const frontend = frontendCalls();

  it("扫描范围非空（路径写错 = 空匹配 = 全绿但没查）", () => {
    expect(backend.size, "后端一条路由都没扫到 —— 过滤器写错了？").toBeGreaterThan(400);
    expect(frontend.length, "前端一处调用都没扫到 —— 正则写错了？").toBeGreaterThan(300);
  });

  it("⚠️ 扫描必须覆盖 `api.getEnvelope`，且每个模块的处数不得减少", () => {
    const byModule = new Map<string, number>();
    for (const call of frontend) {
      if (call.api !== "getEnvelope") {
        continue;
      }
      const module = /modules\/([^/]+)\//.exec(call.file)?.[1] ?? "(非模块)";
      byModule.set(module, (byModule.get(module) ?? 0) + 1);
    }
    expect(
      Object.fromEntries([...byModule.entries()].sort()),
      "`api.getEnvelope` 是**降级通道唯一的入口**（M06/M07/M08/M09 的页面级读全靠它）。\n" +
        "此前调用形态的正则只认 `api.get`，`api.getEnvelope(…)` 被截成 `get` + `Envelope` 后\n" +
        "**一处也匹配不到**（2026-10-31 实测：25 处调用、0 处被扫）。\n" +
        "漏掉它意味着这些端点把路径写错也不会红，只会在浏览器里 404。\n" +
        "若某个模块的处数真的变少了，请确认是删掉了调用而不是改用了 `api.get`（后者会丢掉降级）。",
    ).toEqual({
      cicd: 1,
      deployment: 1,
      log: 1,
      monitor: 1,
      project: 3,
      requirement: 5,
      task: 4,
      testcase: 9,
    });
  });

  it("⚠️ 扫描必须覆盖 `api.upload`（multipart 也是路径）", () => {
    expect(
      frontend.filter((call) => call.api === "upload").length,
      "`api.upload` 的路径同样要能对上后端映射",
    ).toBeGreaterThan(0);
  });

  it("⚠️ 首参是模块内路径常量时也要解析（`api.getEnvelope(BASE, …)`）", () => {
    const fromConstant = frontend.filter((call) => call.pathSource === "constant");
    expect(
      fromConstant.length,
      "首参为裸标识符的调用一处都没解析 —— 只认字面量会让 `api.getEnvelope(BASE, …)`\n" +
        "这类**列表**调用整个漏掉（M07 的需求池、模板列表都是这个形状）。",
    ).toBeGreaterThan(10);
  });

  it("⚠️ 前端每一处调用都能在后端找到（找不到 = 运行时 404）", () => {
    const missing = frontend.filter(
      (call) => !backend.has(call.key) && KNOWN_DYNAMIC[call.key] === undefined,
    );
    const detail = [...new Set(missing.map((call) => `${call.key}  ← ${call.file}`))]
      .sort()
      .join("\n      ");
    expect(
      missing.map((call) => call.key),
      `以下前端调用在后端**没有对应路由** —— 点下去就是 404。\n` +
        `要么改前端的路径，要么补后端端点；确实无法静态确定的，登记进 KNOWN_DYNAMIC 并写理由：\n      ${detail}`,
    ).toEqual([]);
  });

  it("⚠️ KNOWN_DYNAMIC 里没有失效条目（路径改了要同步清理）", () => {
    const keys = new Set(frontend.map((call) => call.key));
    const stale = Object.keys(KNOWN_DYNAMIC)
      .filter((key) => !keys.has(key))
      .sort();
    expect(stale, `以下动态登记已不再出现，请从 KNOWN_DYNAMIC 里删掉：${stale.join("、")}`).toEqual(
      [],
    );
  });

  it("⚠️ 每条动态登记都必须有理由（空理由等于没登记）", () => {
    for (const [key, reason] of Object.entries(KNOWN_DYNAMIC)) {
      expect(reason.length, `${key} 的理由太短`).toBeGreaterThan(10);
    }
  });
});
