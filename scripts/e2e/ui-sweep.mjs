// 逐条加载前端路由，报告渲染状态 / 异常 / 4xx-5xx / 页面签名。
// 用法: node scripts/e2e/ui-sweep.mjs <baseUrl> <routesFile>
//
// ⚠️ 2026-11-02 修：`routesFile` 原先有默认值 `/tmp/routes.txt` —— **在 Windows 上是坏的**：
//    Git Bash 会把以 `/` 开头的参数值当路径转换，`/tmp/routes.txt` 变成
//    `G:\tmp\routes.txt`（**当前盘符**下的路径），于是 `ENOENT: G:\tmp\routes.txt`。
//    ⇒ 不给默认值（与「口令无默认值」同一纪律：**坏默认值比没有默认值更糟**，
//      它会让人以为「脚本坏了」而不是「我少传了参数」）。
import { readFileSync } from 'node:fs';

const [, , BASE, ROUTES_FILE] = process.argv;
if (!BASE || !ROUTES_FILE) {
  console.error("用法：node scripts/e2e/ui-sweep.mjs <baseUrl> <routesFile>");
  console.error("  例：node scripts/e2e/ui-sweep.mjs http://localhost:5173 routes.txt");
  console.error("  ⚠️ routesFile 必须是**本机真实存在**的文件：一行一个路由（如 /projects）。");
  console.error("     Windows 下不要写 `/tmp/xxx` —— Git Bash 会把它转成 `G:\\tmp\\xxx`。");
  process.exit(2);
}
const PORT = 9333;
const PATHS = readFileSync(ROUTES_FILE, 'utf8')
  .split('\n')
  .map((s) => s.trim())
  .filter((s) => s && s !== '*' && s !== 'login');

const list = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json();
const page = list.find((t) => t.type === 'page');
const ws = new WebSocket(page.webSocketDebuggerUrl);
let id = 0;
const pending = new Map();
let problems = [];

ws.addEventListener('message', (ev) => {
  const m = JSON.parse(ev.data);
  if (m.id && pending.has(m.id)) {
    const { res, rej } = pending.get(m.id);
    pending.delete(m.id);
    m.error ? rej(new Error(JSON.stringify(m.error))) : res(m.result);
  } else if (m.method === 'Runtime.exceptionThrown') {
    problems.push(`异常:${(m.params.exceptionDetails.text || '').slice(0, 60)}`);
  } else if (m.method === 'Runtime.consoleAPICalled' && m.params.type === 'error') {
    problems.push(`console.error:${m.params.args.map((a) => a.value ?? a.description ?? '').join(' ').slice(0, 70)}`);
  } else if (m.method === 'Network.responseReceived') {
    const r = m.params.response;
    if (r.status >= 400 && !r.url.includes('favicon')) {
      problems.push(`HTTP${r.status}:${r.url.replace(BASE, '').slice(0, 60)}`);
    }
  }
});
await new Promise((r) => ws.addEventListener('open', r));
const send = (method, params = {}) => {
  const i = ++id;
  ws.send(JSON.stringify({ id: i, method, params }));
  return new Promise((r) => pending.set(i, { res: r }));
};
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const ev = async (x) => (await send('Runtime.evaluate', { expression: x, returnByValue: true })).result.value;

await send('Runtime.enable');
await send('Network.enable');
await send('Page.enable');

const rows = [];
for (const p of PATHS) {
  problems = [];
  await send('Page.navigate', { url: `${BASE}/${p}` });
  await sleep(3200);
  const info = await ev(`(() => {
    const t = document.body.innerText.replace(/\\s+/g,' ').trim();
    const isLogin = !!document.querySelector('input[type=password]');
    const hasErr = /加载失败|出错了|Something went wrong|Cannot read|is not a function/.test(t);
    // 取主内容区首行非侧栏文本作为签名
    const sig = t.replace(/^Nexora\\s*/,'').slice(0, 60);
    return JSON.stringify({ len: t.length, isLogin, hasErr, sig });
  })()`);
  const o = JSON.parse(info);
  rows.push({ p, ...o, probs: [...new Set(problems)] });
}

console.log('路由'.padEnd(42), '字符', '状态');
console.log('-'.repeat(110));
for (const r of rows) {
  let st = '✓';
  if (r.isLogin) st = '✗ 被踢回登录页';
  else if (r.hasErr) st = '✗ 页面报错';
  else if (r.len < 200) st = '✗ 疑似空页';
  else if (r.probs.length) st = '⚠ 有网络/异常';
  console.log(r.p.padEnd(42), String(r.len).padStart(5), st);
  if (r.probs.length) r.probs.slice(0, 3).forEach((x) => console.log(' '.repeat(44) + '↳ ' + x));
}

const bad = rows.filter((r) => r.isLogin || r.hasErr || r.len < 200 || r.probs.length);
console.log(`\n合计 ${rows.length} 条，异常 ${bad.length} 条`);
ws.close();
