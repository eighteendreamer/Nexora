/**
 * M20 前后端联调验证（真实浏览器，CDP 驱动）。
 *
 * 用法：node scripts/e2e/e2e-m20.mjs <baseUrl>
 *
 * ⚠️ 为什么要它：单测与 curl 都会漏掉「模块之间的接缝」上的缺陷 ——
 * 而 curl 尤其会掩盖「前端漏传必需头」（写 curl 的人知道后端要什么，会不自觉写对）。
 *
 * ⚠️ 本脚本用 **真实鼠标事件**（`Input.dispatchMouseEvent`）而不是 `el.click()` ——
 * radix 的 DropdownMenuTrigger 监听 `pointerdown`，`el.click()` 打不开；
 * 而 `button.disabled` 属性在父级 `<fieldset disabled>` 里**仍读作 false**，
 * 断言它会误判「按钮可用」。
 */
const [, , BASE = "http://localhost:5173"] = process.argv;
const DEBUG_PORT = 9333;

const list = await (await fetch(`http://127.0.0.1:${DEBUG_PORT}/json/list`)).json();
const page = list.find((t) => t.type === "page");
if (!page) throw new Error("找不到 page target");

const ws = new WebSocket(page.webSocketDebuggerUrl);
let id = 0;
const pending = new Map();
const problems = [];

ws.addEventListener("message", (ev) => {
  const m = JSON.parse(ev.data);
  if (m.id && pending.has(m.id)) {
    const { res, rej } = pending.get(m.id);
    pending.delete(m.id);
    m.error ? rej(new Error(JSON.stringify(m.error))) : res(m.result);
  } else if (m.method === "Runtime.exceptionThrown") {
    problems.push(`[页面异常] ${m.params.exceptionDetails.text}`.slice(0, 220));
  } else if (m.method === "Runtime.consoleAPICalled" && m.params.type === "error") {
    problems.push(
      `[console.error] ${m.params.args.map((a) => a.value ?? a.description ?? "").join(" ")}`.slice(
        0,
        220,
      ),
    );
  } else if (m.method === "Network.responseReceived") {
    const r = m.params.response;
    if (r.status >= 400 && !r.url.includes("favicon")) {
      problems.push(`[HTTP ${r.status}] ${r.url.replace(BASE, "")}`);
    }
  }
});

await new Promise((r) => ws.addEventListener("open", r));
const send = (method, params = {}) => {
  const msgId = ++id;
  ws.send(JSON.stringify({ id: msgId, method, params }));
  return new Promise((res, rej) => pending.set(msgId, { res, rej }));
};
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/**
 * 在页面里求值。
 *
 * @param expression 表达式
 * @returns 值
 */
async function evaluate(expression) {
  const r = await send("Runtime.evaluate", { expression, returnByValue: true, awaitPromise: true });
  if (r.exceptionDetails) {
    throw new Error(`求值失败: ${r.exceptionDetails.text} ${r.exceptionDetails.exception?.description ?? ""}`);
  }
  return r.result.value;
}

/**
 * 取元素的中心坐标。
 *
 * @param selector 选择器
 * @returns 坐标；找不到时抛错
 */
async function centerOf(selector) {
  const box = await evaluate(`(() => {
    const el = document.querySelector(${JSON.stringify(selector)});
    if (!el) return null;
    const r = el.getBoundingClientRect();
    return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
  })()`);
  if (!box) throw new Error(`找不到元素: ${selector}`);
  return box;
}

/**
 * 用真实鼠标事件点击。
 *
 * @param selector 选择器
 */
async function clickAt(selector) {
  const { x, y } = await centerOf(selector);
  for (const type of ["mousePressed", "mouseReleased"]) {
    await send("Input.dispatchMouseEvent", {
      type,
      x,
      y,
      button: "left",
      clickCount: 1,
      pointerType: "mouse",
    });
  }
  await sleep(600);
}

/**
 * 填一个受控输入框（React 的 value 是受控的，必须走原生 setter + input 事件）。
 *
 * @param selector 选择器
 * @param value    值
 */
async function fill(selector, value) {
  await evaluate(`(() => {
    const el = document.querySelector(${JSON.stringify(selector)});
    if (!el) throw new Error("找不到输入框 " + ${JSON.stringify(selector)});
    const proto = el.tagName === "TEXTAREA" ? window.HTMLTextAreaElement.prototype
                                            : window.HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(proto, "value").set.call(el, ${JSON.stringify(value)});
    el.dispatchEvent(new Event("input", { bubbles: true }));
  })()`);
  await sleep(200);
}

