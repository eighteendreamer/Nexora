"""跨租户隔离冒烟：**别的租户的 id 必须一律 404**，而不是 200 / 403 / 500。

## 为什么单开一条脚本

前四条脚本（单模块冒烟 / 全链路 / 权限守卫 / 并发冒烟）**全部只用一个租户**（`tenant 1`）。
也就是说，这个 SaaS 最重要的那条不变量 ——
「A 租户看不到 B 租户的数据」—— 从来没有被端到端验证过。

⚠️ 这条不变量坏掉时的表现是**最坏的一种**：不报错、不告警，只是悄悄把别人的数据返回给你。
`MEMORY.md` 4.8 记的口径是「跨租户『不存在』一律 404」——
**不是 403**（403 等于告诉对方「这个 id 存在」）。

## 它验证的七件事

| 段 | 断言 |
|---|---|
| T1 | 平台管理员能建租户（M01 的开通入口） |
| T2 | 能在新租户里建出第一个 `TENANT_OWNER` 账号（M03 的平台级建号） |
| T3 | 新账号能登录，且**会话里的租户就是新租户** |
| T4 | 新租户能建自己的数据（项目 / 需求） |
| T5 | A 的 token 读 B 的**项目 / 需求** → **404** |
| T6 | B 的 token 读 A 的**项目 / 需求 / 服务器** → **404** |
| T7 | 两边的**列表**互不包含对方的数据 |
| T8 | **伪造 `X-Tenant-Id` 头无效**（会话优先，头不参与） |
| T9 | A 读 B 的**租户级资源**（settings / features）→ 404 |

## 前置（一次性）

1. 后端已启动（`nexora_e2e`，8086）；
2. 平台管理员 `admin` 可登录（租户 0）。⚠️ 引导只在「系统里一个用户都没有」时创建它，
   而 e2e 库里早有用户 → 引导被跳过，密码未知。重置一次即可（**只对 e2e 库**）：

   ```sql
   UPDATE core.iam_user
      SET password_hash = (SELECT password_hash FROM core.iam_user WHERE username = 'notify'),
          status = 'ACTIVE'
    WHERE username = 'admin';
   ```

   之后 `admin` 的密码与 `notify` 相同（两个账号共用 `NEXORA_E2E_PASSWORD`，**无默认值**）。

## 用法

```bash
python scripts/e2e/cross_tenant_smoke.py
python scripts/e2e/cross_tenant_smoke.py --only T5,T6
```

⚠️ 每轮会**新建一个租户**（`xt-<时间戳>`）—— e2e 库是消耗品，跑完不清理。
"""

import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = "http://127.0.0.1:8086/api/v1"
STAMP = str(int(time.time() * 1000))[-9:]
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
TENANT_A = "1"
USER_A = "notify"
TENANT_PLATFORM = "0"
USER_PLATFORM = "admin"

_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

passed = []
failed = []
ctx = {}
SECTIONS = []


def section(func):
    SECTIONS.append(func)
    return func


def raw_call(method, path, body=None, headers=None):
    data = None if body is None else json.dumps(body).encode("utf-8")
    request = urllib.request.Request(BASE + path, data=data, method=method)
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    if body is not None:
        request.add_header("Content-Type", "application/json")
    try:
        with _OPENER.open(request, timeout=60) as response:
            text = response.read().decode("utf-8", errors="replace")
            return response.status, (json.loads(text) if text.strip().startswith("{") else {})
    except urllib.error.HTTPError as error:
        text = error.read().decode("utf-8", errors="replace") or "{}"
        try:
            return error.code, json.loads(text)
        except json.JSONDecodeError:
            return error.code, {"raw": text}
    except urllib.error.URLError as error:
        return 0, {"code": "TRANSPORT", "message": str(error)}


def call(token, method, path, body=None, expect=None, tenant=None):
    headers = {"nexora-token": token}
    if tenant is not None:
        headers["X-Tenant-Id"] = tenant
    status, payload = raw_call(method, path, body, headers)
    if expect is not None and status != expect:
        raise AssertionError(f"{method} {path} 期望 {expect} 实际 {status}：{payload}")
    return status, payload


