/**
 * UI 布局巡检：对代表性页面逐个**截图**（不是断言，是给人看的）。
 *
 * 为什么单独一个脚本：`app_sweep.mjs` 只判「渲染没渲染、有没有 console error」，
 * 它对「页面渲染出来了但布局一塌糊涂」完全无感 —— 而那正是这一轮要看的。
 *
 * 用法（三个进程都要在）：
 *   backend 8086 / vite 5173 / chrome --remote-debugging-port=9333
 *   node scripts/qa/ui_shots.mjs [--width 1440] [--height 900]
 *
 * 产物：`.workbuddy-ai/ui-shots/*.png`（gitignore，不进仓库）
 *
 * ⚠️ Vite 默认只监听 `::1`，`127.0.0.1:5173` 会连不上 —— 必须用 `localhost`。
 */
import { writeFileSync, mkdirSync } from "node:fs";
import { join } from "node:path";

const DEBUG_PORT = 9333;
const APP = process.env.APP_BASE ?? "http://localhost:5173";
const API = process.env.API_BASE ?? "http://127.0.0.1:8086/api/v1";
const PASSWORD = process.env.NEXORA_E2E_PASSWORD;
const TENANT = process.env.NEXORA_TENANT ?? "1";
const USER = process.env.NEXORA_USER ?? "notify";

const OUT_DIR = process.env.SHOT_DIR ?? ".workbuddy-ai/ui-shots";

const args = process.argv.slice(2);
const argOf = (flag, fallback) => {
  const i = args.indexOf(flag);
  return i >= 0 && args[i + 1] ? Number(args[i + 1]) : fallback;
};
const WIDTH = argOf("--width", 1440);
const HEIGHT = argOf("--height", 900);

// 选页原则：**每种布局范式至少一页**，而不是「每个模块一页」。
// 模块有 23 个，范式只有 6 种 —— 按模块铺开会让 12 张图长得一样。
const PAGES = [
  ["dashboard", "/", "首页 / 概览"],
  ["projects", "/projects", "列表（卡片式？）"],
  ["requirements", "/requirements", "列表 + 筛选"],
  ["tasks", "/tasks", "列表 + 多状态"],
  ["servers", "/servers", "列表 + 状态徽标"],
  ["monitor", "/monitor", "仪表盘（多图表）"],
  ["audit-logs", "/audit/logs", "密集表格"],
  ["iam-users", "/system/iam/users", "列表 + 抽屉"],
  ["system-configs", "/system/configs", "树 + 表单"],
  ["billing", "/billing", "仪表盘（计费）"],
  ["deploy", "/deploy", "发布流水"],
  ["ai-sql", "/ai/sql", "编辑器 + 结果区"],
  // 2026-11-03 补：P1 第三批改的「字段横排」页面，用来看效果
  ["resources", "/resources", "资源发现（3 字段）"],
  ["applications", "/resources/applications", "应用（2 字段）"],
  ["req-templates", "/requirements/templates", "需求模板（1 字段）"],
];

if (!PASSWORD) {
  console.error("缺少 NEXORA_E2E_PASSWORD。");
  process.exit(1);
}

const login = await (
  await fetch(`${API}/iam/auth/login`, {
    method: "POST",
    headers: { "Content-Type": "application/json", "X-Tenant-Id": TENANT },
    body: JSON.stringify({ username: USER, password: PASSWORD }),
  })
).json();
const token = login?.data?.token;
if (!token) {
  console.error("登录失败：", JSON.stringify(login).slice(0, 300));
  process.exit(1);
}

const targets = await (await fetch(`http://127.0.0.1:${DEBUG_PORT}/json/list`)).json();
const page = targets.find((t) => t.type === "page");
if (!page) {
  console.error("找不到 page target（Chrome 没起？）");
  process.exit(1);
}

const ws = new WebSocket(page.webSocketDebuggerUrl);
let seq = 0;
const pending = new Map();
ws.addEventListener("message", (ev) => {
  const msg = JSON.parse(ev.data);
  if (msg.id && pending.has(msg.id)) {
    const { res, rej } = pending.get(msg.id);
    pending.delete(msg.id);
    msg.error ? rej(new Error(JSON.stringify(msg.error))) : res(msg.result);
  }
});
await new Promise((r) => ws.addEventListener("open", r));
const send = (method, params = {}) => {
  const id = ++seq;
  ws.send(JSON.stringify({ id, method, params }));
  return new Promise((res, rej) => pending.set(id, { res, rej }));
};
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

await send("Page.enable");
await send("Runtime.enable");
// ⚠️ 必须禁用缓存：两次截图之间改了代码，但 `Page.navigate` 到**同一 URL** 时
//    Chrome 可能直接复用页面，截出来的图与上一次**逐字节相同**（实测 md5 一致），
//    于是「改了但没生效」和「改了但截图是旧的」完全无法区分。
await send("Network.enable");
await send("Network.setCacheDisabled", { cacheDisabled: true });
await send("Emulation.setDeviceMetricsOverride", {
  width: WIDTH,
  height: HEIGHT,
  deviceScaleFactor: 1,
  mobile: false,
});

// 先到同源页面，才能写 sessionStorage
await send("Page.navigate", { url: `${APP}/` });
await sleep(2500);
await send("Runtime.evaluate", {
  expression: `
    sessionStorage.setItem("nexora.iam.token", ${JSON.stringify(token)});
    sessionStorage.setItem("nexora.iam.tenant", ${JSON.stringify(TENANT)});
    "ok"
  `,
  returnByValue: true,
});

mkdirSync(OUT_DIR, { recursive: true });

const shots = [];
for (const [name, route, note] of PAGES) {
  await send("Page.navigate", { url: `${APP}${route}` });
  // 2.5s 是「数据请求回来 + 图表初始化」的经验值；不够会截到骨架屏，
  // 那就变成了「截了张加载态」，得不出布局结论。
  await sleep(2800);
  const shot = await send("Page.captureScreenshot", { format: "png" });
  const file = join(OUT_DIR, `${name}.png`);
  writeFileSync(file, Buffer.from(shot.data, "base64"));
  const title = await send("Runtime.evaluate", {
    expression: `document.title + " | " + (document.querySelector("h1")?.innerText ?? "(无 h1)")`,
    returnByValue: true,
  });
  shots.push({ name, route, note, title: title.result?.value });
  console.log(`  ${name.padEnd(16)} ${route.padEnd(22)} ${title.result?.value ?? ""}`);
}

console.log(`\n${shots.length} 张截图 → ${OUT_DIR}  (${WIDTH}x${HEIGHT})`);
ws.close();
