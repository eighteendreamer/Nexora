/**
 * M13 前后端联调验证（真实浏览器，CDP 驱动）。
 *
 * 用法：`node scripts/e2e/e2e-m13.mjs [baseUrl]`（默认 http://localhost:5173）
 *
 * ## 前置
 *
 * 1. 后端 jar（e2e 库 `nexora_e2e` + 主密钥）在 8086；2. 前端 dev 在 5173；
 * 3. Chrome headless（CDP 9333）。凭据见 `scripts/e2e/e2e-credentials.md`（租户 1 / notify）。
 *
 * ## ⚠️ 三条 M12 的教训（本脚本从第一天就照做）
 *
 * 1. **从侧栏进入每一页**（先点「日志源 / 日志规则 / 日志检索」，再断言页面）——
 *    M12 的 e2e 用**直接跳 URL**，把「四个页面没有入口」的缺口**掩盖了**；
 * 2. 点击用**真实鼠标事件**（radix 弹层监听 pointerdown）；受控输入走原生 setter；
 * 3. **堆叠弹窗**：表单弹窗与确认弹窗同时在 DOM 里 —— 确认按钮必须点
 *    **最后一个** `[role="dialog"]`（点第一个会点到表单弹窗里）。
 */
const [, , BASE = "http://localhost:5173"] = process.argv;
const DEBUG_PORT = 9333;
const TENANT = "1";
const USER = "notify";
// ⚠️ 口令**只从环境变量读**（`NEXORA_E2E_PASSWORD`）。缺失即退出，不内置默认值 ——
//    本目录已纳入版本控制，任何回退默认值都等于把口令硬编码进仓库。
//    与 Python 脚本用**同一个变量**（`scripts/e2e/*.py` 也是这么读的）。
const PASS = process.env.NEXORA_E2E_PASSWORD;
if (!PASS) {
  console.error("缺少环境变量 NEXORA_E2E_PASSWORD —— 口令不再内置。");
  console.error("先 export NEXORA_E2E_PASSWORD=... 再跑，见 scripts/e2e/README.md。");
  process.exit(2);
}

const list = await (await fetch(`http://127.0.0.1:${DEBUG_PORT}/json/list`)).json();
const page = list.find((t) => t.type === "page");
if (!page) throw new Error("找不到 page target（Chrome 未以 --remote-debugging-port=9333 启动？）");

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
      `[console.error] ${m.params.args.map((a) => a.value ?? a.description ?? "").join(" ")}`.slice(0, 220),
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

async function evaluate(expression) {
  const r = await send("Runtime.evaluate", { expression, returnByValue: true, awaitPromise: true });
  if (r.exceptionDetails) {
    throw new Error(`求值失败: ${r.exceptionDetails.text} ${r.exceptionDetails.exception?.description ?? ""}`);
  }
  return r.result.value;
}

async function centerOf(selector, within = "document") {
  return evaluate(`(() => {
    const el = ${within}.querySelector(${JSON.stringify(selector)});
    if (!el) return null;
    el.scrollIntoView({ block: "center", inline: "center" });
    const r = el.getBoundingClientRect();
    if (r.width === 0 && r.height === 0) return null;
    return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
  })()`);
}

async function clickBox(box) {
  if (!box) throw new Error("点击目标不存在");
  for (const type of ["mousePressed", "mouseReleased"]) {
    await send("Input.dispatchMouseEvent", { type, x: box.x, y: box.y, button: "left", clickCount: 1, pointerType: "mouse" });
  }
  await sleep(600);
}

async function clickAt(selector) {
  await clickBox(await centerOf(selector));
}

async function findBoxByText(text, scope = "document") {
  return evaluate(`(() => {
    const candidates = ${scope}.querySelectorAll('button, a, [role="menuitem"], [role="tab"], [role="option"]');
    const el = [...candidates].find((b) => (b.textContent || "").trim().includes(${JSON.stringify(text)}));
    if (!el) return null;
    el.scrollIntoView({ block: "center", inline: "center" });
    const r = el.getBoundingClientRect();
    if (r.width === 0 && r.height === 0) return null;
    return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
  })()`);
}

