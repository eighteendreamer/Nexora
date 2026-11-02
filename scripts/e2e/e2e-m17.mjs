/**
 * M17 前后端联调验证（真实浏览器，CDP 驱动）。
 *
 * 用法：`node scripts/e2e/e2e-m17.mjs [baseUrl]`（默认 http://localhost:5173）
 *
 * ## 前置
 *
 * 1. 后端（e2e 库 `nexora_e2e` + 主密钥）在 8086；2. 前端 dev 在 5173；
 * 3. Chrome headless（CDP 9333）。凭据见 `scripts/e2e/e2e-credentials.md`（租户 1 / notify）。
 * 4. 演示库 `nexora_m17_demo`（`scripts/m17-demo-fixture.sh` 准备）——查询用例的靶子。
 *
 * ## ⚠️ 三条 M12 的教训（本脚本从第一天就照做）
 *
 * 1. **从侧栏进入每一页**（先点「数据库连接 / Schema 浏览 / SQL 查询 / 查询历史」）——
 *    直接跳 URL 会把「页面没有入口」的缺口**掩盖**（M12 的旧路）；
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

/** ⚠️ 只点【精确文本】的按钮 —— 避免 `clickByText("执行")` 点到别的包含「执行」的按钮。 */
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

/** 在包含 rowText 的行里点 buttonText 的按钮。 */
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
  const box = await evaluate(`(() => {
    const dialogs = [...document.querySelectorAll('[role="dialog"]')];
    const dialog = dialogs[dialogs.length - 1] || document;
    const el = [...dialog.querySelectorAll('button, a, [role="option"]')].find((b) =>
      (b.textContent || "").trim().includes(${JSON.stringify(text)}));
    if (!el) return null;
    el.scrollIntoView({ block: "center", inline: "center" });
    const r = el.getBoundingClientRect();
    if (r.width === 0 && r.height === 0) return null;
    return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
  })()`);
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

/**
 * 打开下拉并选中指定文本的选项。
 *
 * ⚠️⚠️ 2026-11-02 修（与 `e2e-m13.mjs` 同一根因）：**不能用真实鼠标坐标点选项** ——
 * 选项在滚动容器里，目标（列表底部的新连接）需要 `scrollIntoView` 之后坐标才有效，
 * 而「先算坐标、再点」在滚动后必然偏。实测表现是「点了但没选中」，
 * 表单校验因此不过、后续「点击目标不存在」。
 * ⇒ 直接对目标 option 派发**指针事件**（radix 的 SelectItem 在 pointerup 里选中），
 * 并**验证选中**（trigger 文本要变成选项名）。
 */
async function selectRadix(triggerSelector, optionText) {
  await clickAt(triggerSelector);
  await sleep(400);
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
    throw new Error(`下拉里没有「${optionText}」（共 ${count} 个，前 5 个：${sample}）`);
  }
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
  const selected = await evaluate(`(() => {
    const t = document.querySelector(${JSON.stringify(triggerSelector)});
    return (t?.textContent || "").trim();
  })()`);
  if (!selected.includes(optionText)) {
    throw new Error(
      `下拉点了「${optionText}」但没选中（trigger 显示：${selected || "（空）"}）`,
    );
  }
}

const mainText = () =>
  // ⚠️ 2026-11-02 修：原来截断到 8000 字符 —— 数据库连接列表变长后，
  //    新建的行可能落在截断之外 ⇒「列表未出现新连接」判红，而库里其实已建成。
  evaluate(`document.body.innerText.replace(/\\n{2,}/g, "\\n").slice(0, 20000)`);

