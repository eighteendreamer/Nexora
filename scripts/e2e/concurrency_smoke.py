"""并发冒烟：**同时**发两个相同意图的请求，验证「只有一个能成功」这类防线。

## 为什么需要这条脚本（与前三条的分工）

| 脚本 | 回答的问题 |
|---|---|
| `m15/m16/m18/m21/m22_smoke.py` | 单个模块的接口**对不对** |
| `full_chain_smoke.py` | 模块**接缝**通不通（顺序执行） |
| `EndpointPermissionCoverageTest` | 端点**声明**了权限点没有 |
| **本脚本** | **两个请求同时到**时，防线还在不在 |

前三条都是**单线程**的：它们证明「一次请求做对了」，但证明不了
「两次请求同时来，只有一个生效」。而本项目的历史缺陷里，
**累计类校验与状态机闸门恰恰是在并发下才出问题的**（`MEMORY.md` 4.15：
M21 两笔在途退款各自都能通过校验 → 退款额 > 收款额）。

## 断言口径（每条都问三个问题）

1. **恰好一个成功** —— 两个都成功 = 防线不存在；
2. **另一个是 4xx** —— 5xx 说明「撞了防线但没翻译成业务错误」（用户看到 500）；
3. **错误码是**那一个**具体的** —— 不是泛化的 `BAD_REQUEST`／`INTERNAL_ERROR`，
   否则调用方无法按它决定「重试 / 放弃 / 换参数」。

## 覆盖的六类并发场景

| 段 | 场景 | 期望的防线 |
|---|---|---|
| C1 | 同一台服务器**同时**触发两次资源发现 | 应用层 `findRunning` + 库层 `uk_discovery_run_running` |
| C2 | 同一需求**同时** `submit` 两次（同一 version） | 状态机 + 乐观锁 |
| C3 | 同一需求**同时** `approve` 两次（同一 version） | 乐观锁 |
| C4 | **同时**创建两个同 code 的字典类型 | 服务层查重 + 库层 `uk_sys_dictionary_type`（**撞库时必须翻译成 409**） |
| C5 | **同时**接受同一个邀请令牌两次 | 邀请状态机（`ALREADY_ACCEPTED`） |
| C6 | **同时**执行同一个 AI SQL 提案两次 | 提案状态机（`PROPOSED → EXECUTED` 只能走一次） |

## 前置

1. 后端已启动（`nexora_e2e` 库，8086）；
2. 租户 1 有 `notify` 账号（`TENANT_OWNER`）；
3. C6 需要一个**假上游**（脚本自己起在 18099，不依赖外部模型）。

## 用法

```bash
python scripts/e2e/concurrency_smoke.py
python scripts/e2e/concurrency_smoke.py --only C2,C3
```

⚠️ 数据全部带时间戳后缀；e2e 库是消耗品，跑完**不清理**。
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
STAMP = str(int(time.time() * 1000))[-9:]
TODAY = time.strftime("%Y-%m-%d")
NEXT_MONTH = time.strftime("%Y-%m-%d", time.gmtime(time.time() + 30 * 86400))

_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

# ── 平台管理员通道（⚠️ 2026-11-02 新增，O-58 结案后必需）─────────────────
# O-58 把 `ai:manage` 拆成 **平台级** `ai:platform:manage`（只有 `PLATFORM_ADMIN` 持有）
# 与三个**租户级**点（`ai:view` / `ai:invoke` / `ai:sql:execute`）。
# ⇒ 「建 / 改 AI provider」是**平台动作**，`TENANT_OWNER` 做会被 403 拦住。
#   实测（2026-11-02，e2e 库）：
#     admin@0  188 权限，含 ai:platform:manage → POST /ai/providers **201**
#     notify@1 177 权限，ai 只有 3 个点     → POST /ai/providers **403 FORBIDDEN**
#   而「租户读列表」仍是 200（设计：租户看到的是「平台配了哪些模型」）。
# ⚠️ 这不是缺陷，是 O-58 拍板后的**正确语义**；本脚本要按新语义测。
PLATFORM_USER = os.environ.get("NEXORA_E2E_PLATFORM_USER", "admin")
PLATFORM_TENANT = os.environ.get("NEXORA_E2E_PLATFORM_TENANT", "0")

# ── 第二审批人（⚠️ 2026-11-02 新增，C3 必需）─────────────────────────────
# `REQUIREMENT_SELF_REVIEW_FORBIDDEN`：**不能审批自己提交的需求**。
# 于是 C3（并发 approve）若用同一账号，两个请求都在**业务规则**这一层就被 403 挡住，
# 根本走不到乐观锁 —— 测出来的是「自审被禁」，不是「并发只能成功一次」。
# ⇒ 需要一个**同租户、同口令**的第二账号。
#
# ⚠️ 为什么不在脚本里建账号：建账号要设口令，而本目录**纳入版本控制**，
#    任何脚本内口令都等于把它硬编码进仓库。所以只能复用环境里已有的账号。
# ⚠️ 找不到就**明确报 FAIL**（不静默跳过）—— 红因写着「缺第二个账号」，
#    下一个人知道该配什么，而不是以为并发测过了。
REVIEWER_USER = os.environ.get("NEXORA_E2E_REVIEWER_USER", "notify223034")

passed = []
failed = []
token = None
platform_token = None
reviewer_token = None
ctx = {}
SECTIONS = []


def section(func):
    SECTIONS.append(func)
    return func


# ── HTTP ────────────────────────────────────────────────────────────────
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


def call(method, path, body=None, expect=None):
    status, payload = raw_call(method, path, body, {"nexora-token": token})
    if expect is not None and status != expect:
        raise AssertionError(f"{method} {path} 期望 {expect} 实际 {status}：{payload}")
    return status, payload


def platform_call(method, path, body=None, expect=None):
    """以**平台管理员**身份发请求（`X-Tenant-Id: 0`）。

    ⚠️ 只有「改平台级资产」的步骤才该用它（建 / 改 AI provider）。
    用它做租户级动作会**掩盖**租户侧的问题 —— 那正是本脚本要测的东西。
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
    return condition


