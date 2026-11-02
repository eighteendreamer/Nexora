// 只打印若干路由的「主内容区」文本（跳过侧栏），判断空页是否真坏了。
const BASE = 'http://127.0.0.1:5199';
const PATHS = ['projects/1/tasks', 'projects/1/board', 'tasks'];
const NAV = ['Nexora', '租户管理', '企业管理', '用户账号', '角色权限', '我的资料', '菜单目录',
  '模块管理', '系统参数', '功能开关', '字典', '自定义字段', '主题', '审计日志', '登录日志',
  '高危操作', '权限拒绝', '平台级审计', '归档批次', '项目', '需求池'];
const NL = String.fromCharCode(10);

const list = await (await fetch('http://127.0.0.1:9333/json/list')).json();
const page = list.find((t) => t.type === 'page');
const ws = new WebSocket(page.webSocketDebuggerUrl);
let id = 0;
const p = new Map();
const probs = [];
ws.addEventListener('message', (e) => {
  const m = JSON.parse(e.data);
  if (m.id && p.has(m.id)) { p.get(m.id)(m.result); p.delete(m.id); }
  else if (m.method === 'Network.responseReceived') {
    const r = m.params.response;
    if (r.status >= 400 && !r.url.includes('favicon')) probs.push('HTTP' + r.status + ' ' + r.url.replace(BASE, ''));
  } else if (m.method === 'Runtime.consoleAPICalled' && m.params.type === 'error') {
    probs.push('console.error: ' + m.params.args.map((a) => a.value ?? a.description ?? '').join(' ').slice(0, 90));
  }
});
await new Promise((r) => ws.addEventListener('open', r));
const send = (method, params = {}) => {
  const i = ++id;
  ws.send(JSON.stringify({ id: i, method, params }));
  return new Promise((r) => p.set(i, r));
};
const ev = async (x) => (await send('Runtime.evaluate', { expression: x, returnByValue: true })).result.value;
await send('Runtime.enable');
await send('Network.enable');

for (const path of PATHS) {
  probs.length = 0;
  await send('Page.navigate', { url: BASE + '/' + path });
  await new Promise((r) => setTimeout(r, 3500));
  const raw = (await ev('document.body.innerText')) || '';
  const main = raw.split(NL).map((l) => l.trim()).filter((l) => l && !NAV.includes(l)).join(' | ');
  console.log('=== ' + path + ' ===');
  console.log(main ? main.slice(0, 340) : '(主内容区为空)');
  [...new Set(probs)].slice(0, 3).forEach((x) => console.log('  ↳ ' + x));
  console.log('');
}
ws.close();