def login(tenant, username, password=PASSWORD):
    status, body = raw_call(
        "POST", "/iam/auth/login",
        {"username": username, "password": password},
        {"X-Tenant-Id": tenant},
    )
    return status, body


def check(name, condition, detail=""):
    if condition:
        passed.append(name)
        print(f"  OK   {name}")
    else:
        failed.append(f"{name} —— {detail}")
        print(f"  FAIL {name} —— {detail}")
    return condition


def info(message):
    print(f"  info {message}")


def data_of(payload):
    return (payload or {}).get("data") or {}


def code_of(payload):
    return (payload or {}).get("code")


def expect_not_found(label, token, method, path, body=None):
    """⚠️ 跨租户的判据是 **404**（不是 403、更不是 200/500）。"""
    status, payload = call(token, method, path, body)
    check(
        f"{label} → 404（不是 200 / 403 / 500）",
        status == 404,
        f"{status} {code_of(payload)}",
    )


# ── T0 平台管理员登录（前置检查）────────────────────────────────────────
@section
def T0_platform_login():
    """平台管理员登录 —— 拿不到就给出可执行的修复指引，而不是静默跳过。"""
    print("=== T0 平台管理员登录（租户 0）===")
    status, body = login(TENANT_PLATFORM, USER_PLATFORM)
    if status != 200:
        check("平台管理员可登录", False,
              f"{status} {code_of(body)} —— 按脚本头部那段 SQL 重置一次 admin 的密码")
        return
    token = data_of(body).get("token")
    check("平台管理员可登录", bool(token), str(data_of(body))[:120])
    roles = data_of(body).get("roles") or []
    check("持有 PLATFORM_ADMIN 角色", "PLATFORM_ADMIN" in roles, str(roles))
    ctx["platformToken"] = token


# ── T1/T2/T3 开租户 → 建第一个账号 → 登录 ───────────────────────────────
@section
def T1_provision():
    """开通新租户并在其中建出第一个 TENANT_OWNER 账号。"""
    print("=== T1 开通新租户（M01）→ 建第一个账号（M03）→ 登录 ===")
    platform = ctx.get("platformToken")
    if not platform:
        check("开通新租户", False, "没有平台管理员 token，跳过")
        return

    code = "xt" + STAMP[-7:]
    status, body = call(
        platform, "POST", "/tenants",
        # ⚠️ 建租户要求 `ownerUserId` 必填，而「租户里的第一个账号」要等租户建完才能建
        #    （先有鸡还是先有蛋）。这里先把平台管理员记为 owner，随后再建 B 自己的所有者。
        {"code": code, "name": "跨租户企业 " + STAMP, "ownerUserId": 1},
    )
    tenant_b = data_of(body).get("id")
    check("建租户 B → 201", status == 201 and tenant_b is not None, f"{status} {body}")
    if tenant_b is None:
        return
    ctx["tenantB"] = tenant_b
    info(f"租户 B = {tenant_b}（code={code}）")

    owner = "xto" + STAMP[-6:]
    status, body = call(
        platform, "POST", f"/iam/platform/tenants/{tenant_b}/users",
        {
            "username": owner,
            "displayName": "跨租户所有者 " + STAMP,
            "password": PASSWORD,
            "roleCodes": ["TENANT_OWNER"],
            "confirmed": True,
        },
    )
    check("在 B 里建 TENANT_OWNER 账号 → 201", status == 201, f"{status} {body}")
    if status != 201:
        return

    status, body = login(str(tenant_b), owner)
    check("新账号能登录 → 200", status == 200, f"{status} {code_of(body)}")
    token_b = data_of(body).get("token")
    if not token_b:
        return
    ctx["tokenB"] = token_b

    # ⚠️ 会话里的租户必须**就是**新租户 —— 否则后面所有隔离断言都测错了对象
    status, body = call(token_b, "GET", "/tenants/current", expect=200)
    current = data_of(body).get("id")
    check(
        "⚠️ 会话租户 == 新租户（隔离测试的前提）",
        str(current) == str(tenant_b),
        f"current={current} expected={tenant_b}",
    )