def info(message):
    print(f"  info {message}")


def data_of(payload):
    return (payload or {}).get("data") or {}


def code_of(payload):
    return (payload or {}).get("code")


# ── 并发原语 ────────────────────────────────────────────────────────────
def race(*calls, auth_token=None):
    """让 N 个请求**尽量同时**发出（`Barrier` 保证起跑线一致）。

    ⚠️ 用 `Barrier` 而不是「顺序发两次」：顺序发也能触发乐观锁，
    但**触发不了**「两个都在读到旧状态之后才写」的窗口 —— 而那正是要测的东西。

    ⚠️ `auth_token`：整批改用这个 token（默认用全局 `token`）。
    只有「**必须由别人**发起」的场景才传它 —— 目前只有 C3
    （`REQUIREMENT_SELF_REVIEW_FORBIDDEN`：不能审批自己提交的需求）。
    """
    barrier = threading.Barrier(len(calls))
    results = [None] * len(calls)

    def worker(index, method, path, body):
        try:
            barrier.wait(timeout=30)
            if auth_token:
                results[index] = raw_call(
                    method, path, body, {"nexora-token": auth_token}
                )
            else:
                results[index] = call(method, path, body)
        except BaseException as error:  # noqa: BLE001 - 线程里的异常要带回主线程
            results[index] = (0, {"code": "THREAD_ERROR", "message": repr(error)})

    threads = [
        threading.Thread(target=worker, args=(index,) + spec)
        for index, spec in enumerate(calls)
    ]
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()
    return results


def successes(results, ok=(200, 201, 202)):
    return [r for r in results if r[0] in ok]


def others(results, ok=(200, 201, 202)):
    return [r for r in results if r[0] not in ok]


def assert_one_winner(name, results, expected_code, ok=(200, 201, 202)):
    """断言：恰好一个成功 + 其余是 4xx + 至少一个带**具体的**错误码。"""
    winners = successes(results, ok)
    losers = others(results, ok)
    codes = [code_of(body) for status, body in losers]
    statuses = [status for status, _ in results]

    if len(winners) == 1 and all(400 <= status < 500 for status, _ in losers):
        check(
            f"{name}：恰好一个成功，其余 {len(losers)} 个是 4xx",
            True,
        )
        check(
            f"{name}：失败的那一个是 {expected_code}（不是泛化错误）",
            expected_code in codes,
            f"实际 code={codes}，状态={statuses}",
        )
        return True

    check(
        f"{name}：恰好一个成功，其余 {len(losers)} 个是 4xx",
        False,
        f"状态={statuses}，code={codes}",
    )
    return False


