"""M03 Nexora_IAM 深链路：角色写链（权限绑定 / 菜单绑定 / 继承）。

## 为什么单开这一条

`docs/HANDOFF.md` 的完成度表里 M03 是「中（登录/建账号/授权；
**角色与菜单只读了列表**）」—— 角色的创建 / 改名 / 删除 / 权限绑定 /
菜单绑定 / 继承，**全都没走过**。

⚠️ 这条链的失败形态特别隐蔽（都是「看起来成功」）：
- **权限绑定是「整体替换」语义** —— 若实现成「只增不减」，界面上取消勾选会
  **静默无效**（权限还在，用户以为收回去了）；
- **继承链**若有环，权限解析会无限递归；
- **内置角色**不该允许删除（按 code 判定的代码会全部失效）。

## 它验证的段

| 段 | 断言 |
|---|---|
| R1 | 建角色 → 列表读回；⚠️ code 小写开头 → 400 |
| R2 | 改名回读；⚠️ 内置角色不可删 |
| R3 | ⚠️⚠️ 权限绑定**整体替换**：3 → 1，另两个**真的消失** |
| R4 | ⚠️ 菜单绑定同样整体替换；空数组 = 清空 |
| R5 | ⚠️ 继承：加 → 读回 → 解；⚠️ 自继承/成环被拒 |
| R6 | 删自定义角色；删完再查 → 404 |

## 前置

后端已启动（`nexora_e2e`，8086）；租户 1 的 `notify`（持 `iam:role:manage`）。

## 用法

    python scripts/e2e/iam_role_deep_smoke.py
    python scripts/e2e/iam_role_deep_smoke.py --only R3,R5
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
# ⚠️ 菜单码是**「模块:页面」的层级码**（实测 `system` / `system:menus` / `system:configs`），
#    不是我第一版猜的 `project` —— 传不存在的码会 404 `IAM_MENU_NOT_FOUND`。
MENU_A = "system"
MENU_B = "system:menus"

_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
passed, failed, ctx, SECTIONS = [], [], {}, []
token = None


def section(func):
    SECTIONS.append(func)
    return func


def raw_call(method, path, body=None, headers=None):
    data = None if body is None else json.dumps(body).encode("utf-8")
    req = urllib.request.Request(BASE + path, data=data, method=method)
    for k, v in (headers or {}).items():
        req.add_header(k, v)
    if body is not None:
        req.add_header("Content-Type", "application/json")
    try:
        with _OPENER.open(req, timeout=60) as resp:
            text = resp.read().decode("utf-8", errors="replace")
            return resp.status, (json.loads(text) if text.strip().startswith("{") else {})
    except urllib.error.HTTPError as e:
        text = e.read().decode("utf-8", errors="replace") or "{}"
        try:
            return e.code, json.loads(text)
        except json.JSONDecodeError:
            return e.code, {"raw": text}
    except urllib.error.URLError as e:
        return 0, {"code": "TRANSPORT", "message": str(e)}


def call(method, path, body=None, expect=None):
    status, payload = raw_call(method, path, body, {"nexora-token": token})
    if expect is not None and status != expect:
        raise AssertionError(f"{method} {path} 期望 {expect} 实际 {status}：{payload}")
    return status, payload


def check(name, cond, detail=""):
    if cond:
        passed.append(name)
        print(f"  OK   {name}")
    else:
        failed.append(f"{name} —— {detail}")
        print(f"  FAIL {name} —— {detail}")
    return cond


def info(msg):
    print(f"  info {msg}")


def data_of(p):
    return (p or {}).get("data") or {}


def code_of(p):
    return (p or {}).get("code")


def records_of(p):
    d = data_of(p)
    if isinstance(d, list):
        return d
    if isinstance(d, dict):
        return d.get("records") or d.get("items") or []
    return []


def role_detail(role_id):
    """取角色**详情**（完整四段）。

    ⚠️⚠️ 详情响应是 `RoleDetailResponse(role, permissions, menuCodes, parentRoles)` ——
    **角色本体在 `data.role` 里，而 permissions / menuCodes / parentRoles 与它平级**。
    我第一版把整个 `data` 当成角色返回，于是「权限没读回」「菜单没读回」
    「父角色没读回」三条全是**假失败**（数据其实都在，只是我取错了层）。
    """
    _, body = call("GET", f"/iam/roles/{role_id}", expect=200)
    return data_of(body)


def role_of(role_id):
    """取角色**本体**（详情里的 `role` 段）。"""
    detail = role_detail(role_id)
    if isinstance(detail, dict) and isinstance(detail.get("role"), dict):
        return detail["role"]
    return detail


def detail_text(role_id):
    """详情整段序列化 —— 断言 permissions / menuCodes / parentRoles 用这个。"""
    return json.dumps(role_detail(role_id), ensure_ascii=False)


def new_role(code, name):
    status, body = call("POST", "/iam/roles",
                        {"code": code, "name": name, "scope": "TENANT"})
    if status not in (200, 201):
        raise AssertionError(f"建角色 {code} 失败 {status} {body}")
    return data_of(body)


@section
def R0_setup():
    """登录。"""
    global token
    print("=== R0 登录 ===")
    status, body = raw_call(
        "POST", "/iam/auth/login", {"username": USERNAME, "password": PASSWORD},
        {"X-Tenant-Id": TENANT})
    token = data_of(body).get("token")
    check("登录 → 200", status == 200 and bool(token), f"{status} {code_of(body)}")


@section
def R1_create_and_list():
    """建角色 + 列表读回 + code 格式校验。"""
    print("=== R1 建角色 + 列表读回 ===")
    role = new_role("E2E_ROLE_" + STAMP[-5:], "深链角色 " + STAMP)
    ctx["roleId"] = role.get("id")
    check("建角色 → 2xx", ctx["roleId"] is not None, str(role)[:200])

    _, body = call("GET", "/iam/roles?page=1&pageSize=100", expect=200)
    rows = records_of(body)
    check("⚠️ 列表里能读回刚建的角色",
          any(str(r.get("id")) == str(ctx["roleId"]) for r in rows), f"{len(rows)} 行")

    status, body = call("POST", "/iam/roles",
                        {"code": "lower_" + STAMP[-4:], "name": "坏编码", "scope": "TENANT"})
    check("⚠️ 角色 code 小写开头 → 400（正则 ^[A-Z][A-Z0-9_]{1,31}$）",
          status == 400, f"{status} {code_of(body)}")


@section
def R2_rename_and_builtin_guard():
    """改名回读 + 内置角色不可删。"""
    print("=== R2 改名 + 内置角色保护 ===")
    role_id = ctx["roleId"]
    status, body = call("PATCH", f"/iam/roles/{role_id}",
                        {"name": "改名后 " + STAMP, "description": "深链改名"})
    check("改角色名 → 200", status == 200, f"{status} {code_of(body)}")
    after = role_of(role_id)
    check("⚠️ 改名真的落库（回读确认，不只看状态码）",
          "改名后" in str(after.get("name")), str(after)[:200])

    _, body = call("GET", "/iam/roles?page=1&pageSize=100", expect=200)
    builtin = [r for r in records_of(body)
               if str(r.get("code") or "").upper()
               in ("TENANT_OWNER", "TENANT_ADMIN", "PLATFORM_ADMIN")]
    if not builtin:
        info("本租户列表里没有内置角色，跳过内置保护断言")
        return
    tgt = builtin[0]
    info(f"内置角色：code={tgt.get('code')} id={tgt.get('id')}")
    status, body = call("DELETE", f"/iam/roles/{tgt.get('id')}")
    check("⚠️ 删除内置角色 → 4xx（否则按 code 判定的代码会全部失效）",
          400 <= status < 500, f"{status} {code_of(body)}")


@section
def R3_permissions_replace():
    """⚠️⚠️ 权限绑定整体替换：3 → 1，另两个必须真的消失。"""
    print("=== R3 权限绑定（整体替换语义）===")
    role_id = ctx["roleId"]
    three = ["project:view", "requirement:view", "task:view"]
    status, body = call("PUT", f"/iam/roles/{role_id}/permissions",
                        {"permissions": three, "confirmed": True})
    check("绑定 3 个权限 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    if not (200 <= status < 300):
        return
    raw = detail_text(role_id)
    check("⚠️ 3 个权限都读回", all(p in raw for p in three), raw[:240])

    status, body = call("PUT", f"/iam/roles/{role_id}/permissions",
                        {"permissions": ["project:view"], "confirmed": True})
    check("改成只留 1 个 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    if not (200 <= status < 300):
        return
    raw = detail_text(role_id)
    check("⚠️⚠️ 被取消的两个**真的消失了**（否则「只增不减」→ 界面取消勾选无效）",
          "requirement:view" not in raw and "task:view" not in raw, raw[:240])
    check("保留的那个还在", "project:view" in raw, raw[:240])

    status, body = call("PUT", f"/iam/roles/{role_id}/permissions",
                        {"permissions": ["project:view"]})
    # ⚠️ 与 M05 归档同形：**缺字段**走 `@NotNull` 框架校验 → `400 VALIDATION_ERROR`；
    #    显式传 `false` 才到业务层 → `428`。要断言的是「**不是 500**」。
    check("⚠️ 权限绑定漏传 confirmed → 400（框架校验；**不是 500**）",
          status == 400, f"{status} {code_of(body)}")
    # ⚠️⚠️ **不是所有权限绑定都要二次确认** —— 实测阅读 `RoleCommandService`：
    #
    #     if (role.isBuiltIn() || containsHighRisk(codes)) {
    #         CommandSupport.requireConfirmed(command.confirmed(), "…");
    #     }
    #
    # 只有「**内置角色**」或「**含高危权限点**」才要求确认。我给的是 `project:view`
    # 这类普通只读点 → `confirmed=false` 返回 **200 是正确行为**。
    # ⚠️ 我第一版断言「显式 false → 428」是**错的** —— 把「有条件的确认」当成了「无条件」。
    status, body = call("PUT", f"/iam/roles/{role_id}/permissions",
                        {"permissions": ["project:view"], "confirmed": False})
    check(
        "⚠️ 普通权限点 + 非内置角色 → **无需**确认（200 是对的，不是漏校验）",
        200 <= status < 300,
        f"{status} {code_of(body)}",
    )

    # ⚠️ 反面：**内置角色**必须要求确认（这是同一段 if 的另一半）
    _, body = call("GET", "/iam/roles?page=1&pageSize=100", expect=200)
    builtin = [r for r in records_of(body) if r.get("builtIn") is True]
    if builtin:
        bid = builtin[0].get("id")
        status, body = call("PUT", f"/iam/roles/{bid}/permissions",
                            {"permissions": ["project:view"], "confirmed": False})
        check(
            "⚠️ 改**内置角色**的权限 + confirmed=false → 428（同一段校验的另一半）",
            status == 428,
            f"{status} {code_of(body)} —— 若 200 说明「内置角色免确认」是真缺陷",
        )


@section
def R4_menus_replace():
    """⚠️ 菜单绑定同样整体替换；空数组 = 清空。"""
    print("=== R4 菜单绑定 ===")
    role_id = ctx["roleId"]
    status, body = call("PUT", f"/iam/roles/{role_id}/menus",
                        {"menuCodes": MENU_A + "\", \"" + MENU_B if False else [MENU_A, MENU_B]})
    check("绑定 2 个菜单 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    if not (200 <= status < 300):
        return
    raw = detail_text(role_id)
    check("⚠️ 两个菜单都读回", MENU_A in raw and MENU_B in raw, raw[:240])

    call("PUT", f"/iam/roles/{role_id}/menus", {"menuCodes": [MENU_A]})
    raw = detail_text(role_id)
    check("⚠️ 取消的菜单**真的消失**（与权限同一套整体替换语义）",
          MENU_B not in raw, raw[:260])

    status, body = call("PUT", f"/iam/roles/{role_id}/menus", {"menuCodes": []})
    check("⚠️ 传空数组 = 清空（合法，不该 400）", 200 <= status < 300,
          f"{status} {code_of(body)}")


@section
def R5_inheritance():
    """⚠️ 继承：加 → 读回 → 解；自继承/成环被拒。"""
    print("=== R5 角色继承 ===")
    parent = new_role("E2E_PARENT_" + STAMP[-5:], "父角色 " + STAMP)
    parent_id = parent.get("id")
    role_id = ctx["roleId"]
    if parent_id is None:
        check("建父角色", False, str(parent)[:160])
        return

    status, body = call("POST", f"/iam/roles/{role_id}/inherit/{parent_id}")
    check("加继承 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    parents = role_detail(role_id).get("parentRoles") or []
    parent_ids = [str(p.get("id")) for p in parents if isinstance(p, dict)]
    check(
        "⚠️ 详情 `parentRoles` 里能看到父角色（继承真的落库了）",
        str(parent_id) in parent_ids,
        f"parentRoles={parent_ids}",
    )

    status, body = call("POST", f"/iam/roles/{role_id}/inherit/{role_id}")
    check("⚠️ 角色继承自己 → 4xx（否则权限解析无限递归）",
          400 <= status < 500, f"{status} {code_of(body)}")

    status, body = call("POST", f"/iam/roles/{parent_id}/inherit/{role_id}")
    check("⚠️ 反向继承形成环 → 4xx", 400 <= status < 500, f"{status} {code_of(body)}")

    status, body = call("DELETE", f"/iam/roles/{role_id}/inherit/{parent_id}")
    check("解继承 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")

    # ⚠️⚠️ **必须按结构断言，不能在整个 JSON 文本里找 id**：
    #    我第一版写 `str(parent_id) not in raw` —— 但 `raw` 里还有 `permissions` /
    #    角色 id / 时间戳，父角色 id 是**小整数**时极易被别的字段偶然命中
    #    （实测：解继承其实成功了、`parentRoles` 已是 `[]`，断言却红）。
    #    → 只查 `parentRoles` 这一段（`MEMORY.md` 5.1「断言整段文本」同族）。
    parents = role_detail(role_id).get("parentRoles") or []
    parent_ids = [str(p.get("id")) for p in parents if isinstance(p, dict)]
    check(
        "⚠️ 解继承后 `parentRoles` 为空（按结构断言，不在整段文本里找 id）",
        str(parent_id) not in parent_ids,
        f"parentRoles={parent_ids}",
    )


@section
def R6_delete():
    """删自定义角色；删完再查 → 404。"""
    print("=== R6 删除自定义角色 ===")
    temp = new_role("E2E_TMP_" + STAMP[-5:], "待删角色 " + STAMP)
    temp_id = temp.get("id")
    if temp_id is None:
        check("建待删角色", False, str(temp)[:160])
        return
    # ⚠️ 删除角色是**高危**：先确认漏传会被拦（与 M05 归档同形）
    status, body = call("DELETE", f"/iam/roles/{temp_id}")
    check("⚠️ 删角色漏传 confirmed → 4xx（高危需二次确认）",
          400 <= status < 500, f"{status} {code_of(body)}")

    status, body = call("DELETE", f"/iam/roles/{temp_id}?confirmed=true")
    check("删自定义角色（带确认）→ 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    status, body = call("GET", f"/iam/roles/{temp_id}")
    check("⚠️ 删完再查 → 404（不是 200 带空对象）", status == 404,
          f"{status} {code_of(body)}")


def main():
    only = None
    args = sys.argv[1:]
    if "--list" in args:
        for f in SECTIONS:
            print(f"{f.__name__:32} {f.__doc__.splitlines()[0] if f.__doc__ else ''}")
        return
    if "--only" in args:
        raw = args[args.index("--only") + 1]
        only = {x.strip().upper() for x in raw.split(",") if x.strip()}
    for f in SECTIONS:
        if only is not None and f.__name__.split("_")[0].upper() not in only:
            continue
        try:
            f()
        except AssertionError as e:
            failed.append(f"{f.__name__} 中断：{e}")
            print(f"  ABORT {f.__name__}：{e}")
        except Exception as e:  # noqa: BLE001
            failed.append(f"{f.__name__} 异常：{e!r}")
            print(f"  ERROR {f.__name__}：{e!r}")
    print("\n" + "=" * 66)
    print(f"通过 {len(passed)} 项 / 失败 {len(failed)} 项")
    for item in failed:
        print(f"  ✗ {item}")
    print("=" * 66)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())