# ── T4 两边各建自己的数据 ───────────────────────────────────────────────
@section
def T2_two_tenants_data():
    """A 与 B 各建一个项目 + 一个需求，作为隔离断言的靶子。"""
    print("=== T2 两个租户各建自己的数据 ===")
    status, body = login(TENANT_A, USER_A)
    token_a = data_of(body).get("token")
    check("A 登录 → 200", status == 200 and bool(token_a), f"{status} {code_of(body)}")
    ctx["tokenA"] = token_a

    token_b = ctx.get("tokenB")
    if not token_a or not token_b:
        check("两边都有 token", False, "缺 token，跳过")
        return

    for label, token in (("A", token_a), ("B", token_b)):
        # ⚠️ 项目必须挂在企业下（`organizationId` 必填）—— 每个租户各建一个，
        #    顺便验证「建企业」本身也是租户隔离的
        status, body = call(
            token, "POST", "/organizations",
            # ⚠️ 企业编码是 `^[a-z][a-z0-9-]{1,31}$`（小写开头，不许大写）
            {"code": "xtorg-" + label.lower() + "-" + STAMP[-5:],
             "name": f"跨租户企业 {label} " + STAMP},
        )
        check(f"{label} 建企业 → 201", status == 201, f"{status} {body}")
        organization_id = data_of(body).get("id")
        if organization_id is None:
            continue

        status, body = call(
            token, "POST", "/projects",
            {
                "organizationId": organization_id,
                "code": "XT" + label + STAMP[-5:],
                "name": f"跨租户项目 {label} " + STAMP,
            },
        )
        project_id = data_of(body).get("id")
        check(f"{label} 建项目 → 201", status == 201 and project_id is not None,
              f"{status} {body}")
        ctx[f"project{label}"] = project_id

        if project_id is None:
            continue
        status, body = call(
            token, "POST", "/requirements",
            {
                "projectId": project_id,
                "title": f"跨租户需求 {label} " + STAMP,
                "description": "隔离冒烟",
                "requirementType": "STORY",
                "priority": "MEDIUM",
            },
        )
        check(f"{label} 建需求 → 201", status == 201 and data_of(body).get("id") is not None,
              f"{status} {body}")
        ctx[f"requirement{label}"] = data_of(body).get("id")


# ── T5/T6 双向跨租户读 ──────────────────────────────────────────────────
@section
def T3_isolation_reads():
    """A 读 B 的、B 读 A 的 —— 都必须 404。"""
    print("=== T3 跨租户读（两个方向）===")
    token_a, token_b = ctx.get("tokenA"), ctx.get("tokenB")
    project_a, project_b = ctx.get("projectA"), ctx.get("projectB")
    requirement_a, requirement_b = ctx.get("requirementA"), ctx.get("requirementB")
    if not (token_a and token_b and project_a and project_b):
        check("跨租户读", False, "缺 token 或项目，跳过")
        return

    print("  -- A 读 B 的 --")
    expect_not_found("A 读 B 的项目", token_a, "GET", f"/projects/{project_b}")
    if requirement_b:
        expect_not_found("A 读 B 的需求", token_a, "GET", f"/requirements/{requirement_b}")
        expect_not_found(
            "A 改 B 的需求", token_a, "PATCH", f"/requirements/{requirement_b}",
            # ⚠️ 必须带 version：缺了会先被 Jakarta Validation 拦成 400，
            #    那样就**测不到**「跨租户」这一层（400 不等于隔离生效）。
            #    这里故意给 0 —— 跨租户应当先撞 404，而不是版本冲突。
            {"title": "越权改标题", "version": 0},
        )

    print("  -- B 读 A 的 --")
    expect_not_found("B 读 A 的项目", token_b, "GET", f"/projects/{project_a}")
    if requirement_a:
        expect_not_found("B 读 A 的需求", token_b, "GET", f"/requirements/{requirement_a}")
        expect_not_found(
            "B 改 A 的需求", token_b, "PATCH", f"/requirements/{requirement_a}",
            # ⚠️ 必须带 version：缺了会先被 Jakarta Validation 拦成 400，
            #    那样就**测不到**「跨租户」这一层（400 不等于隔离生效）。
            #    这里故意给 0 —— 跨租户应当先撞 404，而不是版本冲突。
            {"title": "越权改标题", "version": 0},
        )

    # 跨模块再抽两个：服务器（M10）与数据库连接（M17）
    status, body = call(token_a, "GET", "/servers", expect=200)
    servers = data_of(body)
    servers = servers if isinstance(servers, list) else servers.get("records") or []
    if servers:
        server_id = servers[0].get("id")
        expect_not_found("B 读 A 的服务器", token_b, "GET", f"/servers/{server_id}")


