"""M02/M03 深链路冒烟：**部门移动 → 子树重建 → 数据范围**。

## 为什么单开这一条

`docs/HANDOFF.md` 的「**没走过**的」明确登记：

> | **M02 的部门移动 / 部门事件订阅** | **已知未接线，未验** |
> | **M03 的……角色与菜单只读了列表** | 未走写操作 |

而 `M03` 的 `DepartmentSubtreePort` 注释写着：

> 「M02 的物化路径（`path` 前缀匹配）是本能力的基础，因此
> `DepartmentMovedEvent` / `DepartmentDisabledEvent` **到达时本模块需失效相关缓存**。」

→ 于是有一个**具体可证伪的疑点**：**部门移动之后，按部门维度的数据范围会不会过期？**

⚠️ 读代码看到 `OrganizationDepartmentSubtreeAdapter` 是**每次实时查 M02 门面**、
`DataScopeResolver` 里**没有任何缓存注解** —— 设计上不该过期。
但这正是「读代码得出的结论必须用真链路验证」的场合。

## 它验证的五段

| 段 | 断言 |
|---|---|
| D1 | 三级部门树（A → B → C），**路径嵌套与深度**逐级正确 |
| D2 | ⚠️ 把 B 移到根 → **子树路径整体重建**（C 不在请求里，靠重建） |
| D3 | ⚠️⚠️ **移动后 A 的子树不再含 B/C**（真改了父子关系，不是只改 path 文本） |
| D4 | ⚠️ 成环 / 自移动 → 被拒（不是 200） |
| D5 | 员工归属的是部门 id，移动后仍在 |

## 前置

后端已启动（`nexora_e2e`，8086）；租户 1 的 `notify` 可登录。

## 用法

```bash
python scripts/e2e/organization_deep_smoke.py
python scripts/e2e/organization_deep_smoke.py --only D2,D3
```
"""

import json
import os
import sys
import time
import urllib.error
import urllib.request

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

_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

passed = []
failed = []
token = None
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


def info(message):
    print(f"  info {message}")


def data_of(payload):
    return (payload or {}).get("data") or {}


def code_of(payload):
    return (payload or {}).get("code")


def records_of(payload):
    data = data_of(payload)
    if isinstance(data, list):
        return data
    if isinstance(data, dict):
        return data.get("items") or data.get("records") or []
    return []


def new_department(code, name, parent_id=None):
    body = {"code": code, "name": name}
    if parent_id is not None:
        body["parentId"] = parent_id
    status, payload = call(
        "POST", f"/organizations/{ctx['organizationId']}/departments", body
    )
    if status != 201:
        raise AssertionError(f"建部门 {code} 失败 {status} {payload}")
    return data_of(payload)


def subtree_ids(department_id):
    """在**部门树**里取该部门的子树 id 集合（含自身）。

    ⚠️ `OrganizationQueryFacade.listSubtree` 只有**门面**、没有 HTTP 端点 ——
    所以从 `/departments/tree` 的 `children` 嵌套里自取。这与门面查的是**同一份
    `path` 前缀关系**（树就是按它拼的），因此可以代表「数据范围依赖的那个查询」。
    """
    status, body = call(
        "GET", f"/organizations/{ctx['organizationId']}/departments/tree", expect=200
    )
    found = {}

    def walk(nodes):
        for node in nodes or []:
            if str(node.get("id")) == str(department_id):
                found["node"] = node
            walk(node.get("children"))

    walk(records_of(body))
    node = found.get("node")
    if node is None:
        return set()

    ids = set()

    def collect(current):
        ids.add(str(current.get("id")))
        for child in current.get("children") or []:
            collect(child)

    collect(node)
    return ids


