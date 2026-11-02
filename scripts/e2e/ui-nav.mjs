// 在已登录的浏览器里导航到指定路径并 dump 页面文本 + 网络问题。
// 用法: node scripts/e2e/ui-nav.mjs <baseUrl> <path1> [path2] ...

const [, , BASE, ...PATHS] = process.argv;
const DEBUG_PORT = 9333;

const res = await fetch(`http://127.0.0.1:${DEBUG_PORT}/json/list`);
const page = (await res.json()).find((t) => t.type === 'page');
if (!page) throw new Error('找不到 page target');

const ws = new WebSocket(page.webSocketDebuggerUrl);
let id = 0;
const pending = new Map();
const problems = [];

ws.addEventListener('message', (ev) => {
  const m = JSON.parse(ev.data);
  if (m.id && pending.has(m.id)) {
    const { res: r, rej } = pending.get(m.id);
    pending.delete(m.id);
    m.error ? rej(new Error(JSON.stringify(m.error))) : r(m.result);
  } else if (m.method === 'Runtime.exceptionThrown') {
    problems.push(`[页面异常] ${m.params.exceptionDetails.text} ${m.params.exceptionDetails.exception?.description ?? ''}`.slice(0, 200));
  } else if (m.method === 'Runtime.consoleAPICalled' && m.params.type === 'error') {
    problems.push(`[console.error] ${m.params.args.map((a) => a.value ?? a.description ?? '').join(' ')}`.slice(0, 200));
  } else if (m.method === 'Network.responseReceived') {
    const r2 = m.params.response;
    if (r2.status >= 400) problems.push(`[HTTP ${r2.status}] ${r2.url.replace(BASE, '')}`);
  }
});

await new Promise((r) => ws.addEventListener('open', r));
const send = (method, params = {}) => {
  const msgId = ++id;
  ws.send(JSON.stringify({ id: msgId, method, params }));
  return new Promise((r, rej) => pending.set(msgId, { res: r, rej }));
};
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

await send('Runtime.enable');
await send('Network.enable');

for (const p of PATHS) {
  problems.length = 0;
  console.log(`\n${'='.repeat(70)}\n=== ${p} ===`);
  await send('Page.navigate', { url: BASE + p });
  await sleep(5000);
  const t = await send('Runtime.evaluate', {
    expression: 'document.body.innerText.replace(/\\n{2,}/g,"\\n").slice(0,1200)',
    returnByValue: true,
  });
  console.log(t.result.value?.trim() || '(空)');
  const uniq = [...new Set(problems)];
  if (uniq.length) {
    console.log('--- 问题 ---');
    uniq.slice(0, 8).forEach((x) => console.log('  ' + x));
  } else {
    console.log('--- ✓ 无异常、无 4xx/5xx ---');
  }
}

ws.close();
