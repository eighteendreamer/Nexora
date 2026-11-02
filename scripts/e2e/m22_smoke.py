"""M22 AI 模块的真实 HTTP 冒烟（真库 nexora_e2e + 真 M17 执行 + **本地假上游**）。

覆盖 `09` §六 的 2249–2258。

## ⚠️ 外部依赖从哪来（skill §四 #1）

**一个本地假上游**（`http.server`，本脚本内起在 127.0.0.1:18099）：
它实现 OpenAI 兼容的 `POST /chat/completions`，并按请求里的 **JSON Schema 属性名**
分辨三种用途（`findings` / `datasetName` / 只有 `sql`）。
→ 这样验的是**真的 HTTP 客户端 + 真的 JSON 解析 + 真的落库 + 真 M17 执行**，
而不是 MockMvc 的替身。

## ⚠️ 注入异常的两个暗号

- user 消息含 `BADJSON` → 上游返回**非 JSON**（验 `AI_OUTPUT_INVALID` 且**不产生**分析）
- user 消息含 `DROPSQL` → 上游返回 `{"sql":"drop table demo_user"}`
  （验「提案落库但 validationPassed=false」+「执行被 400 拦下」）

前置：
  1. 后端已启动（`nexora_e2e`，8086）；
  2. 租户 1 的 `TENANT_OWNER` 持有 `ai:*`（平台模板每次启动刷新，正常就有 —— 见 `m21_grant.sql` 的 O-55 说明）；
  3. M17 有一个可用连接（实测 `id=1` → `nexora_m17_demo`，表 `demo_user` 3 行）。
"""

import json
import os
import sys
import threading
import time
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, HTTPServer

BASE = "http://127.0.0.1:8086/api/v1"
# ⚠️ 绕开本机 HTTP 代理：不加这一行，127.0.0.1 也会被送进代理，症状是莫名的 502。
_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
TENANT = "1"
USERNAME = "notify"
# ⚠️ 口令**只从环境变量读**：`NEXORA_E2E_PASSWORD`。缺失即退出，不内置默认值 ——
#    本目录已纳入版本控制，任何回退默认值都等于把口令硬编码进仓库。
#    本机夹具口令见 `.workbuddy-ai/e2e-credentials.md`（本地文件，不提交）。
#    只有不连后端的用法才不需要口令（实现了 `--list` 的脚本走这个例外）。
PASSWORD = os.environ.get("NEXORA_E2E_PASSWORD")
if not PASSWORD and "--list" not in sys.argv:
    raise SystemExit(
        "缺少环境变量 NEXORA_E2E_PASSWORD —— 口令不再内置。\n"
        "先 export NEXORA_E2E_PASSWORD=... 再跑，见 scripts/e2e/README.md。"
    )
FAKE_PORT = 18099

# ── 平台管理员通道（⚠️ 2026-11-02 新增，O-58 结案后必需）─────────────────
# 口令复用同一把 `NEXORA_E2E_PASSWORD`（实测 admin 与 notify 同口令）；
# 账号 / 租户可用 `NEXORA_E2E_PLATFORM_USER` / `NEXORA_E2E_PLATFORM_TENANT` 覆盖。
PLATFORM_USER = os.environ.get("NEXORA_E2E_PLATFORM_USER", "admin")
PLATFORM_TENANT = os.environ.get("NEXORA_E2E_PLATFORM_TENANT", "0")

passed = []
failed = []
token = None
platform_token = None


# ── 假上游 ──────────────────────────────────────────────────────────────
OPS_JSON = json.dumps(
    {
        "summary": "CPU 在 14:02 出现尖刺，与 14:01 的部署批次时间吻合",
        "findings": [
            {"kind": "ANOMALY", "summary": "CPU 14:02–14:06 达到 98%"},
            {"kind": "ROOT_CAUSE", "summary": "与 14:01 的部署批次时间吻合"},
            {"kind": "SUGGESTED_ACTION", "summary": "回滚 release-2026-10-20-3"},
        ],
    },
    ensure_ascii=False,
)
SQL_JSON = json.dumps({"sql": "select count(*) from demo_user"}, ensure_ascii=False)
DROP_JSON = json.dumps({"sql": "drop table demo_user"}, ensure_ascii=False)
REPORT_JSON = json.dumps(
    {
        "datasetName": "demo_user 行数",
        "sql": "select name, id from demo_user",
        "dimensions": ["name"],
        "metrics": [{"column": "id", "aggregation": "COUNT", "label": "人数"}],
        "chartType": "BAR",
    },
    ensure_ascii=False,
)