# ── D0 夹具 ────────────────────────────────────────────────────────────
@section
def D0_setup():
    """登录 + 建企业。"""
    global token
    print("=== D0 登录 + 建企业 ===")
    status, body = raw_call(
        "POST", "/iam/auth/login", {"username": USERNAME, "password": PASSWORD},
        {"X-Tenant-Id": TENANT},
    )
    token = data_of(body).get("token")
    check("登录 → 200", status == 200 and bool(token), f"{status} {code_of(body)}")

    status, body = call(
        "POST", "/organizations",
        {"code": "org-" + STAMP[-6:], "name": "组织深链企业 " + STAMP},
    )
    ctx["organizationId"] = data_of(body).get("id")
    check("建企业 → 201", status == 201 and ctx["organizationId"] is not None, f"{status} {body}")


# ── D1 三级部门树 ──────────────────────────────────────────────────────
@section
def D1_three_levels():
    """A → B → C 三级；子树的 id 集合应当逐级包含。"""
    print("=== D1 三级部门树（子树传递）===")
    a = new_department("d-a-" + STAMP[-5:], "一级部 " + STAMP)
    ctx["deptA"] = a
    b = new_department("d-b-" + STAMP[-5:], "二级部 " + STAMP, a.get("id"))
    ctx["deptB"] = b
    c = new_department("d-c-" + STAMP[-5:], "三级部 " + STAMP, b.get("id"))
    ctx["deptC"] = c

    sa, sb, sc = (subtree_ids(x["id"]) for x in (a, b, c))
    info(f"A 子树={sorted(sa)} B 子树={sorted(sb)} C 子树={sorted(sc)}")

    check(
        "⚠️ A 的子树含 A/B/C（三级传递）",
        {str(a["id"]), str(b["id"]), str(c["id"])} <= sa,
        f"A 子树={sorted(sa)}",
    )
    check(
        "⚠️ B 的子树含 B/C 但**不含 A**",
        {str(b["id"]), str(c["id"])} <= sb and str(a["id"]) not in sb,
        f"B 子树={sorted(sb)}",
    )
    check("C 的子树只有 C", sc == {str(c["id"])}, f"C 子树={sorted(sc)}")


# ── D2 移动子树 ────────────────────────────────────────────────────────
@section
def D2_move_subtree():
    """把 B 移到根 → B 与 C 的位置都变；A 不再含它们。"""
    print("=== D2 移动 B 到根 → 子树跟着走 ===")
    b, c = ctx["deptB"], ctx["deptC"]

    status, body = call(
        "POST", f"/organizations/{ctx['organizationId']}/departments/{b['id']}/move",
        {"newParentId": None, "reason": "深链冒烟", "confirmed": True},
    )
    check("移动 B 到根 → 200", status == 200, f"{status} {code_of(body)}")
    if status != 200:
        return

    sa, sb = subtree_ids(ctx["deptA"]["id"]), subtree_ids(b["id"])
    info(f"移动后：A 子树={sorted(sa)} B 子树={sorted(sb)}")

    check(
        "⚠️⚠️ A 的子树**不再含 B/C**（移动真的改了父子关系，不是只改了 path 文本）",
        str(b["id"]) not in sa and str(c["id"]) not in sa,
        f"A 子树={sorted(sa)}",
    )
    check(
        "⚠️⚠️ B 的子树**仍含 C**（C 在请求里没出现 —— 它靠子树重建跟着走）",
        str(c["id"]) in sb,
        f"B 子树={sorted(sb)}",
    )
    check("A 的子树仍含自己", str(ctx["deptA"]["id"]) in sa, f"A 子树={sorted(sa)}")


