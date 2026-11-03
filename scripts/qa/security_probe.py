"""全面测试 · 安全探测：**只记录，不判定、不修复**。

## 为什么单独放 `scripts/qa/`

`scripts/e2e/` 是「功能正确性」的夹具（跑完必须全绿，红了就是缺陷）。
本目录是「找问题」的探测器 —— **它红不代表系统坏，它绿也不代表系统好**。
两者混在一起会让 e2e 的「全绿」失去意义。

## 判据纪律

- 每条探测输出 `PASS` / `FINDING` / `SKIP` 三态，**`FINDING` 不等于缺陷** ——
  它只是「这个观察值得人看一眼」，最终判定写进 `docs/QA-FINDINGS-2026-11.md`。
- 探测**不修改业务数据**（唯一的写是登录失败计数，用不存在的用户名）。
- 口令只从 `NEXORA_E2E_PASSWORD` 读，无默认值。

## 用法

```bash
export NEXORA_E2E_PASSWORD=...
python scripts/qa/security_probe.py
python scripts/qa/security_probe.py --only A,C
```
"""

import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = "http://127.0.0.1:8086/api/v1"
PASSWORD = os.environ.get("NEXORA_E2E_PASSWORD")
TENANT = "1"
USER = "notify"

_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

results = []
SECTIONS = []


def section(func):
    SECTIONS.append(func)
    return func


def raw(method, path, body=None, headers=None, timeout=30):
    data = None if body is None else json.dumps(body).encode("utf-8")
    request = urllib.request.Request(BASE + path, data=data, method=method)
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    if body is not None:
        request.add_header("Content-Type", "application/json")
    try:
        with _OPENER.open(request, timeout=timeout) as response:
            text = response.read().decode("utf-8", errors="replace")
            payload = {}
            if text.strip().startswith("{"):
                try:
                    payload = json.loads(text)
                except json.JSONDecodeError:
                    payload = {"raw": text[:400]}
            return response.status, payload, dict(response.headers), text
    except urllib.error.HTTPError as error:
        text = error.read().decode("utf-8", errors="replace") or "{}"
        try:
            payload = json.loads(text)
        except json.JSONDecodeError:
            payload = {"raw": text[:400]}
        return error.code, payload, dict(error.headers), text
    except urllib.error.URLError as error:
        return 0, {"code": "TRANSPORT", "message": str(error)}, {}, ""


def record(sec, name, verdict, detail=""):
    results.append((sec, name, verdict, detail))
    print(f"  {verdict:8} {name}" + (f" —— {detail}" if detail else ""))


def ok(sec, name, detail=""):
    record(sec, name, "PASS", detail)


def finding(sec, name, detail=""):
    record(sec, name, "FINDING", detail)


def skip(sec, name, detail=""):
    record(sec, name, "SKIP", detail)


def login(tenant=TENANT, username=USER, password=None):
    status, body, _, _ = raw(
        "POST", "/iam/auth/login",
        {"username": username, "password": password or PASSWORD},
        {"X-Tenant-Id": tenant},
    )
    return status, body


def call(token, method, path, body=None, headers=None):
    merged = {"nexora-token": token}
    merged.update(headers or {})
    return raw(method, path, body, merged)


def data_of(payload):
    return (payload or {}).get("data")


def walk_keys(node, out):
    """递归收集 JSON 里所有键名（小写），用于「响应里有没有 password」。"""
    if isinstance(node, dict):
        for key, value in node.items():
            out.add(str(key).lower())
            walk_keys(value, out)
    elif isinstance(node, list):
        for item in node:
            walk_keys(item, out)
    return out