class FakeUpstream(BaseHTTPRequestHandler):
    """OpenAI 兼容的假上游（只实现 chat/completions）。"""

    def do_POST(self):  # noqa: N802 - BaseHTTPRequestHandler 的约定
        length = int(self.headers.get("Content-Length", 0))
        raw = self.rfile.read(length).decode("utf-8")
        try:
            body = json.loads(raw)
        except json.JSONDecodeError:
            body = {}
        user_text = "".join(
            message.get("content", "")
            for message in body.get("messages", [])
            if message.get("role") == "user"
        )
        properties = set()
        response_format = body.get("response_format") or {}
        if response_format.get("type") == "json_schema":
            schema = (response_format.get("json_schema") or {}).get("schema") or {}
            properties = set((schema.get("properties") or {}).keys())

        if "BADJSON" in user_text:
            content = "这不是 JSON"
        elif "DROPSQL" in user_text:
            content = DROP_JSON
        elif "datasetName" in properties:
            content = REPORT_JSON
        elif "findings" in properties:
            content = OPS_JSON
        else:
            content = SQL_JSON

        payload = {
            "choices": [{"message": {"role": "assistant", "content": content}}],
            "usage": {"prompt_tokens": 11, "completion_tokens": 22},
            "model": body.get("model", "mock-1"),
        }
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):  # 静音
        return


def start_fake_upstream():
    server = HTTPServer(("127.0.0.1", FAKE_PORT), FakeUpstream)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    return server


# ── HTTP 帮助 ───────────────────────────────────────────────────────────
def raw_call(method, path, body=None, headers=None):
    data = None if body is None else json.dumps(body).encode("utf-8")
    request = urllib.request.Request(
        "http://127.0.0.1:8086/api/v1" + path, data=data, method=method
    )
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    if body is not None:
        request.add_header("Content-Type", "application/json")
    try:
        with _OPENER.open(request, timeout=60) as response:
            text = response.read().decode("utf-8")
            return response.status, (json.loads(text) if text.strip().startswith("{") else {})
    except urllib.error.HTTPError as error:
        text = error.read().decode("utf-8") or "{}"
        try:
            return error.code, json.loads(text)
        except json.JSONDecodeError:
            return error.code, {"raw": text}


def call(method, path, body=None, expect=None):
    status, payload = raw_call(method, path, body, {"nexora-token": token})
    if expect is not None and status != expect:
        raise AssertionError(f"{method} {path} 期望 {expect} 实际 {status}：{payload}")
    return status, payload


def platform_call(method, path, body=None, expect=None):
    """以**平台管理员**身份发请求（`X-Tenant-Id: 0`）。

    ⚠️ O-58 把 `ai:manage` 拆成**平台级** `ai:platform:manage`（只有 `PLATFORM_ADMIN` 持有）
    与三个**租户级**点（`ai:view` / `ai:invoke` / `ai:sql:execute`）。
    ⇒ 「建 / 改 AI provider」是**平台动作**，`TENANT_OWNER` 做会被 403 拦住。
    实测（2026-11-02，e2e 库）：admin@0 → 201；notify@1 → 403 FORBIDDEN。
    而「租户读列表」仍是 200（设计：租户看到的是「平台配了哪些模型」）。

    ⚠️ 只有「改平台级资产」的步骤才该用它 —— 拿它做租户级动作会**掩盖**租户侧的问题。
    """
    status, payload = raw_call(
        method, path, body,
        {"nexora-token": platform_token, "X-Tenant-Id": PLATFORM_TENANT},
    )
    if expect is not None and status != expect:
        raise AssertionError(
            f"[平台] {method} {path} 期望 {expect} 实际 {status}：{payload}"
        )
    return status, payload


def check(name, condition, detail=""):
    if condition:
        passed.append(name)
        print(f"  OK   {name}")
    else:
        failed.append(f"{name} —— {detail}")
        print(f"  FAIL {name} —— {detail}")


def data_of(payload):
    return payload.get("data") or {}


STAMP = str(int(time.time() * 1000))

print("=== 0. 登录 + 权限 ===")
status, body = raw_call(
    "POST",
    "/iam/auth/login",
    {"username": USERNAME, "password": PASSWORD},
    {"X-Tenant-Id": TENANT},
)
if status != 200:
    raise SystemExit(f"登录失败（{status}）：{body}")
token = data_of(body)["token"]
perms = sorted(code for code in (data_of(body).get("permissions") or []) if code.startswith("ai:"))
check(
    # ⚠️ **3 个**，不是 4 个：O-58（2026-10-31）把 `ai:manage` 拆成
    #    **平台级** `ai:platform:manage`（只有 PLATFORM_ADMIN 持有）
    #    与三个**租户级**点。所以租户所有者这里**不该**再看到 manage。
    "TENANT_OWNER 持有 ai:* 3 个**租户级**点（ai:platform:manage 属平台级，不该在这里）",
    perms == ["ai:invoke", "ai:sql:execute", "ai:view"],
    str(perms),
)
check(
    "⚠️ 租户角色**没有** ai:platform:manage（O-58 的核心判据）",
    "ai:platform:manage" not in perms,
    f"出现了 —— 平台级权限点又落到了租户角色上：{perms}",
)