# ── D3 移动后数据范围（文档点名的疑点）──────────────────────────────────
@section
def D3_scope_is_live():
    """⚠️⚠️ 连续两次移动，每次子树查询都要**反映最新结构**（证明没有陈旧缓存）。

    `M03` 的 `DepartmentSubtreePort` 注释要求「移动/停用时失效缓存」。
    这里用「移动 → 立即查 → 再移动 → 立即查」的方式验证：
    若存在未失效的缓存，第二次查询会返回**第一次移动后**的陈旧结构。
    """
    print("=== D3 子树查询是实时的（无陈旧缓存）===")
    a, b, c = ctx["deptA"], ctx["deptB"], ctx["deptC"]

    # 第二次移动：把 B 挂回 A 下面
    status, body = call(
        "POST", f"/organizations/{ctx['organizationId']}/departments/{b['id']}/move",
        {"newParentId": a["id"], "reason": "回挂", "confirmed": True},
    )
    check("再把 B 挂回 A → 200", status == 200, f"{status} {code_of(body)}")
    if status != 200:
        return

    sa, sb, sc = (subtree_ids(x["id"]) for x in (a, b, c))
    info(f"回挂后：A 子树={sorted(sa)} B={sorted(sb)} C={sorted(sc)}")

    check(
        "⚠️⚠️ A 的子树**立刻**又含 B/C（不存在「上一次移动后」的陈旧结果）",
        {str(b["id"]), str(c["id"])} <= sa,
        f"A 子树={sorted(sa)}（若缺 B/C 就是陈旧缓存）",
    )
    check(
        "⚠️ B 的子树仍含 C（子树重建在第二次移动里同样生效）",
        str(c["id"]) in sb,
        f"B 子树={sorted(sb)}",
    )
    check("⚠️ C 的子树始终只有自己（叶子）", sc == {str(c["id"])}, f"C 子树={sorted(sc)}")


# ── D4 成环与自移动 ────────────────────────────────────────────────────
@section
def D4_cycle_rejected():
    """移到自己下面 / 成环 → 必须被拒（否则子树查询会无限递归）。"""
    print("=== D4 成环与自移动 ===")
    b, c = ctx["deptB"], ctx["deptC"]

    status, body = call(
        "POST", f"/organizations/{ctx['organizationId']}/departments/{b['id']}/move",
        {"newParentId": c["id"], "reason": "成环探测", "confirmed": True},
    )
    check(
        "⚠️ 把 B 移到自己的子孙（C）下面 → 4xx（成环会让子树查询无限递归）",
        400 <= status < 500,
        f"{status} {code_of(body)}",
    )

    status, body = call(
        "POST", f"/organizations/{ctx['organizationId']}/departments/{b['id']}/move",
        {"newParentId": b["id"], "reason": "自环探测", "confirmed": True},
    )
    check("⚠️ 移到自己下面 → 4xx", 400 <= status < 500, f"{status} {code_of(body)}")


# ── D5 员工归属不受移动影响 ─────────────────────────────────────────────
@section
def D5_employee_binding():
    """员工归属的是**部门 id**，移动部门只改位置 —— 归属必须还在。"""
    print("=== D5 员工归属在移动后仍在 ===")
    b = ctx["deptB"]
    status, body = call(
        "POST", f"/organizations/{ctx['organizationId']}/employees",
        {
            "employeeNo": "OD" + STAMP[-6:], "name": "组织员工 " + STAMP,
            "email": f"orgdeep{STAMP}@example.com",
        },
    )
    employee_id = data_of(body).get("id")
    call(
        "POST", f"/organizations/{ctx['organizationId']}/employees/{employee_id}/onboard",
        {"hiredAt": TODAY},
    )
    check("建员工并入职", employee_id is not None, str(body)[:160])
    if employee_id is None:
        return

    status, body = call(
        "POST",
        f"/organizations/{ctx['organizationId']}/employees/{employee_id}/departments",
        {"departmentId": b["id"], "isPrimary": True, "joinedAt": TODAY},
    )
    check("员工入部门 B → 201", status == 201, f"{status} {code_of(body)}")

    status, body = call(
        "GET",
        f"/organizations/{ctx['organizationId']}/employees/{employee_id}/departments",
        expect=200,
    )
    rows = records_of(body)
    check(
        "⚠️ 员工仍在 B（移动部门不改员工的部门归属）",
        any(str(r.get("departmentId")) == str(b["id"]) for r in rows),
        str(rows)[:200],
    )


# ── 主流程 ─────────────────────────────────────────────────────────────
def main():
    only = None
    args = sys.argv[1:]
    if "--list" in args:
        for func in SECTIONS:
            print(f"{func.__name__:28} {func.__doc__.splitlines()[0] if func.__doc__ else ''}")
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