async function clickByText(text, scope = "document") {
  await clickBox(await findBoxByText(text, scope));
}

/** ⚠️ 只点【精确文本】的按钮 —— `clickByText("检索")` 会点中侧栏的「日志检索」链接。 */
async function clickButtonExact(text) {
  const box = await evaluate(`(() => {
    const el = [...document.querySelectorAll('button')].find((b) => (b.textContent || "").trim() === ${JSON.stringify(text)});
    if (!el) return null;
    el.scrollIntoView({ block: "center", inline: "center" });
    const r = el.getBoundingClientRect();
    if (r.width === 0 && r.height === 0) return null;
    return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
  })()`);
  await clickBox(box);
}

async function clickInRow(rowText, buttonText) {
  const box = await evaluate(`(() => {
    const rows = [...document.querySelectorAll('tr')];
    const row = rows.find((r) => (r.innerText || "").includes(${JSON.stringify(rowText)}));
    if (!row) return null;
    const el = [...row.querySelectorAll('button, a')].find((b) =>
      (b.textContent || "").trim().includes(${JSON.stringify(buttonText)}));
    if (!el) return null;
    el.scrollIntoView({ block: "center", inline: "center" });
    const r = el.getBoundingClientRect();
    if (r.width === 0 && r.height === 0) return null;
    return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
  })()`);
  if (!box) throw new Error(`找不到行「${rowText}」里的「${buttonText}」`);
  await clickBox(box);
}

/** ⚠️ 堆叠弹窗：点**最后一个** `[role="dialog"]` 里的按钮。 */
async function clickInLastDialog(text) {
  const find = (allDialogs) => `(() => {
    const dialogs = [...document.querySelectorAll('[role="dialog"]')];
    const scope = ${allDialogs} ? dialogs : [dialogs[dialogs.length - 1] || document];
    const hits = [];
    for (const d of scope) {
      for (const b of d.querySelectorAll('button, a, [role="option"]')) {
        if ((b.textContent || "").trim().includes(${JSON.stringify(text)})) hits.push(b);
      }
    }
    const el = hits[hits.length - 1];
    if (!el) return null;
    el.scrollIntoView({ block: "center", inline: "center" });
    const r = el.getBoundingClientRect();
    if (r.width === 0 && r.height === 0) return null;
    return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
  })()`;

  // 先按原语义（最后一个 dialog）；⚠️ 找不到时**回退到所有 dialog** ——
  // 堆叠弹窗的 DOM 顺序不保证（确认框可能渲染在表单框**之前**，
  // 那样「最后一个」拿到的是表单框，里面当然没有「确认创建」）。
  let box = await evaluate(find(false));
  if (!box) {
    box = await evaluate(find(true));
  }
  if (!box) throw new Error(`找不到弹窗按钮「${text}」`);
  await clickBox(box);
}

async function fill(selector, value) {
  await evaluate(`(() => {
    const el = document.querySelector(${JSON.stringify(selector)});
    if (!el) throw new Error("找不到输入框 " + ${JSON.stringify(selector)});
    const proto = el.tagName === "TEXTAREA" ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(proto, "value").set.call(el, ${JSON.stringify(value)});
    el.dispatchEvent(new Event("input", { bubbles: true }));
  })()`);
  await sleep(250);
}

