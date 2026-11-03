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

## ⚠️ 幂等：全部复用，不新建

早期版本每轮**新建一个租户**（`xt-<时间戳>`）+ 一个新所有者 + 一整套资源。
后果不是「库变脏」这么轻：每个租户都会在 O-68 修复后**复制一套 7 个内置角色副本**，
而 A 侧的企业 / 项目 / 需求还落在长期存在的租户 1 里 —— 跑 N 次就多 N 份，
且**没有任何断言会因此变红**（每一次都「全绿」）。

现在全部改成 **固定 code / name + 先查后建**：

| 对象 | 幂等键 |
|---|---|
| 租户 B | `code = xt-e2e`（`POST /tenants` 本身幂等，见 D16） |
| 所有者 B | `username = xt-owner`（先登录，登录不上才建号） |
| 企业 A / B | `xtorg-a-e2e` / `xtorg-b-e2e` |
| 项目 A / B | `XTA-E2E` / `XTB-E2E` |
| 需求 A / B | 复用项目下已有的第一条 |
| T4b 七类资源 | 各自的固定 code / name |

判据只能是「**跑两次新建 0 项**」—— 跑一次永远证明不了：

```bash
python scripts/e2e/cross_tenant_smoke.py                    # 首次：会新建
python scripts/e2e/cross_tenant_smoke.py --expect-reuse     # 第二次：必须新建 0 项
```

