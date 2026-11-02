/**
 * M12 前后端联调验证（真实浏览器，CDP 驱动）。
 *
 * 用法：
 *   node scripts/e2e/e2e-m12.mjs <baseUrl> main        # 登录 + 总览 + 指标 + 探测项写流程 + 规则写流程
 *   node scripts/e2e/e2e-m12.mjs <baseUrl> alerts      # 告警页：静默 + 确认（告警行由 SQL 预置）
 *   node scripts/e2e/e2e-m12.mjs <baseUrl> containers  # 容器页：侧栏入口 + 真桩指标 + 降级两种空
 *
 * ## containers 阶段的前置（2026-10-12）
 *
 * 1. 起桩：`node scripts/e2e/cadvisor-stub.mjs`（监听 127.0.0.1:18091）；
 * 2. SQL 预置（e2e 库）：服务器行 `e2e-container-01`（host=127.0.0.1）+
 *    租户配置 `nexora.monitor.cadvisor.port=18091`；
 * 3. 于是：选 `e2e-container-01` → 真实桩数据；选 `e2e-web-01`（10.10.10.11，不可达）→ **降级**。
 *
 * ## 为什么分两阶段
 *
 * 「静默 / 确认」需要一个**已经在 FIRING 的告警行**，而告警由「规则 + 求值任务」
 * 产生（要等 90 秒调度 + 数据真的越限）。**不让界面去等它** ——
 * 第一阶段跑完后用 SQL 预置一行，再跑第二阶段。这与 M20 的「查库核实」同一手法。
 *
 * ## 三条刻意的做法（skill 的判据）
 *
 * 1. 点击用 **真实鼠标事件**（`Input.dispatchMouseEvent`）—— `el.click()` 打不开
 *    radix 的弹出层（它们监听 `pointerdown`）；
 * 2. 受控输入走**原生 setter + `input` 事件**；
 * 3. 弹窗里的按钮用 `clickInDialog` **限定在 `[role="dialog"]` 内** ——
 *    正文里也有同名的行按钮（如「静默」「确认」），不限定会点错。
 */
const [, , BASE = "http://localhost:5173", PHASE = "main"] = process.argv;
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

/** 在页面里求值。 */
async function evaluate(expression) {
  const r = await send("Runtime.evaluate", { expression, returnByValue: true, awaitPromise: true });
  if (r.exceptionDetails) {
    throw new Error(`求值失败: ${r.exceptionDetails.text} ${r.exceptionDetails.exception?.description ?? ""}`);
  }
  return r.result.value;
}

/** 取元素中心坐标（找不到返回 null）。⚠️ 先 `scrollIntoView` —— 视口外的坐标点不到。 */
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

/** 真实鼠标点击一个选择器。 */
async function clickAt(selector) {
  const box = await centerOf(selector);
  if (!box) throw new Error(`找不到元素: ${selector}`);
  for (const type of ["mousePressed", "mouseReleased"]) {
    await send("Input.dispatchMouseEvent", { type, x: box.x, y: box.y, button: "left", clickCount: 1, pointerType: "mouse" });
  }
  await sleep(600);
}

/**
 * 按文本点一个「可点元素」。
 *
 * ⚠️ 候选集要够宽：radix 的下拉项是 `[role="menuitem"]` / `[role="option"]`（div），
 * 链接是 `a` —— 只查 `button` 会漏（skill 判据 (d)）。
 */
async function findBoxByText(text, scope = "document") {
  return evaluate(`(() => {
    const candidates = ${scope}.querySelectorAll('button, a, [role="menuitem"], [role="tab"], [role="option"]');
    const el = [...candidates].find((b) => (b.textContent || "").trim().includes(${JSON.stringify(text)}));
    if (!el) return null;
    // ⚠️⚠️ 先滚进视口 —— 视口外的元素「找得到但点不到」
    //    （实测：列表右侧的操作列在 x=828、而视口只有 758 宽 → 真实鼠标坐标落空）
    el.scrollIntoView({ block: "center", inline: "center" });
    const r = el.getBoundingClientRect();
    if (r.width === 0 && r.height === 0) return null;
    return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
  })()`);
}