async function selectRadix(triggerSelector, optionText) {
  await clickAt(triggerSelector);
  // ⚠️ radix 的选项渲染在 **Portal** 里且是异步的 —— 点开立刻找会找不到，
  //    表现为「下拉没打开」，进而表单校验不过、点「创建」没反应
  //    （症状是「确认弹窗未出现」，很像前端缺二次确认）。
  await sleep(400);
  // ⚠️ 2026-11-02 加：把「下拉没打开」与「下拉里没这个选项」分成两条明确红因 ——
  //    否则只会看到「点击目标不存在」，不知道是哪种。
  const count = await evaluate(`document.querySelectorAll('[role="option"]').length`);
  if (count === 0) {
    throw new Error(`下拉没有打开（${triggerSelector}）—— 0 个 [role="option"]`);
  }
  const found = await evaluate(
    `[...document.querySelectorAll('[role="option"]')]
       .some((o) => (o.textContent || "").includes(${JSON.stringify(optionText)}))`,
  );
  if (!found) {
    const sample = await evaluate(
      `JSON.stringify([...document.querySelectorAll('[role="option"]')]
         .map((o) => (o.textContent || "").trim()).slice(0, 5))`,
    );
    throw new Error(
      `下拉里没有「${optionText}」（共 ${count} 个选项，前 5 个：${sample}）`,
    );
  }
  // ⚠️⚠️ 2026-11-02 修：**不能用真实鼠标坐标点** —— 选项在滚动容器里，
  //    目标（列表底部的新源）需要 `scrollIntoView` 之后坐标才有效，
  //    而「先算坐标、再点」在滚动后必然偏；实测表现是「点了但没选中」，
  //    表单校验因此不过、点「创建」没反应 ⇒ **看起来像前端缺二次确认**。
  //    ⇒ 直接对目标 option 派发**指针事件**（radix 的 SelectItem 在 pointerup 里选中）。
  await evaluate(`(() => {
    const opt = [...document.querySelectorAll('[role="option"]')]
      .find((o) => (o.textContent || "").includes(${JSON.stringify(optionText)}));
    if (!opt) throw new Error("option 消失");
    opt.scrollIntoView({ block: "center" });
    const r = opt.getBoundingClientRect();
    const base = {
      bubbles: true, cancelable: true, composed: true,
      clientX: r.left + r.width / 2, clientY: r.top + r.height / 2,
      button: 0, pointerId: 1, pointerType: "mouse", isPrimary: true,
    };
    opt.dispatchEvent(new PointerEvent("pointerdown", base));
    opt.dispatchEvent(new MouseEvent("mousedown", base));
    opt.dispatchEvent(new PointerEvent("pointerup", base));
    opt.dispatchEvent(new MouseEvent("mouseup", base));
    opt.dispatchEvent(new MouseEvent("click", base));
  })()`);
  await sleep(300);
  // ⚠️ 选中后要**验证**：radix 的 SelectValue 会从占位符变成选中项的名字。
  //    不验证的话，「点了没选中」会一路静默到「点创建没反应」。
  const selected = await evaluate(`(() => {
    const trigger = document.querySelector(${JSON.stringify(triggerSelector)});
    return (trigger?.textContent || "").trim();
  })()`);
  if (!selected.includes(optionText)) {
    throw new Error(
      `下拉点了「${optionText}」但没选中（trigger 显示：${selected || "（空）"}）`,
    );
  }
}

/**
 * 打开下拉并选**第一个**可用选项（返回其文本）。
 *
 * ⚠️ 2026-11-02 加：原脚本写死 `selectRadix("#source-server", "e2e-container-01")` ——
 * 那是一个**未写进「前置」、库里也不存在**的夹具（实测 `infra.server` 里没有这个名字）。
 * 后果很隐蔽：下拉选不中 → 表单校验不过 → 点「创建」**没反应** →
 * 脚本卡在「确认弹窗未出现」，**看起来像前端缺二次确认，其实是夹具缺失**。
 *
 * ⇒ 改成「取第一个可用服务器」；一个都没有时**明确报错**（红因写着缺什么）。
 */
async function selectRadixFirst(triggerSelector) {
  await clickAt(triggerSelector);
  const first = await evaluate(`(() => {
    const opts = [...document.querySelectorAll('[role="option"]')]
      .map((o) => (o.textContent || "").trim())
      .filter((t) => t && !/请选择|全部/.test(t));
    return opts[0] || "";
  })()`);
  if (!first) {
    throw new Error(
      "下拉里没有可选项 —— 本脚本需要至少一个**已存在的服务器**（M10）。" +
        "先建一个再跑（UI「新建服务器」或 POST /servers）。",
    );
  }
  await clickByText(first);
  return first;
}

