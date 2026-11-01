/**
 * M09 浏览器写操作验证：**在真实浏览器里新建用例并确认真的落库**。
 *
 * ## 为什么要单开这一条
 *
 * `docs/HANDOFF.md` 第三节的「浏览器」列只表示「页面能渲染」，
 * **不表示「页面能用」** —— 只有 M06/M07 的**写操作**在浏览器里真实点过。
 * `e2e-all.mjs` 那类是 BFS 导航（80 条路由全绿），它证明的是
 * 「每条路由都能渲染、无 console.error、无 4xx」，**没有任何一个写操作被点过**。
 *
 * ⚠️ 这一条的失败形态特别隐蔽（`MEMORY.md` 5.0）：**只看状态码会假绿** ——
 * 前端字段名写错时 Jackson **静默忽略未知字段**，接口 200/201、
 * 但库里 `title` 是空的（或压根没建）。所以本脚本**必须回读**。
 *
 * ## 它验证的段
 *
 * | 段 | 断言 |
 * |---|---|
 * | T1 | 登录 → 离开登录页 |
 * | T2 | 进 `/projects/{id}/testcases`，页面上有「新建到」的项目选择器 |
 * | T3 | 选一个测试项目 → 用例表单对话框**真的出现**，且字段符合预期 |
 * | T4 | 填标题 → 点「创建」→ **对话框关闭**（没关＝校验失败，要能看到原因） |
 * | T5 | ⚠️⚠️ **回读**：列表里出现该标题（不是只看 201） |
 * | T6 | ⚠️ **整页刷新后仍在**（排除「只是前端本地插了一行」） |
 * | T7 | ⚠️ 全程无 console.error / 无 4xx-5xx 请求（写操作不该有噪音） |
 *
 * ## 用法
 *
 * ```
 * node scripts/e2e/m09_testcase_write.mjs <baseUrl> <tenantId> <user> <pass>
 * ```
 *
 * ⚠️ 依赖在 9333 端口开着的 Chrome（CDP）；零第三方依赖。
 *
 * ## ⚠️⚠️ baseUrl 必须用 `localhost`（不能写 `127.0.0.1`）
 *
 * Vite dev server 实测**只监听 IPv6**（`netstat` 显示 `[::1]:5173`）——
 * 用 `http://127.0.0.1:5173` 会 `ERR_CONNECTION_REFUSED`，
 * 表现为「页面白屏 / 拿不到项目链接」，很容易误判成应用缺陷。
 */

const [, , BASE, TENANT, USER, PASS] = process.argv;
const PORT = 9333;
const STAMP = String(Date.now()).slice(-6);
const TITLE = `浏览器新建的用例 ${STAMP}`;

if (!BASE || !TENANT || !USER || !PASS) {
  console.error('用法: node m09_testcase_write.mjs <baseUrl> <tenantId> <user> <pass>');
  process.exit(2);
}
if (/127\.0\.0\.1/.test(BASE)) {
  console.error('⚠️ baseUrl 用了 127.0.0.1 —— Vite 只监听 IPv6，请改用 http://localhost:5173');
  process.exit(2);
}

const targets = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json();
const page = targets.find((t) => t.type === 'page');
if (!page) {
  console.error('找不到 CDP page 目标 —— Chrome 起了吗？（9333）');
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
      `[console.error] ${msg.params.args
        .map((a) => a.value ?? a.description ?? '')
        .join(' ')}`.slice(0, 200),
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
  (await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true })).result
    .value;
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

const passed = [];
const failed = [];
const check = (name, ok, detail = '') => {
  (ok ? passed : failed).push(ok ? name : `${name} —— ${detail}`);
  console.log(`  ${ok ? 'OK  ' : 'FAIL'} ${name}${ok ? '' : ` —— ${detail}`}`);
};
const info = (message) => console.log(`  info ${message}`);

async function finish() {
  console.log('\n=== 汇总 ===');
  console.log(`  OK   ${passed.length}`);
  console.log(`  FAIL ${failed.length}`);
  for (const item of failed) console.log(`    ✗ ${item}`);
  console.log(`  噪音: ${problems.length ? problems.slice(0, 8).join(' | ') : '✓ 无'}`);
  ws.close();
  process.exit(failed.length === 0 ? 0 : 1);
}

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