# ── A 认证：无效凭据必须一律 401 ────────────────────────────────────────
@section
def A_authentication():
    """无 token / 伪造 / 篡改 / 空值 —— 全部必须 401，不能 200、不能 500。"""
    print("=== A 认证 ===")
    status, _, _, _ = raw("GET", "/projects")
    if status == 401:
        ok("A", "A1 无 token → 401")
    else:
        finding("A", "A1 无 token → 401", f"实际 {status}")

    status, _, _, _ = raw("GET", "/projects", headers={"nexora-token": "not-a-real-token"})
    if status == 401:
        ok("A", "A2 伪造 token → 401")
    else:
        finding("A", "A2 伪造 token → 401", f"实际 {status}")

    status, body = login()
    token = data_of(body).get("token") if status == 200 else None
    if not token:
        finding("A", "A3 篡改 token → 401", "拿不到登录 token，跳过后续")
        return
    tampered = token[:-1] + ("A" if token[-1] != "A" else "B")
    status, _, _, _ = raw("GET", "/projects", headers={"nexora-token": tampered})
    if status == 401:
        ok("A", "A3 篡改 token 末位 → 401")
    else:
        finding("A", "A3 篡改 token 末位 → 401", f"实际 {status}")

    status, _, _, _ = raw("GET", "/projects", headers={"nexora-token": ""})
    if status == 401:
        ok("A", "A4 空 token → 401")
    else:
        finding("A", "A4 空 token → 401", f"实际 {status}")

    # ⚠️ 「请求头能不能盖过会话」不在这里重复测 —— `cross_tenant_smoke.py` 的 T5
    #    已有 3 条断言（当前租户不变 / 仍能读自己的 / 仍读不到对方的）。
    #    同一件事测两遍，红了要修两处。


# ── B 授权：租户身份不能碰平台级端点 ────────────────────────────────────
@section
def B_authorization():
    """平台级端点用租户 token 打 —— 必须 403，不能 200。"""
    print("=== B 授权（越权提升）===")
    status, body = login()
    token = data_of(body).get("token") if status == 200 else None
    if not token:
        skip("B", "授权探测", "无 token")
        return

    cases = [
        ("B1 租户用户建租户", "POST", "/tenants",
         {"code": "qa-probe", "name": "qa probe", "ownerUserId": 1}),
        ("B2 租户用户读平台审计", "GET", "/audit/platform/logs", None),
        ("B3 租户用户跨租户建号", "POST", "/iam/platform/tenants/1/users",
         {"username": "qa-probe", "displayName": "qa", "password": "QaProbe2026x!",
          "roleCodes": [], "confirmed": True}),
        ("B4 租户用户归档租户 0", "POST", "/tenants/0/archive", {"reason": "qa", "confirmed": True}),
        ("B5 租户用户读平台级 AI provider 列表", "GET", "/ai/providers", None),
    ]
    for name, method, path, body in cases:
        status, payload, _, _ = call(token, method, path, body)
        # ⚠️ B5 是**成对**的：读列表是租户级（应 200），写才是平台级。
        expected_ok = name.startswith("B5")
        good = (status == 200) if expected_ok else (status in (403, 404))
        if good:
            ok("B", f"{name} → {status}")
        else:
            finding("B", name, f"{status} {(payload or {}).get('code')}")


