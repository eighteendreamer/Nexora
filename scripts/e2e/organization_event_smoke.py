"""M02 Organization 事件链路冒烟：**停用企业只挡新开通，不冻结存量项目**。

## 这条脚本验什么（口径已于 2026-11-01 翻转）

`Nexora_Organization/06-event-contract.md` §3 的订阅总览原本写着
「`Nexora_Project` (M06) 订阅员工离职、**企业停用** → 标记该企业下项目不可用」，
但全仓 `@ApplicationModuleListener` 扫描显示 `OrganizationDisabledEvent`
**被发布、却没有任何订阅方**。

**这件事已于 2026-10-31 拍板结案（`O-60`，采纳②改契约）**：口径固定为
> **停用 = 不再允许新开通，存量项目可见性/可写性<u>不因企业停用而翻转</u>。**

理由：冻结存量会让「查历史」变成「查不到」，而企业停用的业务含义是
「不再新增」，不是「抹掉过去」。详见 `docs/OPEN-DECISIONS.md` O-60。

## ⚠️⚠️ 所以 E2 现在断言的是「**仍然**可用」

翻转前的 E2 把「停用后项目仍可读写」记为 **GAP**（已登记缺口，不计失败）。
结案后这是**期望行为** ⇒ 改为**硬断言**。**谁把「停用」实现成冻结，这条会红** ——
那意味着推翻了 O-60 的决策，必须重新拍板，而不是悄悄改行为。

⚠️ 同时删掉了 `known_gap()` 这个「登记缺口不算失败」的通道 ——
它唯一的使用者就是 E2。留着它会让人以为这里还有一条豁免中的缺口。

## 它验证的段

| 段 | 断言 |
|---|---|
| E1 | 停用前的基线：项目可读、且**同一条写请求是成功的**（否则后面的结果无法归因） |
| E2 | ⚠️⚠️ **停用企业后，存量项目<u>仍然</u>可读、可写**（O-60 结案口径，有意行为） |
| E3 | 重新启用企业 → 项目仍可用（成对：可用性从不因企业状态翻转） |
| E4 | ⚠️ 停用**部门**（不是企业）→ 项目不受影响（对照：影响面应限于该部门） |

## 前置

后端已启动（`nexora_e2e`，8086）；租户 1 的 `notify`。

## 用法

    python scripts/e2e/organization_event_smoke.py
    python scripts/e2e/organization_event_smoke.py --only E2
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
NEXT_MONTH = time.strftime("%Y-%m-%d", time.gmtime(time.time() + 30 * 86400))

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


@section
def E0_setup():
    """登录 + 建企业/员工/项目。"""
    global token
    print("=== E0 登录 + 夹具 ===")
    status, body = raw_call(
        "POST", "/iam/auth/login", {"username": USERNAME, "password": PASSWORD},
        {"X-Tenant-Id": TENANT})
    token = data_of(body).get("token")
    check("登录 → 200", status == 200 and bool(token), f"{status} {code_of(body)}")
    if not token:
        return

    status, body = call("POST", "/organizations",
                        {"code": "oev-" + STAMP[-6:], "name": "事件链路企业 " + STAMP})
    ctx["orgId"] = data_of(body).get("id")
    check("建企业 → 201", status == 201 and ctx["orgId"] is not None, f"{status} {body}")
    if ctx["orgId"] is None:
        return

    status, body = call("POST", f"/organizations/{ctx['orgId']}/employees",
                        {"employeeNo": "OE" + STAMP[-6:], "name": "事件员工 " + STAMP,
                         "email": f"orgEvt{STAMP}@example.com"})
    ctx["employeeId"] = data_of(body).get("id")
    call("POST", f"/organizations/{ctx['orgId']}/employees/{ctx['employeeId']}/onboard",
         {"hiredAt": TODAY})
    check("建员工并入职", ctx["employeeId"] is not None, str(body)[:160])

    status, body = call("POST", "/projects",
                        {"organizationId": ctx["orgId"], "code": "OE" + STAMP[-5:],
                         "name": "事件链路项目 " + STAMP,
                         "ownerEmployeeId": ctx["employeeId"],
                         "startDate": TODAY, "endDate": NEXT_MONTH})
    ctx["projectId"] = data_of(body).get("id")
    check("建项目 → 201", ctx["projectId"] is not None, f"{status} {str(body)[:160]}")


@section
def E1_project_ok_before():
    """停用之前：项目可正常读。"""
    print("=== E1 停用前：项目可读（基线）===")
    if not ctx.get("projectId"):
        check("E1 前置", False, "没有项目")
        return
    status, body = call("GET", f"/projects/{ctx['projectId']}")
    check("停用前读项目 → 200（基线，证明后面变的不是别的原因）",
          status == 200, f"{status} {code_of(body)}")

    # ⚠️ 更强的基线：**停用前这条写请求是成功的** —— 这样「停用后仍然成功」
    #    才是可归因的（若基线本身就 400，后面的 200 说明不了任何事）
    version = data_of(body).get("version")
    w_status, w_body = call(
        "PATCH", f"/projects/{ctx['projectId']}",
        {"name": "停用前改名 " + STAMP, "version": version})
    check(
        "⚠️ 停用前**同一条写请求是成功的**（否则停用后的拒绝无法归因到企业状态）",
        200 <= w_status < 300,
        f"{w_status} {code_of(w_body)}",
    )


@section
def E2_disable_org_affects_project():
    """⚠️⚠️ 停用企业 → 其下项目应当不可用（契约：M06 订阅 OrganizationDisabledEvent）。"""
    print("=== E2 停用企业 → 项目应当不可用 ===")
    org_id = ctx.get("orgId")
    if not org_id:
        check("E2 前置", False, "没有企业")
        return

    status, body = call(
        "POST", f"/organizations/{org_id}/disable",
        {"reason": "事件链路冒烟", "confirmed": True})
    check("停用企业 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    if not (200 <= status < 300):
        return

    # ① 项目读：停用后还能读吗？
    read_status, read_body = call("GET", f"/projects/{ctx['projectId']}")
    info(f"停用后读项目 → {read_status} {code_of(read_body)}")

    # ② 项目写：停用后还能写吗？（写更能说明「不可用」是否真的落实）
    # ⚠️⚠️ 必须带 `version`（乐观锁必填）—— 我第一次漏了，得到 `400 VALIDATION_ERROR`，
    #    那是**我的参数错**、与「企业停用」无关。若拿它当证据就是**假判据**。
    _, detail = call("GET", f"/projects/{ctx['projectId']}")
    version = data_of(detail).get("version")
    write_status, write_body = call(
        "PATCH", f"/projects/{ctx['projectId']}",
        {"name": "停用后改名 " + STAMP, "version": version})
    info(f"停用后写项目 → {write_status} {code_of(write_body)}")
    # ⚠️ 先证明「这条写请求本身是合法的」：否则拿 400 当「不可用」的证据是循环论证
    if write_status == 400:
        info("⚠️ 400 说明**请求体本身有问题**（不是企业停用导致），此判据不可用")

    # ③ 企业自身的读：停用后仍可读（只是状态变了）
    org_status, org_body = call("GET", f"/organizations/{org_id}")
    check("停用后企业本身仍可读（且状态为 DISABLED）",
          org_status == 200 and str(data_of(org_body).get("status")) == "DISABLED",
          f"{org_status} status={data_of(org_body).get('status')}")

    # ⚠️⚠️ O-60 结案后（2026-10-31，采纳②），这条**从「GAP」翻成「硬断言」**：
    #    口径是「停用只挡新开通、不冻结存量数据」⇒ 项目**仍然可读写**才是对的。
    #    谁把它实现成冻结，这条就会红 —— 那等于推翻 O-60 的决策，必须重新拍板。
    #
    #    ⚠️ 判据是「读和写**都** 2xx」而不是只看读：只读能用、写被拒也算冻结了一半，
    #       而「能不能写」才是「项目是否真的可用」的分水岭。
    project_still_usable = read_status < 400 and write_status < 400
    check(
        "⚠️⚠️ 停用企业后，存量项目**仍然**可读可写（O-60 结案口径：停用只挡新开通）",
        project_still_usable,
        f"读={read_status} 写={write_status} —— 只要有一个被拒，就说明有人把「停用」"
        f"实现成了「冻结存量」，与 O-60 的拍板相反",
    )


@section
def E3_reenable_restores():
    """成对：重新启用企业 → 项目**仍然**可用（可用性从不因企业状态翻转）。

    ⚠️ 旧口径下这条是「恢复可用」的对照；O-60 结案后**没有「恢复」这回事**
    （因为从来没被冻结过）。保留它是**成对不变式**：E2 说「停用不影响」，
    这里说「启用也不影响」—— 两条一起才能钉住「企业状态与项目可用性无关」。
    """
    print("=== E3 重新启用 → 项目恢复 ===")
    org_id = ctx.get("orgId")
    if not org_id:
        return
    status, body = call(
        "POST", f"/organizations/{org_id}/enable",
        {"reason": "冒烟恢复", "confirmed": True})
    check("启用企业 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")

    status, body = call("GET", f"/projects/{ctx['projectId']}")
    check("启用后项目可读 → 200", status == 200, f"{status} {code_of(body)}")


@section
def E4_department_disable_contrast():
    """⚠️ 对照：停用**部门**不该让企业下项目不可用（两者的影响面不同）。"""
    print("=== E4 对照：停用部门 ===")
    org_id = ctx.get("orgId")
    if not org_id:
        return
    status, body = call("POST", f"/organizations/{org_id}/departments",
                        {"code": "oev-dep-" + STAMP[-5:], "name": "事件部门 " + STAMP})
    dept_id = data_of(body).get("id")
    if not dept_id:
        check("建部门", False, str(body)[:160])
        return

    status, body = call(
        "POST", f"/organizations/{org_id}/departments/{dept_id}/disable",
        {"reason": "冒烟", "confirmed": True})
    check("停用部门 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")

    status, body = call("GET", f"/projects/{ctx['projectId']}")
    check("⚠️ 停用部门**不影响**项目可读（影响面应限于该部门）",
          status == 200, f"{status} {code_of(body)}")


def main():
    only = None
    args = sys.argv[1:]
    if "--list" in args:
        for f in SECTIONS:
            print(f"{f.__name__:36} {f.__doc__.splitlines()[0] if f.__doc__ else ''}")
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