# ── T7 列表隔离 ────────────────────────────────────────────────────────
@section
def T4_list_isolation():
    """两边的列表互不包含对方的数据（列表最容易漏 where tenant_id）。"""
    print("=== T4 列表隔离 ===")
    token_a, token_b = ctx.get("tokenA"), ctx.get("tokenB")
    project_a, project_b = ctx.get("projectA"), ctx.get("projectB")
    if not (token_a and token_b):
        check("列表隔离", False, "缺 token，跳过")
        return

    for label, token, mine, theirs in (
        ("A", token_a, project_a, project_b),
        ("B", token_b, project_b, project_a),
    ):
        status, body = call(token, "GET", "/projects", expect=200)
        rows = data_of(body)
        rows = rows if isinstance(rows, list) else rows.get("records") or []
        ids = {str(row.get("id")) for row in rows}
        check(
            f"{label} 的项目列表包含自己的 {mine}",
            str(mine) in ids,
            f"ids={sorted(ids)[:10]}",
        )
        check(
            f"{label} 的项目列表**不含**对方的 {theirs}",
            str(theirs) not in ids,
            f"ids={sorted(ids)[:10]}",
        )


# ── T8 伪造租户头无效 ──────────────────────────────────────────────────
@section
def T5_header_spoof():
    """带 `X-Tenant-Id: B` 的 A 会话 —— 头必须被**忽略**（会话优先）。"""
    print("=== T5 伪造 X-Tenant-Id 无效 ===")
    token_a, tenant_b = ctx.get("tokenA"), ctx.get("tenantB")
    project_a = ctx.get("projectA")
    if not (token_a and tenant_b):
        check("伪造租户头", False, "缺 token 或租户 B，跳过")
        return

    # ⚠️ 会话存在时请求头**不参与**解析（`TenantContextInterceptor`）——
    #    否则「改个请求头就能看别人的数据」是本项目最严重的一类越权。
    status, body = call(token_a, "GET", "/tenants/current", tenant=str(tenant_b))
    current = data_of(body).get("id")
    check(
        "A + 头 B：当前租户仍是 A（头被忽略）",
        str(current) == TENANT_A,
        f"current={current}",
    )

    if project_a:
        status, body = call(token_a, "GET", f"/projects/{project_a}", tenant=str(tenant_b))
        check(
            "A + 头 B：仍能读自己的项目（不是 404）",
            status == 200,
            f"{status} {code_of(body)}",
        )

    project_b = ctx.get("projectB")
    if project_b:
        status, body = call(token_a, "GET", f"/projects/{project_b}", tenant=str(tenant_b))
        check(
            "A + 头 B：仍**读不到** B 的项目（404）",
            status == 404,
            f"{status} {code_of(body)}",
        )


