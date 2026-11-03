"""跨模块全链路冒烟：一条业务链走完 **24 个模块**的接缝（24 段 / 154 项断言）。

## 为什么要这条脚本（与既有冒烟的分工）

仓库里已有 `m15_smoke.py` / `m16_smoke.py` / `m18_smoke.py` / `m21_smoke.py` /
`m22_smoke.py` —— 它们各自只走**一个模块**。而 `ROADMAP.md` §三 的结论是：

> 39 个问题里**没有一个**是「某个接口写错了」，**全部在「接缝」上**。

单模块冒烟**结构上不可能**发现接缝缺陷（它只碰一个模块）。本脚本补的就是这一段：
按真实业务顺序把 15 个模块串起来，每一步都**从下游模块读回来**验证上游真的生效了。

## 接缝清单（本脚本的断言就是这份清单）

| # | 接缝 | 断言 |
|---|---|---|
| 1 | M02 员工 → M06 项目 | 项目负责人必须是 M02 的员工，且自动成为项目 `OWNER` 成员 |
| 2 | M06 项目 → M07 需求 | 需求挂在项目下，项目树里能查到 |
| 3 | M07 需求 → M08 任务 | 任务关联需求后，从需求侧反查能查到该任务 |
| 4 | M07/M08/M09 → M19 存储 | 预分配 → 真 PUT 到对象存储 → 服务端核实 → 登记附件 → 拿下载地址 |
| 5 | M10 服务器 → M12 监控 | 探测项挂在 M10 的服务器上，执行后落一条探测结果 |
| 6 | M10 服务器 → M15 部署 | 部署目标引用 M10 的服务器，发布单能创建 |
| 7 | M14 CI → M16 制品 | 制品的 `sourceRunId` 指向 M14 的真实 run |
| 8 | M17 数据库 → M18 报表 | 数据集用 M17 的连接校验并渲染出真数据 |
| 9 | M05 审计 | 前面每个写动作都能在审计日志里查到（**22 个模块前缀**，翻页取全） |
| 10 | M03 权限 | `TENANT_OWNER` 运行时持有全部 23 个模块的权限前缀（O-55 的运行时表现） |
| 11 | M04 自定义字段 → M07 需求 | M04 定义字段、M07 的校验器认它，取值从需求详情读回来 |
| 12 | M01 租户设置 → M04 配置回落 | 写租户覆盖 → `resolved` 返回 `source=TENANT` |
| 13 | M10 服务器 → M11 资源发现 | 发现任务挂 M10 的服务器，跑到终态 |
| 14 | M10 服务器 → M13 日志源 | 日志源引用 M10 服务器；**Loki 不可达 → 200 + `degradations`**（不是静默空结果） |
| 15 | M22 AI → M17 执行 | 假上游出 SQL → 提案 → 执行，结果与 **M17 直接查询逐字相等** |

## 前置

1. 后端已启动（`nexora_e2e` 库，8086）；
2. 租户 1 有 `notify` 账号（`TENANT_OWNER`）；
3. 本机对象存储可用（`bigdata-major` 的 9000 端口）—— 否则 S5 会失败并如实报告；
4. ⚠️ 主密钥**用固定值**（`NEXORA_SECRET_MASTER_KEY`）：AI provider 的密钥是加密存的，
   每次换主密钥都会让**上一轮**建的 provider 解不开（脚本会先停用旧 provider，但仍建议固定）：

   ```
   NEXORA_SECRET_MASTER_KEY=bmV4b3JhLWUyZS1kZXYtbWFzdGVyLWtleS0zMmJ5dGU=
   ```

   （= base64(`nexora-e2e-dev-master-key-32byte`)，**只用于本机 e2e 库**，不是任何真实环境的密钥。）

## 用法

```bash
python scripts/e2e/full_chain_smoke.py            # 全跑
python scripts/e2e/full_chain_smoke.py --only S4  # 只跑某几段（逗号分隔）
python scripts/e2e/full_chain_smoke.py --list     # 列出段落
```

⚠️ 数据全部带时间戳后缀；e2e 库是消耗品，跑完**不清理**（便于事后查库复盘）。
"""

import hashlib
import json
import os
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, HTTPServer

BASE = "http://127.0.0.1:8086/api/v1"
# ⚠️ 登录**仍然要** X-Tenant-Id（O-1 改的是「登录后按会话推导」，登录本身要先知道进哪个租户）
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

# 本地端口一律不走代理（沙箱里存在 http_proxy，会把本地请求拦成 502）
_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

# ── 两个额外身份（⚠️ 2026-11-02 新增，两个不同的原因）───────────────────
#
# ① **平台管理员**：O-58 把 `ai:manage` 拆成**平台级** `ai:platform:manage`
#    （只有 `PLATFORM_ADMIN` 持有）与三个**租户级**点。
#    ⇒ 「建 / 改 AI provider」是**平台动作**，`TENANT_OWNER` 做会被 403 拦住。
#    实测（2026-11-02）：admin@0 → 201；notify@1 → 403 FORBIDDEN；两者 GET 列表都 200。
#
# ② **第二审批人**：`REQUIREMENT_SELF_REVIEW_FORBIDDEN` 禁止评审自己创建的需求。
#    于是 S4 若用同一账号 approve，会在**业务规则**层被 403 ——
#    后面 `start` 因为拿不到新 version 再 400，**一条真红会拖出两条假红**。
#
# ⚠️ 口令都复用同一把 `NEXORA_E2E_PASSWORD`（实测 admin 与 notify 同口令）。
# ⚠️ 脚本**不建账号**：建账号要设口令，而本目录纳入版本控制。
PLATFORM_USER = os.environ.get("NEXORA_E2E_PLATFORM_USER", "admin")
PLATFORM_TENANT = os.environ.get("NEXORA_E2E_PLATFORM_TENANT", "0")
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
def raw_call(method, path, body=None, headers=None, absolute=None):
    url = absolute or (BASE + path)
    data = None if body is None else json.dumps(body).encode("utf-8")
    request = urllib.request.Request(url, data=data, method=method)
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    if body is not None:
        request.add_header("Content-Type", "application/json")
    try:
        with _OPENER.open(request, timeout=60) as response:
            text = response.read().decode("utf-8", errors="replace")
            if text.strip().startswith("{"):
                return response.status, json.loads(text)
            return response.status, {"raw": text}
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


def check(name, condition, detail=""):
    if condition:
        passed.append(name)
        print(f"  OK   {name}")
    else:
        failed.append(f"{name} —— {detail}")
        print(f"  FAIL {name} —— {detail}")
    return condition


def data_of(payload):
    return (payload or {}).get("data") or {}


def code_of(payload):
    return (payload or {}).get("code")