唯一无法复用的一处是 T4b ⑧ 的存储对象 key —— 它由服务端预分配、没有列表接口，
每轮一条 16 字节的空对象记录，代价可忽略（脚本会把它计入「新建」并单独标注）。
"""

import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = "http://127.0.0.1:8086/api/v1"
# ⚠️ 这里**故意没有** `STAMP`。早期版本用它给每个资源起唯一名字，结果每跑一轮
#    就多一个租户（连带 7 个角色副本）、多一套企业/项目/需求/服务器……
#    现在所有幂等键都是固定值 —— 需要时间戳时先想清楚「这个对象凭什么不能复用」。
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

# ── 幂等键：固定值，**不带时间戳** ──────────────────────────────────────
#
# ⚠️ 这里每一个常量都曾经是 `+ STAMP`。改成固定值之后，同一个 e2e 库可以被
#    反复跑而不增长 —— 判据见头部「跑两次新建 0 项」。
TENANT_B_CODE = "xt-e2e"
OWNER_B_USERNAME = "xt-owner"
ORG_A_CODE = "xtorg-a-e2e"
ORG_B_CODE = "xtorg-b-e2e"
# ⚠️ 项目编码的规则是「**字母开头、仅字母数字、长度 2–10**」——
#    第一版写 `XTA-E2E`，带连字符直接被 `VALIDATION_ERROR` 拦成 400，
#    而红因读起来像「建项目失败」，很容易被当成权限问题去查。
PROJECT_A_CODE = "XTAE2E"
PROJECT_B_CODE = "XTBE2E"
FIELD_B_CODE = "xtb_e2e"
CRED_B_NAME = "xtb-cred-e2e"
SERVER_B_NAME = "xtb-srv-e2e"
REPO_B_NAME = "xtb-repo-e2e"
ENV_B_NAME = "xtb-env-e2e"
DB_B_NAME = "xtb-db-e2e"
LOG_B_NAME = "xtb-log-e2e"

# 本轮新建 / 复用的计数 —— `--expect-reuse` 用它做判据。
STATS = {"created": 0, "reused": 0}
# 无法复用的那几处（存储对象 key）单独计数，免得把「做不到」混进「没做到」。
UNREUSABLE = []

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


def data_raw(payload):
    """`data` 原样返回 —— 不能像 `data_of` 那样 `or {}`，否则空列表会变成空字典。

    ⚠️ 这不是洁癖：`[] or {}` 得到 `{}`，于是 `rows_of` 对「真的没有数据」和
    「取错了字段」给出同一个结果，而「列表里不含 X」这类断言在空列表上**恒真**。
    """
    return (payload or {}).get("data")


def rows_of(payload):
    """把列表响应的两种形态统一成 list：裸 `List` 与 `PageResult{records}`。"""
    data = data_raw(payload)
    if isinstance(data, list):
        return data
    if isinstance(data, dict):
        records = data.get("records")
        if isinstance(records, list):
            return records
    return []


def find_row(token, list_path, match_field, match_value):
    """在列表里按字段找一行；找不到返回 `None`。

    ⚠️ 一律带 `pageSize=100`：列表默认 20 条且按 id 升序，复用场景下新行在最后，
    只取第一页会**看不见刚建的那一条**，于是「不存在」判据变成永远成立。
    """
    separator = "&" if "?" in list_path else "?"
    status, body = call(token, "GET", f"{list_path}{separator}pageSize=100")
    if status != 200:
        return None
    for row in rows_of(body):
        if str(row.get(match_field)) == str(match_value):
            return row
    return None


def ensure_row(token, list_path, match_field, match_value, create_path, create_body,
               label, created_status=(200, 201)):
    """先查后建：查到就复用，查不到才建。返回该行的 dict（至少含 `id`）。

    ⚠️ 判据是「跑两次新建 0 项」，**不是**「跑一次没报错」——
    跑一次时新建和复用都长得一样（都全绿）。
    """
    existing = find_row(token, list_path, match_field, match_value)
    if existing is not None:
        STATS["reused"] += 1
        info(f"{label} 复用 id={existing.get('id')}")
        return existing

    status, body = call(token, "POST", create_path, create_body)
    if status not in created_status or data_of(body).get("id") is None:
        raise AssertionError(f"{label} 建失败：{status} {body}")
    STATS["created"] += 1
    info(f"{label} 新建 id={data_of(body).get('id')}")
    return data_of(body)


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

    # ⚠️ 租户编码固定 ⇒ 第二轮起 `POST /tenants` 返回**既有**租户（设计决策 D16：
    #    编码已存在且未归档时幂等返回）。先查一次只为把「新建 / 复用」记进 STATS，
    #    免得幂等被误读成「没生效」。
    already = find_row(platform, "/tenants", "code", TENANT_B_CODE) is not None
    status, body = call(
        platform, "POST", "/tenants",
        # ⚠️ 建租户要求 `ownerUserId` 必填，而「租户里的第一个账号」要等租户建完才能建
        #    （先有鸡还是先有蛋）。这里先把平台管理员记为 owner，随后再建 B 自己的所有者。
        {"code": TENANT_B_CODE, "name": "跨租户企业（e2e 复用）", "ownerUserId": 1},
    )
    tenant_b = data_of(body).get("id")
    check("建租户 B → 201（幂等：已存在则返回既有）", status == 201 and tenant_b is not None,
          f"{status} {body}")
    if tenant_b is None:
        return
    ctx["tenantB"] = tenant_b
    STATS["reused" if already else "created"] += 1
    info(f"租户 B = {tenant_b}（code={TENANT_B_CODE}，{'复用' if already else '新建'}）")

    # ⚠️ 建号**不幂等**（`provision` 里 `createUser` 撞唯一键就抛）⇒ 用「先登录」判存在。
    #    这也是唯一不依赖列表接口的判据：登录成功本身就证明账号存在且密码正确。
    status, body = login(str(tenant_b), OWNER_B_USERNAME)
    token_b = data_of(body).get("token") if status == 200 else None
    if token_b:
        STATS["reused"] += 1
        info(f"所有者 {OWNER_B_USERNAME} 复用（直接登录成功）")
    else:
        status, body = call(
            platform, "POST", f"/iam/platform/tenants/{tenant_b}/users",
            {
                "username": OWNER_B_USERNAME,
                "displayName": "跨租户所有者（e2e 复用）",
                "password": PASSWORD,
                "roleCodes": ["TENANT_OWNER"],
                "confirmed": True,
            },
        )
        if status != 201:
            # ⚠️ 红因要写清是哪一种：账号已存在却登录不上（被停用 / 锁定 / 密码被改）
            #    与「建号接口坏了」在输出上一样，但处置完全不同。
            check("在 B 里建 TENANT_OWNER 账号 → 201", False,
                  f"{status} {body} —— 若提示用户名已存在，说明 {OWNER_B_USERNAME} "
                  f"存在但登录失败（被停用 / 锁定 / 密码不符），需人工处理后重跑")
            return
        STATS["created"] += 1
        status, body = login(str(tenant_b), OWNER_B_USERNAME)
        token_b = data_of(body).get("token")
        check("新账号能登录 → 200", status == 200 and bool(token_b), f"{status} {code_of(body)}")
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
        org_code = ORG_A_CODE if label == "A" else ORG_B_CODE
        project_code = PROJECT_A_CODE if label == "A" else PROJECT_B_CODE
        requirement_title = f"跨租户需求 {label}（e2e 复用）"

        # ⚠️ 项目必须挂在企业下（`organizationId` 必填）—— 每个租户各建一个，
        #    顺便验证「建企业」本身也是租户隔离的。
        #    企业编码是 `^[a-z][a-z0-9-]{1,31}$`（小写开头，不许大写）。
        organization = ensure_row(
            token, "/organizations", "code", org_code, "/organizations",
            {"code": org_code, "name": f"跨租户企业 {label}（e2e 复用）"},
            f"{label} 企业",
        )
        organization_id = organization.get("id")
        check(f"{label} 有企业 {org_code}", organization_id is not None,
              str(organization)[:120])
        if organization_id is None:
            continue

        project = ensure_row(
            token, f"/projects?organizationId={organization_id}", "code", project_code,
            "/projects",
            {"organizationId": organization_id, "code": project_code,
             "name": f"跨租户项目 {label}（e2e 复用）"},
            f"{label} 项目",
        )
        project_id = project.get("id")
        check(f"{label} 有项目 {project_code}", project_id is not None, str(project)[:120])
        ctx[f"project{label}"] = project_id
        if project_id is None:
            continue

        # ⚠️ 需求**不能指定 code**（`CreateRequirementRequest` 没有这个字段，由服务端生成）
        #    ⇒ 幂等键只能落在 `title` 上。它也是这套夹具里唯一「业务上没有编码」的资源。
        requirement = ensure_row(
            token, f"/requirements?projectId={project_id}", "title", requirement_title,
            "/requirements",
            {"projectId": project_id, "title": requirement_title,
             "description": "隔离冒烟", "requirementType": "STORY", "priority": "MEDIUM"},
            f"{label} 需求",
        )
        ctx[f"requirement{label}"] = requirement.get("id")
        check(f"{label} 有需求（title 幂等）", requirement.get("id") is not None,
              str(requirement)[:120])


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
    field = ensure_row(
        token_b, "/system/custom-fields?entityType=requirement", "code", FIELD_B_CODE,
        "/system/custom-fields",
        {
            "entityType": "requirement", "code": FIELD_B_CODE,
            "label": "B 的字段（e2e 复用）", "fieldType": "string",
            "required": False, "enabled": True, "sortOrder": 1,
        },
        "B 自定义字段",
    )
    field_id = field.get("id")
    if check("B 有自定义字段", field_id is not None, str(field)[:120]):
        _probe_404("自定义字段", token_a, "PATCH", f"/system/custom-fields/{field_id}",
                   {"label": "越权改名"})

    # ② M10 服务器（先建凭据）
    credential = ensure_row(
        token_b, "/server-credentials", "name", CRED_B_NAME, "/server-credentials",
        {"name": CRED_B_NAME, "type": "PASSWORD", "plaintext": "xt-not-real"},
        "B 服务器凭据",
    )
    credential_id = credential.get("id")
    server = ensure_row(
        token_b, "/servers", "name", SERVER_B_NAME, "/servers",
        {
            "name": SERVER_B_NAME, "host": "127.0.0.1", "port": 2222,
            "sshUser": "root", "credentialId": credential_id, "environment": "DEV",
        },
        "B 服务器",
    )
    server_id = server.get("id")
    if check("B 有服务器", server_id is not None, str(server)[:120]):
        _probe_404("服务器", token_a, "GET", f"/servers/{server_id}")

    # ③ M14 CI 仓库
    repo = ensure_row(
        token_b, "/ci/repositories", "name", REPO_B_NAME, "/ci/repositories",
        {
            "name": REPO_B_NAME, "providerKind": "GITHUB",
            "repoUrl": "https://example.com/xt/e2e.git",
            "defaultBranch": "main", "confirmed": True,
        },
        "B CI 仓库",
    )
    if check("B 有 CI 仓库", repo.get("id") is not None, str(repo)[:120]):
        # ⚠️ 这个模块**没有** GET-by-id，用 PATCH 探针（跨租户**写**，比读更严重）
        _probe_404(
            "CI 仓库（改名）", token_a, "PATCH", f"/ci/repositories/{repo['id']}",
            {"name": "越权改名", "version": repo.get("version"), "confirmed": True},
        )

    # ④ M15 部署环境
    env = ensure_row(
        token_b, "/deployment/environments", "name", ENV_B_NAME, "/deployment/environments",
        {"name": ENV_B_NAME, "protectionLevel": "NORMAL", "confirmed": True},
        "B 部署环境",
    )
    if check("B 有部署环境", env.get("id") is not None, str(env)[:120]):
        _probe_404(
            "部署环境（改名）", token_a, "PATCH", f"/deployment/environments/{env['id']}",
            {"name": "越权改名", "version": env.get("version"), "confirmed": True},
        )

    # ⑤ M17 数据库连接 —— 探针用「拿它查库」，比 GET 更接近真实攻击面
    connection = ensure_row(
        token_b, "/database/connections", "name", DB_B_NAME, "/database/connections",
        {
            "name": DB_B_NAME, "kind": "POSTGRESQL", "host": "127.0.0.1",
            "port": 5432, "databaseName": "nexora_e2e", "username": "postgres",
            "password": "postgres", "confirmed": True,
        },
        "B 数据库连接",
    )
    connection_id = connection.get("id")
    if check("B 有数据库连接", connection_id is not None, str(connection)[:120]):
        _probe_404(
            "数据库连接（拿它查库）", token_a, "POST", "/database/query",
            {"connectionId": connection_id, "sql": "select 1"},
        )

    # ⑥ M22 AI provider —— **O-58 结案后（2026-10-31，采纳①）写端点是平台级**
    #
    #    ⚠️⚠️ 本段此前断言「B 建 provider → 201」，并注释「这是设计取舍，已登记 O-58」。
    #    O-58 结案后那条断言**反过来**了：`ai:manage` 改名 `ai:platform:manage`，
    #    只注册进 `PLATFORM_ADMIN` ⇒ **租户所有者写 provider 必须 403**。
    #    留着旧断言会让脚本持续报一条「假失败」，而它的红因恰好是**修复生效**。
    status, body = call(
        token_b, "POST", "/ai/providers",
        {
            # code 也固定：正常情况下这条永远 403、什么都不会建；
            # 但万一哪天平台级点漏回租户角色，固定的 code 至少不会让 provider 逐轮累积。
            "code": "xtb-e2e", "baseUrl": "http://127.0.0.1:18099/v1",
            "model": "mock-1", "apiKey": "sk-xt-not-real-123456",
            "supportsJsonSchema": True, "timeoutSeconds": 20, "confirmed": True,
        },
    )
    check(
        "⚠️ B（租户所有者）建 AI provider → **403**"
        "（O-58：provider 是平台级资产，租户角色没有 `ai:platform:manage`）",
        status == 403,
        f"{status} {code_of(body)} —— 若 200/201，说明平台级权限点又漏回租户角色了"
        f"（`IamPermissionCatalog.TENANT_COMMON_CROSS` 里是不是又出现了 `ai:` 前缀？）",
    )

    # ⚠️ **成对**：只摘掉平台级那一个点，**不是**把整个 `ai:` 摘掉 ——
    #    租户所有者仍应能**读** provider 列表（`ai:view` 保留），
    #    否则租户的 AI 页会全 403 且不报错（与 O-55 同型）。
    status, body = call(token_a, "GET", "/ai/providers")
    check(
        "⚠️ 成对：A（租户所有者）仍**可读** provider 列表 → 200（`ai:view` 保留）",
        status == 200,
        f"{status} {code_of(body)} —— 403 说明收紧过头，租户 AI 页会全打不开",
    )

    # ⑦ M13 日志源
    source = ensure_row(
        token_b, "/log/sources", "name", LOG_B_NAME, "/log/sources",
        {
            "serverId": server_id, "name": LOG_B_NAME, "kind": "FILE",
            "logPath": "/tmp/xtb-e2e.log", "intervalSeconds": 60, "confirmed": True,
        },
        "B 日志源",
    )
    if check("B 有日志源", source.get("id") is not None, str(source)[:120]):
        _probe_404("日志源（改名）", token_a, "PATCH", f"/log/sources/{source['id']}",
                   {"name": "越权改名", "version": source.get("version"), "confirmed": True})

    # ⑧ M19 存储：B 预分配一个 key，A 拿这个 key 去换下载地址
    #
    # ⚠️ **这一处做不到复用**：key 由服务端预分配，且没有「列出我的对象」的接口
    #    ⇒ 每轮必然新增一条 16 字节的空对象记录。脚本把它计入 UNREUSABLE 单独打印，
    #    以免「做不到」被当成「没做到」（两者的修法完全不同）。
    status, body = call(
        token_b, "POST", "/storage/objects",
        {"declaredSize": 16, "contentType": "text/plain; charset=utf-8"},
    )
    key = data_of(body).get("key")
    if key:
        UNREUSABLE.append(f"storage key {key}")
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

    # ── 幂等判据 ───────────────────────────────────────────────────────
    #
    # ⚠️ 判据只能是「跑两次新建 0 项」：跑一次时「新建」与「复用」的输出**完全一样**
    #    （都全绿），所以第一次跑无论怎么改都证明不了幂等 —— 红都藏在第二次。
    print(f"\n本轮新建 {STATS['created']} 项 / 复用 {STATS['reused']} 项")
    if UNREUSABLE:
        print(f"  无法复用（设计如此，非缺陷）：{'; '.join(UNREUSABLE)}")
    if "--expect-reuse" in sys.argv[1:]:
        check(
            "⚠️ 幂等：--expect-reuse 下新建 0 项",
            STATS["created"] == 0,
            f"仍新建了 {STATS['created']} 项 —— 说明还有资源用时间戳做名字",
        )

    print("\n" + "=" * 66)
    print(f"通过 {len(passed)} 项 / 失败 {len(failed)} 项")
    for item in failed:
        print(f"  ✗ {item}")
    print("=" * 66)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