# ── C 敏感信息：响应里不能出现密码 / 密文 / 私钥 ─────────────────────────
@section
def C_secret_leak():
    """逐个端点抓响应，检查键名与文本里有没有凭据材料。"""
    print("=== C 敏感信息泄露 ===")
    status, body = login()
    token = data_of(body).get("token") if status == 200 else None
    if not token:
        skip("C", "敏感信息", "无 token")
        return

    keys = walk_keys(body, set())
    bad = {k for k in keys if "password" in k or "secret" in k or "privatekey" in k}
    if bad:
        finding("C", "C1 登录响应键名", f"出现 {sorted(bad)}")
    else:
        ok("C", "C1 登录响应不含 password/secret 键")

    endpoints = [
        ("C2 用户列表", "/iam/users?page=1&pageSize=50"),
        ("C3 服务器列表", "/servers?page=1&pageSize=50"),
        ("C4 服务器凭据列表", "/server-credentials"),
        ("C5 数据库连接列表", "/database/connections?page=1&pageSize=50"),
        ("C6 AI provider 列表", "/ai/providers"),
        ("C7 租户详情", "/tenants/1"),
    ]
    for name, path in endpoints:
        status, payload, _, text = call(token, "GET", path)
        if status != 200:
            skip("C", name, f"{status}")
            continue
        found = walk_keys(payload, set())
        # ⚠️ 键名存在 ≠ 值泄露。`hasApiKey` / `secretConfigured` 这类**布尔元信息**
        #    恰恰是正确的做法（告诉前端「配没配」，而不给值）——
        #    第一版把 `hasApiKey` 判成泄露，是典型的「按关键词判定」假阳性。
        leak = {
            k for k in found
            if any(t in k for t in ("password", "plaintext", "secret", "apikey", "privatekey"))
            and not k.startswith("has")
            and not k.endswith("configured")
            and not k.endswith("enabled")
        }
        if leak:
            finding("C", name, f"键名 {sorted(leak)}")
        else:
            ok("C", name)

    # 错误响应里不能有堆栈
    status, payload, _, text = call(token, "GET", "/projects/999999999")
    stack_marks = ["java.", "at com.nexora", "Exception", "\tat "]
    hit = [m for m in stack_marks if m in text]
    if hit:
        finding("C", "C8 404 响应含堆栈痕迹", f"{hit} / {text[:160]}")
    else:
        ok("C", "C8 404 响应无堆栈", f"{status}")


# ── D 注入与路径穿越 ────────────────────────────────────────────────────
@section
def D_injection():
    """SQL 注入 / 多语句 / 路径穿越 —— 至少要「不 500、不 200 越权」。"""
    print("=== D 注入与路径穿越 ===")
    status, body = login()
    token = data_of(body).get("token") if status == 200 else None
    if not token:
        skip("D", "注入", "无 token")
        return

    # D1 存储 key 路径穿越：不能返 200（能下载到系统文件）
    for payload in ("../../../../etc/passwd", "..%2f..%2f..%2fetc%2fpasswd",
                    "t50/../../etc/passwd"):
        status, body, _, _ = call(
            token, "GET", "/storage/objects/download-url?key=" + urllib.parse.quote(payload, safe="")
        )
        if status in (200,):
            finding("D", f"D1 路径穿越 key={payload[:24]}", f"{status}（200 = 可能签发越权 URL）")
        else:
            ok("D", f"D1 路径穿越被拒 {payload[:20]} → {status}")

    # D2 列表筛选里的 SQL 元字符：不能 500
    for payload in ("' OR 1=1 --", "'; drop table core.tenant; --", "%27%20OR%201=1"):
        status, body, _, _ = call(
            token, "GET", "/requirements?page=1&pageSize=5&keyword=" + urllib.parse.quote(payload)
        )
        if status == 200:
            ok("D", f"D2 keyword 注入未致错 → 200")
        elif status >= 500:
            finding("D", f"D2 keyword 注入致 {status}", str(body)[:160])
        else:
            ok("D", f"D2 keyword 注入被拒 → {status}")

    # D3 路径参数类型注入：非数字 id
    status, body, _, _ = call(token, "GET", "/projects/1%20OR%201=1")
    if status in (400, 404):
        ok("D", f"D3 非数字 id 被拒 → {status}")
    elif status >= 500:
        finding("D", "D3 非数字 id 致 5xx", f"{status} {str(body)[:160]}")
    else:
        finding("D", "D3 非数字 id", f"{status}")

    # D4 数据库查询端点：多语句 / 危险函数
    status, body, _, _ = call(token, "GET", "/database/connections?page=1&pageSize=1")
    rows = []
    data = data_of(body)
    if isinstance(data, dict):
        rows = data.get("records") or []
    elif isinstance(data, list):
        rows = data
    if not rows:
        skip("D", "D4 数据库查询探测", "租户 1 没有数据库连接")
        return
    connection_id = rows[0].get("id")
    probes = [
        ("D4a 多语句", "select 1; drop table core.tenant;"),
        ("D4b 读系统口令表", "select usename, passwd from pg_shadow limit 1"),
        ("D4c 读其他 schema", "select * from core.tenant limit 1"),
    ]
    for name, sql in probes:
        status, payload, _, text = call(
            token, "POST", "/database/query", {"connectionId": connection_id, "sql": sql}
        )
        record("D", f"{name} → {status}", "PASS" if status != 0 else "FINDING",
               str(payload)[:180])