# ── T9 租户级资源隔离 ──────────────────────────────────────────────────
@section
def T6_tenant_resources():
    """A 读 B 的租户设置 / 功能开关 —— 必须 404。"""
    print("=== T6 租户级资源隔离（M01）===")
    token_a, tenant_b = ctx.get("tokenA"), ctx.get("tenantB")
    if not (token_a and tenant_b):
        check("租户资源隔离", False, "缺 token 或租户 B，跳过")
        return

    expect_not_found("A 读 B 的设置解析", token_a, "GET", f"/tenants/{tenant_b}/settings/x.y/resolved")
    expect_not_found("A 读 B 的功能开关", token_a, "GET", f"/tenants/{tenant_b}/features")
    expect_not_found(
        "A 写 B 的设置", token_a, "PUT", f"/tenants/{tenant_b}/settings/x.y",
        {"value": "1", "valueType": "STRING"},
    )


# ── T10 审计隔离 ───────────────────────────────────────────────────────
@section
def T7_audit_isolation():
    """B 的审计列表里不能出现 A 的动作（审计表也必须按租户隔离）。"""
    print("=== T7 审计隔离 ===")
    token_b = ctx.get("tokenB")
    if not token_b:
        check("审计隔离", False, "缺 token B，跳过")
        return

    since = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(time.time() - 3600))
    until = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(time.time() + 60))
    status, body = call(
        token_b, "GET", f"/audit/logs?from={since}&to={until}&page=1&pageSize=100", expect=200
    )
    rows = data_of(body).get("records") or []
    actions = [str(row.get("action") or "") for row in rows]
    check("B 能读自己的审计", len(rows) > 0, str(len(rows)))
    check(
        "B 的审计里有自己建项目的动作",
        any(action.startswith("project.") for action in actions),
        str(actions[:8]),
    )
    # A 在这一小时里也建了项目 —— B 不该看到那些行
    tenants = {str(row.get("tenantId")) for row in rows if row.get("tenantId") is not None}
    check(
        "B 的审计里没有别的租户的行",
        tenants <= {str(ctx.get("tenantB"))},
        f"出现过的租户={sorted(tenants)}",
    )


# ── T4b 跨模块矩阵：每个模块抽一个资源，B 造、A 碰 ────────────────────
def _probe_404(name, token, method, path, body=None):
    status, payload = call(token, method, path, body)
    check(
        f"A 碰 B 的{name} → 404",
        status == 404,
        f"{status} {code_of(payload)}",
    )