async function clickByText(text, scope = "document") {
  const box = await findBoxByText(text, scope);
  if (!box) throw new Error(`找不到可点元素「${text}」`);
  for (const type of ["mousePressed", "mouseReleased"]) {
    await send("Input.dispatchMouseEvent", { type, x: box.x, y: box.y, button: "left", clickCount: 1, pointerType: "mouse" });
  }
  await sleep(700);
}

/**
 * 在「包含 `rowText` 的表格行」里按文本点一个按钮。
 *
 * ⚠️ 多行都有同名按钮（每行一个「立即探测」/「编辑」）时必须用它 ——
 * `clickByText` 永远点**第一个**匹配，第三轮实测中它点的是 HTTP 行，
 * 而我们要断言的是 TCP 行。
 */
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
  for (const type of ["mousePressed", "mouseReleased"]) {
    await send("Input.dispatchMouseEvent", { type, x: box.x, y: box.y, button: "left", clickCount: 1, pointerType: "mouse" });
  }
  await sleep(700);
}

/** 弹窗内按文本点击（**限定 `[role="dialog"]`** —— 正文里有同名按钮）。 */
const clickInDialog = (text) =>
  clickByText(text, `(document.querySelector('[role="dialog"]') || document)`);

/** 填一个受控输入框。 */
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

/** 打开一个 radix Select（点触发器），再按文本点选项。 */
async function selectRadix(triggerSelector, optionText) {
  await clickAt(triggerSelector);
  await clickByText(optionText);
}

/** 主内容区文本。 */
const mainText = () =>
  evaluate(`document.body.innerText.replace(/\\n{2,}/g, "\\n").slice(0, 4000)`);

/**
 * 轮询等待正文出现某段文字（**不要用固定 sleep 等异步结果**）。
 *
 * ⚠️ 2026-10-12 实测教训：容器页切服务器后要等后端**抓两次**（≈2 秒）或
 * 等到连接超时 —— 固定 sleep 曾在「等待未完成」时误判成「页面没处理降级」。
 *
 * @param needle   要等的文字
 * @param timeoutMs 超时（默认 20 秒）
 * @returns 最后一次读到的正文
 */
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
// ⚠️⚠️ headless 的默认视口只有 ~758x426，而表格右侧的「操作」列会溢到视口外 ——
//    「找不到按钮」其实是「**点不到**」（鼠标坐标落在视口外）。
//    用 CDP 把布局视口固定成 1440x900，与真实桌面一致（不必重开 Chrome）。
await send("Emulation.setDeviceMetricsOverride", {
  width: 1440,
  height: 900,
  deviceScaleFactor: 1,
  mobile: false,
});

const results = [];
function dump() {
  console.log(`\n${"=".repeat(72)}\nM12 前后端联调 —— phase=${PHASE}\n${"=".repeat(72)}`);
  for (const r of results) console.log(`${r.ok ? "✓" : "✗"} ${r.name} —— ${r.detail}`);
}
process.on("uncaughtException", async (err) => {
  dump();
  console.log(`\n⚠️ 脚本中断：${err.message}\n当前 URL: ${await evaluate("location.href").catch(() => "?")}`);
  process.exit(1);
});

