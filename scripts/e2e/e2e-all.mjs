// 全模块端到端联调：登录 → 枚举侧栏全部链接 → 逐条导航 → 报告渲染/网络/文案问题。
//
// 与 e2e-m11.mjs 的区别（这一版是**通用**的）：
//   ① **不硬编码路径** —— 运行时从侧栏枚举，因此自动覆盖所有已注册模块；
//   ② 增加**文案层的运行时扫描**（字面 `**` 与反引号）——
//      这一类缺陷「编译通过、单测通过、界面不崩」，只有真渲染出来才看得见；
//   ③ 逐条汇总，最后给出「有问题的路由」清单。
//
// 基于 web-app-integration-check skill 的 CDP 方式（零依赖，Node 22 内置 WebSocket）。
// 用法: node e2e-all.mjs <baseUrl> <tenant> <user> <pass>

const [, , BASE, TENANT, USER, PASS] = process.argv;
const PORT = 9333;

if (!BASE || !TENANT || !USER || !PASS) {
  console.error("用法: node e2e-all.mjs <baseUrl> <tenant> <user> <pass>");
  process.exit(2);
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function connect() {
  const res = await fetch(`http://127.0.0.1:${PORT}/json/list`);
  const targets = await res.json();
  const page = targets.find((t) => t.type === "page");
  if (!page) throw new Error("找不到 page target");
  const ws = new WebSocket(page.webSocketDebuggerUrl);
  let id = 0;
  const pending = new Map();
  const logs = [];
  await new Promise((resolve, reject) => {
    ws.addEventListener("open", resolve);
    ws.addEventListener("error", reject);
  });
  ws.addEventListener("message", (ev) => {
    const msg = JSON.parse(ev.data);
    if (msg.id && pending.has(msg.id)) {
      const { res, rej } = pending.get(msg.id);
      pending.delete(msg.id);
      msg.error ? rej(new Error(JSON.stringify(msg.error))) : res(msg.result);
      return;
    }
    if (msg.method === "Runtime.consoleAPICalled") {
      const text = msg.params.args.map((a) => a.value ?? a.description ?? "").join(" ");
      if (msg.params.type === "error") logs.push(`[console.error] ${text}`);
    } else if (msg.method === "Runtime.exceptionThrown") {
      logs.push(
        `[页面异常] ${msg.params.exceptionDetails.text} ` +
          `${msg.params.exceptionDetails.exception?.description ?? ""}`,
      );
    } else if (msg.method === "Network.responseReceived") {
      const r = msg.params.response;
      // 静态资源的 4xx 也报（图标 404 之类），但单独标出来以免淹没真问题
      if (r.status >= 400) logs.push(`[HTTP ${r.status}] ${r.url.replace(BASE, "")}`);
    }
  });
  return {
    send(method, params = {}) {
      const msgId = ++id;
      ws.send(JSON.stringify({ id: msgId, method, params }));
      return new Promise((res, rej) => pending.set(msgId, { res, rej }));
    },
    logs,
    close: () => ws.close(),
  };
}

/** 求值并返回 value；若抛错则返回带 !!! 的错误串（**不静默**）。 */
async function evalJs(client, expression) {
  const r = await client.send("Runtime.evaluate", {
    expression,
    returnByValue: true,
    awaitPromise: true,
  });
  if (r.exceptionDetails) {
    return `!!! 求值异常: ${r.exceptionDetails.text} ${
      r.exceptionDetails.exception?.description ?? ""
    }`;
  }
  return r.result.value;
}

const client = await connect();
const { send, logs } = client;
await send("Runtime.enable");
await send("Network.enable");
await send("Page.enable");

// ── 1. 登录 ─────────────────────────────────────────────────────────
await send("Page.navigate", { url: `${BASE}/login` });
await sleep(4000);

const fill = `
(() => {
  const setVal = (el, v) => {
    const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
    setter.call(el, v);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  };
  const inputs = [...document.querySelectorAll('input')];
  const hit = (kw) => inputs.find(i => [i.name,i.id,i.placeholder].filter(Boolean).join('|').includes(kw));
  const tenantEl = hit('租户') || hit('tenant') || inputs[0];
  const userEl = hit('登录名') || hit('用户') || hit('user') || inputs[1];
  const passEl = document.querySelector('input[type=password]');
  if (!tenantEl || !userEl || !passEl) return '缺输入框: ' + inputs.length;
  setVal(tenantEl, ${JSON.stringify(TENANT)});
  setVal(userEl, ${JSON.stringify(USER)});
  setVal(passEl, ${JSON.stringify(PASS)});
  const btn = [...document.querySelectorAll('button')].find(b => (b.textContent||'').includes('登录'));
  if (!btn) return '找不到登录按钮';
  btn.click();
  return 'ok';
})()
`;

console.log("=== 1. 登录 ===");
console.log("填表:", await evalJs(client, fill));
await sleep(6000);
const afterLoginUrl = await evalJs(client, "location.href");
console.log("登录后 URL:", afterLoginUrl);
if (String(afterLoginUrl).includes("/login")) {
  console.error("!! 登录失败（仍在登录页）—— 后面的导航没有意义，终止");
  client.close();
  process.exit(1);
}

// ── 2. 枚举侧栏全部链接 ─────────────────────────────────────────────
// ⚠️ 不硬编码：新模块只要注册进侧栏就会被覆盖。
//    折叠的分组也要展开，否则会漏掉子项。
const collect = `
(() => {
  // 先展开所有可折叠的分组按钮（aria-expanded="false"）
  for (const b of document.querySelectorAll('[aria-expanded="false"]')) {
    try { b.click(); } catch (e) { /* 忽略：不是所有 aria-expanded 都是导航分组 */ }
  }
  const scope = document.querySelector('nav, aside, [role=navigation]') || document.body;
  const hrefs = [...scope.querySelectorAll('a[href^="/"]')]
    .map(a => a.getAttribute('href'))
    .filter(Boolean);
  return JSON.stringify([...new Set(hrefs)].sort());
})()
`;

await sleep(1200); // 等展开动画
const raw = await evalJs(client, collect);
let paths = [];
try {
  paths = JSON.parse(raw);
} catch (e) {
  console.error("侧栏枚举失败，原始值：", raw);
}
console.log("\n=== 2. 侧栏链接（自动枚举）===");
console.log(paths.length === 0 ? "(没枚举到任何链接)" : paths.join("\n"));

// ── 3. 逐条导航 ─────────────────────────────────────────────────────
// 文案层扫描：字面 `**强调**` 与**成对反引号**——
// 它们「编译通过、单测通过、界面不崩」，只有真渲染出来才看得见（M11 的 E2E 就是这样抓到的）。
const scanText = `
(() => {
  const m = document.querySelector('main') || document.body;
  const text = (m.innerText || '');
  const bold = (text.match(/\\*\\*[^*\\n]{1,40}\\*\\*/g) || []).slice(0, 5);
  // 反引号：成对出现且不含模板插值的，基本就是「本想写 markdown 但被当字面量渲染」
  const ticks = (text.match(/\`[^\`\\n]{1,40}\`/g) || []).slice(0, 5);
  return JSON.stringify({ bold, ticks });
})()
`;

console.log("\n=== 3. 逐条导航（BFS：侧栏是种子，页内链接会被继续跟进）===");
const problems = [];
// ⚠️ 只枚举侧栏会漏掉「页内 tab」这类子路由 ——
//    M11 的 /resources/{docker,nginx,processes} 在 /resources 的 tab 上，不在侧栏。
//    因此这里做 BFS：每访问一页，把页内的内部链接也加入队列。
const queue = [...paths];
const visited = new Set();
const collectInPage = `
(() => {
  const m = document.querySelector('main') || document.body;
  return JSON.stringify([...m.querySelectorAll('a[href^="/"]')]
    .map(a => a.getAttribute('href')).filter(Boolean));
})()
`;
while (queue.length > 0 && visited.size < 80) {
  const path = queue.shift();
  if (visited.has(path)) continue;
  visited.add(path);
  logs.length = 0;
  await send("Page.navigate", { url: `${BASE}${path}` });
  await sleep(3200);

  const url = await evalJs(client, "location.href");
  const main = await evalJs(
    client,
    `(() => {
      const m = document.querySelector('main') || document.body;
      return (m.innerText || '').replace(/\\s+/g,' ').trim().slice(0, 180);
    })()`,
  );
  const textIssues = await evalJs(client, scanText);
  const uniq = [...new Set(logs)];
  // ⚠️ 必须比 pathname 全等，不能用 url.includes("/login") ——
  //    `/audit/login-logs` 也含 "/login" 子串，会把正常的日志页误报成「被踢回登录」。
  let pathname = "";
  try {
    pathname = new URL(url).pathname;
  } catch (e) {
    pathname = String(url);
  }
  const kicked = pathname === "/login";
  const httpErr = uniq.filter((l) => l.startsWith("[HTTP"));

  let parsed = { bold: [], ticks: [] };
  try {
    parsed = JSON.parse(textIssues);
  } catch (e) {
    /* 扫描失败不阻塞主流程 */
  }

  const bad = kicked || httpErr.length > 0 || parsed.bold.length || parsed.ticks.length;
  if (bad) problems.push(path);

  console.log(`\n--- ${path}`);
  console.log(`    URL: ${url}${kicked ? "  ⚠️ 被踢回登录" : ""}`);
  console.log(`    主内容: ${main || "(空)"}`);
  console.log(`    网络/异常: ${uniq.length === 0 ? "✓ 无" : uniq.join(" | ")}`);
  if (parsed.bold.length) console.log(`    ⚠️ 字面 ** : ${parsed.bold.join(" , ")}`);
  if (parsed.ticks.length) console.log(`    ⚠️ 字面反引号 : ${parsed.ticks.join(" , ")}`);

  // 把页内新发现的内部链接加入队列（只加没访问过的）
  const found = await evalJs(client, collectInPage);
  let links = [];
  try {
    links = JSON.parse(found);
  } catch (e) {
    /* 页内链接扫描失败不阻塞主流程 */
  }
  for (const l of links) {
    if (!visited.has(l) && !queue.includes(l)) queue.push(l);
  }
}

// ── 4. 汇总 ─────────────────────────────────────────────────────────
console.log("\n=== 4. 汇总 ===");
console.log(`共导航 ${visited.size} 条路由（BFS，含页内链接）`);
console.log(
  problems.length === 0
    ? "✓ 全部无问题"
    : `⚠️ 有问题的路由 (${problems.length}):\n${problems.join("\n")}`,
);

client.close();