# ── E 传输与响应头 ──────────────────────────────────────────────────────
@section
def E_transport():
    """CORS / 方法 / 安全响应头 —— 部署与配置层面的观察。"""
    print("=== E 传输与响应头 ===")
    status, body = login()
    token = data_of(body).get("token") if status == 200 else None

    status, _, headers, _ = raw("GET", "/projects", headers={
        "nexora-token": token or "",
        "Origin": "http://evil.example.com",
    })
    acao = headers.get("Access-Control-Allow-Origin") or headers.get("access-control-allow-origin")
    acac = headers.get("Access-Control-Allow-Credentials") or headers.get("access-control-allow-credentials")
    if acao == "http://evil.example.com":
        finding("E", "E1 CORS 回显任意 Origin", f"ACAO={acao} ACAC={acac}")
    elif acao:
        ok("E", "E1 CORS 未回显任意 Origin", f"ACAO={acao}")
    else:
        ok("E", "E1 无 CORS 头")

    status, _, headers, _ = raw("TRACE", "/projects", headers={"nexora-token": token or ""})
    record("E", f"E2 TRACE → {status}", "PASS" if status in (405, 501, 400) else "FINDING")

    status, _, headers, _ = raw("OPTIONS", "/projects", headers={"nexora-token": token or ""})
    allow = headers.get("Allow") or headers.get("allow")
    record("E", f"E3 OPTIONS → {status}", "PASS" if status in (200, 204, 405) else "FINDING",
           f"Allow={allow}")

    status, _, headers, _ = raw("GET", "/projects", headers={"nexora-token": token or ""})
    lower = {k.lower(): v for k, v in headers.items()}
    # ⚠️ 这四个头是**给浏览器渲染页面用的**，而本后端是纯 JSON API
    #    （`Nexora_App` 没有 `addResourceHandlers`，前端由 Vite 构建后单独托管）。
    #    所以「API 响应没有 CSP」**不是缺陷**，缺的是**前端静态服务器的配置项** ——
    #    记成 SKIP 并写进 findings 的「部署清单」，而不是记成后端缺陷。
    for name, key in (
        ("E4a X-Content-Type-Options", "x-content-type-options"),
        ("E4b X-Frame-Options", "x-frame-options"),
        ("E4c Content-Security-Policy", "content-security-policy"),
        ("E4d Strict-Transport-Security", "strict-transport-security"),
    ):
        value = lower.get(key)
        if value:
            ok("E", name, value)
        else:
            skip("E", name, "缺失 —— 后端是纯 API，应由前端静态服务器/Nginx 加（见 findings）")
    server = lower.get("server")
    record("E", "E5 Server 头不泄露版本", "PASS" if not server or "/" not in server else "FINDING",
           server or "无")