// 登录之后才开始收集噪音：登录页本身可能带无关的静态资源 404
problems.length = 0;

// ── T2 找一个项目，进它的用例页 ──────────────────────────────────────────
console.log('=== T2 进项目用例页 ===');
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

await send('Page.navigate', { url: `${BASE}/projects/${projectId}/testcases` });
await sleep(5500);
const pageHeading = await ev(`(() => {
  const h = document.querySelector('h1');
  return h ? h.textContent.trim() : '';
})()`);
check('用例页渲染出标题「测试用例」', pageHeading === '测试用例', `实际：${pageHeading}`);

const hasPicker = await ev(`!!document.querySelector('#create-test-project')`);
check('有「新建到」测试项目选择器', hasPicker, '选择器不存在（可能没有测试项目或权限不足）');
if (!hasPicker) {
  await finish();
}

// ── T3 选测试项目 → 对话框出现 ───────────────────────────────────────────
console.log('=== T3 打开新建对话框 ===');
const optionValue = await ev(`(() => {
  const sel = document.querySelector('#create-test-project');
  if (!sel) return '';
  const opt = [...sel.options].find((o) => o.value !== '');
  if (!opt) return '';
  Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value').set.call(sel, opt.value);
  sel.dispatchEvent(new Event('change', { bubbles: true }));
  return opt.value;
})()`);
info(`选中测试项目 id=${optionValue || '（无选项）'}`);
check('选择器里有可选的测试项目', optionValue !== '', '没有非空选项——需要先建一个测试项目');
if (optionValue === '') {
  await finish();
}

await sleep(2500);
const dialogShown = await ev(`!!document.querySelector('#tc-title')`);
check('用例表单对话框出现（有标题输入框）', dialogShown, '#tc-title 不存在');
if (!dialogShown) {
  await finish();
}

// ── T4 填标题 → 点「创建」──────────────────────────────────────────────
console.log('=== T4 填标题并提交 ===');
await ev(`(() => {
  const el = document.querySelector('#tc-title');
  Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(el, ${JSON.stringify(
    TITLE,
  )});
  el.dispatchEvent(new Event('input', { bubbles: true }));
  el.dispatchEvent(new Event('change', { bubbles: true }));
  return el.value;
})()`);
const typed = await ev(`document.querySelector('#tc-title')?.value ?? ''`);
check('标题输入框已填入', typed === TITLE, `实际：${typed}`);

const clicked = await ev(`(() => {
  const btn = [...document.querySelectorAll('button')].find(
    (b) => (b.textContent || '').trim() === '创建',
  );
  if (!btn) return false;
  if (btn.disabled) return 'disabled';
  btn.click();
  return true;
})()`);
check('点了「创建」按钮', clicked === true, `结果：${clicked}`);

await sleep(4500);
const dialogClosed = await ev(`!document.querySelector('#tc-title')`);
check('提交后对话框关闭（没关＝校验失败）', dialogClosed, '对话框还开着');

// ── T5 ⚠️ 回读：列表里真的出现 ───────────────────────────────────────────
console.log('=== T5 回读列表（不是只看 201）===');
const listedAfterCreate = await ev(
  `document.body.innerText.includes(${JSON.stringify(TITLE)})`,
);
check('列表里出现刚建的用例标题', listedAfterCreate, `页面上找不到「${TITLE}」`);

// ── T6 ⚠️ 整页刷新后仍在 ────────────────────────────────────────────────
console.log('=== T6 刷新后仍在（排除前端本地插入）===');
await send('Page.reload', { ignoreCache: true });
await sleep(6000);
const listedAfterReload = await ev(
  `document.body.innerText.includes(${JSON.stringify(TITLE)})`,
);
check('刷新后标题仍在（说明真的落库了）', listedAfterReload, '刷新后找不到——可能是假成功');

// ── T7 噪音 ──────────────────────────────────────────────────────────────
console.log('=== T7 噪音 ===');
check('全程无 console.error / 无 4xx-5xx', problems.length === 0, problems.slice(0, 4).join(' | '));

await finish();