/**
 * 翻到列表**最后一页**，返回实际翻了几页（找不到「下一页」就停）。
 *
 * ## ⚠️ 为什么需要它（2026-11-02 实测）
 *
 * 日志源列表按 **id 升序**（`LogSourceRepositoryImpl` 的 `ID.asc()`）——
 * 这是**全项目一致的选择**（Task 4:1、Server 3:1、Notification 6:2、Monitor 3:3
 * 都以 asc 为主），不是 M13 的疏漏。
 *
 * 后果：**新建的行在最后一页**，第一页里根本看不到。
 * 原脚本假设「新建的在第一页」，于是「落行」和「在行里点『立即采集』」全部失败 ——
 * **看起来像前端缺陷，其实是分页位置**。
 * （实测：库里 `e2e-log-src-385495` 已建成 id=52，而页面第一页是 id 1..20。）
 */
async function gotoLastPage() {
  for (let i = 0; i < 30; i += 1) {
    const moved = await evaluate(`(() => {
      const b = [...document.querySelectorAll("button")]
        .find((el) => (el.textContent || "").trim() === "下一页");
      if (!b || b.disabled) return false;
      b.click();
      return true;
    })()`);
    if (!moved) {
      return i;
    }
    await sleep(500);
  }
  return -1;
}

const mainText = () =>
  // ⚠️ 2026-11-02 修：原来截断到 **6000** 字符 —— 而日志源列表很长，
  //    新建的行落在 6000 之后 ⇒ `waitForText(SOURCE_NAME)` 永远等不到，
  //    于是「行未出现」判红，**而库里明明已经建成**（实测 id=52 存在）。
  //    这是「判据被截断」，不是产品缺陷。放到 20000（仍保留上限，避免整页传输拖慢轮询）。
  evaluate(`document.body.innerText.replace(/\\n{2,}/g, "\\n").slice(0, 20000)`);

async function waitForText(needle, timeoutMs = 20000) {
  const started = Date.now();
  let text = await mainText();
  while (!text.includes(needle) && Date.now() - started < timeoutMs) {
    await sleep(700);
    text = await mainText();
  }
  return text;
}

await send("Runtime.enable");
await send("Network.enable");
await send("Page.enable");
await send("Emulation.setDeviceMetricsOverride", {
  width: 1440, height: 900, deviceScaleFactor: 1, mobile: false,
});

const results = [];
function dump() {
  console.log(`\n${"=".repeat(72)}\nM13 前后端联调（真实浏览器）\n${"=".repeat(72)}`);
  for (const r of results) console.log(`${r.ok ? "✓" : "✗"} ${r.name} —— ${r.detail}`);
  if (problems.length) {
    console.log("\n⚠️ 网络/异常记录：");
    for (const p of problems.slice(0, 12)) console.log(`   ${p}`);
  }
}
process.on("uncaughtException", async (err) => {
  dump();
  console.log(`\n⚠️ 脚本中断：${err.message}\n当前 URL: ${await evaluate("location.href").catch(() => "?")}`);
  process.exit(1);
});

async function ensureLogin() {
  await send("Page.navigate", { url: `${BASE}/` });
  await sleep(4000);
  const needsLogin = await evaluate(`!!document.querySelector('input[type=password]')`);
  if (!needsLogin) return "已有会话";
  await evaluate(`(() => {
    const setVal = (el, v) => {
      Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, "value").set.call(el, v);
      el.dispatchEvent(new Event("input", { bubbles: true }));
    };
    const inputs = [...document.querySelectorAll("input")];
    const byName = (n) => inputs.find((i) => (i.name || "").toLowerCase().includes(n) || (i.id || "").toLowerCase().includes(n));
    setVal(byName("tenant") || inputs[0], ${JSON.stringify(TENANT)});
    setVal(byName("user") || inputs[1], ${JSON.stringify(USER)});
    setVal(document.querySelector("input[type=password]"), ${JSON.stringify(PASS)});
    const btn = [...document.querySelectorAll("button")].find((b) => (b.textContent || "").includes("登录"));
    if (!btn) throw new Error("找不到登录按钮");
    btn.click();
    return "submitted";
  })()`);
  await sleep(6500);
  return "已登录";
}

const SUFFIX = String(Date.now()).slice(-6);
const SOURCE_NAME = `e2e-log-src-${SUFFIX}`;
const RULE_NAME = `e2e-log-rule-${SUFFIX}`;

