// M18「AI 起草」按钮的交互链路验证（真实浏览器 + 真实后端 + 本地假上游）。
//
// 链路：/reports/datasets → 新建数据集 → 点「AI 起草」→ 填自然语言 → 生成 →
//       断言 **表单被预填**（名称 / SQL / 描述）→ 取消（不落库）
//
// ⚠️ 断言的是「预填」而不是「保存成功」：草稿**不落库**（Nexora_AI/01 D2211），
//    保存走 M18 自己的端点（需要校验）。这条链路验的是「跨模块那一跳」。
//
// 用法：MSYS_NO_PATHCONV=1 node scripts/e2e/m22_ui_ai_draft.mjs http://localhost:5173
// 前置：① 已登录（ui-check.mjs）；② 有一个指向假上游的 AI provider；③ 假上游在跑。

const [, , BASE = 'http://localhost:5173'] = process.argv;
const DEBUG_PORT = 9333;

const passed = [];
const failed = [];
function check(name, ok, detail = '') {
  if (ok) {
    passed.push(name);
    console.log('  OK   ' + name);
  } else {
    failed.push(name + ' —— ' + detail);
    console.log('  FAIL ' + name + ' —— ' + detail);
  }
}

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
    problems.push('[页面异常] ' + (m.params.exceptionDetails.text ?? '').slice(0, 160));
  } else if (m.method === 'Network.responseReceived') {
    const r2 = m.params.response;
    if (r2.status >= 400 && !r2.url.includes('favicon')) {
      problems.push(`[HTTP ${r2.status}] ${r2.url.replace(BASE, '')}`);
    }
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
await send('Page.enable');

async function evalJs(expression) {
  const out = await send('Runtime.evaluate', {
    expression,
    awaitPromise: true,
    returnByValue: true,
  });
  if (out.exceptionDetails) {
    throw new Error('evaluate 失败：' + JSON.stringify(out.exceptionDetails).slice(0, 300));
  }
  return out.result.value;
}
async function waitFor(expression, label, timeoutMs = 25000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if (await evalJs(expression)) return true;
    await sleep(300);
  }
  console.log('  （等待超时：' + label + '）');
  return false;
}
const clickByText = (text, scope = 'document') =>
  evalJs(`(() => {
    const root = ${scope};
    const b = [...root.querySelectorAll('button')].find(x => x.textContent.trim() === ${JSON.stringify(text)});
    if (!b) return 'not-found';
    b.click();
    return 'clicked';
  })()`);
const fill = (selector, value) =>
  evalJs(`(() => {
    const el = document.querySelector(${JSON.stringify(selector)});
    if (!el) return 'not-found';
    const proto = el instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, ${JSON.stringify(value)});
    el.dispatchEvent(new Event('input', { bubbles: true }));
    return el.value;
  })()`);
const valueOf = (selector) =>
  evalJs(`(() => { const el = document.querySelector(${JSON.stringify(selector)}); return el ? el.value : 'not-found'; })()`);

console.log('=== 1. 打开 /reports/datasets 并打开「新建数据集」 ===');
await send('Page.navigate', { url: BASE + '/reports/datasets' });
await sleep(2500);
check('页面渲染', await evalJs(`document.body.textContent.includes('数据集')`));
const opened = await clickByText('新建数据集');
check('点开「新建数据集」', opened === 'clicked', String(opened));
await sleep(800);
check(
  '⚠️ 对话框里有「AI 起草」按钮',
  await evalJs(`document.body.textContent.includes('AI 起草')`),
);

console.log('=== 2. 点「AI 起草」并生成 ===');
const draftOpened = await clickByText('AI 起草', 'document.querySelector(\'[role="dialog"]\')');
check('点开「AI 起草」', draftOpened === 'clicked', String(draftOpened));
await sleep(800);
await fill('#ai-draft-nl', '按名字统计 demo_user 人数，用柱状图');
await fill('#ai-draft-schema', 'demo_user(id, name)');
await sleep(200);
const submitted = await clickByText('生成草稿（消耗一次调用）');
check('提交生成', submitted === 'clicked', String(submitted));

console.log('=== 3. ⚠️ 断言表单被预填（草稿不落库，只填表单）===');
const filled = await waitFor(
  `(() => { const el = document.querySelector('#dataset-name'); return !!el && el.value.length > 0; })()`,
  '名称被预填',
);
check('名称被预填', filled);
const name = await valueOf('#dataset-name');
const sql = await valueOf('#dataset-sql');
const description = await valueOf('#dataset-description');
check('名称 = 草稿的 datasetName', name === 'UI 验证：demo_user 行数', String(name));
check('SQL = 草稿的 sql', sql === 'select name, id from demo_user', String(sql));
check(
  '描述里带图表类型与度量（可追溯草稿来源）',
  description.includes('BAR') && description.includes('COUNT'),
  String(description),
);

console.log('=== 4. 取消不保存（草稿不应落库）===');
const cancelled = await clickByText('取消');
check('点「取消」', cancelled === 'clicked', String(cancelled));
await sleep(1200);
const stillThere = await evalJs(`document.body.innerText.includes('UI 验证：demo_user 行数')`);
check('⚠️ 列表里没有这条（草稿未落库）', stillThere === false, '它出现在了列表里');

console.log('');
console.log('=== 控制台/网络问题 ===');
if (problems.length === 0) console.log('  --- 无异常、无 4xx/5xx ---');
else problems.forEach((p) => console.log('  ' + p));

console.log('');
console.log(`通过 ${passed.length} 项，失败 ${failed.length} 项`);
ws.close();
if (failed.length > 0) {
  failed.forEach((f) => console.log('  - ' + f));
  process.exit(1);
}