@section
def T4b_matrix():
    """跨模块矩阵：**每个模块抽一个资源**，用 B 的 token 造，用 A 的 token 去碰。

    ⚠️ 这一段的由来：M01 的「路径 id 不按租户过滤」是**一类**缺陷，不是一处。
    只测 M01 会给人一种「隔离已经验证过」的错觉 —— 而其余 9 个模块的
    `GET /xxx/{id}` 是否也按租户过滤，此前一条断言都没有。
    """
    print("=== T4b 跨模块隔离矩阵（B 造 / A 碰）===")
    token_a, token_b = ctx.get("tokenA"), ctx.get("tokenB")
    if not (token_a and token_b):
        check("跨模块矩阵", False, "缺 token，跳过")
        return

    # ① M04 自定义字段
    status, body = call(
        token_b, "POST", "/system/custom-fields",
        {
            "entityType": "requirement", "code": "xtb_" + STAMP[-6:],
            "label": "B 的字段 " + STAMP, "fieldType": "string",
            "required": False, "enabled": True, "sortOrder": 1,
        },
    )
    field_id = data_of(body).get("id")
    if check("B 建自定义字段 → 201", status == 201 and field_id is not None, f"{status} {body}"):
        _probe_404("自定义字段", token_a, "PATCH", f"/system/custom-fields/{field_id}",
                   {"label": "越权改名"})

    # ② M10 服务器（先建凭据）
    status, body = call(
        token_b, "POST", "/server-credentials",
        {"name": "xtb-cred-" + STAMP, "type": "PASSWORD", "plaintext": "xt-not-real"},
    )
    credential_id = data_of(body).get("id")
    status, body = call(
        token_b, "POST", "/servers",
        {
            "name": "xtb-srv-" + STAMP, "host": "127.0.0.1", "port": 2222,
            "sshUser": "root", "credentialId": credential_id, "environment": "DEV",
        },
    )
    server_id = data_of(body).get("id")
    if check("B 建服务器 → 2xx", server_id is not None, f"{status} {body}"):
        _probe_404("服务器", token_a, "GET", f"/servers/{server_id}")

    # ③ M14 CI 仓库
    status, body = call(
        token_b, "POST", "/ci/repositories",
        {
            "name": "xtb-repo-" + STAMP, "providerKind": "GITHUB",
            "repoUrl": "https://example.com/xt/" + STAMP + ".git",
            "defaultBranch": "main", "confirmed": True,
        },
    )
    repo = data_of(body)
    if check("B 建 CI 仓库 → 201", status == 201 and repo.get("id") is not None,
             f"{status} {body}"):
        # ⚠️ 这个模块**没有** GET-by-id，用 PATCH 探针（跨租户**写**，比读更严重）
        _probe_404(
            "CI 仓库（改名）", token_a, "PATCH", f"/ci/repositories/{repo['id']}",
            {"name": "越权改名", "version": repo.get("version"), "confirmed": True},
        )

    # ④ M15 部署环境
    status, body = call(
        token_b, "POST", "/deployment/environments",
        {"name": "xtb-env-" + STAMP, "protectionLevel": "NORMAL", "confirmed": True},
    )
    env = data_of(body)
    if check("B 建部署环境 → 201", status == 201 and env.get("id") is not None,
             f"{status} {body}"):
        _probe_404(
            "部署环境（改名）", token_a, "PATCH", f"/deployment/environments/{env['id']}",
            {"name": "越权改名", "version": env.get("version"), "confirmed": True},
        )

    # ⑤ M17 数据库连接 —— 探针用「拿它查库」，比 GET 更接近真实攻击面
    status, body = call(
        token_b, "POST", "/database/connections",
        {
            "name": "xtb-db-" + STAMP, "kind": "POSTGRESQL", "host": "127.0.0.1",
            "port": 5432, "databaseName": "nexora_e2e", "username": "postgres",
            "password": "postgres", "confirmed": True,
        },
    )
    connection_id = data_of(body).get("id")
    if check("B 建数据库连接 → 201", status == 201 and connection_id is not None,
             f"{status} {body}"):
        _probe_404(
            "数据库连接（拿它查库）", token_a, "POST", "/database/query",
            {"connectionId": connection_id, "sql": "select 1"},
        )

    # ⑥ M22 AI provider
    status, body = call(
        token_b, "POST", "/ai/providers",
        {
            "code": "xtb-" + STAMP, "baseUrl": "http://127.0.0.1:18099/v1",
            "model": "mock-1", "apiKey": "sk-xt-not-real-123456",
            "supportsJsonSchema": True, "timeoutSeconds": 20, "confirmed": True,
        },
    )
    provider_id = data_of(body).get("id")
    if check("B 建 AI provider → 201", status == 201 and provider_id is not None,
             f"{status} {body}"):
        # ⚠️⚠️ 这里**不是** 404，而是**故意**共享：`platform.ai_provider` 是
        #    平台级资产（`03-database-design` §1：`tenant_id = 0`，库里有 CHECK 钉住），
        #    设计原话是「租户看到的是『平台配了哪些模型』」。
        #    所以断言反过来写：**两边看到同一份** —— 把设计口径钉在脚本里。
        status, body = call(token_a, "GET", "/ai/providers", expect=200)
        listed = data_of(body)
        listed = listed if isinstance(listed, list) else listed.get("records") or []
        check(
            "⚠️ AI provider 是**平台级**资产：A 也能看到 B 刚建的那条（设计如此）",
            any(str(item.get("id")) == str(provider_id) for item in listed),
            f"ids={[item.get('id') for item in listed][:8]}",
        )
        # ⚠️ 但这意味着：任何持有 `ai:manage` 的**租户所有者**都能改**平台**的模型端点
        #    （设计文档自己也写了「换 base_url = 把所有租户的数据导到另一个地址」）。
        #    这不是实现 bug，是权限点归属的设计取舍 → 已登记 O-58，本轮不改。

    # ⑦ M13 日志源
    status, body = call(
        token_b, "POST", "/log/sources",
        {
            "serverId": server_id, "name": "xtb-log-" + STAMP, "kind": "FILE",
            "logPath": "/tmp/xtb-" + STAMP + ".log", "intervalSeconds": 60, "confirmed": True,
        },
    )
    source = data_of(body)
    if check("B 建日志源 → 2xx", source.get("id") is not None, f"{status} {body}"):
        _probe_404("日志源（改名）", token_a, "PATCH", f"/log/sources/{source['id']}",
                   {"name": "越权改名", "version": source.get("version"), "confirmed": True})

    # ⑧ M19 存储：B 预分配一个 key，A 拿这个 key 去换下载地址
    status, body = call(
        token_b, "POST", "/storage/objects",
        {"declaredSize": 16, "contentType": "text/plain; charset=utf-8"},
    )
    key = data_of(body).get("key")
    if check("B 预分配对象 key", bool(key), f"{status} {body}"):
        status, payload = call(
            token_a, "GET",
            "/storage/objects/download-url?key=" + urllib.parse.quote(str(key), safe=""),
        )
        check(
            "A 拿 B 的 key 换下载地址 → 404/403（不是 200）",
            status in (403, 404),
            f"{status} {code_of(payload)}（200 = 能下载别人的对象）",
        )


