// M11 端到端联调：登录 → 逐条导航 M11/M10 页面 → 报告渲染与网络问题。
// 基于 web-app-integration-check skill 的 CDP 方式（零依赖，Node 22 内置 WebSocket）。
// 用法: node e2e-m11.mjs <baseUrl> <tenant> <user> <pass>

const [, , BASE, TENANT, USER, PASS] = process.argv;
const PORT = 9333;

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
      logs.push(`[页面异常] ${msg.params.exceptionDetails.text} ${msg.params.exceptionDetails.exception?.description ?? ""}`);
    } else if (msg.method === "Network.responseReceived") {
      const r = msg.params.response;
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
  const r = await client.send("Runtime.evaluate", { expression, returnByValue: true, awaitPromise: true });
  if (r.exceptionDetails) {
    return `!!! 求值异常: ${r.exceptionDetails.text} ${r.exceptionDetails.exception?.description ?? ""}`;
  }
  return r.result.value;
}

const client = await connect();
const { send, logs } = client;
await send("Runtime.enable");
await send("Network.enable");
await send("Page.enable");

// ── 1. 打开登录页并 dump 输入框（诊断优先） ─────────────────────────
await send("Page.navigate", { url: `${BASE}/login` });
await sleep(4000);
console.log("=== 1. 登录页的输入框 ===");
console.log(
  await evalJs(
    client,
    `JSON.stringify([...document.querySelectorAll('input')].map(i=>({name:i.name,id:i.id,type:i.type,ph:i.placeholder})), null, 0)`,
  ),
);

// ── 2. 按 placeholder / label 填表并提交 ────────────────────────────
console.log("\n=== 2. 填表并提交 ===");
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
console.log(await evalJs(client, fill));
await sleep(6000);
console.log("URL:", await evalJs(client, "location.href"));
console.log("侧栏:", await evalJs(client, `JSON.stringify([...document.querySelectorAll('nav a, aside a')].map(a=>a.textContent.trim()).filter(Boolean))`));

// ── 3. 逐条导航 M11（+M10 服务器）页面 ──────────────────────────────
const PATHS = [
  ["/resources", "资源（M11 入口）"],
  ["/resources/docker", "Docker"],
  ["/resources/nginx", "Nginx"],
  ["/resources/processes", "进程"],
  ["/resources/applications", "应用"],
  ["/servers", "服务器（M10）"],
];

console.log("\n=== 3. 逐条导航 ===");
for (const [path, label] of PATHS) {
  logs.length = 0;
  await send("Page.navigate", { url: `${BASE}${path}` });
  await sleep(3500);
  const url = await evalJs(client, "location.href");
  // ⚠️ 判据：看「主内容区」，不要看总字符数（侧栏占很多字符）
  const main = await evalJs(
    client,
    `(() => {
      const m = document.querySelector('main') || document.body;
      return (m.innerText || '').replace(/\\s+/g,' ').trim().slice(0, 260);
    })()`,
  );
  const problems = [...new Set(logs)];
  const kickedToLogin = String(url).includes("/login");
  console.log(`\n--- ${label}  ${path}`);
  console.log(`    URL: ${url}${kickedToLogin ? "  ⚠️ 被踢回登录" : ""}`);
  console.log(`    主内容: ${main || "(空)"}`);
  console.log(`    问题: ${problems.length === 0 ? "✓ 无" : problems.join(" | ")}`);
}

client.close();
