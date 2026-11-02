// 在真实浏览器里验证「写操作」：点新建需求 → 填表 → 提交 → 验证列表出现新行。
// 零依赖（Node 22 内置 WebSocket + fetch 直连 CDP）。
// 用法: node scripts/e2e/ui-write.mjs <baseUrl> <tenantId> <username> <password>

const [, , BASE, TENANT, USER, PASS] = process.argv;
const PORT = 9333;

const list = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json();
const page = list.find((t) => t.type === 'page');
const ws = new WebSocket(page.webSocketDebuggerUrl);
let id = 0;
const pending = new Map();
const problems = [];

ws.addEventListener('message', (ev) => {
  const m = JSON.parse(ev.data);
  if (m.id && pending.has(m.id)) {
    const { res, rej } = pending.get(m.id);
    pending.delete(m.id);
    m.error ? rej(new Error(JSON.stringify(m.error))) : res(m.result);
  } else if (m.method === 'Runtime.exceptionThrown') {
    problems.push(`[页面异常] ${m.params.exceptionDetails.text}`.slice(0, 160));
  } else if (m.method === 'Runtime.consoleAPICalled' && m.params.type === 'error') {
    problems.push(`[console.error] ${m.params.args.map((a) => a.value ?? a.description ?? '').join(' ')}`.slice(0, 200));
  } else if (m.method === 'Network.responseReceived') {
    const r = m.params.response;
    if (r.status >= 400) problems.push(`[HTTP ${r.status}] ${m.params.requestId} ${r.url.replace(BASE, '')}`.slice(0, 200));
  }
});
await new Promise((r) => ws.addEventListener('open', r));
const send = (method, params = {}) => {
  const msgId = ++id;
  ws.send(JSON.stringify({ id: msgId, method, params }));
  return new Promise((r, rej) => pending.set(msgId, { res: r, rej }));
};
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const evalJs = async (expression) =>
  (await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true })).result.value;

await send('Runtime.enable');
await send('Network.enable');
await send('Page.enable');

console.log('=== 1. 打开并登录 ===');
await send('Page.navigate', { url: BASE });
await sleep(3500);
const needLogin = await evalJs(`!!document.querySelector('input[type=password]')`);
if (needLogin) {
  await evalJs(`(() => {
    const setVal=(el,v)=>{const s=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;s.call(el,v);el.dispatchEvent(new Event('input',{bubbles:true}));};
    const ins=[...document.querySelectorAll('input')];
    setVal(ins[0], ${JSON.stringify(TENANT)});
    setVal(ins[1], ${JSON.stringify(USER)});
    setVal(document.querySelector('input[type=password]'), ${JSON.stringify(PASS)});
    [...document.querySelectorAll('button')].find(b=>(b.textContent||'').includes('登录')).click();
    return 'submitted';
  })()`);
  await sleep(6000);
}
console.log('  当前 URL:', await evalJs('location.href'));

console.log('\n=== 2. 进入需求页 ===');
await send('Page.navigate', { url: `${BASE}/projects/1/requirements` });
await sleep(5500);
const before = await evalJs(`(document.body.innerText.match(/共 (\\d+) 条需求/)||[])[1] ?? '?'`);
console.log('  操作前的需求条数:', before);

console.log('\n=== 3. 点击「新建需求」 ===');
const clicked = await evalJs(`(() => {
  const b=[...document.querySelectorAll('button')].find(x=>(x.textContent||'').trim()==='新建需求');
  if(!b) return '找不到按钮';
  b.click(); return 'clicked';
})()`);
console.log(' ', clicked);
await sleep(2500);

console.log('\n=== 4. 对话框里的表单字段 ===');
const fields = await evalJs(`JSON.stringify([...document.querySelectorAll('[role=dialog] input, [role=dialog] textarea, [role=dialog] select, [role=dialog] button')].map(e=>({tag:e.tagName,type:e.type||'',name:e.name||'',id:e.id||'',ph:e.placeholder||'',txt:(e.textContent||'').trim().slice(0,20)})))`);
console.log(' ', fields);

console.log('\n=== 5. 填表并提交 ===');
const filled = await evalJs(`(() => {
  const dlg=document.querySelector('[role=dialog]');
  if(!dlg) return '对话框未出现';
  const setV=(el,v)=>{const p=el.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(p,'value').set.call(el,v);el.dispatchEvent(new Event('input',{bubbles:true}));};
  const inputs=[...dlg.querySelectorAll('input:not([type=checkbox]):not([type=radio]), textarea')];
  const byName=(n)=>inputs.find(i=>(i.name||i.id||'').toLowerCase().includes(n));
  const titleEl = byName('title') || inputs.find(i=>i.tagName==='INPUT' && i.type==='text');
  if(!titleEl) return '找不到标题输入框；inputs='+inputs.length;
  setV(titleEl, '浏览器提交的需求');
  return 'title filled: ' + titleEl.value;
})()`);
console.log(' ', filled);

// 提交
const submitted = await evalJs(`(() => {
  const dlg=document.querySelector('[role=dialog]');
  const btns=[...dlg.querySelectorAll('button')];
  const b=btns.find(x=>/创建需求|确定|保存|提交/.test((x.textContent||'').trim()));
  if(!b) return '找不到提交按钮；' + JSON.stringify(btns.map(x=>x.textContent.trim()));
  b.click(); return 'clicked: ' + b.textContent.trim();
})()`);
console.log(' ', submitted);
await sleep(6000);

console.log('\n=== 6. 结果 ===');
const after = await evalJs(`(document.body.innerText.match(/共 (\\d+) 条需求/)||[])[1] ?? '?'`);
console.log('  操作后的需求条数:', after);
console.log('  是否出现新行:', await evalJs(`document.body.innerText.includes('浏览器提交的需求')`));
const txt = await evalJs(`document.body.innerText.replace(/\\n{2,}/g,"\\n").slice(0,600)`);
console.log('  页面片段:', txt?.replace(/\n/g, ' | ').slice(0, 300));

console.log('\n=== 7. 网络与异常 ===');
const uniq = [...new Set(problems)];
if (!uniq.length) console.log('  ✓ 无异常、无 4xx/5xx');
else uniq.slice(0, 12).forEach((x) => console.log('  ' + x));

ws.close();