/**
 * 按文本点一个按钮。
 *
 * @param text 按钮文本
 */
async function clickByText(text) {
  // ⚠️ 不能只查 `button` —— radix 的 DropdownMenuItem 渲染成 `[role="menuitem"]`（div）。
  //    ⚠️ 这正是 skill 里的判据 (d)：脚本失败时**先怀疑脚本**（真实踩过：
  //    对话框其实已打开，而脚本的正则没匹配上实际的按钮文案）。
  const box = await evaluate(`(() => {
    const candidates = [...document.querySelectorAll('button, [role="menuitem"], [role="tab"]')];
    const el = candidates.find((b) => b.textContent.trim().includes(${JSON.stringify(text)}));
    if (!el) return null;
    const r = el.getBoundingClientRect();
    return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
  })()`);
  if (!box) throw new Error(`找不到按钮「${text}」`);
  for (const type of ["mousePressed", "mouseReleased"]) {
    await send("Input.dispatchMouseEvent", { type, x: box.x, y: box.y, button: "left", clickCount: 1, pointerType: "mouse" });
  }
  await sleep(700);
}

/** 主内容区文本（⚠️ 不减侧栏 —— 本脚本用「包含」断言，不靠长度）。 */
const mainText = () =>
  evaluate(`document.body.innerText.replace(/\\n{2,}/g, "\\n").slice(0, 2500)`);

await send("Runtime.enable");
await send("Network.enable");
await send("Page.enable");

const results = [];

/**
 * 打印当前结果（**异常时也要打印** —— 否则前面几步的结论会丢）。
 */
function dump() {
  console.log(`\n${"=".repeat(70)}\nM20 前后端联调验证\n${"=".repeat(70)}`);
  for (const r of results) {
    console.log(`${r.ok ? "✓" : "✗"} ${r.name} —— ${r.detail}`);
  }
}

process.on("uncaughtException", (err) => {
  dump();
  console.log(`\n⚠️ 脚本中断：${err.message}`);
  process.exit(1);
});

// ── ① 管理页渲染 ──────────────────────────────────────────────
problems.length = 0;
await send("Page.navigate", { url: `${BASE}/system/notifications` });
await sleep(6000);
let text = await mainText();
results.push({
  name: "① 管理页渲染",
  ok:
    text.includes("模板、工作流与投递 Provider 的租户级配置") &&
    text.includes("新建模板") &&
    text.includes("Provider"),
  detail: text.includes("还没有模板") ? "空列表（预期，租户是新建的）" : "已有模板",
});

// ── ② 新建模板（写流程）──────────────────────────────────────
await clickByText("新建模板");
const CODE = `e2e.tpl${Date.now().toString().slice(-6)}`;
await fill("#template-code", CODE);
await fill("#template-title", "任务已分配");
await fill("#template-body", "「${taskName}」已分配给你");
await clickAt('[data-testid="template-save"]');
await sleep(2500);
text = await mainText();
results.push({
  name: "② 新建模板（写流程）",
  ok: text.includes(CODE) && text.includes("taskName"),
  detail: text.includes(CODE)
    ? "列表出现新行，且变量提示来自服务端（taskName）"
    : "列表里没有新行",
});
results.push({ name: "② 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

// ── ③ 顶栏铃铛（无权限点，始终可见）──────────────────────────
problems.length = 0;
await clickAt('[aria-label="我的通知"]');
await sleep(1500);
text = await mainText();
results.push({
  name: "③ 铃铛下拉",
  ok: text.includes("我的通知") && text.includes("全部已读"),
  detail: text.includes("暂无通知") ? "空收件箱" : "有通知",
});

// ── ④ 通知设置（偏好对话框）──────────────────────────────────
await clickByText("通知设置");
await sleep(2000);
text = await mainText();
results.push({
  name: "④ 偏好对话框",
  ok: text.includes("通知设置") && text.includes("默认开启") && text.includes("邮件"),
  detail: text.includes("task") ? "矩阵含分类 task（来自模板码首段）" : "矩阵为空",
});
results.push({ name: "④ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

// ── 输出 ─────────────────────────────────────────────────────
dump();
const failed = results.filter((r) => !r.ok).length;
console.log(`\n${failed === 0 ? "✅ 全部通过" : `⚠️ ${failed} 条未通过`}`);

ws.close();
process.exit(failed === 0 ? 0 : 1);