# ── C0 登录 + 夹具 ──────────────────────────────────────────────────────
@section
def C0_setup():
    """登录并准备各段要用的对象（组织 / 员工 / 项目 / 需求 / 服务器 / AI provider）。"""
    global token, platform_token, reviewer_token
    print("=== C0 登录 + 夹具 ===")
    status, body = raw_call(
        "POST", "/iam/auth/login", {"username": USERNAME, "password": PASSWORD},
        {"X-Tenant-Id": TENANT},
    )
    check("登录 → 200", status == 200, f"{status} {body}")
    token = data_of(body).get("token")
    check("拿到 token", bool(token), str(data_of(body))[:120])
    ctx["userId"] = (data_of(body).get("user") or {}).get("id")

    # ⚠️ 平台管理员登录：C6 要建 AI provider（平台级资产，O-58 后租户身份 403）。
    #    口令复用同一把 `NEXORA_E2E_PASSWORD`（实测 admin 与 notify 同口令）；
    #    账号 / 租户可用 `NEXORA_E2E_PLATFORM_USER` / `NEXORA_E2E_PLATFORM_TENANT` 覆盖。
    status, body = raw_call(
        "POST", "/iam/auth/login",
        {"username": PLATFORM_USER, "password": PASSWORD},
        {"X-Tenant-Id": PLATFORM_TENANT},
    )
    platform_token = data_of(body).get("token")
    platform_perms = set(data_of(body).get("permissions") or [])
    check(
        f"平台管理员 {PLATFORM_USER}@{PLATFORM_TENANT} 登录 → 200 且持有 ai:platform:manage",
        status == 200 and "ai:platform:manage" in platform_perms,
        f"{status} 权限数={len(platform_perms)} —— "
        f"缺这条 C6 建不了 provider（平台级动作）；"
        f"若该环境没有平台账号，用 NEXORA_E2E_PLATFORM_USER / _TENANT 覆盖",
    )

    # ⚠️ 第二审批人：C3 要「别人审批我提交的需求」（自审被禁，见 REVIEWER_USER 注释）。
    #    幂等：已绑过就跳过绑定；绑定内容**照抄 notify 自己的分配**
    #    （`roleId` 取自 `GET /iam/users/{me}/roles`）—— 这样拿到的一定是**本租户的副本**。
    #    ⚠️ 绝不能按 code 去 `/iam/roles` 里找 TENANT_OWNER：那份列表**同时**返回
    #    平台模板（`tenant_id=0`）和本租户副本，且响应里没有 `tenantId` 字段可区分
    #    ⇒ 按 code 取第一个可能绑到模板角色，那正是 O-68 的形态（重新引入跨租户）。
    reviewer_ready = False
    status, body = call("GET", f"/iam/users/{ctx['userId']}/roles", expect=200)
    own_assignments = data_of(body) or []
    own = next((a for a in own_assignments if a.get("scopeType") == "TENANT"), None)
    if own is None:
        check(
            "⚠️ 拿到 notify 自己的 TENANT 作用域角色分配（C3 要照抄给审批人）",
            False,
            f"分配={own_assignments}",
        )
    else:
        status, body = call(
            "GET", f"/iam/users?keyword={REVIEWER_USER}&page=1&pageSize=5", expect=200
        )
        found = data_of(body)
        found = found if isinstance(found, list) else found.get("records") or []
        reviewer = next((u for u in found if u.get("username") == REVIEWER_USER), None)
        if reviewer is None:
            check(
                f"⚠️ 找到第二审批人账号 {REVIEWER_USER}（C3 必需）",
                False,
                "本环境没有这个账号 —— 用 NEXORA_E2E_REVIEWER_USER 指定一个"
                "**同租户、同口令**的已有账号（脚本不建账号：建账号要设口令，"
                "而本目录纳入版本控制）",
            )
        else:
            reviewer_id = reviewer["id"]
            status, body = call("GET", f"/iam/users/{reviewer_id}/roles", expect=200)
            existing = data_of(body) or []
            already = [a for a in existing if a.get("roleId") == own.get("roleId")]
            if already:
                # ⚠️ 幂等分支也要**计数**：第一版这里只 `info(...)`，于是
                #    「首次跑 36 项、第二次跑 35 项」—— 同一个脚本两次跑出不同总数，
                #    看数字的人会以为少了断言。
                # ⚠️ 但不能写成 `check(name, True, "")` —— 那等于这条断言不存在。
                #    这里断**幂等的实质**：同一角色**恰好一条**分配（不是 2 条）。
                check(
                    f"{REVIEWER_USER} 已绑角色 {own.get('roleId')} 且**恰好一条**分配（幂等）",
                    len(already) == 1,
                    f"该角色分配了 {len(already)} 次 —— 重复分配会让权限算两遍、也难撤销",
                )
            else:
                status, body = call(
                    "POST",
                    f"/iam/users/{reviewer_id}/roles",
                    {
                        "roleId": own["roleId"],
                        "scopeType": own.get("scopeType"),
                        "scopeId": own.get("scopeId"),
                        "dataScopeType": own.get("dataScopeType"),
                        "confirmed": True,
                    },
                )
                check(
                    f"给 {REVIEWER_USER} 授予与 notify 相同的角色 → 201",
                    status == 201,
                    f"{status} {body}",
                )
            status, body = raw_call(
                "POST", "/iam/auth/login",
                {"username": REVIEWER_USER, "password": PASSWORD},
                {"X-Tenant-Id": TENANT},
            )
            reviewer_token = data_of(body).get("token")
            reviewer_ok = status == 200 and "requirement:approve" in set(
                data_of(body).get("permissions") or []
            )
            check(
                f"{REVIEWER_USER} 登录 → 200 且有 requirement:approve（C3 的前置）",
                reviewer_ok,
                f"{status} 权限数={len(set(data_of(body).get('permissions') or []))}",
            )
            reviewer_ready = reviewer_ok
    ctx["reviewerReady"] = reviewer_ready

    status, body = call(
        "POST", "/organizations", {"code": "race-" + STAMP[-6:], "name": "并发企业 " + STAMP}
    )
    org_id = data_of(body).get("id")
    check("建企业 → 201", status == 201 and org_id is not None, f"{status} {body}")
    ctx["orgId"] = org_id

    status, body = call(
        "POST",
        f"/organizations/{org_id}/employees",
        {
            "employeeNo": "R" + STAMP[-6:],
            "name": "并发员工 " + STAMP,
            "email": f"race{STAMP}@example.com",
        },
        expect=201,
    )
    emp_id = data_of(body).get("id")
    ctx["employeeId"] = emp_id
    check("建员工 → 201", emp_id is not None, str(body)[:160])
    call("POST", f"/organizations/{org_id}/employees/{emp_id}/onboard", {"hiredAt": TODAY})

    status, body = call(
        "POST",
        "/projects",
        {
            "organizationId": org_id,
            "code": "RACE" + STAMP[-5:],
            "name": "并发项目 " + STAMP,
            "ownerEmployeeId": emp_id,
            "startDate": TODAY,
            "endDate": NEXT_MONTH,
        },
        expect=201,
    )
    project_id = data_of(body).get("id")
    ctx["projectId"] = project_id
    check("建项目 → 201", project_id is not None, str(body)[:160])

    # 服务器（C1 用）：指向本机 sshd，不需要真的连得上
    #
    # ⚠️⚠️ **固定名字 + 存在则复用**（2026-11-03 修）：旧写法用 `race-cred-<STAMP>` /
    #    `race-srv-<STAMP>`，每次跑都新建一套、从不删 —— 实测 e2e 库积了 27 台
    #    `race-srv-*`（全在租户 1）。而心跳跨租户遍历所有未删服务器，
    #    失效口令的机器每 60 秒被尝试一次 ⇒ 一轮 7 分钟 + 泄漏目标机 sshd 槽位。
    CRED_NAME = "e2e-race-cred"
    SRV_NAME = "e2e-race-srv"

    status, body = call("GET", "/server-credentials?page=1&pageSize=100", expect=200)
    rows = data_of(body)
    rows = rows if isinstance(rows, list) else (rows.get("records") or [])
    existing = next((row for row in rows if row.get("name") == CRED_NAME), None)
    if existing is not None:
        credential_id = existing.get("id")
        check(f"凭据就绪（复用 {CRED_NAME}）", credential_id is not None, f"id={credential_id}")
    else:
        status, body = call(
            "POST", "/server-credentials",
            {"name": CRED_NAME, "type": "PASSWORD", "plaintext": "race-smoke-not-real"},
            expect=200,
        )
        credential_id = data_of(body).get("id")

    status, body = call("GET", "/servers?page=1&pageSize=100", expect=200)
    rows = data_of(body)
    rows = rows if isinstance(rows, list) else (rows.get("records") or [])
    existing = next((row for row in rows if row.get("name") == SRV_NAME), None)
    if existing is not None:
        ctx["serverId"] = existing.get("id")
        check(f"服务器就绪（复用 {SRV_NAME}）", ctx["serverId"] is not None,
              f"id={ctx['serverId']}")
    else:
        status, body = call(
            "POST", "/servers",
            {
                "name": SRV_NAME,
                "host": "127.0.0.1",
                "port": 2222,
                "sshUser": "root",
                "credentialId": credential_id,
                "environment": "DEV",
            },
            expect=200,
        )
        ctx["serverId"] = data_of(body).get("id")
        check("建服务器 → 200", ctx["serverId"] is not None, str(body)[:160])