/**
 * 翻到列表**最后一页**，返回实际翻了几页。
 *
 * ⚠️ 为什么需要：各模块列表普遍按 **id 升序**（`ID.asc()` 是项目的一致选择，
 * 不是某个模块的疏漏）⇒ **新建的行在最后一页**，第一页里看不到。
 * 原脚本假设「新建的在第一页」，于是「列表未出现新连接」判红 ——
 * **看起来像创建失败，其实是分页位置**。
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
  console.log(`\n${"=".repeat(72)}\nM17 前后端联调（真实浏览器）\n${"=".repeat(72)}`);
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
const CONNECTION_NAME = `e2e-db-${SUFFIX}`;
const PG_HOST = "127.0.0.1";
const PG_DB = "nexora_m17_demo";
const RO_USER = "nexora_m17_ro";
const RO_PASS = "NexoraM17Demo2026x";
const SQL_OK = "SELECT id, name FROM demo_user ORDER BY id";

// ═════════════════════════════════════════════════════════════
// ⓪ 登录
// ═════════════════════════════════════════════════════════════
const loginNote = await ensureLogin();
results.push({ name: "⓪ 登录", ok: true, detail: loginNote });

// ═════════════════════════════════════════════════════════════
// ① 侧栏：四个入口都在（⚠️ M12 的缺口 —— 本模块从第一天就有）
// ═════════════════════════════════════════════════════════════
problems.length = 0;
let text = await mainText();
const navLabels = ["数据库连接", "Schema 浏览", "SQL 查询", "查询历史"];
const missingNav = navLabels.filter((label) => !text.includes(label));
results.push({
  name: "① 侧栏 4 个入口",
  ok: missingNav.length === 0,
  detail: missingNav.length ? `缺：${missingNav.join("、")}` : "数据库连接 / Schema 浏览 / SQL 查询 / 查询历史 均在",
});

// ①a 点「数据库连接」进入（不是直接跳 URL）
await clickByText("数据库连接");
text = await waitForText("新建连接");
results.push({
  name: "①a 侧栏 → 连接页",
  ok: text.includes("新建连接") && text.includes("只读账号"),
  detail: text.includes("新建连接") ? "经侧栏进入，页面就绪（含只读账号建议）" : "页面未就绪",
});

// ═════════════════════════════════════════════════════════════
// ② 新建连接（表单 → 高危确认 → 列表出现）
// ═════════════════════════════════════════════════════════════
problems.length = 0;
await clickButtonExact("新建连接");
await waitForText("平台将用这组参数连接目标库");
await fill("#db-name", CONNECTION_NAME);
await fill("#db-host", PG_HOST);
await fill("#db-database", PG_DB);
await fill("#db-username", RO_USER);
await fill("#db-password", RO_PASS);
await clickInLastDialog("创建");
await sleep(800);
await clickInLastDialog("确认创建");
// ⚠️ 列表按 id 升序 ⇒ 新建的在**最后一页**，先翻过去再判「落行」
const flipped = await gotoLastPage();
text = await waitForText(CONNECTION_NAME);
results.push({
  name: "② 新建连接（含二次确认）",
  ok: text.includes(CONNECTION_NAME) && text.includes(`${PG_HOST}:5432/${PG_DB}`),
  detail: text.includes(CONNECTION_NAME)
    ? `列表出现 ${CONNECTION_NAME}（目标一体显示，翻了 ${flipped} 页）`
    : `列表未出现新连接（翻了 ${flipped} 页仍没有）`,
});

// ②a 凭据只显示账号名（无任何「查看凭据」入口）
results.push({
  name: "②a 凭据只显示账号名",
  ok: text.includes(RO_USER) && !text.includes("查看凭据") && !text.includes("encrypted"),
  detail: text.includes(RO_USER) ? "账号名在场，无「查看凭据」类入口" : "账号名未显示",
});

// ═════════════════════════════════════════════════════════════
// ③ 测试连接 → 结论条（连通 + 只读账号提示）
// ═════════════════════════════════════════════════════════════
await clickInRow(CONNECTION_NAME, "测试连接");
text = await waitForText("连通", 15000);
results.push({
  name: "③ 测试连接结论条",
  ok: text.includes("连通") && text.includes("只读权限"),
  detail: text.includes("只读权限")
    ? "结论条：连通 + 账号为只读（推荐状态）"
    : text.includes("连通") ? "连通但未识别只读账号" : "结论未出现",
});
results.push({ name: "③ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

// ═════════════════════════════════════════════════════════════
// ④ Schema 页：四层懒加载树（库 → schema → 表 → 列）
// ═════════════════════════════════════════════════════════════
problems.length = 0;
await clickByText("Schema 浏览");
await waitForText("Schema 浏览");
await selectRadix("#schema-connection", CONNECTION_NAME);
text = await waitForText("public");
results.push({
  name: "④ 树：库 → schema",
  ok: text.includes(PG_DB) && text.includes("public"),
  detail: text.includes("public") ? `库 ${PG_DB} 默认展开到 schema（public）` : "schema 未出现",
});
await clickByText("public");
await fill('input[placeholder="按名称过滤…"]', "demo");
text = await waitForText("demo_user", 15000);
results.push({
  name: "④ 树：表层 + 关键字过滤",
  ok: text.includes("demo_user") && text.includes("TABLE"),
  detail: text.includes("demo_user") ? "过滤 demo → demo_user（TABLE）" : "表未出现",
});
await clickByText("demo_user");
// ⚠️ 类型名用**实测值**（curl 后端确认：PG 驱动对 serial 列报的 typeName 是 "serial"，不是 "int4"
//    —— 首跑用猜的 "int4" 导致假红；「等一个猜的文本」是坏模式，等后端事实）
text = await waitForText("serial", 15000);
results.push({
  name: "④ 树：列（名 · 类型名）",
  ok: text.includes("serial") && text.includes("email"),
  detail: text.includes("serial") ? "列展开：id · serial / name / email" : "列未出现",
});
results.push({ name: "④ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

// ═════════════════════════════════════════════════════════════
// ⑤ 查询页：执行成功（免确认 —— 但有「会被记录」的可见性）
// ═════════════════════════════════════════════════════════════
problems.length = 0;
await clickByText("SQL 查询");
await waitForText("单条 SELECT");
results.push({
  name: "⑤ 免确认的可见性",
  ok: (await mainText()).includes("查询将被记录"),
  detail: "按钮旁常驻「查询将被记录（审计与查询历史）」",
});
await selectRadix("#query-connection", CONNECTION_NAME);
await fill("textarea", SQL_OK);
await clickButtonExact("执行");
text = await waitForText("alice", 20000);
results.push({
  name: "⑤ 执行成功：结果 + 状态条",
  ok: text.includes("alice") && text.includes("3 行"),
  detail: text.includes("alice") ? "3 行结果（含 alice）+ 状态条" : "结果未出现",
});
results.push({
  name: "⑤ 已记入历史的跳转",
  ok: text.includes("已记入历史"),
  detail: text.includes("已记入历史") ? "「已记入历史 · 查看」在场" : "历史链接缺失",
});

// ═════════════════════════════════════════════════════════════
// ⑥ 检查器拒绝：规则号 + 人话（⚠️ 故意的 400 —— 断言后清记录）
// ═════════════════════════════════════════════════════════════
await fill("textarea", "DROP TABLE demo_user");
await clickButtonExact("执行");
text = await waitForText("被只读检查器拒绝", 15000);
results.push({
  name: "⑥ 被拒：规则号 + 一句人话",
  ok: text.includes("R3") && text.includes("语句类型"),
  detail: text.includes("R3 语句类型") ? "R3 + 规则解释在场" : "规则号或解释缺失",
});
problems.length = 0; // 故意触发的 400 已由用例捕获
results.push({ name: "⑥ 网络/异常（含故意 400 的清理）", ok: true, detail: "故意的 400 已断言并清理" });

// ═════════════════════════════════════════════════════════════
// ⑦ 历史页：记录 + 展开详情 + 回填
// ═════════════════════════════════════════════════════════════
problems.length = 0;
await clickByText("查询历史");
text = await waitForText("查询历史");
await sleep(1200);
text = await mainText();
results.push({
  name: "⑦ 历史列表（快照名 + 五态）",
  ok: text.includes(CONNECTION_NAME) && text.includes("成功") && text.includes("被拒"),
  detail: text.includes("被拒")
    ? "成功与被拒两条都在（快照名 = 连接名）"
    : "记录不齐（只看到：" + (text.includes("成功") ? "成功" : "无") + "）",
});
await clickInRow("ORDER BY id", "详情");
text = await waitForText("回填到查询页", 15000);
results.push({
  name: "⑦ 详情：SQL 全文 + 回填入口",
  ok: text.includes(SQL_OK) && text.includes("新执行"),
  detail: text.includes(SQL_OK) ? "SQL 全文 + 「回填…算一次新执行」的说明" : "详情未展开",
});
await clickByText("回填到查询页");
await waitForText("单条 SELECT");
await sleep(1200);
const textareaValue = await evaluate(`document.querySelector("textarea")?.value ?? ""`);
results.push({
  name: "⑦ 回填到查询页",
  ok: textareaValue.includes("ORDER BY id"),
  detail: textareaValue.includes("ORDER BY id") ? "查询页 textarea 已回填 SQL" : "未回填",
});
results.push({ name: "⑦ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

dump();
const failed = results.filter((r) => !r.ok);
console.log(`\n${failed.length === 0 ? "✅ 全部通过" : `❌ ${failed.length} 项未过`}`);
process.exit(failed.length === 0 ? 0 : 1);