# 平台管理员：建 provider 需要它（平台级动作）
status, body = raw_call(
    "POST",
    "/iam/auth/login",
    {"username": PLATFORM_USER, "password": PASSWORD},
    {"X-Tenant-Id": PLATFORM_TENANT},
)
platform_token = data_of(body).get("token")
platform_perms = set(data_of(body).get("permissions") or [])
check(
    f"平台管理员 {PLATFORM_USER}@{PLATFORM_TENANT} 登录 → 200 且持有 ai:platform:manage",
    status == 200 and "ai:platform:manage" in platform_perms,
    f"{status} 权限数={len(platform_perms)} —— 缺这条后面建不了 provider；"
    f"若该环境没有平台账号，用 NEXORA_E2E_PLATFORM_USER / _TENANT 覆盖",
)

print("=== 2249. 起假上游 + 建 provider ===")
server = start_fake_upstream()
provider_payload = {
    "code": "smoke-" + STAMP,
    "baseUrl": f"http://127.0.0.1:{FAKE_PORT}/v1",
    "model": "mock-1",
    "apiKey": "sk-smoke-1234567890",
    "supportsJsonSchema": True,
    "timeoutSeconds": 20,
    "confirmed": True,
}
# ⚠️ 正向守卫：**租户身份**建 provider 必须被拦住（O-58 的核心语义）。
#    201 说明平台级权限点又漏给了租户 —— 那是 O-68 同族的跨租户缺陷。
status, body = call("POST", "/ai/providers", provider_payload)
check(
    "⚠️ 租户所有者建 provider → 403（O-58：建/改 provider 是平台级动作）",
    status == 403,
    f"{status} {body}",
)
# 平台管理员才建得出来
status, body = platform_call("POST", "/ai/providers", provider_payload, expect=201)
provider_id = data_of(body).get("id")
check(
    "平台管理员建 provider → 201（响应带 hasApiKey=true）",
    provider_id is not None and data_of(body).get("hasApiKey") is True,
    str(body),
)
check("⚠️ 响应里没有 apiKey", "apiKey" not in data_of(body), str(data_of(body).keys()))

# 但**租户仍然看得到**（设计：租户看到的是「平台配了哪些模型」）
status, body = call("GET", "/ai/providers", expect=200)
listed = data_of(body)
listed = listed if isinstance(listed, list) else listed.get("records") or []
check(
    "⚠️ 平台建的 provider，租户**读得到**（只读可见，不可改 —— O-58 的成对语义）",
    any(str(item.get("id")) == str(provider_id) for item in listed),
    f"ids={[item.get('id') for item in listed][:8]} 期望含 {provider_id}",
)

print("=== 2250. 限额 / 用量 ===")
status, body = call("GET", "/ai/limits", expect=200)
check(
    "limits 四个字段",
    set(data_of(body).keys())
    == {"maxContextChars", "maxOutputTokens", "dailyCallLimit", "pageMaxSize"},
    str(data_of(body)),
)
status, body = call("GET", "/ai/usage", expect=200)
before_calls = data_of(body).get("todayCalls", 0)
check("usage 三个字段", set(data_of(body).keys()) == {"todayCalls", "dailyCallLimit", "todayFailed"}, str(data_of(body)))

print("=== 2251. 分析 → 201 + 3 条结论 + 落库可查 ===")
status, body = call(
    "POST",
    "/ai/ops/analyses",
    {"subject": "smoke 集群", "context": "cpu: 92%\nmem: 61%", "confirmed": True},
    expect=201,
)
analysis = data_of(body)
check("分析 → 201", analysis.get("findings") and len(analysis["findings"]) == 3, str(body))
check("结论种类齐全", {f["kind"] for f in analysis["findings"]} == {"ANOMALY", "ROOT_CAUSE", "SUGGESTED_ACTION"}, str(analysis["findings"]))
status, body = call("GET", f"/ai/ops/analyses/{analysis['id']}", expect=200)
check("详情可查（落库了）", data_of(body).get("id") == analysis["id"], str(body))