def new_requirement(title):
    status, body = call(
        "POST",
        "/requirements",
        {
            "projectId": ctx["projectId"],
            "title": title,
            "description": "并发冒烟",
            "requirementType": "STORY",
            "priority": "HIGH",
            "ownerEmployeeId": ctx["employeeId"],
            "dueDate": NEXT_MONTH,
        },
        expect=201,
    )
    return data_of(body).get("id")


def requirement_version(requirement_id):
    status, body = call("GET", f"/requirements/{requirement_id}", expect=200)
    return data_of(body).get("version")


def wait_no_running_discovery(server_id, timeout_seconds=140):
    """等这台服务器**没有 RUNNING 的发现轮次**。

    ⚠️⚠️ 为什么需要等（2026-11-03 加）：
    服务器夹具已改成**固定名字 + 复用**（不再每次新建），于是**上一轮触发的发现
    可能还在跑** —— 它走 SSH，最长 120 秒。而 `trigger` 的第一道防线是
    `findRunning(...)`：只要有 RUNNING 就 409。

    实测症状：`concurrency` **第 2 次跑**时 C1 拿到 `状态=[409, 409]`，
    而「并发只能成功一个」这条断言因此红 —— 看起来像并发防线坏了，
    其实是**上一轮的任务还没结束**。

    @param server_id       服务器标识
    @param timeout_seconds 最多等多久（SSH 超时是 120s，留 20s 余量）
    @return 是否等到了干净的前置
    """
    deadline = time.time() + timeout_seconds
    while time.time() < deadline:
        status, body = call(
            "GET", f"/servers/{server_id}/discovery-runs?page=1&pageSize=5", expect=200
        )
        data = data_of(body)
        rows = data if isinstance(data, list) else (data.get("records") or [])
        if not any(row.get("status") == "RUNNING" for row in rows):
            return True
        time.sleep(5)
    return False


