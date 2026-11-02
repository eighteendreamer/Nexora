// 验证「新建项目」的写操作路径（浏览器里真实提交）。
const BASE = 'http://127.0.0.1:5199';
const [, , TENANT, USER, PASS] = process.argv;
const CODE = 'UIP' + String(Date.now()).slice(-5);
const NAME = '浏览器创建的项目 ' + CODE;

const list = await (await fetch('http://127.0.0.1:9333/json/list')).json();
const page = list.find((t) => t.type === 'page');
const ws = new WebSocket(page.webSocketDebuggerUrl);
let id = 0;
const p = new Map();
const probs = [];
ws.addEventListener('message', (e) => {
  const m = JSON.parse(e.data);
  if (m.id && p.has(m.id)) { p.get(m.id)(m.result); p.delete(m.id); }
  else if (m.method === 'Runtime.exceptionThrown') probs.push('异常: ' + (m.params.exceptionDetails.text || '').slice(0, 80));
  else if (m.method === 'Runtime.consoleAPICalled' && m.params.type === 'error') probs.push('console.error: ' + m.params.args.map((a) => a.value ?? a.description ?? '').join(' ').slice(0, 80));
  else if (m.method === 'Network.responseReceived') {
    const r = m.params.response;
    if (r.status >= 400 && !r.url.includes('favicon')) probs.push('HTTP' + r.status + ' ' + r.url.replace(BASE, '').slice(0, 60));
  }
});
await new Promise((r) => ws.addEventListener('open', r));
const send = (method, params = {}) => {
  const i = ++id;
  ws.send(JSON.stringify({ id: i, method, params }));
  return new Promise((r) => p.set(i, r));
};
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const ev = async (x) => (await send('Runtime.evaluate', { expression: x, returnByValue: true, awaitPromise: true })).result.value;
await send('Runtime.enable');
await send('Network.enable');
await send('Page.enable');

console.log('=== 1. 登录 ===');
await send('Page.navigate', { url: BASE });
await sleep(3500);
if (await ev(`!!document.querySelector('input[type=password]')`)) {
  await ev(`(() => {
    const setV=(el,v)=>{Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(el,v);el.dispatchEvent(new Event('input',{bubbles:true}));};
    const ins=[...document.querySelectorAll('input')];
    setV(ins[0], ${JSON.stringify(TENANT)}); setV(ins[1], ${JSON.stringify(USER)});
    setV(document.querySelector('input[type=password]'), ${JSON.stringify(PASS)});
    [...document.querySelectorAll('button')].find(b=>(b.textContent||'').includes('登录')).click(); return 1; })()`);
  await sleep(6000);
}
console.log('  URL:', await ev('location.href'));

console.log('\n=== 2. 进项目列表 ===');
await send('Page.navigate', { url: BASE + '/projects' });
await sleep(4500);
const before = await ev(`(document.body.innerText.match(/共 (\\d+) 个项目/)||[])[1] ?? '?'`);
console.log('  操作前项目数:', before);

console.log('\n=== 3. 点「创建项目」 ===');
console.log(' ', await ev(`(() => {
  const b=[...document.querySelectorAll('button')].find(x=>/创建项目/.test(x.textContent||''));
  if(!b) return '找不到按钮';
  b.click(); return 'clicked'; })()`));
await sleep(2500);

console.log('\n=== 4. 对话框字段 ===');
console.log(await ev(`JSON.stringify([...document.querySelectorAll('[role=dialog] input,[role=dialog] textarea,[role=dialog] select')].map(e=>({t:e.tagName,type:e.type||'',name:e.name||'',id:e.id||'',ph:e.placeholder||''})))`));

console.log('\n=== 5. 填表 ===');
console.log(' ', await ev(`(() => {
  const d=document.querySelector('[role=dialog]'); if(!d) return '对话框未出现';
  const setV=(el,v)=>{const pr=el.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(pr,'value').set.call(el,v);el.dispatchEvent(new Event('input',{bubbles:true}));};
  const ins=[...d.querySelectorAll('input:not([type=checkbox]):not([type=radio]),textarea')];
  const by=(n)=>ins.find(i=>((i.name||'')+(i.id||'')+(i.placeholder||'')).toLowerCase().includes(n));
  const codeEl=by('code')||ins[0], nameEl=by('name')||ins[1];
  const orgEl=ins.find(i=>(i.id||'').includes('organization'));
  if(orgEl) setV(orgEl, '3');
  setV(codeEl, ${JSON.stringify(CODE)}); setV(nameEl, ${JSON.stringify(NAME)});
  const sel=[...d.querySelectorAll('select')].find(s=>s.options.length>1);
  if(sel){ sel.value=sel.options[1].value; sel.dispatchEvent(new Event('change',{bubbles:true})); }
  return 'code='+codeEl.value+' name='+nameEl.value+' 企业选项数='+(sel?sel.options.length:0);
})()`));

console.log('\n=== 6. 提交 ===');
console.log(' ', await ev(`(() => {
  const d=document.querySelector('[role=dialog]'); const bs=[...d.querySelectorAll('button')];
  const b=bs.find(x=>/创建|确定|保存|提交/.test((x.textContent||'').trim()));
  if(!b) return '找不到提交按钮: '+JSON.stringify(bs.map(x=>x.textContent.trim()));
  b.click(); return 'clicked: '+b.textContent.trim(); })()`));
await sleep(6000);

console.log('\n=== 7. 结果 ===');
const after = await ev(`(document.body.innerText.match(/共 (\\d+) 个项目/)||[])[1] ?? '?'`);
console.log('  操作后项目数:', after, '（前:', before, '）');
console.log('  出现新项目:', await ev(`document.body.innerText.includes(${JSON.stringify(NAME)})`));
const u = [...new Set(probs)];
console.log('\n=== 8. 网络与异常 ===');
if (!u.length) console.log('  ✓ 无异常、无 4xx/5xx');
else u.slice(0, 10).forEach((x) => console.log('  ' + x));
ws.close();
