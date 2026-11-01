/**
 * M08 浏览器写操作验证：**在真实浏览器里点「新建任务」并确认真的落库**。
 *
 * ## 为什么单开这一条
 *
 * `docs/HANDOFF.md` 登记：「**M08 前端的写操作** | 只验证了**页面渲染**，
 * **没在浏览器里点过「新建任务」**」。
 *
 * ⚠️ 这一条的失败形态特别隐蔽（`MEMORY.md` 5.0）：**只看状态码会假绿** ——
 * 前端字段名写错时 Jackson **静默忽略未知字段**，接口 200、
 * 但库里 `title` 是空的（或压根没建）。所以本脚本**必须回读**。
 *
 * ## 它验证的段
 *
 * | 段 | 断言 |
 * |---|---|
 * | T1 | 登录 → 进去任务看板页（`/projects/{id}/board`） |
 * | T2 | 点「新建任务」→ 对话框**真的出现**，且字段清单符合预期 |
 * | T3 | 填标题 → 提交 → **对话框关闭**（没关＝校验失败，要能看到原因） |
 * | T4 | ⚠️⚠️ **回读**：列表里出现该标题（不是只看 200） |
 * | T5 | ⚠️ **刷新页面后仍在**（排除「只是前端本地插了一行」） |
 * | T6 | ⚠️ 全程无 console.error / 无 4xx-5xx 请求（写操作不该有噪音） |
 *
 * ## 用法
 *
 * ```
 * node scripts/e2e/m08_task_write.mjs <baseUrl> <tenantId> <user> <pass>
 * ```
 *
 * ⚠️ 依赖在 9333 端口开着的 headless Chrome（CDP）；零第三方依赖。
 *
 * ## ⚠️⚠️ baseUrl 必须用 `localhost`（不能写 `127.0.0.1`）
 *
 * Vite dev server 实测**只监听 IPv6**（`netstat` 显示 `[::1]:5173`）——
 * 用 `http://127.0.0.1:5173` 会 `ERR_CONNECTION_REFUSED`（我第一次就栽在这，
 * 表现为「页面白屏 / 拿不到项目链接」，很容易误判成应用缺陷）。
 * `localhost` 在 Windows 上会解析到 `::1`，所以能通。
 */

const [, , BASE, TENANT, USER, PASS] = process.argv;
const PORT = 9333;
const STAMP = String(Date.now()).slice(-6);
const TITLE = `浏览器新建的任务 ${STAMP}`;

if (/127\.0\.0\.1/.test(BASE)) {
  console.error('⚠️ baseUrl 用了 127.0.0.1 —— Vite 只监听 IPv6，请改用 http://localhost:5173');
  process.exit(2);
}
const targets = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json();
const page = targets.find((t) => t.type === 'page');
if (!page) {
  console.error('找不到 CDP page 目标 —— headless Chrome 起了吗？（9333）');
  process.exit(2);
}
const ws = new WebSocket(page.webSocketDebuggerUrl);
let id = 0;
const pending = new Map();
const problems = [];

ws.addEventListener('message', (event) => {
  const msg = JSON.parse(event.data);
  if (msg.id && pending.has(msg.id)) {
    const { resolve, reject } = pending.get(msg.id);
    pending.delete(msg.id);
    msg.error ? reject(new Error(JSON.stringify(msg.error))) : resolve(msg.result);
  } else if (msg.method === 'Runtime.exceptionThrown') {
    problems.push(`[页面异常] ${msg.params.exceptionDetails.text}`.slice(0, 160));
  } else if (msg.method === 'Runtime.consoleAPICalled' && msg.params.type === 'error') {
    problems.push(
      `[console.error] ${msg.params.args.map((a) => a.value ?? a.description ?? '').join(' ')}`.slice(0, 200),
    );
  } else if (msg.method === 'Network.responseReceived') {
    const { status, url } = msg.params.response;
    if (status >= 400) problems.push(`[HTTP ${status}] ${url}`.slice(0, 200));
  }
});
await new Promise((resolve) => ws.addEventListener('open', resolve, { once: true }));

const send = (method, params = {}) =>
  new Promise((resolve, reject) => {
    const messageId = ++id;
    pending.set(messageId, { resolve, reject });
    ws.send(JSON.stringify({ id: messageId, method, params }));
  });
const ev = async (expression) =>
  (await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true }))
    .result.value;
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

const passed = [];
const failed = [];
const check = (name, ok, detail = '') => {
  (ok ? passed : failed).push(ok ? name : `${name} —— ${detail}`);
  console.log(`  ${ok ? 'OK  ' : 'FAIL'} ${name}${ok ? '' : ` —— ${detail}`}`);
};
const info = (message) => console.log(`  info ${message}`);

await send('Runtime.enable');
await send('Network.enable');
await send('Page.enable');