# ── C1 同一服务器并发触发发现 ───────────────────────────────────────────
@section
def C1_discovery():
    """同一台服务器**同时**触发两次资源发现 —— 只能有一次在进行中。"""
    print("=== C1 资源发现：并发触发（应用层 findRunning + 库层唯一索引）===")
    # ⚠️ 前置：上一轮的发现可能还在跑（SSH 最长 120s）⇒ 先等它结束，
    #    否则「并发只能一个成功」会被误判成防线失效。
    clean = wait_no_running_discovery(ctx["serverId"])
    check("前置：没有进行中的发现轮次", clean,
          "已等到干净前置" if clean else "等了 140s 仍有 RUNNING —— 上一轮的任务卡住了")
    path = f"/servers/{ctx['serverId']}/discovery-runs"
    results = race(("POST", path, {"confirmed": True}), ("POST", path, {"confirmed": True}))
    statuses = [status for status, _ in results]
    codes = [code_of(body) for _, body in results]
    info(f"两次结果：状态={statuses} code={codes}")

    check(
        "并发触发不出现 5xx（撞防线必须是业务错误，不是 500）",
        all(status < 500 for status in statuses),
        f"状态={statuses}",
    )
    check(
        "至少一个拿到 202（否则说明请求本身失败了）",
        202 in statuses,
        f"状态={statuses}",
    )
    if 409 in statuses:
        check(
            "被挡住的那一个是 409 RESOURCE_DISCOVERY_IN_PROGRESS（不是泛化冲突）",
            "RESOURCE_DISCOVERY_IN_PROGRESS" in codes,
            f"code={codes}",
        )
    else:
        # ⚠️ 两次都 202 不算失败：本机 SSH 可能**瞬间**失败（连接被拒），
        #    第一轮在第二个请求到达前就结束了。此时「两次都成功」是**合法的**。
        #    真正的判据是「同一时刻不会有两个 RUNNING」——那由库层部分唯一索引保证，
        #    这里只记录实际走到的分支，不把时序当成断言。
        info("两次都 202：第一轮在第二个请求到达前已结束（本机 SSH 秒失败），该分支不判红")


# ── C2 同一需求并发 submit ──────────────────────────────────────────────
@section
def C2_submit():
    """同一需求**同时** submit 两次（同一 version）—— 状态机 + 乐观锁。"""
    print("=== C2 需求：并发 submit（状态机闸门）===")
    requirement_id = new_requirement("并发需求-submit " + STAMP)
    version = requirement_version(requirement_id)
    path = f"/requirements/{requirement_id}/submit"
    results = race(("POST", path, {"version": version}), ("POST", path, {"version": version}))
    assert_one_winner("并发 submit", results, "REQUIREMENT_CONCURRENT_MODIFICATION")

    status, body = call("GET", f"/requirements/{requirement_id}", expect=200)
    check(
        "最终状态是 SUBMITTED（只推进了一步）",
        data_of(body).get("status") == "SUBMITTED",
        str(data_of(body))[:160],
    )


# ── C3 同一需求并发 approve ─────────────────────────────────────────────
@section
def C3_approve():
    """同一需求**同时** approve 两次（同一 version）—— 乐观锁。"""
    print("=== C3 需求：并发 approve（乐观锁）===")
    requirement_id = new_requirement("并发需求-approve " + STAMP)
    version = requirement_version(requirement_id)
    call("POST", f"/requirements/{requirement_id}/submit", {"version": version}, expect=200)
    version = requirement_version(requirement_id)
    call("POST", f"/requirements/{requirement_id}/start-review", {"version": version}, expect=200)
    version = requirement_version(requirement_id)

    path = f"/requirements/{requirement_id}/approve"
    if not ctx.get("reviewerReady"):
        # ⚠️ 夹具缺失 vs 产品缺陷要分开报：这条红的原因是「没有第二审批人」，
        #    不是「并发没挡住」。红因写清楚，下一个人不会去查错的代码。
        check(
            "⚠️ 并发 approve（需要第二审批人才能测）",
            False,
            "C0 未准备好第二审批人 —— 见上文 FAIL；这是夹具缺失，不是产品缺陷",
        )
        return
    # ⚠️ 用**审批人**身份发：需求是 notify 提交的，自审会先被
    #    `REQUIREMENT_SELF_REVIEW_FORBIDDEN` 挡住（两个都 403），
    #    那样测出来的是「自审被禁」，不是「并发只能成功一次」。
    results = race(
        ("POST", path, {"version": version}),
        ("POST", path, {"version": version}),
        auth_token=reviewer_token,
    )
    assert_one_winner("并发 approve", results, "REQUIREMENT_CONCURRENT_MODIFICATION")