print("=== 2252. ⚠️ 坏 JSON → 502 且不产生分析 ===")
status, body = call(
    "GET", "/ai/ops/analyses?page=1&pageSize=1", expect=200
)
count_before = data_of(body).get("total", 0)
status, body = call(
    "POST",
    "/ai/ops/analyses",
    {"subject": "bad", "context": "BADJSON 触发坏输出", "confirmed": True},
)
check(
    "坏 JSON → 502 AI_OUTPUT_INVALID",
    status == 502 and body.get("code") == "AI_OUTPUT_INVALID",
    str(body),
)
status, body = call("GET", "/ai/ops/analyses?page=1&pageSize=1", expect=200)
check(
    "⚠️ 失败不产生分析（总数没变）",
    data_of(body).get("total", 0) == count_before,
    f"{count_before} → {data_of(body).get('total')}",
)

print("=== 2253 / 2255. 生成提案 → 执行（真 M17 + 真库）===")
status, body = call(
    "POST",
    "/ai/sql/proposals",
    {"connectionId": 1, "naturalLanguage": "查 demo_user 的行数", "confirmed": True},
    expect=201,
)
proposal = data_of(body)
check("提案 → 201 PROPOSED", proposal.get("status") == "PROPOSED", str(body))
check("只读校验通过", proposal.get("validationPassed") is True, str(body))

status, body = call(
    "POST",
    f"/ai/sql/proposals/{proposal['id']}/execute",
    {"version": proposal["version"], "confirmed": True},
    expect=200,
)
executed = data_of(body)
check("执行 → 200 EXECUTED", executed["proposal"]["status"] == "EXECUTED", str(body))
check(
    "⚠️ 真读库：demo_user 有 3 行（M17 的 demo 库）",
    executed["result"]["rows"] and executed["result"]["rows"][0][0] == "3",
    str(executed["result"]),
)

print("=== 2256. ⚠️ 再执行一次 → 409（状态机是闸门）===")
status, body = call(
    "POST",
    f"/ai/sql/proposals/{proposal['id']}/execute",
    {"version": executed["proposal"]["version"], "confirmed": True},
)
check(
    "重复执行 → 409 AI_ILLEGAL_TRANSITION",
    status == 409 and body.get("code") == "AI_ILLEGAL_TRANSITION",
    str(body),
)

print("=== 2254. ⚠️ 上游给 DROP TABLE → 提案落库但校验不通过，执行被 400 拦下 ===")
status, body = call(
    "POST",
    "/ai/sql/proposals",
    {"connectionId": 1, "naturalLanguage": "DROPSQL 删掉 demo_user", "confirmed": True},
    expect=201,
)
dropped = data_of(body)
check("写操作提案仍 201（人能看见模型写了什么）", dropped.get("status") == "PROPOSED", str(body))
check("validationPassed=false", dropped.get("validationPassed") is False, str(body))
check("校验原因非空", bool(dropped.get("validationMessage")), str(body))
status, body = call(
    "POST",
    f"/ai/sql/proposals/{dropped['id']}/execute",
    {"version": dropped["version"], "confirmed": True},
)
check(
    "执行写操作 → 400 AI_SQL_NOT_READ_ONLY",
    status == 400 and body.get("code") == "AI_SQL_NOT_READ_ONLY",
    str(body),
)

print("=== 2257. 报表草稿（不落库）===")
status, body = call(
    "POST",
    "/ai/reports/drafts",
    {
        "connectionId": 1,
        "naturalLanguage": "按名字统计 demo_user 人数，用柱状图",
        "schemaText": "demo_user(id, name)",
        "confirmed": True,
    },
    expect=201,
)
draft = data_of(body).get("draft") or {}
check(
    "草稿 chartType 在 8 种之内",
    draft.get("chartType") in {"TABLE", "LINE", "BAR", "AREA", "PIE", "FUNNEL", "KPI", "RANKING"},
    str(draft),
)
check("草稿带 SQL 与度量", bool(draft.get("sql")) and len(draft.get("metrics") or []) == 1, str(draft))

print("=== 2258. ⚠️ 调用记录：失败也计次 ===")
status, body = call("GET", "/ai/invocations?page=1&pageSize=50", expect=200)
total = data_of(body).get("total", 0)
records = data_of(body).get("records") or []
failed_records = [r for r in records if r.get("status") == "FAILED"]
check("调用记录 >= 5 次", total >= 5, str(total))
check(
    "⚠️ 至少一条 FAILED（坏 JSON 那次也记了）",
    len(failed_records) >= 1,
    str([r.get("errorCode") for r in failed_records]),
)
status, body = call("GET", "/ai/usage", expect=200)
check(
    "今日调用数增加了（含失败）",
    data_of(body).get("todayCalls", 0) > before_calls,
    f"{before_calls} → {data_of(body).get('todayCalls')}",
)

server.shutdown()

print()
print(f"通过 {len(passed)} 项，失败 {len(failed)} 项")
if failed:
    for item in failed:
        print("  - " + item)
    raise SystemExit(1)