// ── T1 登录 ──────────────────────────────────────────────────────────────
console.log('=== T1 登录 ===');
await send('Page.navigate', { url: BASE });
await sleep(3500);
if (await ev(`!!document.querySelector('input[type=password]')`)) {
  await ev(`(() => {
    const setV = (el, v) => {
      Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(el, v);
      el.dispatchEvent(new Event('input', { bubbles: true }));
    };
    const ins = [...document.querySelectorAll('input')];
    setV(ins[0], ${JSON.stringify(TENANT)});
    setV(ins[1], ${JSON.stringify(USER)});
    setV(document.querySelector('input[type=password]'), ${JSON.stringify(PASS)});
    [...document.querySelectorAll('button')].find((b) => (b.textContent || '').includes('登录')).click();
    return true;
  })()`);
  await sleep(6500);
} else {
  info('已有会话（登录页未出现）');
}
check('登录后离开登录页', !(await ev(`!!document.querySelector('input[type=password]')`)), '仍在登录页');

// ── T2 找一个有「新建任务」按钮的项目看板 ────────────────────────────────
console.log('=== T2 进项目任务看板 ===');
await send('Page.navigate', { url: `${BASE}/projects` });
await sleep(4500);
const projectId = await ev(`(() => {
  const a = [...document.querySelectorAll('a[href]')]
    .map((x) => (x.getAttribute('href') || ''))
    .filter((h) => /\\/projects\\/\\d+/.test(h));
  const m = a.length ? a[0].match(/\\/projects\\/(\\d+)/) : null;
  return m ? m[1] : '';
})()`);
info(`用项目 id=${projectId || '（没找到）'}`);
if (!projectId) {
  check('项目列表里能拿到一个项目', false, '没有 /projects/{id} 链接');
  await finish();
}
await send('Page.navigate', { url: `${BASE}/projects/${projectId}/board` });
await sleep(5000);
const hasCreate = await ev(
  `[...document.querySelectorAll('button')].some((b) => /新建任务/.test(b.textContent || ''))`,
);
check('任务看板页有「新建任务」按钮', hasCreate, '按钮不存在（权限或路由问题）');

// ── T3 打开对话框并核对字段 ──────────────────────────────────────────────
console.log('=== T3 打开新建对话框 ===');
await ev(`(() => {
  const b = [...document.querySelectorAll('button')].find((x) => /新建任务/.test(x.textContent || ''));
  if (b) b.click();
  return true;
})()`);
await sleep(2200);
const dialogFields = await ev(
  `JSON.stringify([...document.querySelectorAll('[role=dialog] input,[role=dialog] textarea,[role=dialog] select')]
     .map((e) => ({ tag: e.tagName, type: e.type || '', name: e.name || '', id: e.id || '' })))`,
);
info(`对话框字段：${dialogFields}`);
check('对话框出现且有可填字段', dialogFields !== '[]' && dialogFields.length > 2, dialogFields);

// ── T4 填标题并提交 ──────────────────────────────────────────────────────
console.log('=== T4 填表并提交 ===');
const filled = await ev(`(() => {
  const d = document.querySelector('[role=dialog]');
  if (!d) return '对话框不在';
  const setV = (el, v) => {
    const proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, v);
    el.dispatchEvent(new Event('input', { bubbles: true }));
  };
  const title = d.querySelector('input[name=title], #task-title, input[id*=title]');
  if (!title) return '找不到标题输入框';
  setV(title, ${JSON.stringify(TITLE)});
  return 'title=' + title.value;
})()`);
info(`填表：${filled}`);
check('标题字段填写成功', String(filled).startsWith('title='), String(filled));

await ev(`(() => {
  const d = document.querySelector('[role=dialog]');
  const b = [...d.querySelectorAll('button')].find((x) => /创建|确定|保存|提交/.test((x.textContent || '').trim()));
  if (b) b.click();
  return true;
})()`);
await sleep(6000);
const dialogGone = await ev(`!document.querySelector('[role=dialog]')`);
check('提交后对话框关闭（未关＝校验失败）', dialogGone, '对话框仍在 —— 可能有校验错误');

// ── T5 ⚠️⚠️ 回读（关键） ─────────────────────────────────────────────────
console.log('=== T5 回读（不看状态码，看列表）===');
const inList = await ev(`document.body.innerText.includes(${JSON.stringify(TITLE)})`);
check('⚠️⚠️ 列表里出现刚建的任务标题（回读确认落库）', inList, `标题 ${TITLE} 不在页面文本里`);

// ── T6 刷新后仍在（排除前端本地插入） ───────────────────────────────────
console.log('=== T6 刷新后仍在 ===');
await send('Page.reload');
await sleep(6500);
const afterReload = await ev(`document.body.innerText.includes(${JSON.stringify(TITLE)})`);
check('⚠️ 刷新页面后仍在（证明不是前端本地插了一行）', afterReload, '刷新后消失了');

// ── T7 噪音 ──────────────────────────────────────────────────────────────
console.log('=== T7 噪声检查 ===');
const noisy = problems.filter((p) => !/favicon/i.test(p));
check('全程无 console.error / 无 4xx-5xx', noisy.length === 0, noisy.slice(0, 4).join(' | '));

await finish();

async function finish() {
  console.log(`\n${'='.repeat(66)}`);
  console.log(`通过 ${passed.length} 项 / 失败 ${failed.length} 项`);
  for (const item of failed) console.log(`  ✗ ${item}`);
  console.log('='.repeat(66));
  ws.close();
  process.exit(failed.length ? 1 : 0);
}