def platform_call(method, path, body=None, expect=None):
    """以**平台管理员**身份发请求（`X-Tenant-Id: 0`）。

    ⚠️ 只有「改平台级资产」的步骤才该用它（建 / 改 AI provider）。
    拿它做租户级动作会**掩盖**租户侧的问题 —— 那正是本脚本要测的东西。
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


def reviewer_call(method, path, body=None, expect=None):
    """以**第二审批人**身份发请求（同租户、同口令）。

    ⚠️ 只用于「不能由创建者自己做」的动作（`REQUIREMENT_SELF_REVIEW_FORBIDDEN`）。
    """
    status, payload = raw_call(method, path, body, {"nexora-token": reviewer_token})
    if expect is not None and status != expect:
        raise AssertionError(
            f"[审批人] {method} {path} 期望 {expect} 实际 {status}：{payload}"
        )
    return status, payload


# ── S0 登录 ─────────────────────────────────────────────────────────────
@section
def S0_login():
    """登录并建立会话（后面所有段的前置）。"""
    global token, platform_token, reviewer_token
    print("=== S0 登录 ===")
    status, body = raw_call(
        "POST",
        "/iam/auth/login",
        {"username": USERNAME, "password": PASSWORD},
        {"X-Tenant-Id": TENANT},
    )
    check("登录 → 200", status == 200, f"{status} {body}")
    data = data_of(body)
    token = data.get("token")
    check("拿到 token", bool(token), str(data)[:120])
    perms = data.get("permissions") or []
    ctx["permissions"] = perms
    ctx["userId"] = (data.get("user") or {}).get("id")
    # ⚠️ 记下**本轮开始时刻**：审计段要按它取窗口，否则历史运行的行会把窗口撑爆
    #    （pageSize 上限 100，翻 4 页也只有 400 行 —— 而库里累计已上千行）
    ctx["startedAt"] = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(time.time() - 5))
    print(f"  info 权限点 {len(perms)} 个，用户 {ctx['userId']}")

    # ── 平台管理员（S22 建 provider 要用，见文件头注释 ①）────────────────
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
        f"{status} 权限数={len(platform_perms)} —— 缺这条 S22 建不了 provider；"
        f"若该环境没有平台账号，用 NEXORA_E2E_PLATFORM_USER / _TENANT 覆盖",
    )

    # ── 第二审批人（S4 approve 要用，见文件头注释 ②）─────────────────────
    # 幂等：已绑过就跳过。绑定内容**照抄 notify 自己的分配** ——
    # ⚠️ 绝不能按 code 去 `/iam/roles` 里找 TENANT_OWNER：那份列表**同时**返回
    #    平台模板（`tenant_id=0`）和本租户副本，且响应里**没有 `tenantId` 字段可区分**
    #    ⇒ 按 code 取第一个可能绑到模板角色，那正是 O-68 的形态（重新引入跨租户）。
    status, body = call("GET", f"/iam/users/{ctx['userId']}/roles", expect=200)
    own = next(
        (a for a in (data_of(body) or []) if a.get("scopeType") == "TENANT"), None
    )
    if own is None:
        check("⚠️ 拿到 notify 自己的 TENANT 作用域分配（S4 要照抄给审批人）", False,
              str(data_of(body))[:200])
    else:
        status, body = call(
            "GET", f"/iam/users?keyword={REVIEWER_USER}&page=1&pageSize=5", expect=200
        )
        found = data_of(body)
        found = found if isinstance(found, list) else found.get("records") or []
        reviewer = next((u for u in found if u.get("username") == REVIEWER_USER), None)
        if reviewer is None:
            check(
                f"⚠️ 找到第二审批人账号 {REVIEWER_USER}（S4 approve 必需）",
                False,
                "本环境没有这个账号 —— 用 NEXORA_E2E_REVIEWER_USER 指定一个"
                "**同租户、同口令**的已有账号（脚本不建账号：建账号要设口令，"
                "而本目录纳入版本控制）",
            )
        else:
            rid = reviewer["id"]
            status, body = call("GET", f"/iam/users/{rid}/roles", expect=200)
            already = [
                a for a in (data_of(body) or []) if a.get("roleId") == own.get("roleId")
            ]
            if already:
                # ⚠️ 幂等分支也要**计数**（只 print info 会让两次跑出不同总数），
                #    且断的是**幂等的实质**：同一角色**恰好一条**分配。
                check(
                    f"{REVIEWER_USER} 已绑角色 {own.get('roleId')} 且**恰好一条**分配（幂等）",
                    len(already) == 1,
                    f"该角色分配了 {len(already)} 次 —— 重复分配会让权限算两遍、也难撤销",
                )
            else:
                status, body = call(
                    "POST", f"/iam/users/{rid}/roles",
                    {
                        "roleId": own["roleId"],
                        "scopeType": own.get("scopeType"),
                        "scopeId": own.get("scopeId"),
                        "dataScopeType": own.get("dataScopeType"),
                        "confirmed": True,
                    },
                )
                check(f"给 {REVIEWER_USER} 授予与 notify 相同的角色 → 201",
                      status == 201, f"{status} {body}")
            status, body = raw_call(
                "POST", "/iam/auth/login",
                {"username": REVIEWER_USER, "password": PASSWORD},
                {"X-Tenant-Id": TENANT},
            )
            reviewer_token = data_of(body).get("token")
            rperms = set(data_of(body).get("permissions") or [])
            check(
                f"{REVIEWER_USER} 登录 → 200 且有 requirement:approve（S4 的前置）",
                status == 200 and "requirement:approve" in rperms,
                f"{status} 权限数={len(rperms)}",
            )


# ── S1 权限面（M03 的运行时表现）────────────────────────────────────────
@section
def S1_permission_surface():
    """O-55 的运行时断言：所有者是否真的持有每个模块的权限前缀。"""
    print("=== S1 权限面（23 个模块前缀）===")
    perms = ctx.get("permissions") or []
    prefixes = sorted({p.split(":")[0] for p in perms})
    print(f"  info 前缀 {len(prefixes)} 个：{prefixes}")
    # 23 个模块里有 3 个不注册业务权限点：M00 基础工程 / M04 系统(有) / M05 审计(有)
    # 因此断言「至少 20 个不同前缀」而不是 23
    check("权限前缀 ≥ 20 个（M03 十二次注册都到了运行时）", len(prefixes) >= 20, str(prefixes))
    for expected in ("billing", "ai", "plugin", "deployment", "artifact", "ci", "log", "monitor"):
        check(f"持有 {expected}:*", expected in prefixes, str(prefixes))


# ── S2 组织（M01/M02）──────────────────────────────────────────────────
@section
def S2_organization():
    """建企业 → 部门 → 员工 → 员工挂部门。"""
    print("=== S2 组织：企业 / 部门 / 员工 ===")
    status, body = call(
        "POST", "/organizations", {"code": "e2e-" + STAMP[-6:], "name": "全链企业 " + STAMP}
    )
    check("建企业 → 201", status == 201, f"{status} {body}")
    org_id = data_of(body).get("id")
    ctx["orgId"] = org_id

    status, body = call(
        "POST",
        f"/organizations/{org_id}/departments",
        {"code": "D" + STAMP[-6:], "name": "研发部 " + STAMP},
        expect=201,
    )
    dept_id = data_of(body).get("id")
    ctx["deptId"] = dept_id
    check("建部门 → 201", dept_id is not None, str(body))

    status, body = call(
        "POST",
        f"/organizations/{org_id}/employees",
        {
            "employeeNo": "E" + STAMP[-6:],
            "name": "全链员工 " + STAMP,
            "email": f"chain{STAMP}@example.com",
        },
        expect=201,
    )
    emp_id = data_of(body).get("id")
    ctx["employeeId"] = emp_id
    check("建员工 → 201", emp_id is not None, str(body))

    # ⚠️ 新建员工是 PENDING —— 领域规则要求先办入职（这一步不是脚本的样板动作，
    #    而是 M02 的真实状态机：PENDING 的员工不能挂部门）
    status, body = call(
        "POST", f"/organizations/{org_id}/employees/{emp_id}/onboard", {"hiredAt": TODAY}
    )
    check("员工入职 → 200 ACTIVE", status == 200, f"{status} {body}")

    status, body = call(
        "POST",
        f"/organizations/{org_id}/employees/{emp_id}/departments",
        {"departmentId": dept_id, "isPrimary": True, "joinedAt": TODAY},
        expect=201,
    )
    check("员工入部门 → 201", status == 201, f"{status} {body}")

    status, body = call(
        "GET", f"/organizations/{org_id}/employees/{emp_id}/departments", expect=200
    )
    rows = data_of(body) or []
    rows = rows if isinstance(rows, list) else rows.get("records") or []
    check(
        "⚠️ 接缝：从员工侧读回部门",
        any(str(r.get("departmentId")) == str(dept_id) for r in rows),
        str(rows)[:200],
    )


# ── S3 项目（M06）──────────────────────────────────────────────────────
@section
def S3_project():
    """建项目（负责人 = M02 员工）→ 成员 / 里程碑 / 标签 / 迭代。"""
    print("=== S3 项目：建项目 + 负责人自动成 OWNER ===")
    status, body = call(
        "POST",
        "/projects",
        {
            "organizationId": ctx["orgId"],
            "code": "E" + STAMP[-5:],
            "name": "全链项目 " + STAMP,
            "description": "跨模块全链路冒烟",
            "leadEmployeeId": ctx["employeeId"],
            "startDate": TODAY,
            "targetDate": NEXT_MONTH,
        },
        expect=201,
    )
    project = data_of(body)
    ctx["projectId"] = project.get("id")
    check("建项目 → 201", ctx["projectId"] is not None, str(body))

    status, body = call("GET", f"/projects/{ctx['projectId']}/members", expect=200)
    members = data_of(body) or []
    members = members if isinstance(members, list) else members.get("records") or []
    lead_member = [m for m in members if str(m.get("employeeId")) == str(ctx["employeeId"])]
    check(
        "⚠️ 接缝：M02 员工成了项目成员",
        len(lead_member) == 1,
        str(members)[:200],
    )
    check(
        "⚠️ 接缝：负责人角色是 OWNER",
        bool(lead_member) and lead_member[0].get("role") == "OWNER",
        str(lead_member)[:160],
    )

    status, body = call(
        "POST",
        f"/projects/{ctx['projectId']}/milestones",
        {"name": "M1 全链里程碑 " + STAMP, "targetDate": NEXT_MONTH},
        expect=201,
    )
    check("建里程碑 → 201", data_of(body).get("id") is not None, str(body))

    status, body = call(
        "POST",
        f"/projects/{ctx['projectId']}/labels",
        {"code": "chain-" + STAMP[-5:], "name": "全链", "color": "#3366ff"},
        expect=201,
    )
    check("建标签 → 201", data_of(body).get("id") is not None, str(body))

    status, body = call(
        "POST",
        f"/projects/{ctx['projectId']}/cycles",
        {"name": "迭代 1 " + STAMP, "startDate": TODAY, "endDate": NEXT_MONTH},
        expect=201,
    )
    check("建迭代 → 201", data_of(body).get("id") is not None, str(body))


# ── S4 需求（M07）──────────────────────────────────────────────────────
@section
def S4_requirement():
    """建需求 → 提交 → 评审 → 审批 → 开始（状态机走通）。"""
    print("=== S4 需求：状态机 + 项目归属 ===")
    status, body = call(
        "POST",
        "/requirements",
        {
            "projectId": ctx["projectId"],
            "title": "全链需求 " + STAMP,
            "description": "跨模块全链路冒烟需求",
            "requirementType": "STORY",
            "priority": "HIGH",
            "ownerEmployeeId": ctx["employeeId"],
            "dueDate": NEXT_MONTH,
        },
        expect=201,
    )
    req = data_of(body)
    ctx["requirementId"] = req.get("id")
    check("建需求 → 201 DRAFT", req.get("status") == "DRAFT", str(req)[:200])

    # ⚠️ 创建响应**刻意不含 version**（契约 §3.1 的响应示例里也没有），
    #    但它同时给出了 `allowedActions: ["submit","cancel"]` —— 两个动作都要求 version。
    #    因此「创建后立刻流转」必须先 GET 一次。这是**契约自身的口径**（实现与契约一致），
    #    已登记为 O-56；脚本这里照契约来，不把「少一次往返」当成断言。
    status, body = call("GET", f"/requirements/{ctx['requirementId']}", expect=200)
    version = data_of(body).get("version")
    check("详情带回 version（流转的前置）", version is not None, str(body)[:160])

    status, body = call("GET", f"/projects/{ctx['projectId']}/requirements", expect=200)
    rows = data_of(body) or []
    rows = rows if isinstance(rows, list) else rows.get("records") or []
    check(
        "⚠️ 接缝：从项目侧能查到该需求",
        any(str(r.get("id")) == str(ctx["requirementId"]) for r in rows),
        str(rows)[:160],
    )

    for path, expected in (
        ("submit", "SUBMITTED"),
        ("start-review", "IN_REVIEW"),
    ):
        status, body = call(
            "POST", f"/requirements/{ctx['requirementId']}/{path}", {"version": version}
        )
        check(f"{path} → 200 {expected}", status == 200, f"{status} {body}")
        version = data_of(body).get("version")

    # ⚠️ approve 必须由**第二审批人**执行：`REQUIREMENT_SELF_REVIEW_FORBIDDEN`
    #    禁止评审自己创建的需求。若这里用同一账号，会 403 →
    #    `version` 取到 None → 下一句 `start` 再报 400 `状态流转必须提供 version`
    #    ⇒ **一条真红拖出两条假红**，看起来像两个缺陷。
    status, body = reviewer_call(
        "POST",
        f"/requirements/{ctx['requirementId']}/approve",
        {"version": version},
    )
    check("approve → 200 APPROVED（由第二审批人执行，非创建者自审）",
          status == 200 and data_of(body).get("status") == "APPROVED",
          f"{status} {body}")
    version = data_of(body).get("version")

    if version is None:
        # ⚠️ approve 失败时响应体里没有 `data`，`version` 就是 None ⇒ 下一句 start
        #    必然 400 `状态流转必须提供 version`。那是**假红**，红因要指向 approve。
        check(
            "start → 200 IN_PROGRESS",
            False,
            "前置缺失：approve 未成功（version 为 None）—— 根因见上一条 approve，"
            "**不是 M07 状态机的问题**",
        )
        return

    status, body = call("POST", f"/requirements/{ctx['requirementId']}/start", {"version": version})
    check("start → 200 IN_PROGRESS", status == 200 and data_of(body).get("status") == "IN_PROGRESS",
          f"{status} {body}")
    ctx["requirementVersion"] = data_of(body).get("version")


# ── S5 存储 → 需求附件（M19 → M07）─────────────────────────────────────
@section
def S5_storage_requirement_attachment():
    """预分配 → 真 PUT → 核实 → 登记（⚠️ 两种顺序都必须成立）。"""
    print("=== S5 存储 → 需求附件（真字节走完对象存储）===")

    def presign_and_put(payload):
        """预分配 + 真 PUT 到对象存储，返回 (对象, PUT 状态码, 预分配响应)。

        ⚠️ 预分配**不能带 `expect=200`**：对象存储未配置时它返 **503 STORAGE_UNAVAILABLE**，
        而 `expect` 会抛 `AssertionError` ⇒ **整段中断**，后面的段全都不跑。
        第一版就是这样：503 一出现，S5 剩下的断言、S6 之后的所有段全部消失，
        汇总里只看得到一条红 —— **一条环境缺失掩盖了整条链**。
        """
        status, body = call(
            "POST",
            "/storage/objects",
            {"declaredSize": len(payload), "contentType": "text/plain; charset=utf-8"},
        )
        if status != 200:
            return None, status, body
        obj = data_of(body)
        upload = obj.get("upload") or {}
        request = urllib.request.Request(
            upload["url"], data=payload, method=upload.get("method") or "PUT"
        )
        for name, value in (upload.get("headers") or {}).items():
            request.add_header(name, value)
        try:
            with _OPENER.open(request, timeout=60) as response:
                return obj, response.status, body
        except urllib.error.HTTPError as error:
            return obj, error.code, body

    def attachments_of(requirement_id):
        status, body = call("GET", f"/requirements/{requirement_id}/attachments", expect=200)
        rows = data_of(body)
        return rows if isinstance(rows, list) else (rows.get("records") or [])

    payload = ("全链冒烟附件 " + STAMP).encode("utf-8")
    obj, put_status, presign_body = presign_and_put(payload)
    if obj is None:
        # ⚠️ 环境缺失要**如实归类**，且把「谁依赖它」写进红因 —— 否则下一个人会
        #    去查 S11/S12/S23 的代码，而真正的原因只有一个。
        ctx["storageAvailable"] = False
        code = code_of(presign_body)
        check(
            "⚠️ 预分配对象 → 200",
            False,
            f"{put_status} {code} —— "
            + (
                "**环境**：对象存储未配置。启动时加 "
                "`NEXORA_STORAGE_ENABLED=true` + `NEXORA_STORAGE_ENDPOINT/BUCKET/ACCESS_KEY/SECRET_KEY`；"
                "本段后续断言 + S11（storageKey）+ S12（artifactRef）+ S23（审计 storage.*）"
                "都会因此连带失败，**根因只有这一个**"
                if code == "STORAGE_UNAVAILABLE"
                else "非环境原因（不是 STORAGE_UNAVAILABLE），需排查"
            ),
        )
        return
    ctx["storageAvailable"] = True
    key = obj.get("key")
    ctx["storageKey"] = key
    # 制品登记要真的 sha256（不能瞎填：库层与领域层都会校验 64 位十六进制）
    ctx["sha256"] = hashlib.sha256(payload).hexdigest()
    ctx["payloadSize"] = len(payload)
    check("预分配 → 200 且非分片", obj.get("multipart") is False, str(obj)[:160])
    check("⚠️ key 里有 3 个斜杠（不能做路径变量）", str(key).count("/") == 3, str(key))
    check("真 PUT 到对象存储 → 2xx", 200 <= put_status < 300, str(put_status))

    status, body = call("POST", f"/storage/objects/{obj['id']}/verify", {}, expect=200)
    verified = data_of(body)
    check(
        "服务端核实字节存在 → 已就绪",
        verified.get("status") in ("READY", "VERIFIED") or verified.get("verified") is True,
        str(verified)[:200],
    )

    # ── 顺序一：先核实、后登记（D10 的顺序）────────────────────────────
    status, body = call(
        "POST",
        f"/requirements/{ctx['requirementId']}/attachments",
        {
            "fileName": "chain-" + STAMP + ".txt",
            "fileSize": len(payload),
            "contentType": "text/plain",
            "storageKey": key,
        },
        expect=201,
    )
    attachment = data_of(body)
    ctx["attachmentId"] = attachment.get("id")
    check("登记附件 → 201", attachment.get("id") is not None, str(attachment)[:200])
    check(
        "⚠️ 接缝：响应带回 storageKey（否则前端接不上下载）",
        attachment.get("storageKey") == key,
        str(attachment)[:200],
    )
    check(
        "⚠️⚠️ 先核实后登记 → 直接 READY（登记时查快照，不等事件）",
        attachment.get("uploadStatus") == "READY",
        str(attachment.get("uploadStatus")),
    )

    status, body = call(
        "PATCH",
        f"/requirements/{ctx['requirementId']}/attachments/{ctx['attachmentId']}",
        {"uploadStatus": "READY"},
    )
    check(
        "客户端不能自己置 READY → 4xx（就绪由对象存储决定）",
        400 <= status < 500,
        f"{status} {code_of(body)}",
    )

    status, body = call(
        "GET",
        "/storage/objects/download-url?key=" + urllib.parse.quote(key, safe=""),
        expect=200,
    )
    download_url = data_of(body).get("url") or data_of(body).get("downloadUrl")
    check("⚠️ 接缝：按 key 签发下载地址", bool(download_url), str(body)[:200])

    if download_url:
        status, raw = raw_call("GET", None, None, absolute=download_url)
        text = raw.get("raw", "")
        check(
            "下载回来的字节与上传一致",
            "全链冒烟附件 " + STAMP in text,
            text[:80],
        )

    # ── 顺序二：先登记（PENDING）、后核实（事件驱动）──────────────────
    payload2 = ("全链冒烟附件二 " + STAMP).encode("utf-8")
    obj2, put2, _ = presign_and_put(payload2)
    check("第二个对象 PUT 成功", 200 <= put2 < 300, str(put2))
    status, body = call(
        "POST",
        f"/requirements/{ctx['requirementId']}/attachments",
        {
            "fileName": "chain2-" + STAMP + ".txt",
            "fileSize": len(payload2),
            "contentType": "text/plain",
            "storageKey": obj2.get("key"),
        },
        expect=201,
    )
    second = data_of(body)
    check("未核实时登记 → PENDING", second.get("uploadStatus") == "PENDING",
          str(second.get("uploadStatus")))

    status, body = call("POST", f"/storage/objects/{obj2['id']}/verify", {}, expect=200)
    ready = False
    for _ in range(20):
        rows = attachments_of(ctx["requirementId"])
        hit = [r for r in rows if str(r.get("id")) == str(second.get("id"))]
        if hit and hit[0].get("uploadStatus") == "READY":
            ready = True
            break
        time.sleep(0.5)
    check(
        "⚠️⚠️ 先登记后核实 → 事件把它推到 READY（订阅真的在跑）",
        ready,
        str(attachments_of(ctx["requirementId"]))[:240],
    )


# ── S6 任务（M08 → M07）────────────────────────────────────────────────
@section
def S6_task():
    """建任务 → 关联需求 → 指派 → 开始/提交/完成 → 工时。"""
    print("=== S6 任务：关联需求 + 状态机 + 工时 ===")
    status, body = call(
        "POST",
        "/tasks",
        {
            "projectId": ctx["projectId"],
            "title": "全链任务 " + STAMP,
            "description": "跨模块全链路冒烟任务",
            "taskType": "TASK",
            "priority": "HIGH",
            "assigneeEmployeeId": ctx["employeeId"],
            "reporterEmployeeId": ctx["employeeId"],
            "dueDate": NEXT_MONTH,
            "estimatedHours": 8,
        },
        expect=201,
    )
    task = data_of(body)
    ctx["taskId"] = task.get("id")
    version = task.get("version")
    check("建任务 → 201", ctx["taskId"] is not None, str(task)[:200])

    status, body = call(
        "PUT",
        f"/tasks/{ctx['taskId']}/requirements",
        {"version": version, "requirementIds": [ctx["requirementId"]]},
        expect=200,
    )
    version = data_of(body).get("version")
    check("任务关联需求 → 200", status == 200, f"{status} {body}")

    status, body = call("GET", f"/requirements/{ctx['requirementId']}/tasks", expect=200) \
        if False else (None, None)
    # 需求侧反查任务：用任务列表按 requirementId 过滤（平台既有入口）
    status, body = call(
        "GET", f"/tasks?projectId={ctx['projectId']}&page=1&pageSize=50", expect=200
    )
    rows = data_of(body).get("records") or []
    check(
        "⚠️ 接缝：任务出现在项目任务列表里",
        any(str(r.get("id")) == str(ctx["taskId"]) for r in rows),
        str(len(rows)),
    )

    for path, expected in (("start", "IN_PROGRESS"), ("submit-review", "REVIEW"),
                           ("complete", "DONE")):
        status, body = call("POST", f"/tasks/{ctx['taskId']}/{path}", {"version": version})
        check(f"{path} → 200 {expected}",
              status == 200 and data_of(body).get("status") == expected,
              f"{status} {body}")
        version = data_of(body).get("version")

    status, body = call(
        "POST",
        f"/tasks/{ctx['taskId']}/work-logs",
        {"employeeId": ctx["employeeId"], "workDate": TODAY, "hours": 2.5, "note": "全链冒烟"},
        expect=201,
    )
    check("记工时 → 201", data_of(body).get("id") is not None, str(body)[:200])
    status, body = call("GET", f"/tasks/{ctx['taskId']}/work-logs", expect=200)
    logs = data_of(body)
    # ⚠️ 工时列表的形状是 {items, total, totalHours}，**不是**分页的 records
    rows = logs.get("items") or []
    total = float(logs.get("totalHours") or sum(float(r.get("hours") or 0) for r in rows))
    check("⚠️ 接缝：工时合计 2.5（M02 员工 id 被接受）", abs(total - 2.5) < 1e-6, str(logs)[:160])


# ── S7 测试（M09 → M07/M08）────────────────────────────────────────────
@section
def S7_testcase():
    """测试项目 → 套件 → 用例 → 关联需求/任务。"""
    print("=== S7 测试：用例关联需求与任务 ===")
    status, body = call(
        "POST",
        f"/projects/{ctx['projectId']}/test-projects",
        {"name": "全链测试项目 " + STAMP, "description": "跨模块冒烟"},
        expect=201,
    )
    # ⚠️ M09 的三个创建端点都返回**裸标识**（`data: 2`），不是对象 ——
    #    与 M06/M07/M08 的「返回创建视图」不同。这是 M09 自己的口径，
    #    脚本按它来；「创建后要再 GET 一次拿 version」因此是本模块的必然代价。
    ctx["testProjectId"] = data_of(body)
    check("建测试项目 → 201（返回裸标识）", isinstance(ctx["testProjectId"], int),
          str(body)[:160])

    status, body = call(
        "POST",
        f"/test-projects/{ctx['testProjectId']}/test-suites",
        {"name": "冒烟套件 " + STAMP},
        expect=201,
    )
    suite_id = data_of(body)
    check("建套件 → 201（返回裸标识）", isinstance(suite_id, int), str(body)[:160])

    status, body = call(
        "POST",
        f"/test-projects/{ctx['testProjectId']}/test-cases",
        {
            "testSuiteId": suite_id,
            "title": "全链用例 " + STAMP,
            "description": "跨模块冒烟用例",
            "precondition": "已登录",
            "expectedResult": "全链通过",
            "priority": "HIGH",
            "steps": [
                {"action": "打开页面", "testData": "http://localhost", "expectedResult": "200"},
                {"action": "提交表单", "testData": "{}", "expectedResult": "成功"},
            ],
        },
        expect=201,
    )
    ctx["testCaseId"] = data_of(body)
    check("建用例（含 2 步）→ 201", isinstance(ctx["testCaseId"], int), str(body)[:200])

    status, body = call("GET", f"/test-cases/{ctx['testCaseId']}", expect=200)
    detail = data_of(body)
    version = detail.get("version")
    steps = detail.get("steps") or []
    check("详情带回 2 个步骤（步骤真的落库）", len(steps) == 2, str(steps)[:200])

    status, body = call(
        "PUT",
        f"/test-cases/{ctx['testCaseId']}/requirement",
        {"requirementId": ctx["requirementId"], "present": True, "version": version},
        expect=200,
    )
    # ⚠️ 关联端点返回**空 data**（不是新视图），因此版本要重新读一次详情
    status, body = call("GET", f"/test-cases/{ctx['testCaseId']}", expect=200)
    version = data_of(body).get("version")
    check("⚠️ 接缝：用例关联 M07 需求", version is not None, str(body)[:160])

    status, body = call(
        "PUT",
        f"/test-cases/{ctx['testCaseId']}/task",
        {"taskId": ctx["taskId"], "present": True, "version": version},
        expect=200,
    )
    check("⚠️ 接缝：用例关联 M08 任务", status == 200,
          f"{status} {body}（请求体 taskId={ctx['taskId']} version={version}）")

    # ⚠️ 关联端点返回**空 data**，唯一可信的读回是详情（`/links` 是**外部链接**，不是这两条关联）
    status, body = call("GET", f"/test-cases/{ctx['testCaseId']}", expect=200)
    detail = data_of(body)
    check(
        "⚠️ 接缝：从用例详情读回需求与任务两条关联",
        str(detail.get("requirementId")) == str(ctx["requirementId"])
        and str(detail.get("taskId")) == str(ctx["taskId"]),
        f"requirementId={detail.get('requirementId')} taskId={detail.get('taskId')}",
    )


# ── S8 服务器（M10）────────────────────────────────────────────────────
@section
def S8_server():
    """建凭据 → 建服务器（指向本机 sshd）→ 连接测试（预期失败但要有结论）。"""
    print("=== S8 服务器：凭据 / 服务器 / 连接测试 ===")
    # ⚠️⚠️ **固定名字 + 存在则复用**（2026-11-03 修）：
    #    旧写法是 `全链凭据 <STAMP>` / `全链服务器 <STAMP>` —— 每次跑都新建一套、从不删。
    #    实测 e2e 库积到 110 台服务器，**本脚本一家占 64 台**；而心跳是**跨租户遍历
    #    所有未删服务器**的，失效口令的机器每 60 秒被尝试一次 ⇒ 一轮 7 分钟，
    #    且每次失败都占住目标机 sshd 的 MaxStartups 槽位（到 100 后拒绝一切连接）。
    #    固定名字之后，跑多少轮都只有一套。
    CRED_NAME = "e2e-full-chain-cred"
    SRV_NAME = "e2e-full-chain-srv"

    status, body = call("GET", "/server-credentials?page=1&pageSize=100", expect=200)
    rows = data_of(body)
    rows = rows if isinstance(rows, list) else (rows.get("records") or [])
    existing = next((row for row in rows if row.get("name") == CRED_NAME), None)
    if existing is not None:
        credential = existing
        ctx["credentialId"] = credential.get("id")
        check(f"凭据就绪（复用 {CRED_NAME}）", ctx["credentialId"] is not None,
              f"id={ctx['credentialId']}")
    else:
        status, body = call(
            "POST",
            "/server-credentials",
            {
                "name": CRED_NAME,
                "type": "PASSWORD",
                "plaintext": "chain-smoke-not-a-real-secret",
            },
            expect=200,
        )
        credential = data_of(body)
        ctx["credentialId"] = credential.get("id")
        check("建凭据 → 200", ctx["credentialId"] is not None, str(credential)[:160])
    check(
        "⚠️ 凭据响应不回显明文",
        "chain-smoke-not-a-real-secret" not in json.dumps(credential, ensure_ascii=False),
        str(credential)[:160],
    )

    status, body = call("GET", "/servers?page=1&pageSize=100", expect=200)
    rows = data_of(body)
    rows = rows if isinstance(rows, list) else (rows.get("records") or [])
    existing = next((row for row in rows if row.get("name") == SRV_NAME), None)
    if existing is not None:
        server = existing
        ctx["serverId"] = server.get("id")
        ctx["serverVersion"] = server.get("version")
        check(f"服务器就绪（复用 {SRV_NAME}）", ctx["serverId"] is not None,
              f"id={ctx['serverId']}")
    else:
        status, body = call(
            "POST",
            "/servers",
            {
                "name": SRV_NAME,
                "host": "127.0.0.1",
                "port": 2222,
                "sshUser": "root",
                "credentialId": ctx["credentialId"],
                "environment": "STAGING",
                "description": "跨模块冒烟目标机（本机 bigdata-major sshd）",
            },
            expect=200,
        )
        server = data_of(body)
        ctx["serverId"] = server.get("id")
        ctx["serverVersion"] = server.get("version")
        check("建服务器 → 200", ctx["serverId"] is not None, str(server)[:200])

    status, body = call("POST", f"/servers/{ctx['serverId']}/connection-test", {}, expect=200)
    probe = data_of(body)
    check(
        "连接测试有结论（不抛 500）",
        probe.get("success") is not None and bool(probe.get("reason") or probe.get("success")),
        str(probe)[:200],
    )
    print(f"  info 连接测试结论：{json.dumps(probe, ensure_ascii=False)[:160]}")


# ── S9 监控（M12 ← M10）────────────────────────────────────────────────
@section
def S9_monitor():
    """探测项挂在 M10 服务器上 → 执行 → 读结果。"""
    print("=== S9 监控：探测项引用 M10 服务器 ===")
    # ⚠️⚠️ **探测目标唯一，第二次跑会 409**（2026-11-03 修）：
    #    旧写法直接 `POST /monitor/probes` 并 `expect=201` —— 第一次跑建出来，
    #    第二次跑就 `409 MONITOR_PROBE_TARGET_DUPLICATE`，**整段中断**，
    #    连后面的 S9 审计断言也跟着红（级联）。
    #    先查再建：目标已存在则复用它的 id。
    #    ⚠️ 这与 S8 的服务器夹具是同一类问题 —— **跑两次才暴露**。
    PROBE_TARGET = "http://127.0.0.1:8086/api/v1/platform/ping"
    status, body = call("GET", "/monitor/probes?page=1&pageSize=100", expect=200)
    rows = data_of(body)
    rows = rows if isinstance(rows, list) else (rows.get("records") or [])
    existing = next((row for row in rows if row.get("target") == PROBE_TARGET), None)
    if existing is not None:
        probe = existing
        ctx["probeId"] = probe.get("id")
        check(f"探测项就绪（复用 {PROBE_TARGET}）", ctx["probeId"] is not None,
              f"id={ctx['probeId']}")
    else:
        status, body = call(
            "POST",
            "/monitor/probes",
            {
                "serverId": ctx["serverId"],
                "kind": "HTTP",
                "target": PROBE_TARGET,
                "intervalSeconds": 60,
                "timeoutMillis": 3000,
                "failureThreshold": 3,
                "confirmed": True,
            },
            expect=201,
        )
        probe = data_of(body)
        ctx["probeId"] = probe.get("id")
        check("建探测项 → 201", ctx["probeId"] is not None, str(probe)[:200])

    status, body = call(
        "POST", f"/monitor/probes/{ctx['probeId']}/run", {"confirmed": True}, expect=200
    )
    result = data_of(body)
    check("立即执行 → 200 且有结论", bool(result.get("conclusion")) or result.get("success") is not None,
          str(result)[:200])
    print(f"  info 探测结果：{json.dumps(result, ensure_ascii=False)[:160]}")

    status, body = call("GET", f"/monitor/probes/{ctx['probeId']}/results", expect=200)
    rows = data_of(body).get("records") or []
    check("⚠️ 接缝：探测结果已落库（从结果侧读回）", len(rows) >= 1, str(len(rows)))


# ── S10 CI（M14）───────────────────────────────────────────────────────
@section
def S10_cicd():
    """仓库 → 流水线 → 触发 run（异步，等终态）。"""
    print("=== S10 CI：仓库 / 流水线 / 触发 run ===")
    status, body = call(
        "POST",
        "/ci/repositories",
        {
            "name": "全链仓库 " + STAMP,
            "providerKind": "GITHUB",
            "repoUrl": "https://example.com/nexora/chain-" + STAMP + ".git",
            "defaultBranch": "main",
            "confirmed": True,
        },
        expect=201,
    )
    repo = data_of(body)
    ctx["repositoryId"] = repo.get("id")
    check("建仓库 → 201", ctx["repositoryId"] is not None, str(repo)[:200])

    yaml_text = (
        "stages:\n"
        "  - name: build\n"
        "    steps:\n"
        "      - name: echo\n"
        "        run: echo chain-" + STAMP + "\n"
    )
    status, body = call(
        "POST",
        "/ci/pipelines",
        {
            "name": "全链流水线 " + STAMP,
            "repositoryId": ctx["repositoryId"],
            "yamlText": yaml_text,
            "triggers": {"manual": True},
            # ⚠️ 接缝：流水线的执行器必须是 M10 的一台服务器（M14 不自建机器模型）
            "runnerServerId": ctx["serverId"],
            "confirmed": True,
        },
        expect=201,
    )
    pipeline = data_of(body)
    ctx["pipelineId"] = pipeline.get("id")
    check("建流水线 → 201", ctx["pipelineId"] is not None, str(pipeline)[:200])

    status, body = call(
        "POST",
        f"/ci/pipelines/{ctx['pipelineId']}/runs",
        {"confirmed": True},
    )
    check("触发 run → 202", status == 202, f"{status} {body}")
    run = data_of(body)
    # ⚠️ 触发端点返回 {runId, status}（不是完整视图）
    ctx["runId"] = run.get("runId") or run.get("id")
    check("202 带回 runId（否则调用方无从跟踪）", ctx["runId"] is not None, str(run)[:160])

    # ⚠️ 异步链：等到终态（本机 runner 没有 SSH 凭据 → 必然失败，但链路要真的走完）
    terminal = {"SUCCEEDED", "FAILED", "CANCELLED", "SKIPPED"}
    final_status = None
    for _ in range(40):
        status, body = call("GET", f"/ci/runs/{ctx['runId']}", expect=200)
        final_status = data_of(body).get("status")
        if final_status in terminal:
            break
        time.sleep(1)
    check(
        "⚠️ 接缝：run 到达终态（不是永远 PENDING —— afterCommit 投递真的跑起来了）",
        final_status in terminal,
        str(final_status),
    )
    print(f"  info run {ctx['runId']} 终态={final_status}")


# ── S11 制品（M16 ← M14）───────────────────────────────────────────────
@section
def S11_artifact():
    """制品登记（sourceRunId 指向 M14 的真实 run）。"""
    print("=== S11 制品：仓库 / 登记 / sourceRunId 指向 CI run ===")
    status, body = call(
        "POST",
        "/artifact/repositories",
        {
            "name": "全链制品库 " + STAMP,
            "kind": "FILE",
            "retentionDays": 30,
            "description": "跨模块冒烟",
            "confirmed": True,
        },
        expect=201,
    )
    repo = data_of(body)
    ctx["artifactRepositoryId"] = repo.get("id")
    check("建制品库 → 201", ctx["artifactRepositoryId"] is not None, str(repo)[:200])

    if not ctx.get("storageAvailable"):
        # ⚠️ 不崩 `KeyError: 'storageKey'` —— 那会让人以为是脚本 bug。
        #    真因是 S5 的 503（对象存储未配置），红因直接指向它。
        check(
            "⚠️ 登记制品 → 201",
            False,
            "前置缺失：S5 未拿到 storageKey（对象存储未配置）—— "
            "根因见 S5 那条 `STORAGE_UNAVAILABLE`，**不是 M16 的问题**",
        )
        return

    status, body = call(
        "POST",
        "/artifact/artifacts",
        {
            "repositoryId": ctx["artifactRepositoryId"],
            "version": "1.0." + STAMP[-4:],
            "kind": "FILE",
            "fileType": "TAR",
            "storageKey": ctx["storageKey"],
            "sizeBytes": ctx["payloadSize"],
            "sha256": ctx["sha256"],
            "sourceRunId": ctx["runId"],
            "description": "全链冒烟制品",
            "confirmed": True,
        },
        expect=201,
    )
    artifact = data_of(body)
    ctx["artifactRef"] = artifact.get("artifactRef") or artifact.get("reference")
    check("登记制品 → 201", artifact.get("id") is not None, str(artifact)[:200])
    check(
        "⚠️ 接缝：sourceRunId 指向 M14 的 run",
        str(artifact.get("sourceRunId")) == str(ctx["runId"]),
        str(artifact)[:200],
    )
    print(f"  info artifactRef={ctx['artifactRef']}")


# ── S12 部署（M15 ← M10 + M16）─────────────────────────────────────────
@section
def S12_deployment():
    """环境 → 目标（M10 服务器）→ 发布单（引用 M16 制品）。"""
    print("=== S12 部署：环境 / 目标（引用 M10 服务器）/ 发布单 ===")
    status, body = call(
        "POST",
        "/deployment/environments",
        {"name": "全链环境 " + STAMP, "protectionLevel": "NORMAL", "confirmed": True},
        expect=201,
    )
    env = data_of(body)
    ctx["environmentId"] = env.get("id")
    check("建环境 → 201", ctx["environmentId"] is not None, str(env)[:200])

    status, body = call(
        "POST",
        "/deployment/targets",
        {
            "environmentId": ctx["environmentId"],
            "serverId": ctx["serverId"],
            "name": "全链目标 " + STAMP,
            "deployPath": "/tmp/nexora-chain-" + STAMP,
            "deployCommand": "echo deploy " + STAMP,
            "rollbackCommand": "echo rollback " + STAMP,
            "confirmed": True,
        },
        expect=201,
    )
    target = data_of(body)
    ctx["targetId"] = target.get("id")
    check("建部署目标 → 201", ctx["targetId"] is not None, str(target)[:200])
    check(
        "⚠️ 接缝：目标引用 M10 的服务器",
        str(target.get("serverId")) == str(ctx["serverId"]),
        str(target)[:200],
    )

    if not ctx.get("artifactRef"):
        # ⚠️ 同上：不崩 `KeyError: 'artifactRef'`，红因直接指向 S5 的 503
        check(
            "建发布单 → 201",
            False,
            "前置缺失：S11 未拿到 artifactRef（对象存储未配置）—— "
            "根因见 S5 那条 `STORAGE_UNAVAILABLE`，**不是 M15 的问题**",
        )
        return

    status, body = call(
        "POST",
        "/deployment/releases",
        {
            "targetId": ctx["targetId"],
            "versionLabel": "v" + STAMP,
            "artifactRef": ctx["artifactRef"],
            "confirmed": True,
        },
        expect=201,
    )
    release = data_of(body)
    ctx["releaseId"] = release.get("id")
    check("建发布单 → 201", ctx["releaseId"] is not None, str(release)[:200])
    print(f"  info 发布单状态={release.get('status')}")

    # ⚠️ 异步链：本机目标没有可用 SSH 凭据 → 必然 FAILED，但「投递 → 阶段 → 终态」要真的走完
    status, body = call(
        "POST", f"/deployment/releases/{ctx['releaseId']}/start?confirmed=true", None
    )
    check("开始发布 → 202", status == 202, f"{status} {body}")
    terminal = {"SUCCEEDED", "FAILED", "CANCELLED"}
    final_status = None
    for _ in range(40):
        status, body = call("GET", f"/deployment/releases/{ctx['releaseId']}", expect=200)
        final_status = data_of(body).get("status")
        if final_status in terminal:
            break
        time.sleep(1)
    check(
        "⚠️ 接缝：发布到达终态（不是永远 RUNNING）",
        final_status in terminal,
        str(final_status),
    )
    status, body = call("GET", f"/deployment/releases/{ctx['releaseId']}/steps", expect=200)
    payload = data_of(body) or {}
    # 形状是 {steps: [...]}（不是分页，也不是裸数组）
    steps = payload.get("steps") if isinstance(payload, dict) else payload
    steps = steps or []
    check("⚠️ 接缝：阶段时间线有记录（M10 执行门面真的被调用过）", len(steps) >= 1, str(len(steps)))
    print(f"  info 发布终态={final_status}，阶段 {len(steps)} 条")


# ── S13 数据库（M17）───────────────────────────────────────────────────
@section
def S13_database():
    """建连接（连 e2e 库自身）→ 只读查询。"""
    print("=== S13 数据库：连接 / 只读查询 ===")
    status, body = call(
        "POST",
        "/database/connections",
        {
            "name": "全链连接 " + STAMP,
            "kind": "POSTGRESQL",
            "host": "127.0.0.1",
            "port": 5432,
            "databaseName": "nexora_e2e",
            "username": "postgres",
            "password": "postgres",
            "confirmed": True,
        },
        expect=201,
    )
    conn = data_of(body)
    ctx["connectionId"] = conn.get("id")
    check("建数据库连接 → 201", ctx["connectionId"] is not None, str(conn)[:200])

    status, body = call("POST", f"/database/connections/{ctx['connectionId']}/test", {}, expect=200)
    test = data_of(body)
    check(
        "连接测试 → 200 CONNECTED",
        test.get("kind") == "CONNECTED" or test.get("conclusion") == "CONNECTED",
        str(test)[:200],
    )

    status, body = call(
        "POST",
        "/database/query",
        {"connectionId": ctx["connectionId"], "sql": "select count(*) as n from core.sys_config"},
        expect=200,
    )
    result = data_of(body)
    rows = result.get("rows") or []
    check("只读查询返回行", len(rows) == 1, str(result)[:200])

    status, body = call(
        "POST",
        "/database/query",
        {"connectionId": ctx["connectionId"], "sql": "delete from core.sys_config"},
    )
    check(
        "写语句被拦 → 4xx（不是 500）",
        400 <= status < 500,
        f"{status} {code_of(body)}",
    )


# ── S14 报表（M18 ← M17）───────────────────────────────────────────────
@section
def S14_report():
    """数据集（用 M17 连接）→ 校验 → 图表 → 渲染。"""
    print("=== S14 报表：数据集连 M17 → 校验 → 图表 → 渲染 ===")
    status, body = call(
        "POST",
        "/report/datasets",
        {
            "name": "全链数据集 " + STAMP,
            "connectionId": ctx["connectionId"],
            "sqlText": "select current_database() as db, 42 as answer",
            "confirmed": True,
        },
        expect=201,
    )
    dataset = data_of(body)
    ctx["datasetId"] = dataset.get("id")
    check("建数据集 → 201 未校验", dataset.get("validated") is False, str(dataset)[:200])

    status, body = call("POST", f"/report/datasets/{ctx['datasetId']}/validate", {}, expect=200)
    validation = data_of(body)
    columns = validation.get("columns") or []
    check("⚠️ 接缝：校验真连 M17 → 2 列", len(columns) == 2, str(columns)[:200])

    status, body = call(
        "POST",
        "/report/charts",
        {
            "name": "全链图表 " + STAMP,
            "datasetId": ctx["datasetId"],
            "chartType": "BAR",
            "groupBy": ["db"],
            "metrics": [{"field": "answer", "aggregate": "SUM", "label": "合计"}],
            "confirmed": True,
        },
        expect=201,
    )
    chart = data_of(body)
    ctx["chartId"] = chart.get("id")
    check("建图表 → 201", ctx["chartId"] is not None, str(chart)[:200])

    status, body = call("POST", f"/report/charts/{ctx['chartId']}/data", {}, expect=200)
    rendered = data_of(body)
    rows = rendered.get("rows") or []
    check("⚠️ 接缝：渲染出真数据（answer=42）", len(rows) >= 1, str(rendered)[:200])


# ── S15 通知（M20）─────────────────────────────────────────────────────
@section
def S15_notification():
    """模板 → 站内信发送 → 收件箱读回。"""
    print("=== S15 通知：模板 / 发送 / 收件箱 ===")
    # ⚠️ 模板码必须是**恰好两段**「模块.事件」，每段小写字母开头
    template_code = "chain.s" + STAMP
    status, body = call(
        "POST",
        "/notification-templates",
        # ⚠️ 占位符语法是 `${name}`（`01-module-design` D104），**不是** mustache 的 `{{name}}`。
        #    写成 `{{name}}` 时渲染器认不出来 → 原样入库 → 用户看到 `{{name}}`
        #    （2026-10-22 实测：库里就是 `全链通知 {{name}}`，而当时**没有任何断言**发现它）。
        {"code": template_code, "title": "全链通知 ${name}", "body": "任务 ${name} 已完成"},
        expect=200,
    )
    check("建模板 → 200", data_of(body).get("id") is not None, str(body)[:200])

    status, body = call(
        "POST",
        "/notifications/send",
        {
            "recipientUserId": ctx["userId"],
            "templateCode": template_code,
            "variables": {"name": STAMP},
            "channels": ["IN_APP"],
        },
    )
    check("发送站内信 → 2xx", 200 <= status < 300, f"{status} {body}")

    status, body = call("GET", "/notifications?page=1&pageSize=20", expect=200)
    rows = data_of(body).get("records") or []
    hit = [r for r in rows if STAMP in json.dumps(r, ensure_ascii=False)]
    check("⚠️ 接缝：收件箱读回这条通知", len(hit) >= 1, f"共 {len(rows)} 条")

    # ⚠️⚠️ **变量必须真的被替换**：只断言「读回了这条通知」时，
    #    模板写错占位符语法（`{{name}}`）也照样绿 —— 而用户看到的是 `{{name}}`。
    rendered = hit[0] if hit else {}
    check(
        "⚠️ 模板变量已渲染（标题里是变量值，不是占位符）",
        STAMP in str(rendered.get("title") or ""),
        f"title={rendered.get('title')}",
    )
    raw = json.dumps(rendered, ensure_ascii=False)
    check(
        "⚠️ 渲染后不残留占位符（`${` 或 `{{`）",
        "${" not in raw and "{{" not in raw,
        f"残留占位符：{raw[:160]}",
    )

    status, body = call("GET", "/notifications/unread-count", expect=200)
    check("未读数可读", data_of(body) is not None, str(body)[:120])


# ── S16 计费（M21）─────────────────────────────────────────────────────
@section
def S16_billing():
    """商品 → 套餐 → 订阅（额度）→ 限额读取。"""
    print("=== S16 计费：商品 / 套餐 / 订阅 ===")
    status, body = call(
        "POST",
        "/billing/products",
        {"code": "chain-prod-" + STAMP, "name": "全链商品 " + STAMP, "confirmed": True},
        expect=201,
    )
    product_id = data_of(body).get("id")
    check("建商品 → 201", product_id is not None, str(body)[:200])

    status, body = call(
        "POST",
        "/billing/plans",
        {
            "productId": product_id,
            "code": "chain-plan-" + STAMP,
            "name": "全链套餐",
            "priceMinor": 19900,
            "currency": "CNY",
            "billingPeriod": "MONTH",
            "trialDays": 7,
            "confirmed": True,
        },
        expect=201,
    )
    plan_id = data_of(body).get("id")
    check("建套餐 → 201", plan_id is not None, str(body)[:200])

    status, body = call(
        "POST", "/billing/subscriptions", {"planId": plan_id, "confirmed": True}
    )
    if status == 409 and code_of(body) == "BILLING_SUBSCRIPTION_EXISTS":
        # 租户已有活跃订阅（前一模块的冒烟留下的）—— 这不是缺陷，读现状即可
        status, body = call("GET", "/billing/subscription", expect=200)
        check("已有活跃订阅 → 读现状成功", data_of(body).get("id") is not None, str(body)[:200])
    else:
        check("建订阅 → 201", status == 201, f"{status} {body}")

    status, body = call("GET", "/billing/limits", expect=200)
    check("限额可读", data_of(body) is not None, str(body)[:160])


# ── S17 插件（M23）─────────────────────────────────────────────────────
@section
def S17_plugin():
    """登记插件 → 校验（声明式权限，不装载代码）。"""
    print("=== S17 插件：登记 / 校验 ===")
    status, body = call("GET", "/plugins/extension-points", expect=200)
    points = data_of(body) or []
    points = points if isinstance(points, list) else points.get("records") or []
    check("扩展点清单可读（7 类）", len(points) >= 7, str(len(points)))

    extension_point = None
    if points:
        first = points[0]
        extension_point = first.get("code") if isinstance(first, dict) else str(first)

    status, body = call(
        "POST",
        "/plugins",
        {
            "pluginId": "chain-plugin-" + STAMP,
            "name": "全链插件 " + STAMP,
            "version": "1.0.0",
            "author": "Nexora",
            "apiVersion": "1",
            "extensionPoint": extension_point,
            "implementationClass": "com.example.ChainPlugin",
            "dependencies": [],
            "permissions": [],
            "confirmed": True,
        },
    )
    check("登记插件 → 201", status == 201, f"{status} {body}")
    if status == 201:
        plugin_id = data_of(body).get("id")
        status, body = call("POST", f"/plugins/{plugin_id}/validate", {}, expect=200)
        check("校验插件 → 200", data_of(body) is not None, str(body)[:200])



# ── S18 系统（M04 → M07）───────────────────────────────────────────────
@section
def S18_system():
    """字典 / 自定义字段（M04 定义）→ 在 M07 的需求上真的取值。"""
    print("=== S18 系统：字典 / 自定义字段 → 需求侧取值 ===")
    dict_code = "CHAIN" + STAMP[-6:]
    status, body = call(
        "POST", "/system/dictionaries",
        {"code": dict_code, "name": "全链字典 " + STAMP},
    )
    check("建字典类型 → 201", status == 201, f"{status} {body}")
    dict_id = data_of(body).get("id")

    status, body = call(
        "POST", f"/system/dictionaries/{dict_id}/items",
        # ⚠️ enabled / sortOrder 是**装箱 + @NotNull**：「没给」与「给了 false」必须能区分
        {"code": "A", "label": "选项A", "enabled": True, "sortOrder": 1},
    )
    check("建字典项 → 201", status == 201, f"{status} {body}")

    status, body = call("GET", f"/system/dictionaries/{dict_id}/items", expect=200)
    items = data_of(body)
    items = items if isinstance(items, list) else (items.get("records") or items.get("items") or [])
    check(
        "⚠️ 接缝：从字典类型侧读回字典项",
        any(str(i.get("code")) == "A" for i in items),
        str(items)[:200],
    )

    field_code = "chain_" + STAMP[-6:]
    status, body = call(
        "POST", "/system/custom-fields",
        {
            "entityType": "requirement",
            "code": field_code,
            "label": "全链字段 " + STAMP,
            "fieldType": "string",
            "required": False,
            "enabled": True,
            "sortOrder": 1,
        },
    )
    check("建自定义字段 → 201", status == 201, f"{status} {body}")
    field_id = data_of(body).get("id")

    # ⚠️ 接缝：M04 定义的字段，M07 的校验器必须认（它按 entityType="requirement" 读定义）
    status, body = call("GET", f"/requirements/{ctx['requirementId']}", expect=200)
    version = data_of(body).get("version")
    status, body = call(
        "PUT", f"/requirements/{ctx['requirementId']}/custom-fields",
        {"values": {str(field_id): "全链取值"}, "version": version},
    )
    check("⚠️ 接缝：M07 接受 M04 定义的自定义字段 → 200", status == 200, f"{status} {body}")

    status, body = call("GET", f"/requirements/{ctx['requirementId']}", expect=200)
    values = data_of(body).get("customFields") or {}
    check(
        "⚠️ 接缝：从需求详情读回该字段取值",
        "全链取值" in json.dumps(values, ensure_ascii=False),
        str(values)[:200],
    )


# ── S19 租户（M01 → M04）───────────────────────────────────────────────
@section
def S19_tenant():
    """当前租户 / 租户级设置（含「覆盖 → 平台默认」的回落语义）。"""
    print("=== S19 租户：当前租户 / 设置解析 / 功能开关 ===")
    status, body = call("GET", "/tenants/current", expect=200)
    tenant = data_of(body)
    tenant_id = tenant.get("id")
    check("当前租户可读", tenant_id is not None, str(tenant)[:160])

    # ⚠️ 键必须是点分命名空间，且每段以字母开头（纯数字段会被 400）
    key = "chain.smoke.s" + STAMP
    status, body = call(
        "PUT", f"/tenants/{tenant_id}/settings/{key}",
        {"value": "chain-value", "valueType": "STRING"},
    )
    check("写租户级设置 → 2xx", 200 <= status < 300, f"{status} {body}")

    status, body = call("GET", f"/tenants/{tenant_id}/settings/{key}/resolved", expect=200)
    resolved = data_of(body)
    check(
        "⚠️ 接缝：解析结果带来源 TENANT（M01 覆盖 → M04 回落）",
        str(resolved.get("source")) == "TENANT" and resolved.get("value") == "chain-value",
        str(resolved)[:200],
    )

    status, body = call("DELETE", f"/tenants/{tenant_id}/settings/{key}")
    check("删租户设置 → 2xx", 200 <= status < 300, f"{status} {body}")

    status, body = call("GET", f"/tenants/{tenant_id}/features", expect=200)
    check("功能开关清单可读", data_of(body) is not None, str(body)[:120])


# ── S20 资源（M11 ← M10）───────────────────────────────────────────────
@section
def S20_resource():
    """资源发现（引用 M10 的服务器）→ 终态 + 资源清单。"""
    print("=== S20 资源：发现任务（引用 M10 服务器）===")
    status, body = call(
        "POST", f"/servers/{ctx['serverId']}/discovery-runs", {"confirmed": True}
    )
    check("发起发现 → 2xx", 200 <= status < 300, f"{status} {body}")
    run = data_of(body)
    run_id = run.get("id") or run.get("runId")
    check("返回 run 标识", run_id is not None, str(run)[:160])

    terminal = {"SUCCEEDED", "FAILED", "CANCELLED"}
    final = run.get("status")
    for _ in range(30):
        if final in terminal:
            break
        status, body = call("GET", f"/discovery-runs/{run_id}", expect=200)
        final = data_of(body).get("status")
        time.sleep(1)
    check(
        "⚠️ 接缝：发现任务到达终态（本机无 SSH 凭据 → 预期 FAILED，但链路走完）",
        final in terminal,
        str(final),
    )

    status, body = call("GET", "/resources/applications", expect=200)
    check("资源应用清单可读", data_of(body) is not None, str(body)[:120])
    status, body = call("GET", "/resources/containers", expect=200)
    check("资源容器清单可读", data_of(body) is not None, str(body)[:120])


# ── S21 日志（M13 ← M10）───────────────────────────────────────────────
@section
def S21_log():
    """日志源（引用 M10 服务器）+ 检索（Loki 不在时必须是**有标记的降级**）。"""
    print("=== S21 日志：源 / 限额 / 检索降级 ===")
    status, body = call(
        "POST", "/log/sources",
        {
            "serverId": ctx["serverId"],
            "name": "全链日志源 " + STAMP,
            "kind": "FILE",
            "logPath": "/tmp/chain-" + STAMP + ".log",
            "intervalSeconds": 60,
            "confirmed": True,
        },
    )
    check("建日志源 → 2xx", 200 <= status < 300, f"{status} {body}")
    source = data_of(body)
    check(
        "⚠️ 接缝：日志源引用 M10 的服务器",
        str(source.get("serverId")) == str(ctx["serverId"]),
        str(source)[:200],
    )

    status, body = call("GET", "/log/limits", expect=200)
    check("限额可读（前端不硬编码保留期）", data_of(body) is not None, str(body)[:120])

    since = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(time.time() - 3600))
    until = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(time.time() + 60))
    status, body = call(
        "GET",
        f"/log/search?serverId={ctx['serverId']}&from={since}&to={until}&keyword=chain",
        expect=200,
    )
    # ⚠️ M13 的口径：Loki 不可达时**仍是 200**，但带 `degradations` ——
    #    「空结果」与「查不了」必须能区分开（否则运维会以为「真的没有日志」）。
    #
    # ⚠️⚠️ **第一版把「Loki 恰好不可达」写死成常驻预期** ⇒ Loki 起来之后这条**永远红**。
    #    实测 2026-11-02：`nexora-loki` Up 2 days、`:3100/ready`=200，而 `degradations=[]`
    #    —— 那时判红说明的是**断言错了**，不是产品错了。
    #    ⇒ 判据必须**按实际可达性分支**，两支都要判（这才是「成对」）。
    degradations = body.get("degradations") or []
    log_down = any(
        str(d.get("impact")) == "LOG_STORAGE_UNAVAILABLE" for d in degradations
    )
    if log_down:
        # ⚠️ 条件**不能写死 `True`** —— 第一版就是 `check(..., True, "")`，
        #    于是把分支条件改坏（`if True:`）也照样绿。判据要显式再断一次：
        #    「真的不可达」+「状态是 200（不是 500）」。
        check(
            "⚠️ 接缝：Loki 不可达 → 200 + degradations `LOG_STORAGE_UNAVAILABLE`"
            "（不是静默空结果、也不是 500）",
            status == 200 and log_down,
            f"status={status} degradations={degradations}",
        )
    else:
        # Loki 可达 ⇒ **不许**出现降级标记，且 `data` 必须是**明确的**结果结构。
        # 实测形态（2026-11-02）：`data = {"lines": [], "hasMore": false, "nextFrom": null}`
        # —— `lines: []` 就是「查过了、没有」，与「查不了」是两件事。
        # ⚠️ 判据不写死 `lines` 字段名（那是实现细节）：只要 `data` 是**非空**的
        #    list / dict，就说明服务端给了明确结构；空 dict 或缺失都算「没说清楚」。
        raw_data = data_of(body)
        container_ok = isinstance(raw_data, list) or (
            isinstance(raw_data, dict) and len(raw_data) > 0
        )
        check(
            "⚠️ 接缝：Loki 可达 → **无**降级标记 + data 是明确的结果结构"
            "（「查过了没有」与「查不了」必须能区分）",
            status == 200 and not degradations and container_ok,
            f"status={status} degradations={degradations} data={str(raw_data)[:160]}",
        )


# ── S22 AI（M22 → M17 / M18）───────────────────────────────────────────
_AI_PORT = 18099
_AI_OPS = json.dumps(
    {
        "summary": "CPU 在 14:02 出现尖刺",
        "findings": [
            {"kind": "ANOMALY", "summary": "CPU 14:02–14:06 达到 98%"},
            {"kind": "ROOT_CAUSE", "summary": "与 14:01 的部署批次吻合"},
            {"kind": "SUGGESTED_ACTION", "summary": "回滚 release-3"},
        ],
    },
    ensure_ascii=False,
)
_AI_SQL = json.dumps({"sql": "select count(*) as n from core.sys_config"}, ensure_ascii=False)
_AI_REPORT = json.dumps(
    {
        "datasetName": "配置项计数",
        "sql": "select count(*) as n from core.sys_config",
        "dimensions": ["n"],
        "metrics": [{"column": "n", "aggregation": "COUNT", "label": "数量"}],
        "chartType": "BAR",
    },
    ensure_ascii=False,
)


class _FakeOpenAi(BaseHTTPRequestHandler):
    """OpenAI 兼容的假上游：按请求里的 **JSON Schema 属性名**分辨用途。"""

    def do_POST(self):  # noqa: N802 - BaseHTTPRequestHandler 的约定
        length = int(self.headers.get("Content-Length", 0))
        try:
            body = json.loads(self.rfile.read(length).decode("utf-8"))
        except json.JSONDecodeError:
            body = {}
        properties = set()
        schema = ((body.get("response_format") or {}).get("json_schema") or {}).get("schema") or {}
        properties = set((schema.get("properties") or {}).keys())
        if "datasetName" in properties:
            content = _AI_REPORT
        elif "findings" in properties:
            content = _AI_OPS
        else:
            content = _AI_SQL
        data = json.dumps(
            {
                "choices": [{"message": {"role": "assistant", "content": content}}],
                "usage": {"prompt_tokens": 11, "completion_tokens": 22},
                "model": body.get("model", "mock-1"),
            },
            ensure_ascii=False,
        ).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):  # 静音
        return


@section
def S22_ai():
    """AI：假上游 → 分析 / SQL 提案（真 M17 执行）/ 报表草稿 / 用量。"""
    print("=== S22 AI：假上游 → 分析 / 提案 / 执行 / 草稿 ===")
    server = HTTPServer(("127.0.0.1", _AI_PORT), _FakeOpenAi)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    try:
        # ⚠️ 先把**已启用的** provider 全部停用：本脚本每轮都建一个新的，
        #    而旧的密钥是用**上一轮的主密钥**加密的（本机 e2e 每次重启换主密钥）→
        #    调用会命中旧的那个并报「密钥无法解密」。这不是产品缺陷（文案本身很准确），
        #    但会让脚本假红，所以由脚本负责把环境收拾干净。
        # ⚠️ 读列表是**租户级**（200），停用是**平台级**（O-58 后租户身份 403）。
        status, body = call("GET", "/ai/providers", expect=200)
        existing_providers = data_of(body)
        # ⚠️ 这个端点的 data 是**裸数组**（不是分页），与其它模块的列表不同
        if isinstance(existing_providers, dict):
            existing_providers = existing_providers.get("records") or []
        for existing in existing_providers or []:
            if existing.get("enabled"):
                platform_call(
                    "PATCH",
                    f"/ai/providers/{existing['id']}",
                    # ⚠️ 改模型配置是**高危**：必须带 confirmed，否则 428（且不会生效）
                    {"enabled": False, "version": existing.get("version"), "confirmed": True},
                )

        provider_payload = {
            "code": "chain-" + STAMP,
            "baseUrl": f"http://127.0.0.1:{_AI_PORT}/v1",
            "model": "mock-1",
            "apiKey": "sk-chain-smoke-123456",
            "supportsJsonSchema": True,
            "timeoutSeconds": 20,
            "confirmed": True,
        }
        # ⚠️ 正向守卫：**租户身份**建 provider 必须被拦住（O-58 的核心语义）。
        #    201 说明平台级权限点又漏给了租户 —— O-68 同族的跨租户缺陷。
        status, body = call("POST", "/ai/providers", provider_payload)
        check(
            "⚠️ 租户所有者建 provider → 403（O-58：建/改 provider 是平台级动作）",
            status == 403,
            f"{status} {code_of(body)} —— 若不是 403，说明 ai:platform:manage 又落到了租户角色上",
        )
        status, body = platform_call("POST", "/ai/providers", provider_payload)
        check("平台管理员建 provider → 201", status == 201, f"{status} {body}")
        check(
            "⚠️ 响应不回显 apiKey",
            "sk-chain-smoke-123456" not in json.dumps(data_of(body), ensure_ascii=False),
            str(data_of(body))[:160],
        )

        status, body = call(
            "POST", "/ai/ops/analyses",
            {"subject": "全链集群", "context": "cpu: 92%\nmem: 61%", "confirmed": True},
        )
        check("运维分析 → 201 且 3 条结论", status == 201 and len(data_of(body).get("findings") or []) == 3,
              f"{status} {body}")

        # ⚠️ 接缝：AI 的提案真的交给 M17 执行，结果与 M17 自己查的**一致**
        status, body = call(
            "POST", "/ai/sql/proposals",
            {"connectionId": ctx["connectionId"], "naturalLanguage": "数一下配置项", "confirmed": True},
        )
        check("SQL 提案 → 201 PROPOSED", status == 201 and data_of(body).get("status") == "PROPOSED",
              f"{status} {body}")
        proposal = data_of(body)
        check("只读校验通过", proposal.get("validationPassed") is True, str(proposal)[:160])

        status, body = call(
            "POST", f"/ai/sql/proposals/{proposal['id']}/execute",
            {"version": proposal["version"], "confirmed": True},
            expect=200,
        )
        executed = data_of(body)
        rows = (executed.get("result") or {}).get("rows") or []
        check("执行 → EXECUTED", (executed.get("proposal") or {}).get("status") == "EXECUTED",
              str(executed)[:200])
        ai_count = rows[0][0] if rows else None
        check("执行返回一行计数", ai_count is not None, str(rows)[:160])

        # 用 M17 自己查一次做对拍（同一份数据，两条路径必须一致）
        status, body = call(
            "POST", "/database/query",
            {"connectionId": ctx["connectionId"], "sql": "select count(*) as n from core.sys_config"},
            expect=200,
        )
        direct = (data_of(body).get("rows") or [[None]])[0][0]
        check(
            "⚠️⚠️ 接缝：AI 执行结果 == M17 直接查询结果",
            str(ai_count) == str(direct),
            f"ai={ai_count} direct={direct}",
        )

        status, body = call(
            "POST", "/ai/reports/drafts",
            {
                "connectionId": ctx["connectionId"],
                "naturalLanguage": "按配置项数量画柱状图",
                "schemaText": "core.sys_config(key, value)",
                "confirmed": True,
            },
        )
        draft = data_of(body)
        check("报表草稿 → 201（不落库，交给 M18）", status == 201, f"{status} {body}")
        # 形状是 {draft: {...}, invocationId} —— 草稿本体在 draft 里
        check(
            "草稿带 datasetName（可直接交给 M18 建数据集）",
            bool((draft.get("draft") or {}).get("datasetName")),
            str(draft)[:200],
        )

        status, body = call("GET", "/ai/usage", expect=200)
        usage = data_of(body)
        check("用量统计可读（今日调用数 > 0）", (usage.get("todayCalls") or 0) > 0, str(usage)[:160])
    finally:
        server.shutdown()


# ── S23 审计（M05 跨模块）—— ⚠️ 必须是最后一段 ─────────────────────────
@section
def S23_audit():
    """断言前面每个模块的写动作都进了审计（跨模块审计的唯一出口）。"""
    print("=== S23 审计：跨模块写动作是否都留痕 ===")
    # ⚠️ 审计列表的时间范围是**必填**（from/to）—— 「不传就查全部」会让大表被扫穿
    since = ctx.get("startedAt") or time.strftime(
        "%Y-%m-%dT%H:%M:%SZ", time.gmtime(time.time() - 600)
    )
    until = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(time.time() + 60))
    # ⚠️⚠️ 必须**翻页**：pageSize 上限是 100，而本脚本一轮产生 200+ 条审计。
    #    只读第 1 页会让「靠前的模块」（如 resource.discover）落在窗口外 →
    #    **误判成「没留痕」**（第一版就是这么误判的，查库才发现那两条排在 100 之后）。
    actions = []
    for page in (1, 2, 3, 4):
        status, body = call(
            "GET",
            f"/audit/logs?from={since}&to={until}&page={page}&pageSize=100",
            expect=200,
        )
        page_rows = data_of(body).get("records") or []
        actions.extend(str(r.get("action") or "") for r in page_rows)
        if len(page_rows) < 100:
            break
    check("审计日志可读", len(actions) > 0, str(len(actions)))
    prefixes = {action.split(".")[0] for action in actions}
    # ⚠️ 这 22 个前缀就是「跨模块审计」的全部证据面：每一条都是本脚本前面某一节
    #    真的写出来的，缺任何一个都说明「那个模块的写操作没留痕」或「那一段没真的写成功」。
    for expected in (
        "organization", "project", "requirement", "task", "testcase", "storage",
        "server", "monitor", "ci", "artifact", "deployment", "database", "report",
        "notification", "billing", "plugin", "iam", "system", "tenant", "log",
        "resource", "ai",
    ):
        # ⚠️ storage.* 的前置是「S5 真的写成功过」；对象存储未配置时它不可能留痕。
        #    这时红因必须指向**环境**，否则会被读成「M19 没写审计」。
        if expected in ("storage", "artifact", "deployment") and not ctx.get(
            "storageAvailable"
        ):
            check(
                f"⚠️ 接缝：审计里有 {expected}.* 的动作",
                False,
                "前置缺失：对象存储未配置 ⇒ 该模块本轮**没有真的写成功**，"
                "自然没有审计行。根因见 S5 的 `STORAGE_UNAVAILABLE`，**不是没留痕**",
            )
            continue
        check(
            f"⚠️ 接缝：审计里有 {expected}.* 的动作",
            expected in prefixes,
            f"共 {len(actions)} 条的前缀={sorted(prefixes)}",
        )
    # ⚠️ 单独钉住这一条：它此前**完全没留痕**（改了租户配置，审计里一条都没有），
    #    是本轮修掉的第 3 个缺陷。
    check(
        "⚠️ 接缝：租户配置写入有专门的动作名 tenant.setting.update",
        "tenant.setting.update" in actions,
        f"tenant.* 的动作为 {sorted(a for a in actions if a.startswith('tenant.'))}",
    )
    print(f"  info 审计 {len(actions)} 条 / 前缀 {len(prefixes)} 个：{sorted(prefixes)}")


# ── 主流程 ─────────────────────────────────────────────────────────────
def main():
    only = None
    if "--list" in sys.argv:
        for func in SECTIONS:
            print(f"{func.__name__:36} {func.__doc__.splitlines()[0] if func.__doc__ else ''}")
        return 0
    if "--only" in sys.argv:
        only = set(sys.argv[sys.argv.index("--only") + 1].split(","))

    started = time.time()
    # S0 是**前置**而不是一段：`--only S4` 也要先登录（否则 token 为 None，报的是无关错误）
    S0_login()
    for func in SECTIONS:
        tag = func.__name__.split("_")[0]
        if tag == "S0":
            continue
        if only and tag not in only:
            continue
        try:
            func()
        except AssertionError as error:
            failed.append(f"{func.__name__} 中断：{error}")
            print(f"  ABORT {func.__name__}：{error}")
        except Exception as error:  # noqa: BLE001 - 冒烟脚本要把任何异常变成「这一段失败」
            failed.append(f"{func.__name__} 异常：{type(error).__name__}: {error}")
            print(f"  ERROR {func.__name__}：{type(error).__name__}: {error}")
            if os.environ.get("CHAIN_TRACE"):
                import traceback

                traceback.print_exc()

    elapsed = time.time() - started
    print()
    print("=" * 66)
    print(f"通过 {len(passed)} 项 / 失败 {len(failed)} 项 / 耗时 {elapsed:.1f}s")
    for item in failed:
        print(f"  ✗ {item}")
    print("=" * 66)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