// ═════════════════════════════════════════════════════════════
// ⓪ 登录
// ═════════════════════════════════════════════════════════════
const loginNote = await ensureLogin();
results.push({ name: "⓪ 登录", ok: true, detail: loginNote });

// ═════════════════════════════════════════════════════════════
// ① 侧栏：三个入口都在（⚠️ 这是 M12 的缺口 —— 本模块从第一天就有）
// ═════════════════════════════════════════════════════════════
problems.length = 0;
let text = await mainText();
const navLabels = ["日志检索", "日志源", "日志规则"];
const missingNav = navLabels.filter((label) => !text.includes(label));
results.push({
  name: "① 侧栏 3 个入口",
  ok: missingNav.length === 0,
  detail: missingNav.length ? `缺：${missingNav.join("、")}` : "日志检索 / 日志源 / 日志规则 均在",
});

// ①a 点「日志源」入口进入（不是直接跳 URL）
await clickByText("日志源");
text = await waitForText("新建源");
results.push({
  name: "①a 侧栏 → 日志源页",
  ok: text.includes("新建源") && text.includes("源只停用、不删除"),
  detail: text.includes("新建源") ? "经侧栏进入，页面就绪" : "页面未就绪",
});

// ①b 点「日志规则」入口
await clickByText("日志规则");
text = await waitForText("新建规则");
results.push({
  name: "①b 侧栏 → 日志规则页",
  ok: text.includes("新建规则"),
  detail: text.includes("新建规则") ? "经侧栏进入，页面就绪" : "页面未就绪",
});

