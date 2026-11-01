// M23 插件页的交互链路验证（真实浏览器 + 真实后端）。
//
// 链路：/plugins → 点「登记插件」→ 填表 → 提交 → 行内「校验」→ 行内「登记为可用」
// 断言：① 登记后按钮「登记为可用」是 **disabled**（未校验不能启用，后端 428 的前端镜像）
//       ② 校验后行内出现「通过」
//       ③ 登记为可用后状态变「已登记为可用」
//
// 用法：MSYS_NO_PATHCONV=1 node scripts/e2e/m23_ui_chain.mjs http://localhost:5173
// ⚠️ 前置：已用 ui-check.mjs 建立登录会话（同一个 Chrome 实例）。
// ⚠️ 填受控输入必须用**原生 setter**（MEMORY.md 5.15）：直接赋 .value 不会触发 React 的 onChange。

const [, , BASE = 'http://localhost:5173'] = process.argv;
const DEBUG_PORT = 9333;
const PLUGIN_ID = 'ui-e2e-' + Date.now().toString(36);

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

async function waitFor(expression, label, timeoutMs = 20000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if (await evalJs(expression)) return true;
    await sleep(250);
  }
  console.log('  （等待超时：' + label + '）');
  return false;
}

/** 按文本点按钮（全局）。 */
const clickByText = (text) =>
  evalJs(`(() => {
    const b = [...document.querySelectorAll('button')].find(x => x.textContent.trim() === ${JSON.stringify(text)});
    if (!b) return 'not-found';
    b.click();
    return 'clicked';
  })()`);

/** 在包含某段文本的行里点按钮。 */
const clickInRow = (needle, text) =>
  evalJs(`(() => {
    const row = [...document.querySelectorAll('tr')].find(r => r.textContent.includes(${JSON.stringify(needle)}));
    if (!row) return 'row-not-found';
    const b = [...row.querySelectorAll('button')].find(x => x.textContent.trim() === ${JSON.stringify(text)});
    if (!b) return 'btn-not-found';
    b.click();
    return 'clicked';
  })()`);

/** 行内某按钮是否 disabled。 */
const rowButtonDisabled = (needle, text) =>
  evalJs(`(() => {
    const row = [...document.querySelectorAll('tr')].find(r => r.textContent.includes(${JSON.stringify(needle)}));
    if (!row) return 'row-not-found';
    const b = [...row.querySelectorAll('button')].find(x => x.textContent.trim() === ${JSON.stringify(text)});
    return b ? b.disabled : 'btn-not-found';
  })()`);

/** 填受控 input（原生 setter + input 事件）。 */
const fill = (selector, value) =>
  evalJs(`(() => {
    const el = document.querySelector(${JSON.stringify(selector)});
    if (!el) return 'not-found';
    const proto = el instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, ${JSON.stringify(value)});
    el.dispatchEvent(new Event('input', { bubbles: true }));
    return el.value;
  })()`);

console.log('=== 1. 打开 /plugins ===');
await send('Page.enable');
await send('Page.navigate', { url: BASE + '/plugins' });
await sleep(2500);
const hasTable = await evalJs(`!!document.querySelector('table') || document.body.textContent.includes('还没有插件登记')`);
check('页面渲染（表格或空态）', hasTable);
check(
  '⚠️ 页面写明「不装载插件代码」',
  await evalJs(`document.body.textContent.includes('不会装载插件代码')`),
);
check(
  '⚠️ 页面写明「不提供上传插件包」',
  await evalJs(`document.body.textContent.includes('不提供「上传插件包」')`),
);

console.log('=== 2. 登记插件 ' + PLUGIN_ID + ' ===');
const opened = await clickByText('登记插件');
check('点开「登记插件」对话框', opened === 'clicked', String(opened));
await sleep(800);
await fill('#plugin-id', PLUGIN_ID);
await fill('#plugin-name', 'UI 链路验证插件');
await fill('#plugin-version', '1.0.0');
await fill('#plugin-author', 'nexora-e2e');
// ⚠️ 实现类用平台里真实存在的类：后端只做 Class.forName（不初始化）
await fill('#plugin-impl', 'com.nexora.plugin.application.PluginQueryService');
await sleep(200);
const submitted = await clickByText('确认登记');
check('提交登记', submitted === 'clicked', String(submitted));
const rowAppeared = await waitFor(
  `document.body.textContent.includes(${JSON.stringify(PLUGIN_ID)})`,
  '新行出现',
);
check('新行出现在列表里', rowAppeared);

console.log('=== 3. ⚠️ 未校验时「登记为可用」必须是 disabled ===');
const disabledBefore = await rowButtonDisabled(PLUGIN_ID, '登记为可用');
check('未校验 → 按钮 disabled（后端 428 的前端镜像）', disabledBefore === true, String(disabledBefore));

console.log('=== 4. 行内「校验」 ===');
const validated = await clickInRow(PLUGIN_ID, '校验');
check('点行内「校验」', validated === 'clicked', String(validated));
const badgeOk = await waitFor(
  `(() => {
    const row = [...document.querySelectorAll('tr')].find(r => r.textContent.includes(${JSON.stringify(PLUGIN_ID)}));
    return !!row && row.textContent.includes('通过');
  })()`,
  '校验徽标变「通过」',
);
check('校验后行内出现「通过」', badgeOk);

console.log('=== 5. 行内「登记为可用」 ===');
const enabled = await clickInRow(PLUGIN_ID, '登记为可用');
check('点行内「登记为可用」', enabled === 'clicked', String(enabled));
const stateOk = await waitFor(
  `(() => {
    const row = [...document.querySelectorAll('tr')].find(r => r.textContent.includes(${JSON.stringify(PLUGIN_ID)}));
    return !!row && row.textContent.includes('已登记为可用');
  })()`,
  '状态变「已登记为可用」',
);
check('状态变「已登记为可用」', stateOk);

console.log('=== 6. 扩展点统计应 +1 ===');
await send('Page.navigate', { url: BASE + '/plugins/extension-points' });
await sleep(2000);
// ⚠️ 默认扩展点是下拉里的**第一个**，而扩展点按 code 升序 → 是 ai.provider（不是 payment.provider）。
//    第一版脚本查错了行，误报成缺陷 —— 「脚本失败先怀疑脚本」。
const usage = await evalJs(`(() => {
  const row = [...document.querySelectorAll('tr')].find(r => r.textContent.includes('ai.provider'));
  return row ? row.textContent : 'row-not-found';
})()`);
check('ai.provider 扩展点显示「已登记 N 个」', String(usage).includes('已登记'), String(usage).slice(0, 140));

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