# ── C4 同一 code 并发建字典类型 ─────────────────────────────────────────
@section
def C4_unique():
    """**同时**创建两个同 code 的字典类型 —— 服务层查重 + 库层唯一约束。"""
    print("=== C4 字典：同 code 并发创建（唯一约束必须翻译成 409）===")
    code = "RACE" + STAMP[-6:]
    body = {"code": code, "name": "并发字典 " + STAMP}
    results = race(("POST", "/system/dictionaries", body), ("POST", "/system/dictionaries", body))
    statuses = [status for status, _ in results]
    codes = [code_of(payload) for _, payload in results]
    info(f"两次结果：状态={statuses} code={codes}")

    check(
        "恰好一个 201",
        statuses.count(201) == 1,
        f"状态={statuses}",
    )
    losers = [payload for status, payload in results if status != 201]
    check(
        "另一个是 4xx（不是 500 —— 撞唯一索引必须被翻译）",
        bool(losers) and all(400 <= status < 500 for status, _ in results if status != 201),
        f"状态={statuses}",
    )
    check(
        "错误码是 SYS_DICTIONARY_CODE_DUPLICATED",
        "SYS_DICTIONARY_CODE_DUPLICATED" in codes,
        f"code={codes}",
    )


# ── C5 同一邀请令牌并发接受 ─────────────────────────────────────────────
@section
def C5_invitation():
    """**同时**接受同一个邀请令牌两次 —— 邀请状态机。"""
    print("=== C5 邀请：同一令牌并发接受（状态机）===")
    status, body = call(
        "POST",
        f"/organizations/{ctx['orgId']}/invitations",
        {
            "email": f"invitee{STAMP}@example.com",
            "employeeId": ctx["employeeId"],
            "expiresInDays": 7,
        },
        expect=201,
    )
    token_value = data_of(body).get("token")
    check("发出邀请 → 201 且带令牌", bool(token_value), str(data_of(body))[:200])

    path = f"/invitations/{token_value}/accept"
    payload = {"userId": "u-race-" + STAMP}
    results = race(("POST", path, payload), ("POST", path, payload))
    statuses = [status for status, _ in results]
    codes = [code_of(body) for _, body in results]
    info(f"两次结果：状态={statuses} code={codes}")

    check("恰好一个 200", statuses.count(200) == 1, f"状态={statuses}")
    check(
        "另一个是 4xx 且不是 500",
        all(400 <= status < 500 for status in statuses if status != 200),
        f"状态={statuses}",
    )
    check(
        "错误码说明「邀请已被接受」（不是笼统的冲突）",
        any(code in ("INVITATION_ALREADY_ACCEPTED", "EMPLOYEE_ALREADY_BOUND") for code in codes),
        f"code={codes}",
    )


# ── C6 同一 AI 提案并发执行 ─────────────────────────────────────────────
_AI_PORT = 18099
_AI_SQL = json.dumps({"sql": "select count(*) as n from core.sys_config"}, ensure_ascii=False)


class _FakeOpenAi(BaseHTTPRequestHandler):
    """只回一个 SQL 提案的假上游（C6 不需要别的能力）。"""

    def do_POST(self):  # noqa: N802 - BaseHTTPRequestHandler 的约定
        length = int(self.headers.get("Content-Length", 0))
        try:
            body = json.loads(self.rfile.read(length).decode("utf-8"))
        except json.JSONDecodeError:
            body = {}
        data = json.dumps(
            {
                "choices": [{"message": {"role": "assistant", "content": _AI_SQL}}],
                "usage": {"prompt_tokens": 5, "completion_tokens": 9},
                "model": body.get("model", "mock-1"),
            },
            ensure_ascii=False,
        ).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        return


@section
def C6_ai_proposal():
    """**同时**执行同一个 AI SQL 提案两次 —— 提案状态机只能走一次。"""
    print("=== C6 AI：同一提案并发执行（状态机）===")
    server = HTTPServer(("127.0.0.1", _AI_PORT), _FakeOpenAi)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    try:
        # 先停用已有 provider（旧密钥可能属于别的主密钥），再建本轮的。
        # ⚠️ 读列表是**租户级**（200），停用是**平台级**（O-58 后租户身份 403）。
        status, body = call("GET", "/ai/providers", expect=200)
        existing = data_of(body)
        if isinstance(existing, dict):
            existing = existing.get("records") or []
        for provider in existing or []:
            if provider.get("enabled"):
                platform_call(
                    "PATCH",
                    f"/ai/providers/{provider['id']}",
                    {"enabled": False, "version": provider.get("version"), "confirmed": True},
                )

        provider_payload = {
            "code": "race-" + STAMP,
            "baseUrl": f"http://127.0.0.1:{_AI_PORT}/v1",
            "model": "mock-1",
            "apiKey": "sk-race-smoke-123456",
            "supportsJsonSchema": True,
            "timeoutSeconds": 20,
            "confirmed": True,
        }
        # ⚠️ 正向守卫：**租户身份**建 provider 必须被拦住。
        #    这是 O-58 的核心语义 —— 201 说明平台级权限点又漏给了租户（O-68 同族缺陷）。
        status, body = call("POST", "/ai/providers", provider_payload)
        check(
            "⚠️ 租户所有者建 provider → 403（O-58：建/改 provider 是平台级动作）",
            status == 403,
            f"{status} {code_of(body)} —— 若不是 403，说明 ai:platform:manage 又落到了租户角色上",
        )
        status, body = platform_call("POST", "/ai/providers", provider_payload)
        check("平台管理员建 provider → 201", status == 201, f"{status} {body}")

        status, body = call(
            "POST", "/database/connections",
            {
                "name": "race-db-" + STAMP,
                "kind": "POSTGRESQL",
                "host": "127.0.0.1",
                "port": 5432,
                "databaseName": "nexora_e2e",
                "username": "postgres",
                "password": "postgres",
                "confirmed": True,
            },
        )
        connection_id = data_of(body).get("id")
        check("建数据库连接 → 201", status == 201 and connection_id is not None,
              f"{status} {body}")

        status, body = call(
            "POST", "/ai/sql/proposals",
            {"connectionId": connection_id, "naturalLanguage": "数配置项", "confirmed": True},
        )
        proposal = data_of(body)
        check("生成提案 → 201 PROPOSED", status == 201 and proposal.get("status") == "PROPOSED",
              f"{status} {body}")

        path = f"/ai/sql/proposals/{proposal['id']}/execute"
        payload = {"version": proposal.get("version"), "confirmed": True}
        results = race(("POST", path, payload), ("POST", path, payload))
        statuses = [status for status, _ in results]
        codes = [code_of(body) for _, body in results]
        info(f"两次结果：状态={statuses} code={codes}")

        check("恰好一个 200", statuses.count(200) == 1, f"状态={statuses}")
        check(
            "另一个是 4xx 且不是 500",
            all(400 <= status < 500 for status in statuses if status != 200),
            f"状态={statuses}",
        )
        check(
            # ⚠️ 实际挡在**乐观锁**上（两个请求都读到 PROPOSED，版本相同 → 第二个 409）。
            #    这与「状态机挡住」在用户侧等价，但错误码不同 —— 按实现的真实口径断言。
            "错误码是 AI_VERSION_CONFLICT（并发下由乐观锁挡住第二次）",
            "AI_VERSION_CONFLICT" in codes,
            f"code={codes}",
        )
    finally:
        server.shutdown()


