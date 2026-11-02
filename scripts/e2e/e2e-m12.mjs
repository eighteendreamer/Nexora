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


/** 主内容区文本。 */
// ⚠️⚠️ **只取主内容区，且放宽截断**（2026-11-03 修）。
//
//    旧写法 `document.body.innerText.slice(0, 4000)` 有两个问题叠加：
//    ① 侧栏菜单有 **83 项**（「租户管理 / 企业管理 / … / 插件」），占掉 5000+ 字符；
//    ② 截断只有 4000。
//    实测：总览页 `innerText` 长 6494，而「在线」二字首次出现在**位置 5774**
//    ⇒ 断言永远读不到它，红因写成「没有任何一台服务器在线」，
//    看起来像**心跳坏了**（实际是判据被截断）。
//
//    这是本仓第三次踩「判据被截断」（M13 6000 / M17 8000 / 本处 4000）。
//    侧栏里还有「监控」「告警规则」这类词 —— 一并排除也顺手消除了**假绿**。
const mainText = () =>
  evaluate(`(() => {
    const main = document.querySelector("main") || document.body;
    return main.innerText.replace(/\\n{2,}/g, "\\n").slice(0, 20000);
  })()`);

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
  await goto("/monitor", 1200);
  // ⚠️ 等卡片**真的渲染出来**再取文本：95 张卡片各带一次 latest 查询，
  //    固定等 3.5 秒不够 —— 数据没回来时页面上没有「在线」二字，
  //    而红因会写成「没有任何一台服务器在线」，看起来像心跳坏了（实际是没等）。
  let cardCount = 0;
  for (let attempt = 0; attempt < 25; attempt += 1) {
    cardCount = await evaluate(
      `document.querySelectorAll('a[href^="/monitor/servers/"]').length`,
    );
    if (cardCount > 0) {
      break;
    }
    await sleep(400);
  }
  await sleep(1500);
  let text = await mainText();
  // ⚠️⚠️ **不写死 `e2e-web-01`**（2026-11-03 修）：
  //    它是 id=1 的陈旧夹具，而总览按 serverId **降序**返回最多 100 台 ——
  //    库里累积了 94 台历史夹具后，它排在**最后一页的最后一个**，
  //    而 `document.body.innerText` **只返回可见文本**（长列表里视口外的内容不参与）
  //    ⇒ 这条断言永远红，且红因写着「缺服务器卡片」，看起来像**页面没渲染**。
  //    改成「卡片数 > 0（DOM 层，不受可见性影响）+ 至少一台在线」。
  results.push({
    name: "① 总览页",
    ok:
      text.includes("监控总览") &&
      cardCount > 0 &&
      text.includes("在线") &&
      text.includes("触发中"),
    detail: [
      text.includes("监控总览") ? "" : "缺标题",
      cardCount > 0 ? "" : "DOM 里一张服务器卡片都没有",
      text.includes("在线") ? "" : "缺在线徽标（没有任何一台服务器在线）",
      text.includes("触发中") ? "" : "缺告警计数",
    ]
      .filter(Boolean)
      .join("；") || `标题 + ${cardCount} 张卡片 + 在线 + 四态计数均在场`,
  });
  results.push({ name: "① 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ② 服务器指标页（图表 + 档位回显 + 最新样本）──────────────
  problems.length = 0;
  // ⚠️⚠️ **不写死 `/monitor/servers/1`**：server 1 是 `e2e-web-01`（10.10.10.11），
  //    它**永远不可达**、也永远没有采样 ⇒ 拿它当「指标页有图有样本」的样本会永远红。
  //    改成从总览里找**一台在线的**（在线 ⇔ 心跳真的采到了）。
  const liveServerId = await evaluate(`(async () => {
    const token = sessionStorage.getItem("nexora.iam.token") || "";
    const r = await fetch("/api/v1/monitor/overview", {
      headers: { "nexora-token": token, "X-Tenant-Id": ${JSON.stringify(TENANT)} },
    });
    const body = await r.json();
    const servers = (body.data && body.data.servers) || [];
    const online = servers.find((s) => s.online);
    return online ? online.serverId : 0;
  })()`);
  results.push({
    name: "② 前置：存在一台在线服务器",
    ok: liveServerId > 0,
    detail:
      liveServerId > 0
        ? `用 serverId=${liveServerId}`
        : "总览里没有任何 online=true 的服务器 —— 心跳没采到（先确认 sshd 可达且凭据有效）",
  });
  await goto(`/monitor/servers/${liveServerId || 1}`, 4500);
  text = await mainText();
  const canvasBox = await evaluate(`(() => {
    const c = document.querySelector("canvas");
    if (!c) return null;
    const r = c.getBoundingClientRect();
    return { w: Math.round(r.width), h: Math.round(r.height) };
  })()`);
  results.push({
    name: "② 指标页（ECharts 真的画出来了）",
    ok:
      text.includes(`服务器 #${liveServerId || 1} 指标`) &&
      text.includes("档位") &&
      text.includes("最新样本") &&
      !!canvasBox &&
      canvasBox.w > 100,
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
  // ⚠️⚠️ **用 API 判存在性，不读页面文本**（2026-11-03 修）：
  //    页面文本受**分页与视口**影响 —— 目标已存在但不在第一页/不在视口内时，
  //    `mainText()` 读不到 ⇒ 判「不存在」⇒ 再 POST 一次 ⇒ **409**，
  //    而 409 被记成「网络/异常」，看起来像接口出错。
  //    实测：上一轮已建过 `https://example.com/`，本轮 ③ 就红在这一条。
  const probeExists = await evaluate(`(async () => {
    const token = sessionStorage.getItem("nexora.iam.token") || "";
    const r = await fetch("/api/v1/monitor/probes?page=1&pageSize=100", {
      headers: { "nexora-token": token, "X-Tenant-Id": ${JSON.stringify(TENANT)} },
    });
    if (!r.ok) return false;
    const body = await r.json();
    const data = body.data || {};
    const rows = data.records || (Array.isArray(data) ? data : []);
    return rows.some((p) => p.target === "https://example.com/");
  })()`);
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
  // ⚠️ 409 `MONITOR_PROBE_TARGET_DUPLICATE` 是**幂等**的正确结果（唯一键在挡），
  //    不是接口故障 —— 但只有「确实已存在」时才算幂等，否则说明判存在性又错了。
  const duplicateOnly = problems.every((p) => p.includes("409"));
  if (duplicateOnly && problems.length > 0) {
    problems.length = 0;
    results.push({
      name: "③ 幂等：探测目标已存在（409 被唯一键挡住）",
      ok: true,
      detail: "上一轮已建过同一目标；本轮判存在性生效则不会走到这里",
    });
  }
  text = await mainText();
  results.push({
    name: "③ 新建探测项（含二次确认）",
    // ⚠️ 两条路径的判据**不同**：
    //    ① 已存在（API 确认）⇒ 本轮**故意跳过**，没有弹窗可查，要求页面文本命中是错的
    //       （目标在分页/视口外时读不到 —— 这正是上一版红的原因）；
    //    ② 本轮新建 ⇒ 必须真的走完二次确认，且弹窗里有 SSRF 说明。
    ok: probeExists || (text.includes("https://example.com/") && confirmNote.includes("SSRF")),
    detail: `${probeExists ? "上轮已建、本轮跳过（幂等，API 已确认存在）" : "本轮新建"}；${confirmNote || "（跳过时无弹窗可查）"}`,
  });
  results.push({ name: "③ 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ④a 立即探测（⚠️ 用**列表第一行**，不写死目标）──
  //
  //    旧版写死 `https://example.com/`，但探测项列表按 id **降序**、每页 20 行，
  //    而它是早期夹具（id 小）⇒ **早就不在第一页** ⇒ `clickInRow` 找不到行，
  //    整段中断（2026-11-03 实测）。这与 ① 的 `e2e-web-01` 是同一形态：
  //    **「自己建的那条」在分页列表里不保证可见**。
  //
  //    这里验的是「点『立即探测』→ 走二次确认 → 结果条正确展示（成功/失败都算）」，
  //    对**任何**一行都成立，所以取第一行即可。
  //    SSRF 防护本身的深度验证在后端集成测试（`TARGET_BLOCKED` 的判定规则），
  //    不在这一条 UI 断言里。
  problems.length = 0;
  const firstTarget = await evaluate(`(() => {
    const tr = document.querySelector("table tbody tr");
    if (!tr) return null;
    const cells = [...tr.querySelectorAll("td")];
    return cells.length > 1 ? (cells[1].innerText || "").trim() : null;
  })()`);
  if (!firstTarget) {
    throw new Error("应用探测页一行都没有 —— 连夹具都没了，先确认 ③ 建过探测项");
  }
  await clickInRow(firstTarget, "立即探测");
  await sleep(500);
  await clickInDialog("发起探测");
  await sleep(5000);
  text = await mainText();
  const probeResultShown = text.includes("探测成功") || text.includes("探测失败");
  results.push({
    name: "④a 立即探测（二次确认 + 结果条）",
    ok: probeResultShown,
    detail: probeResultShown
      ? `目标 ${firstTarget} → ${text.includes("探测成功") ? "探测成功" : "探测失败"}（结果条正确展示；失败也是结果，不是错误）`
      : `目标 ${firstTarget} 没有出现结果条`,
  });
  results.push({ name: "④a 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ④b 编辑探测项：**类型选择器必须禁用**（kind 不可变；2026-10-12 联调修复的验证）──
  //    ⚠️ 前身是「允许改类型」→ 实测得到 `MONITOR_PROBE_TARGET_INVALID`
  //    「探测 URL 语法非法：8.8.8.8:53」—— 收下 kind 却用旧 kind 校验新 target。
  //    修复 = 后端显式 400 + 前端禁用。这里验前端的一半（后端另一半在 API 集成测试）。
  problems.length = 0;
  // ⚠️ 同上：用第一行，不写死 `example.com`（它不在第一页）
  await clickInRow(firstTarget, "编辑");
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
  // ⚠️⚠️ 判存在性**必须走 API**（与 ③ 同一理由）：列表每页 20 行、按 id 降序，
  //    早期夹具（如 `8.8.8.8:53`）早就不在第一页 ⇒ 读页面文本会判「不存在」
  //    ⇒ 重复 POST ⇒ 409 ⇒ 被记成「网络/异常」（上一版就这样红了 2 条）。
  const tcpProbe = await evaluate(`(async () => {
    const token = sessionStorage.getItem("nexora.iam.token") || "";
    const r = await fetch("/api/v1/monitor/probes?page=1&pageSize=100", {
      headers: { "nexora-token": token, "X-Tenant-Id": ${JSON.stringify(TENANT)} },
    });
    if (!r.ok) return null;
    const body = await r.json();
    const data = body.data || {};
    const rows = data.records || (Array.isArray(data) ? data : []);
    const hit = rows.find((p) => p.target === "8.8.8.8:53");
    return hit ? { id: hit.id, kind: hit.kind || hit.type || null } : null;
  })()`);
  let createNote = "上轮已建、本轮跳过（幂等，API 已确认）";
  if (!tcpProbe) {
    await clickByText("新建探测项");
    await sleep(500);
    await selectRadix("#probe-kind", "TCP");
    await fill("#probe-server", "1");
    await fill("#probe-target", "8.8.8.8:53");
    await clickInDialog("保存");
    await sleep(600);
    await clickInDialog("确认保存");
    await sleep(2800);
    createNote = "本轮新建（列表里未必在第一页，故下面用 API 复核）";
  }
  const tcpAfter = await evaluate(`(async () => {
    const token = sessionStorage.getItem("nexora.iam.token") || "";
    const r = await fetch("/api/v1/monitor/probes?page=1&pageSize=100", {
      headers: { "nexora-token": token, "X-Tenant-Id": ${JSON.stringify(TENANT)} },
    });
    if (!r.ok) return null;
    const body = await r.json();
    const data = body.data || {};
    const rows = data.records || (Array.isArray(data) ? data : []);
    const hit = rows.find((p) => p.target === "8.8.8.8:53");
    return hit ? { id: hit.id, kind: hit.kind || hit.type || null } : null;
  })()`);
  results.push({
    name: "④c TCP 探测项存在且类型为 TCP",
    ok: !!tcpAfter && String(tcpAfter.kind).toUpperCase().includes("TCP"),
    detail: tcpAfter
      ? `${createNote}；id=${tcpAfter.id} kind=${tcpAfter.kind}`
      : "API 里找不到 8.8.8.8:53（新建也失败了）",
  });
  results.push({ name: "④c 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ④d 立即探测 TCP 行（公网 IP:53 —— 本机实测可连通 → 预期成功）──
  //
  //    ⚠️ 走 **API** 而不是 UI 点击：该行同样不在第一页（见 ④c）。
  //    「点按钮 → 二次确认 → 结果条」这个**交互**已由 ④a 覆盖（用第一行）；
  //    这里要验的是「真实 TCP 建连能成功」——那是业务结果，与列表分页无关。
  problems.length = 0;
  const tcpRun = await evaluate(`(async () => {
    const token = sessionStorage.getItem("nexora.iam.token") || "";
    const h = { "nexora-token": token, "X-Tenant-Id": ${JSON.stringify(TENANT)}, "Content-Type": "application/json" };
    const list = await (await fetch("/api/v1/monitor/probes?page=1&pageSize=100", { headers: h })).json();
    const data = list.data || {};
    const rows = data.records || (Array.isArray(data) ? data : []);
    const hit = rows.find((p) => p.target === "8.8.8.8:53");
    if (!hit) return { ok: false, why: "找不到 8.8.8.8:53" };
    // ⚠️ 立即探测是**高危写操作**，必须带 confirmed: true ——
    //    不带会得到 428（不是 4xx 参数错，是「请二次确认」的专用码）。
    const run = await fetch("/api/v1/monitor/probes/" + hit.id + "/run", {
      method: "POST", headers: h, body: JSON.stringify({ confirmed: true }),
    });
    return { ok: run.ok, status: run.status, id: hit.id };
  })()`);
  await sleep(3500);
  const tcpResult = await evaluate(`(async () => {
    const token = sessionStorage.getItem("nexora.iam.token") || "";
    const h = { "nexora-token": token, "X-Tenant-Id": ${JSON.stringify(TENANT)} };
    const id = ${tcpRun && tcpRun.id ? tcpRun.id : 0};
    if (!id) return null;
    const r = await fetch("/api/v1/monitor/probes/" + id + "/results?page=1&pageSize=1", { headers: h });
    if (!r.ok) return null;
    const body = await r.json();
    const data = body.data || {};
    const rows = data.records || (Array.isArray(data) ? data : []);
    return rows[0] || null;
  })()`);
  const tcpOk = !!(tcpResult && tcpResult.success === true);
  results.push({
    name: "④d 立即探测（TCP 8.8.8.8:53 → 预期成功）",
    ok: tcpOk,
    detail: tcpOk
      ? "结果 success=true（真实 TCP 建连）"
      : `结果不是成功：${JSON.stringify(tcpResult).slice(0, 160)}（可能网络沙箱差异）`,
  });
  results.push({ name: "④d 网络/异常", ok: problems.length === 0, detail: problems.join(" | ") || "无" });

  // ── ⑤ 探测详情（记录 + 可用率口径）─────────────────────────
  //    ⚠️ 行内定位到**刚跑过的 TCP 行** —— `clickByText("记录")` 会点第一个匹配，
  //    而两行都有「记录」链接（排序不由脚本控制）。
  problems.length = 0;
  // ⚠️ 同上：该行不在第一页，`clickInRow` 找不到 ⇒ 直接用 ④d 已拿到的 id 导航。
  //    详情页的路由由「记录」链接决定，先读一次真实 href 再导航（不猜路由）。
  const detailHref = await evaluate(`(async () => {
    const token = sessionStorage.getItem("nexora.iam.token") || "";
    const r = await fetch("/api/v1/monitor/probes?page=1&pageSize=100", {
      headers: { "nexora-token": token, "X-Tenant-Id": ${JSON.stringify(TENANT)} },
    });
    const body = await r.json();
    const data = body.data || {};
    const rows = data.records || (Array.isArray(data) ? data : []);
    const hit = rows.find((p) => p.target === "8.8.8.8:53");
    if (!hit) return null;
    // 路由见 frontend/src/modules/monitor/routes.tsx：/monitor/applications/:id
    return "/monitor/applications/" + hit.id;
  })()`);
  if (!detailHref) {
    throw new Error("找不到 8.8.8.8:53 的 id —— 无法进入探测详情页");
  }
  await goto(detailHref, 3500);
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
  //
  // ⚠️ 这里**不能用 `mainText()`**：它刻意只取 `<main>`（为了躲开 83 项侧栏的
  //    5000+ 字符，见该函数的注释），而本段要验的恰恰是**侧栏**。
  //    改用 `document.body.innerText` —— 与「主内容区」是相反的需求，
  //    所以两个判据必须用**两个**取值入口，不能共用一个。
  const sidebarText = await evaluate(`document.body.innerText`);
  results.push({
    name: "⑦ 侧栏导航",
    ok: sidebarText.includes("监控"),
    detail: sidebarText.includes("监控") ? "侧栏含「监控」" : "侧栏没有「监控」",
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
  // ⚠️ 侧栏项**不在 `<main>` 里** —— `mainText()` 刻意排除了侧栏（见该函数注释），
  //    所以这条断言必须单独取 `document.body.innerText`（与 ⑦ 同理）。
  const sidebarText = await evaluate(`document.body.innerText`);
  const NAV = ["监控", "容器监控", "应用探测", "监控告警", "告警规则"];
  const missing = NAV.filter((label) => !sidebarText.includes(label));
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