/** 登录（若登录表单在）。 */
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
    const tenantEl = byName("tenant") || inputs[0];
    const userEl = byName("user") || inputs[1];
    const passEl = document.querySelector("input[type=password]");
    setVal(tenantEl, ${JSON.stringify(TENANT)});
    setVal(userEl, ${JSON.stringify(USER)});
    setVal(passEl, ${JSON.stringify(PASS)});
    const btn = [...document.querySelectorAll("button")].find((b) => (b.textContent || "").includes("登录"));
    if (!btn) throw new Error("找不到登录按钮");
    btn.click();
    return "submitted";
  })()`);
  await sleep(6500);
  return "已登录";
}

/** 导航并等待。 */
async function goto(path, waitMs = 3500) {
  await send("Page.navigate", { url: `${BASE}${path}` });
  await sleep(waitMs);
}

if (PHASE === "main") {
  const loginNote = await ensureLogin();
  results.push({ name: "⓪ 登录", ok: true, detail: loginNote });

  // ── ① 总览（服务器卡片 + 告警计数）──────────────────────────
  problems.length = 0;
  await goto("/monitor");
  let text = await mainText();
  results.push({
    name: "① 总览页",
    ok: text.includes("监控总览") && text.includes("e2e-web-01") && text.includes("在线") && text.includes("触发中"),
    detail: [
      text.includes("监控总览") ? "" : "缺标题",
      text.includes("e2e-web-01") ? "" : "缺服务器卡片",
      text.includes("在线") ? "" : "缺在线徽标",
      text.includes("触发中") ? "" : "缺告警计数",
    ].filter(Boolean).join("；") || "标题 + 卡片 + 在线 + 四态计数均在场",
  });
  results.push({ name: "① 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ② 服务器指标页（图表 + 档位回显 + 最新样本）──────────────
  problems.length = 0;
  await goto("/monitor/servers/1", 4500);
  text = await mainText();
  const canvasBox = await evaluate(`(() => {
    const c = document.querySelector("canvas");
    if (!c) return null;
    const r = c.getBoundingClientRect();
    return { w: Math.round(r.width), h: Math.round(r.height) };
  })()`);
  results.push({
    name: "② 指标页（ECharts 真的画出来了）",
    ok: text.includes("服务器 #1 指标") && text.includes("档位") && text.includes("最新样本") && !!canvasBox && canvasBox.w > 100,
    detail: `canvas=${canvasBox ? `${canvasBox.w}x${canvasBox.h}` : "无"}；档位回显=${text.includes("档位") ? "在" : "缺"}；最新样本=${text.includes("最新样本") ? "在" : "缺"}`,
  });
  results.push({
    name: "② 网络/异常",
    ok: problems.length === 0,
    detail: problems.join(" | ") || "无",
  });

  // ── ③ 探测项：建单（二次确认写流程；⚠️ 幂等：已存在则跳过）────
  problems.length = 0;
  await goto("/monitor/applications");
  const probeExists = (await mainText()).includes("https://example.com/");
  let confirmNote = "";
  if (!probeExists) {
    await clickByText("新建探测项");
    await fill("#probe-target", "https://example.com/");
    await clickInDialog("保存");
    await sleep(600);
    const confirmText = await evaluate(`(() => (document.querySelector('[role="dialog"]')?.innerText || "").slice(0, 300))()`);
    confirmNote = confirmText.includes("SSRF")
      ? "确认弹窗含 SSRF 说明"
      : `⚠️ 确认弹窗缺 SSRF 说明：${confirmText.slice(0, 80)}`;
    await clickInDialog("确认保存");
    await sleep(2800);
  }
  text = await mainText();
  results.push({
    name: "③ 新建探测项（含二次确认）",
    ok: text.includes("https://example.com/") && (probeExists || confirmNote.includes("SSRF")),
    detail: `${probeExists ? "上轮已建、本轮跳过（幂等）" : "本轮新建"}；${confirmNote || "（无确认弹窗可查）"}`,
  });
  results.push({ name: "③ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ④a 立即探测（HTTP → 预期被 SSRF 防护拦下：本机所有外域解析到 198.18.x.x）──
  problems.length = 0;
  await clickInRow("https://example.com/", "立即探测");
  await sleep(500);
  await clickInDialog("发起探测");
  await sleep(5000);
  text = await mainText();
  results.push({
    name: "④a 立即探测（HTTP 目标被 SSRF 拦）",
    ok: text.includes("探测失败") && text.includes("TARGET_BLOCKED"),
    detail: text.includes("TARGET_BLOCKED")
      ? "结果条展示失败原因 TARGET_BLOCKED（本机 DNS 把外域解析到 198.18.x.x，属保留段 → 防护正确生效）"
      : "没有出现预期的结果条",
  });
  results.push({ name: "④a 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ④b 编辑探测项：**类型选择器必须禁用**（kind 不可变；2026-10-12 联调修复的验证）──
  //    ⚠️ 前身是「允许改类型」→ 实测得到 `MONITOR_PROBE_TARGET_INVALID`
  //    「探测 URL 语法非法：8.8.8.8:53」—— 收下 kind 却用旧 kind 校验新 target。
  //    修复 = 后端显式 400 + 前端禁用。这里验前端的一半（后端另一半在 API 集成测试）。
  problems.length = 0;
  await clickInRow("https://example.com/", "编辑");
  await sleep(500);
  const kindState = await evaluate(`(() => {
    const dialog = document.querySelector('[role="dialog"]');
    if (!dialog) return { found: false };
    const el = dialog.querySelector("#probe-kind");
    if (!el) return { found: true, trigger: false };
    return {
      found: true,
      trigger: true,
      disabled: el.disabled === true || el.hasAttribute('disabled') || el.getAttribute('aria-disabled') === 'true',
      hint: (dialog.innerText || "").includes("类型不可修改"),
    };
  })()`);
  results.push({
    name: "④b 编辑时类型选择器禁用（kind 不可变）",
    ok: kindState.trigger && kindState.disabled && kindState.hint,
    detail: !kindState.found
      ? "编辑弹窗没打开"
      : !kindState.trigger
        ? "弹窗里找不到 #probe-kind"
        : `disabled=${kindState.disabled}；含「类型不可修改」提示=${kindState.hint}`,
  });
  await clickInDialog("取消");
  await sleep(400);
  results.push({ name: "④b 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ④c 新建一条 TCP 探测项（幂等）→ 立即探测（公网 IP:53，本机实测可连通 → 预期成功）──
  //    ⚠️ 不能靠「编辑旧的那条改类型」来得到 TCP —— 那正是上一步禁掉的操作。
  problems.length = 0;
  await goto("/monitor/applications");
  const tcpExists = (await mainText()).includes("8.8.8.8:53");
  let createNote = "上轮已建、本轮跳过（幂等）";
  if (!tcpExists) {
    await clickByText("新建探测项");
    await sleep(500);
    await selectRadix("#probe-kind", "TCP");
    await fill("#probe-server", "1");
    await fill("#probe-target", "8.8.8.8:53");
    await clickInDialog("保存");
    await sleep(600);
    await clickInDialog("确认保存");
    await sleep(2800);
    createNote = (await mainText()).includes("8.8.8.8:53") ? "本轮新建成功" : "⚠️ 新建后列表里没有它";
  }
  results.push({
    name: "④c 新建 TCP 探测项（8.8.8.8:53）",
    ok: (await mainText()).includes("8.8.8.8:53") && (await mainText()).includes("TCP"),
    detail: createNote,
  });
  results.push({ name: "④c 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ④d 立即探测 TCP 行（公网 IP:53 —— 本机实测可连通 → 预期成功）──
  problems.length = 0;
  await clickInRow("8.8.8.8:53", "立即探测");
  await sleep(500);
  await clickInDialog("发起探测");
  await sleep(5000);
  text = await mainText();
  const tcpOk = text.includes("探测成功");
  results.push({
    name: "④d 立即探测（TCP 8.8.8.8:53 → 预期成功）",
    ok: tcpOk,
    detail: tcpOk ? "结果条：探测成功（真实 TCP 建连）" : "结果条不是成功 —— 记录现场（可能网络沙箱差异）",
  });
  results.push({ name: "④d 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ⑤ 探测详情（记录 + 可用率口径）─────────────────────────
  //    ⚠️ 行内定位到**刚跑过的 TCP 行** —— `clickByText("记录")` 会点第一个匹配，
  //    而两行都有「记录」链接（排序不由脚本控制）。
  problems.length = 0;
  await clickInRow("8.8.8.8:53", "记录");
  await sleep(3000);
  text = await mainText();
  results.push({
    name: "⑤ 探测详情页",
    ok: text.includes("探测 #") && text.includes("可用率") && (text.includes("成功") || text.includes("失败")),
    detail: text.includes("可用率") ? "记录表 + 可用率（口径写明「当前页」）均在场" : "缺可用率或其口径",
  });
  results.push({ name: "⑤ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ⑥ 规则：建单（指标下拉 + 二次确认；⚠️ 幂等：已存在则跳过）──
  problems.length = 0;
  await goto("/monitor/rules");
  const ruleExists = (await mainText()).includes("e2e-cpu-high");
  if (!ruleExists) {
    await clickByText("新建规则");
    await fill("#rule-name", "e2e-cpu-high");
    await selectRadix("#rule-metric", "CPU_USAGE");
    await fill("#rule-threshold", "10");
    await fill("#rule-channels", "email");
    await clickInDialog("保存");
    await sleep(600);
    await clickInDialog("确认保存");
    await sleep(2800);
  }
  text = await mainText();
  const ruleRowOk = text.includes("e2e-cpu-high");
  const ruleCondOk = text.includes("CPU_USAGE");
  // ⚠️ 后端把渠道**规范成大写**（email → EMAIL），断言要两种都认
  const ruleChannelsOk = text.includes("EMAIL") || text.includes("email");
  results.push({
    name: "⑥ 新建规则（指标下拉 + 二次确认）",
    ok: ruleRowOk && ruleCondOk && ruleChannelsOk,
    detail: `${ruleExists ? "上轮已建、本轮跳过（幂等）" : "本轮新建"}；` +
      [ruleRowOk ? "" : "缺规则名", ruleCondOk ? "" : "缺条件", ruleChannelsOk ? "" : "缺渠道"].filter(Boolean).join("；") || "列表行完整（CPU_USAGE > 10，渠道 EMAIL）",
  });
  results.push({ name: "⑥ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // 侧栏（导航项注册）
  text = await mainText();
  results.push({
    name: "⑦ 侧栏导航",
    ok: text.includes("监控"),
    detail: text.includes("监控") ? "侧栏含「监控」" : "侧栏没有「监控」",
  });
}

if (PHASE === "alerts") {
  await ensureLogin();

  problems.length = 0;
  await goto("/monitor/alerts");
  let text = await mainText();
  results.push({
    name: "⑧ 告警列表（预置的 FIRING 行）",
    ok: text.includes("e2e-cpu-high") && text.includes("触发中") && text.includes("server:1"),
    detail: text.includes("e2e-cpu-high") ? "规则名 / 触发中 / 对象键均在场" : "列表里没有预置行",
  });

  // ── ⑨ 静默（行按钮 → 对话框 → 填时长 → 确认）───────────────
  await clickByText("静默");
  await sleep(500);
  const dialog1 = await evaluate(`(() => (document.querySelector('[role="dialog"]')?.innerText || "").slice(0, 200))()`);
  await fill("#silence-minutes", "30");
  await clickInDialog("静默");
  await sleep(2500);
  const dialogGone1 = await evaluate(`!document.querySelector('[role="dialog"]')`);
  results.push({
    name: "⑨ 静默告警",
    ok: dialog1.includes("不再通知") && dialogGone1,
    detail: dialog1.includes("不再通知") ? "对话框含「不再通知」说明；提交后弹窗关闭" : `对话框文案异常：${dialog1}`,
  });

  // ── ⑩ 确认（它**不**停通知 —— 弹窗里应当这么说）─────────────
  await clickByText("确认");
  await sleep(500);
  const dialog2 = await evaluate(`(() => (document.querySelector('[role="dialog"]')?.innerText || "").slice(0, 300))()`);
  await clickByText("确认我看到了", `(document.querySelector('[role="dialog"]') || document)`);
  await sleep(2500);
  const dialogGone2 = await evaluate(`!document.querySelector('[role="dialog"]')`);
  results.push({
    name: "⑩ 确认告警",
    ok: dialog2.includes("不会停止") && dialogGone2,
    detail: dialog2.includes("不会停止") ? "对话框说明「不会停止后续通知」；提交后弹窗关闭" : `对话框文案异常：${dialog2}`,
  });

  results.push({ name: "⑧⑨⑩ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });
}

if (PHASE === "containers") {
  await ensureLogin();

  // ── ⑪ 侧栏 5 项入口（2026-10-12 修掉的「页面无入口」缺口的守卫）──
  problems.length = 0;
  await goto("/monitor/containers");
  await sleep(1500);
  let text = await mainText();
  const NAV = ["监控", "容器监控", "应用探测", "监控告警", "告警规则"];
  const missing = NAV.filter((label) => !text.includes(label));
  results.push({
    name: "⑪ 侧栏 5 项入口",
    ok: missing.length === 0,
    // ⚠️ 此前 4 个子页面**没有任何界面入口**（只能手敲 URL）—— 这条断言钉住修复。
    detail: missing.length === 0 ? "监控 / 容器监控 / 应用探测 / 监控告警 / 告警规则 均在侧栏" : `缺：${missing.join("、")}`,
  });
  results.push({ name: "⑪ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ⑫ 选「有桩的那台」（127.0.0.1）→ 真实的容器指标 ──────────────
  problems.length = 0;
  await selectRadix("#container-server", "e2e-container-01");
  text = await waitForText("web-1", 20000); // 后端抓两次 ≈ 2 秒；轮询而不是死等
  text = await mainText();
  // ⚠️ 直接读**表格行**的文本 —— 页面别处也有「2 秒」这类文字，
  //    整页找子串会误命中（MEMORY.md 5.1：断言具体位置，不找子串）。
  const rowText = await evaluate(`(() => {
    const rows = [...document.querySelectorAll('tr')];
    const row = rows.find((r) => (r.innerText || "").includes("web-1"));
    return row ? row.innerText : null;
  })()`);
  const hasRow = rowText !== null;
  const hasPercent = rowText !== null && /\d+\.\d%/.test(rowText);
  const hasRate = rowText !== null && rowText.includes("B/s");
  const hasRestart = rowText !== null && /(^|\s)2(\s|$)/.test(rowText);
  const notEmpty = !text.includes("这台服务器上没有容器") && !text.includes("未取得容器列表");
  results.push({
    name: "⑫ 容器指标（真实桩）",
    ok: hasRow && hasPercent && hasRate && hasRestart && notEmpty,
    detail: hasRow
      ? `行文本：${rowText.replace(/\s+/g, " ").slice(0, 90)}`
      : "表格里没有 web-1 —— 桩或配置没生效",
  });
  results.push({ name: "⑫ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ⑬ 切到「不可达的那台」（10.10.10.11）→ 降级的两种空 ──────────
  problems.length = 0;
  await selectRadix("#container-server", "e2e-web-01");
  text = await waitForText("读取 cAdvisor 失败", 25000); // 连接超时最长 8 秒
  text = await mainText();
  const degraded = text.includes("读取 cAdvisor 失败");
  const emptyTextNot = text.includes("未取得容器列表");
  const wrongText = text.includes("这台服务器上没有容器");
  const detail = degraded
    ? `降级提示在场；列表区=${emptyTextNot ? "「未取得容器列表」" : "（缺）"}；${
        wrongText ? "⚠️ 出现了「没有容器」的错句" : "没有出现「没有容器」"
      }`
    : "没有出现降级提示 —— 要么 10.10.10.11 可达了，要么页面没处理 degradations";
  results.push({
    name: "⑬ 降级：读不到 cAdvisor（两种空分得开）",
    ok: degraded && emptyTextNot && !wrongText,
    detail,
  });
  results.push({ name: "⑬ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });
}

dump();
const failed = results.filter((r) => !r.ok).length;
console.log(`\n${failed === 0 ? "✅ 全部通过" : `⚠️ ${failed} 条未通过`}`);
ws.close();
process.exit(failed === 0 ? 0 : 1);