# ── C7 同一笔支付并发退款（累计校验）────────────────────────────────────
def _issue_and_pay(subscription_id):
    """出账 → 开单 → 支付 → 确认，返回「可退的支付」；失败返回 None。"""
    status, body = call(
        "POST", f"/billing/subscriptions/{subscription_id}/invoices", {"confirmed": True}
    )
    invoice = data_of(body)
    if status not in (200, 201) or not invoice.get("id"):
        return None, f"出账失败 {status} {str(body)[:120]}"

    # ⚠️ 出账得到的是 **DRAFT** —— 收款前必须「开单」（OPEN），否则支付 409
    #    `BILLING_INVOICE_NOT_OPEN`（账单状态机的正常约束，不是缺陷）
    if invoice.get("status") == "DRAFT":
        status, body = call(
            "PATCH", f"/billing/invoices/{invoice['id']}",
            {"action": "OPEN", "version": invoice.get("version"), "confirmed": True},
        )
        if status != 200:
            return None, f"开单失败 {status} {str(body)[:120]}"
        invoice = data_of(body) or invoice

    status, body = call("GET", f"/billing/payments?invoiceId={invoice['id']}", expect=200)
    payments = data_of(body) or []
    payments = payments if isinstance(payments, list) else payments.get("records") or []
    payment = next((item for item in payments if item.get("status") == "SUCCEEDED"), None)
    if payment is None:
        pending = next((item for item in payments if item.get("status") == "PENDING"), None)
        if pending is not None:
            # 历史轮次留下的未确认支付 —— 确认它，不再新建（同一账单只能有一笔在途）
            status, body = call(
                "PATCH", f"/billing/payments/{pending['id']}",
                {"action": "CONFIRM", "confirmed": True},
            )
            if status != 200:
                return None, f"确认既有支付失败 {status} {str(body)[:120]}"
            payment = data_of(body)
        else:
            status, body = call(
                "POST", f"/billing/invoices/{invoice['id']}/payments",
                {"provider": "MANUAL", "confirmed": True},
            )
            created = data_of(body)
            if not created.get("id"):
                return None, f"发起支付失败 {status} {str(body)[:120]}"
            status, body = call(
                "PATCH", f"/billing/payments/{created['id']}",
                {"action": "CONFIRM", "confirmed": True},
            )
            if status != 200:
                return None, f"确认到账失败 {status} {str(body)[:120]}"
            payment = data_of(body)
    if not payment or not payment.get("id"):
        return None, "拿不到支付"
    return payment, None


def _refundable(payment_id):
    """可退额度 = 已付 - 已占用（PENDING + SUCCEEDED）。"""
    status, body = call("GET", f"/billing/payments/{payment_id}/refunds", expect=200)
    refunds = data_of(body) or []
    refunds = refunds if isinstance(refunds, list) else refunds.get("records") or []
    occupied = sum(
        int(item.get("amountMinor") or 0)
        for item in refunds
        if item.get("status") in ("PENDING", "SUCCEEDED")
    )
    return occupied