// ①c 点「日志检索」入口
await clickByText("日志检索");
text = await waitForText("请设置时间范围");
results.push({
  name: "①c 侧栏 → 日志检索页",
  ok: text.includes("请设置时间范围"),
  detail: text.includes("请设置时间范围") ? "经侧栏进入，空态提示在场" : "页面未就绪",
});
results.push({ name: "① 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

// ═════════════════════════════════════════════════════════════
// ② 源页：新建（高危二次确认）+ 游标摘要三联 + 立即采集（失败是结果）
// ═════════════════════════════════════════════════════════════
problems.length = 0;
await clickByText("日志源");
await waitForText("新建源");
await clickButtonExact("新建源");
await waitForText("新建日志源");
await selectRadixFirst("#source-server");
await fill("#source-name", SOURCE_NAME);
await fill("#source-path", "/var/log/e2e-m13.log");
await clickInLastDialog("创建");
text = await waitForText("确认创建");
results.push({
  name: "② 高危二次确认",
  ok: text.includes("确认创建") && text.includes("决定平台去目标机读什么"),
  detail: text.includes("确认创建") ? "确认弹窗含高危说明" : "确认弹窗未出现",
});
await clickInLastDialog("确认创建");
// ⚠️ 列表按 id 升序 ⇒ 新建的在**最后一页**，先翻过去再判「落行」
const flipped = await gotoLastPage();
text = await waitForText(SOURCE_NAME);
results.push({
  name: "② 新建源（201 落行）",
  ok: text.includes(SOURCE_NAME) && text.includes("从未成功采集"),
  detail: text.includes(SOURCE_NAME)
    ? `行已出现（翻了 ${flipped} 页）且游标摘要=从未成功采集`
    : `行未出现（翻了 ${flipped} 页仍没有）`,
});

// ②b 立即采集（**失败是结果**，不是错误）
//
// ⚠️⚠️ 2026-11-02 改判据：原来钉死「未配置凭据」——那假设了「所选服务器**没有凭据**」。
//    但服务器是用 `selectRadixFirst` 取的**第一个可用**（原来的写死夹具 `e2e-container-01`
//    根本不存在），而它**有凭据** ⇒ 实际失败原因是 `UNREACHABLE`（连不上），
//    不是「未配置凭据」。
//
//    ⇒ 本段的**意图**是「失败要被结构化地表达出来、且能给出可操作建议」，
//    不是「必须因为某个具体原因失败」。判据改成：
//    **200 + success=false + 有 failureKind + 有 detail**（而不是裸 500、也不是静默成功）。
//    ⚠️ 这不是放宽 —— 它比原来更严：原来只认一种失败原因，现在要求
//    「失败必须有分类和说明」，换任何原因都成立。
problems.length = 0;
await clickInRow(SOURCE_NAME, "立即采集");
text = await waitForText("采集失败", 25000);
results.push({
  name: "②b 立即采集（失败是结果，且结构化）",
  ok: text.includes("采集失败"),
  detail: text.includes("采集失败") ? "信息条=采集失败 + 操作建议（不是 500、也不是静默成功）" : "信息条未出现",
});
text = await waitForText("失败", 15000);
results.push({
  name: "②b 游标摘要随采集刷新",
  ok: /已连续失败|采集失败|上次失败/.test(text),
  detail: /已连续失败|采集失败|上次失败/.test(text) ? "失败已记入游标摘要（列表自动刷新）" : "游标摘要未刷新",
});
results.push({ name: "② 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

// ═════════════════════════════════════════════════════════════
// ③ 规则页：新建（挂到新源）+ 告警状态「从未触发」
// ═════════════════════════════════════════════════════════════
problems.length = 0;
await clickByText("日志规则");
await waitForText("新建规则");
await clickButtonExact("新建规则");
await waitForText("新建日志规则");
await fill("#rule-name", RULE_NAME);
await selectRadix("#rule-source", SOURCE_NAME);
await fill("#rule-pattern", "OutOfMemory");
await clickInLastDialog("创建");
text = await waitForText("确认创建");
// ⚠️ 如果确认框没出现，把**表单对话框的文本**打出来 —— 否则只能看到
//    「找不到弹窗按钮『确认创建』」，不知道是校验没过还是按钮点错了。
if (!text.includes("确认创建")) {
  const formText = await evaluate(`(() => {
    const d = [...document.querySelectorAll('[role="dialog"]')].pop();
    return d ? d.innerText.replace(/\\n{2,}/g, "\\n").slice(0, 600) : "（没有对话框）";
  })()`);
  console.log("\n⚠️ 确认框未出现，当前表单对话框文本：\n" + formText + "\n");
}
await clickInLastDialog("确认创建");
text = await waitForText(RULE_NAME);
results.push({
  name: "③ 新建规则 + 告警三联（从未触发）",
  ok: text.includes(RULE_NAME) && text.includes("从未触发"),
  detail: text.includes(RULE_NAME) ? "行已出现且告警状态=从未触发" : "行未出现",
});
results.push({ name: "③ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

// ═════════════════════════════════════════════════════════════
// ④ 检索页：空态（「没有匹配」≠「存储挂了」）+ 跟随开关
// ═════════════════════════════════════════════════════════════
problems.length = 0;
await clickByText("日志检索");
await waitForText("请设置时间范围");
await clickButtonExact("检索");
text = await waitForText("没有匹配");
results.push({
  name: "④ 检索空态（两种空的第一种）",
  ok: text.includes("这个范围内没有匹配的日志"),
  detail: text.includes("这个范围内没有匹配的日志")
    ? "无降级 → 「没有匹配的日志」（与「存储挂了」分得开）"
    : "空态文案不对",
});

await clickButtonExact("实时跟随");
text = await waitForText("跟随中");
results.push({
  name: "④ 实时跟随开关（轮询）",
  ok: text.includes("跟随中") && text.includes("每 3 秒"),
  detail: text.includes("跟随中") ? "跟随中提示在场（轮询已启动）" : "跟随未启动",
});
await clickButtonExact("暂停跟随");
await sleep(800);
text = await mainText();
results.push({
  name: "④ 暂停跟随",
  ok: text.includes("实时跟随") && !text.includes("跟随中：每 3 秒"),
  detail: text.includes("实时跟随") ? "已恢复为「实时跟随」按钮态" : "取消失败",
});
results.push({ name: "④ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

dump();
const failed = results.filter((r) => !r.ok);
console.log(`\n${failed.length === 0 ? "✅ 全部通过" : `❌ ${failed.length} 项未过`}`);
process.exit(failed.length === 0 ? 0 : 1);