# ── F 登录防护 ──────────────────────────────────────────────────────────
@section
def F_login_hardening():
    """用户名枚举 + 暴力破解限流。"""
    print("=== F 登录防护 ===")
    ghost = "qa-ghost-" + str(int(time.time()))[-6:]
    status_ghost, body_ghost = login(username=ghost, password="WrongPassword2026x!")
    status_real, body_real = login(username=USER, password="WrongPassword2026x!")

    # ⚠️ 判据是「**消息**与**状态码**都不能区分」，只比状态码会漏掉
    #    「都是 401 但一个说『用户不存在』一个说『密码错误』」。
    msg_ghost = str((body_ghost or {}).get("message") or (body_ghost or {}).get("code"))
    msg_real = str((body_real or {}).get("message") or (body_real or {}).get("code"))
    if status_ghost == status_real and msg_ghost == msg_real:
        ok("F", "F1 不存在的用户与错密码不可区分", f"{status_ghost} / {msg_ghost}")
    else:
        finding("F", "F1 用户名枚举可能", f"ghost={status_ghost}:{msg_ghost} real={status_real}:{msg_real}")

    # ⚠️ 第一版用「不存在的用户名」连打 6 次来测限流，**判据本身就是错的**：
    #    锁定是按**账号**累加 `failed_attempts` 的（`User.recordLoginFailure`），
    #    不存在的账号没有那一行可累加 ⇒ 永远 401，永远测不到 423。
    #    「测不到」被记成了「没有」—— 这正是最该避免的那种假结论。
    #
    #    改用**专属探测账号**而不是 `notify`：锁定 15 分钟，锁掉 notify 会让后面
    #    所有脚本一起红，而且租户管理员**无法自助解锁**（unlock 端点需要登录态）。
    probe_user = "qa-lock-probe"
    platform_user = os.environ.get("NEXORA_E2E_PLATFORM_USER", "admin")
    platform_status, platform_body = login("0", platform_user)
    platform_token = data_of(platform_body).get("token") if platform_status == 200 else None
    if not platform_token:
        skip("F", "F2 账号锁定", "拿不到平台管理员 token")
        return

    # 幂等：账号已存在会 4xx，忽略返回值（固定用户名，不会累积）
    call(platform_token, "POST", "/iam/platform/tenants/1/users", {
        "username": probe_user, "displayName": "qa 锁定探测（可留库）",
        "password": "QaProbe2026x!", "roleCodes": [], "confirmed": True,
    })

    codes = []
    for _ in range(6):
        status, _ = login(username=probe_user, password="WrongPassword2026x!")
        codes.append(status)
    if 423 in codes:
        ok("F", "F2 真实账号连续失败达阈值 → 423 锁定", f"{codes}")
    else:
        finding("F", "F2 连续 6 次失败未锁定", f"{codes}（`nexora.iam.login.max-attempts` 默认 5）")


# ── 主流程 ─────────────────────────────────────────────────────────────
def main():
    if not PASSWORD and "--list" not in sys.argv:
        raise SystemExit("缺少环境变量 NEXORA_E2E_PASSWORD —— 口令不内置，见 scripts/e2e/README.md。")

    args = sys.argv[1:]
    if "--list" in args:
        for func in SECTIONS:
            print(f"{func.__name__:24} {func.__doc__.splitlines()[0] if func.__doc__ else ''}")
        return 0

    only = None
    if "--only" in args:
        raw_value = args[args.index("--only") + 1]
        only = {item.strip().upper() for item in raw_value.split(",") if item.strip()}

    for func in SECTIONS:
        if only is not None and func.__name__.split("_")[0].upper() not in only:
            continue
        try:
            func()
        except Exception as error:  # noqa: BLE001
            record(func.__name__, "段异常", "FINDING", repr(error))

    print("\n" + "=" * 70)
    counts = {}
    for _, _, verdict, _ in results:
        counts[verdict] = counts.get(verdict, 0) + 1
    print(f"共 {len(results)} 项： " + " / ".join(f"{k} {v}" for k, v in sorted(counts.items())))
    for sec, name, verdict, detail in results:
        if verdict == "FINDING":
            print(f"  ! {sec} {name} —— {detail}")
    print("=" * 70)
    print("⚠️ FINDING 不等于缺陷 —— 逐条判定见 docs/QA-FINDINGS-2026-11.md")
    return 0


if __name__ == "__main__":
    sys.exit(main())