def _create_subscription():
    """建商品 → 套餐 → 订阅（⚠️ 一个租户只能有一条活跃订阅）。"""
    status, body = call(
        "POST", "/billing/products",
        {"code": "race-prod-" + STAMP, "name": "并发商品 " + STAMP, "confirmed": True},
    )
    product_id = data_of(body).get("id")
    status, body = call(
        "POST", "/billing/plans",
        {
            "productId": product_id,
            "code": "race-plan-" + STAMP,
            "name": "并发套餐 " + STAMP,
            "priceMinor": 100000,
            "currency": "CNY",
            "billingPeriod": "MONTH",
            "confirmed": True,
        },
    )
    plan_id = data_of(body).get("id")
    status, body = call(
        "POST", "/billing/subscriptions", {"planId": plan_id, "confirmed": True}
    )
    return data_of(body) if status == 201 else None


def _cancel_and_renew(subscription):
    """把当前订阅作废、换一条新的 —— 为了拿到一笔「干净的」支付（可重复跑）。"""
    call(
        "PATCH", f"/billing/subscriptions/{subscription['id']}",
        {"action": "CANCEL", "version": subscription.get("version"), "confirmed": True},
    )
    return _create_subscription()


@section
def C7_refund():
    """同一笔支付**同时**发起两笔各超一半的退款 —— 累计校验必须拦住第二笔。

    ⚠️ 这是本脚本里唯一「钱」的场景，也是最难的一种并发缺陷：
    校验是「已占用 + 本次 <= 已付」，而「已占用」是**读出来**的 ——
    两个请求都读到同一个旧值，就都能通过（`MEMORY.md` 4.15 记的 M21 历史缺陷正是这个形态）。
    """
    print("=== C7 计费：同一笔支付并发退款（累计校验）===")

    status, body = call("GET", "/billing/subscription")
    subscription = data_of(body) if status == 200 else None
    if not subscription or not subscription.get("id"):
        info("当前没有活跃订阅 → 现建一条（一个租户只能有一条活跃订阅）")
        subscription = _create_subscription()
    check("拿到活跃订阅（退款的容器）", bool(subscription and subscription.get("id")),
          f"{status} {str(body)[:160]}")
    if not subscription or not subscription.get("id"):
        return

    payment, error = _issue_and_pay(subscription["id"])
    if payment is None:
        check("拿到可退的支付", False, error)
        return

    paid = int(payment.get("amountMinor") or 0)
    occupied = _refundable(payment["id"])
    available = paid - occupied

    if available < 4:
        # ⚠️ 上一轮把额度退满了 —— 换一条订阅拿干净的支付，脚本才**可重复跑**
        info(f"支付 {payment['id']} 可退 {available}（历史已占满）→ 作废旧订阅并换新的")
        subscription = _cancel_and_renew(subscription)
        if not subscription or not subscription.get("id"):
            check("换新订阅", False, "作废/新建失败")
            return
        payment, error = _issue_and_pay(subscription["id"])
        if payment is None:
            check("拿到可退的支付（新订阅）", False, error)
            return
        paid = int(payment.get("amountMinor") or 0)
        available = paid - _refundable(payment["id"])

    check("拿到可退的支付", payment.get("id") is not None, str(payment)[:160])
    info(f"支付 {payment['id']}：已付 {paid} / 可退 {available}")
    if available < 4:
        info("可退额度仍不足，本段跳过 —— 不是失败")
        return

    # 每笔退 60% 可退额 → 两笔一起必然超额
    amount = available * 3 // 5 + 1
    path = f"/billing/payments/{payment['id']}/refunds"
    payload = {"amountMinor": amount, "reason": "并发冒烟", "confirmed": True}
    results = race(("POST", path, payload), ("POST", path, payload))
    statuses = [status for status, _ in results]
    codes = [code_of(body) for _, body in results]
    info(f"每笔 {amount}（可退 {available}），两次结果：状态={statuses} code={codes}")

    check(
        "两笔合计超过可退额 → 只能成功一笔",
        statuses.count(201) + statuses.count(200) == 1,
        f"状态={statuses}（两笔都成功 = 累计校验在并发下失效 = 超额退款）",
    )
    check(
        "被拦住的那一笔是 4xx（不是 500）",
        all(400 <= status < 500 for status in statuses if status not in (200, 201)),
        f"状态={statuses}",
    )
    check(
        "错误码是 BILLING_REFUND_EXCEEDS_PAID（能按它去行动）",
        "BILLING_REFUND_EXCEEDS_PAID" in codes,
        f"code={codes}",
    )

    # 收尾：把本轮成功的退款标成失败，别把额度占着影响下一轮
    for status, body in results:
        if status in (200, 201):
            refund = data_of(body)
            if refund.get("id"):
                call(
                    "PATCH", f"/billing/refunds/{refund['id']}",
                    {"action": "FAIL", "reason": "并发冒烟收尾", "confirmed": True},
                )


# ── 主流程 ─────────────────────────────────────────────────────────────
def main():
    only = None
    args = sys.argv[1:]
    if "--list" in args:
        for func in SECTIONS:
            print(f"{func.__name__:20} {func.__doc__.splitlines()[0] if func.__doc__ else ''}")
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
        except Exception as error:  # noqa: BLE001 - 段内异常要如实报告，不中断其它段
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