# ── T4c 错误方法：405 而不是 500 ───────────────────────────────────────
@section
def T4c_method_not_allowed():
    """对只接受 PATCH 的路径发 GET —— 必须 **405**，不是 500。

    ⚠️ 2026-10-22 实测：`HttpRequestMethodNotSupportedException` 不是 `NexoraException`，
    原先落进 `Exception` 兜底 → **500**。后果有两层：
    ① 5xx 告警被「客户端方法写错」污染；② 调用方被告知「服务器内部错误」，会去查服务端，
    而正确动作是**改方法**。
    """
    print("=== T4c 错误方法 → 405（不是 500）===")
    token_a = ctx.get("tokenA")
    if not token_a:
        check("错误方法 → 405", False, "缺 token，跳过")
        return

    # CI 仓库只有 PATCH / DELETE，没有 GET
    status, body = call(token_a, "GET", "/ci/repositories/1")
    check(
        "GET 一个只有 PATCH 的路径 → 405 METHOD_NOT_ALLOWED",
        status == 405 and code_of(body) == "METHOD_NOT_ALLOWED",
        f"{status} {code_of(body)}（500 = 客户端错误被记成服务端故障）",
    )


# ── 主流程 ─────────────────────────────────────────────────────────────
def main():
    only = None
    args = sys.argv[1:]
    if "--list" in args:
        for func in SECTIONS:
            print(f"{func.__name__:24} {func.__doc__.splitlines()[0] if func.__doc__ else ''}")
        return
    if "--only" in args:
        raw = args[args.index("--only") + 1]
        only = {item.strip().upper() for item in raw.split(",") if item.strip()}

    for func in SECTIONS:
        if only is not None and func.__name__.split("_")[0].upper() not in only:
            continue
        try:
            func()
        except AssertionError as error:
            failed.append(f"{func.__name__} 中断：{error}")
            print(f"  ABORT {func.__name__}：{error}")
        except Exception as error:  # noqa: BLE001
            failed.append(f"{func.__name__} 异常：{error!r}")
            print(f"  ERROR {func.__name__}：{error!r}")

    print("\n" + "=" * 66)
    print(f"通过 {len(passed)} 项 / 失败 {len(failed)} 项")
    for item in failed:
        print(f"  ✗ {item}")
    print("=" * 66)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
