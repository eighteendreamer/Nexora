// 用 Chrome DevTools Protocol 驱动真实浏览器做前端联调。
// Node 22 内置 WebSocket，因此零依赖。
// 用法: node scripts/e2e/ui-check.mjs <baseUrl> <tenantId> <username> <password>

const [, , BASE, TENANT, USER, PASS] = process.argv;
const DEBUG_PORT = 9333;

async function cdpTargets() {
  const res = await fetch(`http://127.0.0.1:${DEBUG_PORT}/json/list`);
  return res.json();
}

function connect(wsUrl) {
  return new Promise((resolve, reject) => {
    const ws = new WebSocket(wsUrl);
    let id = 0;
    const pending = new Map();
    const logs = [];
    ws.addEventListener('open', () =>
      resolve({
        send(method, params = {}) {
          const msgId = ++id;
          ws.send(JSON.stringify({ id: msgId, method, params }));
          return new Promise((res, rej) => pending.set(msgId, { res, rej }));
        },
        logs,
        close: () => ws.close(),
      }),
    );
    ws.addEventListener('error', reject);
    ws.addEventListener('message', (ev) => {
      const msg = JSON.parse(ev.data);
      if (msg.id && pending.has(msg.id)) {
        const { res, rej } = pending.get(msg.id);
        pending.delete(msg.id);
        msg.error ? rej(new Error(JSON.stringify(msg.error))) : res(msg.result);
      } else if (msg.method === 'Runtime.consoleAPICalled') {
        logs.push(`[console.${msg.params.type}] ${msg.params.args.map((a) => a.value ?? a.description ?? '').join(' ')}`);
      } else if (msg.method === 'Runtime.exceptionThrown') {
        logs.push(`[页面异常] ${msg.params.exceptionDetails.text} ${msg.params.exceptionDetails.exception?.description ?? ''}`);
      } else if (msg.method === 'Network.responseReceived') {
        const r = msg.params.response;
        if (r.status >= 400) logs.push(`[HTTP ${r.status}] ${r.url.replace(BASE, '')}`);
      }
    });
  });
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const client = await (async () => {
  const targets = await cdpTargets();
  const page = targets.find((t) => t.type === 'page');
  if (!page) throw new Error('找不到 page target');
  return connect(page.webSocketDebuggerUrl);
})();

const { send, logs } = client;
await send('Runtime.enable');
await send('Network.enable');
await send('Page.enable');

console.log('=== 1. 打开首页 ===');
await send('Page.navigate', { url: BASE });
await sleep(4000);
const t1 = await send('Runtime.evaluate', {
  expression: 'document.body.innerText.slice(0,300)',
  returnByValue: true,
});
console.log(t1.result.value?.trim() || '(空)');

console.log('\n=== 2. 填写登录表单并提交 ===');
// 用 React 友好的方式赋值：触发 input 事件，否则受控组件不会更新 state
const fillAndSubmit = `
(() => {
  const setVal = (el, v) => {
    const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
    setter.call(el, v);
    el.dispatchEvent(new Event('input', { bubbles: true }));
  };
  const inputs = [...document.querySelectorAll('input')];
  const byName = (n) => inputs.find(i => (i.name||'').toLowerCase().includes(n) || (i.id||'').toLowerCase().includes(n) || (i.placeholder||'').includes(n));
  const tenantEl = byName('tenant') || inputs[0];
  const userEl = byName('user') || inputs[1];
  const passEl = document.querySelector('input[type=password]');
  setVal(tenantEl, ${JSON.stringify(TENANT)});
  setVal(userEl, ${JSON.stringify(USER)});
  setVal(passEl, ${JSON.stringify(PASS)});
  const btn = [...document.querySelectorAll('button')].find(b => (b.textContent||'').includes('登录'));
  if (!btn) return '找不到登录按钮；inputs=' + inputs.length;
  btn.click();
  return 'submitted: tenant=' + tenantEl.value + ' user=' + userEl.value + ' passLen=' + passEl.value.length;
})()
`;
const r2 = await send('Runtime.evaluate', { expression: fillAndSubmit, returnByValue: true });
console.log(r2.result.value);

await sleep(6000);

console.log('\n=== 3. 登录后的页面 ===');
console.log('URL:', (await send('Runtime.evaluate', { expression: 'location.href', returnByValue: true })).result.value);
const t3 = await send('Runtime.evaluate', {
  expression: 'document.body.innerText.slice(0,700)',
  returnByValue: true,
});
console.log(t3.result.value?.trim() || '(空)');

console.log('\n=== 4. 侧栏导航项 ===');
const nav = await send('Runtime.evaluate', {
  expression: `JSON.stringify([...document.querySelectorAll('nav a, aside a, [role=navigation] a')].map(a=>a.textContent.trim()).filter(Boolean))`,
  returnByValue: true,
});
console.log(nav.result.value);

console.log('\n=== 5. 控制台/网络问题 ===');
if (logs.length === 0) console.log('  ✓ 无异常、无 4xx/5xx');
else [...new Set(logs)].slice(0, 20).forEach((l) => console.log('  ' + l));

client.close();
