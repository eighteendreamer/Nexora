/**
 * 整站 UI 巡检：逐个导航路由打开页面，记录
 *   ① 页面是否渲染出内容（空白页 = 白屏）
 *   ② 控制台 error
 *   ③ HTTP >= 400 的请求
 *   ④ 页面上的 alert / 错误提示
 *
 * 用法（先跑 ui-check.mjs 建立会话，再跑本脚本）：
 *   node app_sweep.mjs http://localhost:5173
 *
 * ⚠️ 依赖已在 9333 端口开着的 headless Chrome（CDP）。
 */
const BASE = process.argv[2] ?? 'http://localhost:5173';
const DEBUG_PORT = 9333;

const ROUTES = [
  '/tenants', '/organizations', '/system/iam/users', '/system/iam/roles',
  '/projects', '/requirements', '/tasks', '/testcases',
  '/servers', '/resources', '/resources/applications',
  '/monitor', '/monitor/containers', '/monitor/applications',
  '/monitor/alerts', '/monitor/rules',
  '/logs', '/logs/sources', '/logs/rules',
  '/ci', '/ci/runs', '/ci/repositories', '/ci/runners', '/ci/variables', '/ci/secrets',
  '/deploy', '/deploy/targets', '/deploy/environments',
  '/artifacts', '/artifacts/repositories',
  '/database', '/database/schema', '/database/query', '/database/history',
  '/reports', '/reports/datasets', '/reports/dashboards',
  '/system/notifications',
  '/billing', '/billing/catalog', '/billing/invoices',
  '/ai', '/ai/ops', '/ai/sql',
  '/plugins', '/plugins/extension-points',
  // 审计（6）
  '/audit/logs', '/audit/login-logs', '/audit/high-risk-logs',
  '/audit/denied-logs', '/audit/archives', '/audit/platform',
  // 系统（5）
  '/system/configs', '/system/dictionaries', '/system/menus',
  '/system/modules', '/system/tenants',
];

const list = await (await fetch(`http://127.0.0.1:${DEBUG_PORT}/json/list`)).json();
const page = list.find((t) => t.type === 'page');
if (!page) {
  console.error('找不到 page target（Chrome 没起？）');
  process.exit(1);
}
const ws = new WebSocket(page.webSocketDebuggerUrl);
let seq = 0;
const pending = new Map();
ws.addEventListener('message', (ev) => {
  const msg = JSON.parse(ev.data);
  if (msg.id && pending.has(msg.id)) {
    const { res, rej } = pending.get(msg.id);
    pending.delete(msg.id);
    msg.error ? rej(new Error(JSON.stringify(msg.error))) : res(msg.result);
  } else if (msg.method) {
    listeners.forEach((fn) => fn(msg));
  }
});
await new Promise((r) => ws.addEventListener('open', r));
const send = (method, params = {}) => {
  const id = ++seq;
  ws.send(JSON.stringify({ id, method, params }));
  return new Promise((res, rej) => pending.set(id, { res, rej }));
};
const evalJs = async (expression) => {
  const out = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
  return out.result?.value;
};
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

let listeners = [];
const onEvent = (fn) => listeners.push(fn);

await send('Runtime.enable');
await send('Page.enable');
await send('Network.enable');

const rows = [];
for (const route of ROUTES) {
  const consoleErrors = [];
  const httpErrors = [];
  listeners = [];
  onEvent((msg) => {
    if (msg.method === 'Runtime.consoleAPICalled' && msg.params.type === 'error') {
      consoleErrors.push(
        (msg.params.args ?? []).map((a) => String(a.value ?? a.description ?? '')).join(' ').slice(0, 200),
      );
    }
    if (msg.method === 'Network.responseReceived') {
      const { status, url } = msg.params.response;
      if (status >= 400 && !url.includes('/favicon')) {
        httpErrors.push(`${status} ${url.replace(BASE, '').slice(0, 90)}`);
      }
    }
  });

  await send('Page.navigate', { url: BASE + route });
  // 等 readyState=complete + 一点渲染时间（路由懒加载 + 首个查询）
  for (let i = 0; i < 30; i++) {
    if ((await evalJs('document.readyState')) === 'complete') break;
    await sleep(100);
  }
  await sleep(1200);

  const info = await evalJs(`(() => {
    const body = document.body;
    const alerts = [...document.querySelectorAll('[role="alert"], .text-destructive')]
      .map((n) => n.textContent.trim()).filter(Boolean).slice(0, 2);
    return {
      title: document.title,
      textLen: (body?.innerText ?? '').trim().length,
      headings: [...document.querySelectorAll('h1,h2')].map((n) => n.textContent.trim()).slice(0, 1),
      alerts,
    };
  })()`);

  rows.push({ route, ...info, consoleErrors, httpErrors });
}

// ── 汇总 ────────────────────────────────────────────────────────────
const bad = rows.filter(
  (r) => r.textLen < 40 || r.consoleErrors.length > 0 || r.httpErrors.length > 0,
);
console.log(`巡检 ${rows.length} 个路由，有问题 ${bad.length} 个\n`);
for (const r of bad) {
  console.log(`❌ ${r.route}  (正文 ${r.textLen} 字符, 标题「${r.headings[0] ?? '-'}」)`);
  r.httpErrors.slice(0, 4).forEach((e) => console.log(`     HTTP ${e}`));
  r.consoleErrors.slice(0, 3).forEach((e) => console.log(`     console: ${e}`));
  r.alerts.slice(0, 2).forEach((e) => console.log(`     alert: ${e.slice(0, 120)}`));
}
if (bad.length === 0) console.log('✅ 全部路由渲染正常、无 4xx/5xx、无 console error');
ws.close();
