// 浏览器验证 M14 的承重交互：新建仓库 → webhook token 一次性回显 → 关闭后不再可见。
// 用法: node scripts/e2e/ui-repo-token.mjs <baseUrl>
const [, , BASE] = process.argv;
const PORT = 9333;

const list = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json();
const page = list.find((t) => t.type === 'page');
if (!page) throw new Error('找不到 page target');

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
    problems.push(`异常:${(m.params.exceptionDetails.text || '').slice(0, 120)}`);
  } else if (m.method === 'Runtime.consoleAPICalled' && m.params.type === 'error') {
    problems.push(
      `console.error:${m.params.args.map((a) => a.value ?? a.description ?? '').join(' ').slice(0, 120)}`,
    );
  } else if (m.method === 'Network.responseReceived') {
    const r = m.params.response;
    if (r.status >= 400 && !r.url.includes('favicon')) {
      problems.push(`HTTP${r.status}:${r.url.replace(BASE, '').slice(0, 80)}`);
    }
  }
});

await new Promise((resolve) => ws.addEventListener('open', resolve));

function send(method, params = {}) {
  const msgId = ++id;
  ws.send(JSON.stringify({ id: msgId, method, params }));
  return new Promise((res, rej) => pending.set(msgId, { res, rej }));
}

async function evaluate(expression) {
  const result = await send('Runtime.evaluate', {
    expression,
    returnByValue: true,
    awaitPromise: true,
  });
  if (result.exceptionDetails) {
    throw new Error(result.exceptionDetails.text + ' ' + (result.exceptionDetails.exception?.description ?? ''));
  }
  return result.result.value;
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const results = [];
function check(name, ok, detail = '') {
  results.push([name, ok, detail]);
  console.log((ok ? '  PASS ' : '  FAIL ') + name + (detail ? ' :: ' + detail : ''));
}

await send('Runtime.enable');
await send('Network.enable');
await send('Page.enable');

const stamp = String(Date.now()).slice(-6);
const name = `UI-仓库-${stamp}`;

// ① 打开仓库页
await send('Page.navigate', { url: `${BASE}/ci/repositories` });
await sleep(2000);
let text = await evaluate('document.body.innerText');
check('仓库页已打开', text.includes('流水线挂在仓库下'), '');

// ② 点「新建仓库」
const opened = await evaluate(`(() => {
  const btn = [...document.querySelectorAll('button')].find((n) => n.textContent.trim() === '新建仓库');
  if (!btn) return false;
  btn.click();
  return true;
})()`);
check('找到并点击「新建仓库」', opened === true);
await sleep(600);
text = await evaluate('document.body.innerText');
check('新建对话框已打开', text.includes('只显示一次'), '');

// ③ 填表（React 受控输入：必须用原生 setter + input 事件）
await evaluate(`(() => {
  const setValue = (el, value) => {
    const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
    setter.call(el, value);
    el.dispatchEvent(new Event('input', { bubbles: true }));
  };
  setValue(document.getElementById('repo-name'), ${JSON.stringify(name)});
  setValue(document.getElementById('repo-url'), ${JSON.stringify('https://git.example.com/e2e/ui-' + stamp + '.git')});
  return true;
})()`);
await sleep(300);
const typed = await evaluate(
  `document.getElementById('repo-name').value + '|' + document.getElementById('repo-url').value`,
);
check('表单值已写入（受控输入生效）', typed.startsWith(name), typed);

// ④ 提交
const submitted = await evaluate(`(() => {
  const btn = [...document.querySelectorAll('button')].find((n) => n.textContent.trim() === '创建');
  if (!btn) return false;
  btn.click();
  return true;
})()`);
check('找到并点击「创建」', submitted === true);
await sleep(2500);

// ⑤ token 一次性回显
text = await evaluate('document.body.innerText');
const tokenMatch = text.match(/whk_[0-9a-f]{8,}/);
check('TokenRevealDialog 出现（含「只显示这一次」）', text.includes('只显示这一次'), '');
check('对话框里有 whk_ 开头的明文 token', tokenMatch !== null, tokenMatch ? tokenMatch[0].slice(0, 14) : '未找到');
check('对话框里有 Payload URL 与配置指引', text.includes('Payload URL') && text.includes('Webhooks'), '');
check('有「关闭后不再显示」的警示', text.includes('关闭后不再显示') || text.includes('关闭本窗口后不再显示'), '');
check('有复制按钮', (await evaluate(`[...document.querySelectorAll('button')].filter((n) => n.textContent.includes('复制')).length`)) >= 2);

// ⑥ 关闭对话框 → token 不再可见
await evaluate(`(() => {
  const btn = [...document.querySelectorAll('button')].find((n) => n.textContent.trim() === '我已保存');
  if (btn) btn.click();
  return true;
})()`);
await sleep(800);
text = await evaluate('document.body.innerText');
check('关闭后对话框消失', !text.includes('只显示这一次'), '');
check(
  '⚠️ 关闭后页面上不再出现该 token',
  tokenMatch === null || !text.includes(tokenMatch[0]),
  tokenMatch ? tokenMatch[0].slice(0, 14) : '',
);
check('新建的仓库出现在列表里', text.includes(name), name);

console.log();
console.log('=== 控制台 / 网络异常 ===');
console.log(problems.length === 0 ? '（无）' : problems.join('\n'));

const failed = results.filter(([, ok]) => !ok);
console.log();
console.log(`共 ${results.length} 项，失败 ${failed.length} 项`);
ws.close();
process.exit(failed.length === 0 && problems.length === 0 ? 0 : 1);
