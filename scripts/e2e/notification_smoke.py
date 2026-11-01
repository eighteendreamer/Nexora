"""跨模块通知冒烟：**三个生产者 → M20 的 `sendByEvent`** 是否真的通知到人。

## 为什么单开一条脚本

`NotificationFacade.sendByEvent(eventCode, …)` 是所有模块「出事通知人」的**唯一出口**，
有三个生产者：

| 生产者 | 事件码 | 什么时候发 |
|---|---|---|
| M12 监控 | `monitor.alert.fired` / `monitor.alert.resolved` | 告警状态机推进到 FIRING / RESOLVED |
| M14 CI/CD | `ci.run.failed` | run 落到 FAILED（**仅在终态之后**） |
| M15 部署 | `deployment.release.failed` | 发布落到 FAILED |

⚠️ 三个生产者走**同一段**代码（工作流 → 模板 → 渠道 → 收件人），
而这段代码在 2026-10-22 之前是**坏的**（工作流没有收件人字段 + 后台线程里 `resolve()` 抛异常）。
M12 那条已由 `monitor_alert_smoke.py` 覆盖，本脚本补上 **M14 与 M15** ——
它们与 M12 的差别在于「调用方在**异步执行线程**里」而不是定时任务线程。

## 它验证的六件事

| 段 | 断言 |
|---|---|
| N1 | 建模板 + 工作流（带收件人）；**只**配 `ci.run.failed` |
| N2 | CI 失败 → 通知到达收件箱（**异步执行线程**里的 sendByEvent 是通的） |
| N3 | ⚠️ **未配工作流的事件码 → 不发**（`NO_WORKFLOW` 不是错误，是「我没开」） |
| N4 | 补配 `deployment.release.failed` → 发布失败 → 通知到达 |
| N5 | ⚠️ 模板变量**真的被渲染**（不残留 `${`） |
| N6 | ⚠️ 只发给**配置的收件人**：换个用户看收件箱，读不到这些通知 |

## 前置

后端已启动（`nexora_e2e`，8086），租户 1 的 `notify` 可登录。
⚠️ CI runner 与部署目标都要引用一台 M10 服务器（脚本会复用既有的，没有就现建）。

## 用法

```bash
python scripts/e2e/notification_smoke.py
python scripts/e2e/notification_smoke.py --only N2,N4
```

⚠️ 数据带时间戳；e2e 库是消耗品，跑完不清理。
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
    return (data or {}).get("records") or []


def put_workflow(event_code, template_code, recipient_ids, enabled=None):
    """新建或更新工作流（已存在时必须带 version，否则 400）。

    ⚠️ 工作流**没有删除端点**（身份就是事件码），所以「让它不发」只能靠 `enabled=false`
    —— 这正是脚本要**可重复跑**时唯一可用的手法。
    """
    version = None
    status, body = call("GET", "/notification-workflows?page=1&pageSize=50")
    if status == 200:
        existing = next(
            (row for row in records_of(body) if row.get("eventCode") == event_code), None
        )
        if existing is not None:
            version = existing.get("version")
    payload = {
        "templateCode": template_code,
        "channels": ["IN_APP"],
        "recipientUserIds": recipient_ids,
    }
    if version is not None:
        payload["version"] = version
    # ⚠️ enabled 只在**更新**时生效（新建恒为启用，与 Provider 同一约定）
    if enabled is not None:
        payload["enabled"] = enabled
    return call("PUT", f"/notification-workflows/{event_code}", payload)


def inbox_titles(with_token=None):
    headers = {"nexora-token": with_token or token}
    status, body = raw_call("GET", "/notifications?unreadOnly=false&page=1&pageSize=50", None, headers)
    if status != 200:
        return []
    return [str(row.get("title") or "") for row in records_of(body)]


# ── N0 登录 + 夹具（服务器）────────────────────────────────────────────
@section
def N0_setup():
    """登录，并准备 CI runner 与部署目标要引用的服务器。"""
    global token
    print("=== N0 登录 + 夹具 ===")
    status, body = raw_call(
        "POST", "/iam/auth/login", {"username": USERNAME, "password": PASSWORD},
        {"X-Tenant-Id": TENANT},
    )
    token = data_of(body).get("token")
    ctx["userId"] = (data_of(body).get("user") or {}).get("id")
    check(
        "登录 → 200 且有 userId",
        status == 200 and bool(token) and ctx["userId"] is not None,
        f"{status} {code_of(body)}",
    )

    status, body = call("GET", "/servers?page=1&pageSize=1")
    servers = records_of(body)
    if servers:
        ctx["serverId"] = servers[0].get("id")
        info(f"复用既有服务器 {ctx['serverId']}")
    else:
        status, body = call(
            "POST", "/server-credentials",
            {"name": "notify-cred-" + STAMP, "type": "PASSWORD", "plaintext": "notify-not-real"},
        )
        credential_id = data_of(body).get("id")
        status, body = call(
            "POST", "/servers",
            {
                "name": "notify-srv-" + STAMP, "host": "127.0.0.1", "port": 2222,
                "sshUser": "root", "credentialId": credential_id, "environment": "DEV",
            },
        )
        ctx["serverId"] = data_of(body).get("id")
    check("拿到服务器（CI runner 与部署目标都引用它）", ctx.get("serverId") is not None, str(ctx))


# ── N1 模板 + 只配 CI 的工作流 ──────────────────────────────────────────
@section
def N1_templates_and_ci_workflow():
    """建两个模板；**只**给 `ci.run.failed` 配工作流 —— 留给 N3 验证「未配不发」。"""
    print("=== N1 模板 + 工作流（只配 ci.run.failed）===")
    if ctx.get("userId") is None:
        check("配模板/工作流", False, "没有用户 id，跳过")
        return

    # ⚠️ 占位符是 `${x}`（不是 mustache），变量名与各适配器 `variablesOf` 一致
    for code, title, body in (
        ("ci.failed", "构建失败 ${pipelineName}", "仓库 ${repositoryName} 步骤 ${failedStepName}"),
        (
            "deploy.failed",
            "发布失败 ${environmentName}",
            "目标 ${targetName} 版本 ${versionLabel} 结果 ${outcome}",
        ),
    ):
        status, payload = call(
            "POST", "/notification-templates", {"code": code, "title": title, "body": body}
        )
        check(
            f"模板 {code} 就绪（2xx 新建 / 409 已存在）",
            status in (200, 201) or code_of(payload) == "NOTIFICATION_TEMPLATE_CODE_DUPLICATE",
            f"{status} {code_of(payload)}",
        )

    status, body = put_workflow("ci.run.failed", "ci.failed", [ctx["userId"]])
    check("配 ci.run.failed 工作流 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    check(
        "收件人真的存下来了",
        bool(data_of(body).get("recipientUserIds")),
        str(data_of(body).get("recipientUserIds")),
    )


# ── N2 CI 失败 → 通知 ──────────────────────────────────────────────────
@section
def N2_ci_failure_notifies():
    """触发一次必然失败的 CI run → 失败通知应到达收件箱。"""
    print("=== N2 CI 失败 → 通知 ===")
    if not ctx.get("serverId"):
        check("CI 失败通知", False, "没有服务器，跳过")
        return

    status, body = call(
        "POST", "/ci/repositories",
        {
            "name": "notify-repo-" + STAMP, "providerKind": "GITHUB",
            "repoUrl": "https://example.com/n/" + STAMP + ".git",
            "defaultBranch": "main", "confirmed": True,
        },
    )
    repository_id = data_of(body).get("id")
    check("建仓库 → 201", status == 201 and repository_id is not None, f"{status} {body}")
    if repository_id is None:
        return

    # ⚠️ YAML 缩进必须两层（steps 与 name 同级）—— 缩进错了是 400 CI_YAML_INVALID
    yaml_text = (
        "stages:\n"
        "  - name: build\n"
        "    steps:\n"
        "      - name: boom\n"
        "        run: echo notify-" + STAMP + "\n"
    )
    status, body = call(
        "POST", "/ci/pipelines",
        {
            "name": "notify-pipe-" + STAMP, "repositoryId": repository_id,
            "yamlText": yaml_text, "triggers": {"manual": True},
            "runnerServerId": ctx["serverId"], "confirmed": True,
        },
    )
    pipeline_id = data_of(body).get("id")
    check("建流水线 → 201", status == 201 and pipeline_id is not None, f"{status} {code_of(body)}")
    if pipeline_id is None:
        return

    status, body = call("POST", f"/ci/pipelines/{pipeline_id}/runs", {"confirmed": True})
    run_id = data_of(body).get("runId") or data_of(body).get("id")
    check("触发 run → 202", status == 202 and run_id is not None, f"{status} {code_of(body)}")
    if run_id is None:
        return

    final_status = None
    for _ in range(40):
        status, body = call("GET", f"/ci/runs/{run_id}")
        final_status = data_of(body).get("status")
        if final_status in ("SUCCEEDED", "FAILED", "CANCELLED", "SKIPPED"):
            break
        time.sleep(1)
    info(f"run {run_id} 终态={final_status}")
    check(
        "run 落到 FAILED（本机 runner 无凭据；通知只在 FAILED 发）",
        final_status == "FAILED",
        str(final_status),
    )

    # 通知是**异步**的（在执行线程里发），给它一点时间
    deadline = time.time() + 20
    hit = None
    while time.time() < deadline:
        hit = next((t for t in inbox_titles() if "构建失败" in t), None)
        if hit:
            break
        time.sleep(2)
    check(
        "⚠️ 构建失败通知到达收件箱（M14 → M20 在**异步执行线程**里也是通的）",
        hit is not None,
        f"最近标题：{inbox_titles()[:5]}",
    )
    ctx["ciTitle"] = hit


# ── N3 未配工作流的事件码 → 不发 ───────────────────────────────────────
@section
def N3_unconfigured_silently_skipped():
    """⚠️ 「没有配置」/「配了但停用」→ **不发**，且两者都是正常行为（不是错误）。

    判据：`sendByEvent` 返回 `NO_WORKFLOW` / `DISABLED`，
    三个生产者都把它们当「我没开」处理 ——
    M14/M15 的适配器**只对 `RECIPIENTS_MISSING` 记 WARN**（那是配置错误）。

    ⚠️ 工作流没有删除端点（身份就是事件码），所以「让它不发」用 `enabled=false` 构造；
    这与「没配」在**调用方看到的语义**上是同一个分支族（都不发、都不 WARN）。
    """
    print("=== N3 停用工作流 → 不发（DISABLED 不是错误）===")
    if not ctx.get("serverId"):
        check("停用不发", False, "没有服务器，跳过")
        return

    # 先把部署工作流**建出来再停用**，确保 N4 面对的是一个确定的状态
    status, body = put_workflow(
        "deployment.release.failed", "deploy.failed", [ctx["userId"]], enabled=False
    )
    check("停用 deployment.release.failed 工作流 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    check(
        "工作流确实处于停用态",
        data_of(body).get("enabled") is False,
        str(data_of(body).get("enabled")),
    )

    status, body = call(
        "POST", "/deployment/environments",
        {"name": "notify-env-" + STAMP, "protectionLevel": "NORMAL", "confirmed": True},
    )
    environment_id = data_of(body).get("id")
    status, body = call(
        "POST", "/deployment/targets",
        {
            "environmentId": environment_id, "serverId": ctx["serverId"],
            "name": "notify-target-" + STAMP, "deployPath": "/tmp/notify-" + STAMP,
            "deployCommand": "echo d", "rollbackCommand": "echo r", "confirmed": True,
        },
    )
    target_id = data_of(body).get("id")
    check(
        "建部署环境与目标 → 2xx",
        environment_id is not None and target_id is not None,
        f"{status} {body}",
    )
    if target_id is None:
        return
    ctx["environmentName"] = f"notify-env-{STAMP}"

    status, body = call(
        "POST", "/deployment/releases",
        {
            "targetId": target_id, "versionLabel": "v" + STAMP,
            "artifactRef": "registry.example.com/notify:" + STAMP, "confirmed": True,
        },
    )
    release_id = data_of(body).get("id")
    check("建发布单 → 201", status == 201 and release_id is not None, f"{status} {body}")
    if release_id is None:
        return
    ctx["releaseId"] = release_id
    ctx["versionLabel"] = "v" + STAMP

    before = set(inbox_titles())
    status, body = call("POST", f"/deployment/releases/{release_id}/start?confirmed=true", None)
    check("开始发布 → 202", status == 202, f"{status} {code_of(body)}")

    final_status = None
    for _ in range(40):
        status, body = call("GET", f"/deployment/releases/{release_id}")
        final_status = data_of(body).get("status")
        if final_status in ("SUCCEEDED", "FAILED", "CANCELLED"):
            break
        time.sleep(1)
    info(f"发布 {release_id} 终态={final_status}")
    check("发布落到 FAILED", final_status == "FAILED", str(final_status))

    time.sleep(6)
    new_titles = set(inbox_titles()) - before
    check(
        "⚠️ 停用态的工作流**不发**（新增标题里没有「发布失败」）",
        not any("发布失败" in title for title in new_titles),
        f"新增标题：{sorted(new_titles)[:5]}",
    )


# ── N4 补配工作流 → 再发一次 → 通知到达 ────────────────────────────────
@section
def N4_configured_deploy_notifies():
    """把工作流**启用**后再发一次 —— 这次必须收到。"""
    print("=== N4 启用工作流 → 发布失败通知到达 ===")
    release_id = ctx.get("releaseId")
    target_known = ctx.get("versionLabel") is not None
    if not release_id or not target_known:
        check("启用后通知", False, "缺发布单，跳过")
        return

    status, body = put_workflow(
        "deployment.release.failed", "deploy.failed", [ctx["userId"]], enabled=True
    )
    check("启用 deployment.release.failed → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    check("工作流确实处于启用态", data_of(body).get("enabled") is True,
          str(data_of(body).get("enabled")))

    # 再建一张发布单（旧的已终态，不能重跑）
    status, body = call("GET", "/deployment/releases?page=1&pageSize=1")
    rows = records_of(body)
    target_id = ctx.get("targetId") or (rows[0].get("targetId") if rows else None)
    if target_id is None:
        check("再建发布单", False, "拿不到部署目标")
        return

    status, body = call(
        "POST", "/deployment/releases",
        {
            "targetId": target_id, "versionLabel": "v2" + STAMP,
            "artifactRef": "registry.example.com/notify:2" + STAMP, "confirmed": True,
        },
    )
    second_id = data_of(body).get("id")
    check("再建发布单 → 201", status == 201 and second_id is not None, f"{status} {body}")
    if second_id is None:
        return

    before = set(inbox_titles())
    status, body = call("POST", f"/deployment/releases/{second_id}/start?confirmed=true", None)
    check("开始发布 → 202", status == 202, f"{status} {code_of(body)}")

    deadline = time.time() + 25
    hit = None
    while time.time() < deadline:
        hit = next((t for t in (set(inbox_titles()) - before) if "发布失败" in t), None)
        if hit:
            break
        time.sleep(2)
    check(
        "⚠️ 发布失败通知到达收件箱（M15 → M20 同样在异步执行线程里）",
        hit is not None,
        f"新增标题：{sorted(set(inbox_titles()) - before)[:5]}",
    )
    ctx["deployTitle"] = hit


# ── N5 模板变量真的被渲染 ──────────────────────────────────────────────
@section
def N5_variables_rendered():
    """⚠️ 「收到了」不等于「渲染对了」—— 标题里必须是变量值，不是占位符。"""
    print("=== N5 模板变量已渲染 ===")
    titles = inbox_titles()
    for label, keyword in (("CI", "构建失败"), ("部署", "发布失败")):
        hit = next((t for t in titles if keyword in t), None)
        if hit is None:
            check(f"{label} 通知可用于渲染断言", False, f"没有「{keyword}」标题")
            continue
        check(f"⚠️ {label} 通知标题不含残留占位符", "${" not in hit and "{{" not in hit, hit)
        check(f"⚠️ {label} 通知标题带本次时间戳（变量真的替换了）", STAMP in hit, hit)


# ── N6 只发给配置的收件人（收件箱按用户隔离）────────────────────────────
@section
def N6_only_configured_recipients():
    """⚠️⚠️ 收件箱的 5 个端点**没有权限点** —— 唯一的防线就是「按当前用户过滤」。

    所以「换个用户能不能读到别人的通知」是本模块**最严重**的一条断言：
    漏掉过滤 = 租户内任何人都能读全租户的通知，而且**不报错**。

    本段做法：现建**第二个账号**（租户级成员），用它登录后读收件箱，
    断言看不到发给 `notify` 的那两条通知；再验证 `GET /notifications/{id}` 返回 **404**（不是 403）。
    """
    print("=== N6 收件箱按用户隔离（无权限点 → 唯一防线是过滤）===")

    # ⚠️ **总是现建**第二个账号：复用既有账号时会撞上「不知道它的密码」——
    #    那样这段会静默退化成「跳过」，而跳过等于没测。
    other_username = "notify2" + STAMP[-5:]
    status, body = call(
        "POST", "/iam/users",
        {
            "username": other_username,
            "displayName": "第二账号 " + STAMP,
            "password": PASSWORD,
            "email": f"notify2{STAMP}@example.com",
        },
    )
    other_id = data_of(body).get("id")
    check(
        "建第二个账号（用于构造「别人看不到」的反例）",
        status in (200, 201) and other_id is not None,
        f"{status} {code_of(body)}",
    )
    if other_id is None:
        return

    # 用第二个账号登录（⚠️ 登录要带 X-Tenant-Id）
    status, body = raw_call(
        "POST", "/iam/auth/login",
        {"username": other_username, "password": PASSWORD},
        {"X-Tenant-Id": TENANT},
    )
    other_token = data_of(body).get("token")
    check("第二个账号能登录", status == 200 and bool(other_token), f"{status} {code_of(body)}")
    if not other_token:
        return

    other_titles = inbox_titles(with_token=other_token)
    leaked = [t for t in other_titles if STAMP in t]
    check(
        "⚠️⚠️ 别人的收件箱里**没有**本次发给 notify 的通知（按用户过滤真的生效）",
        len(leaked) == 0,
        f"泄漏 {len(leaked)} 条：{leaked[:3]}",
    )

    # 详情端点：跨用户必须 404（不是 403 —— 403 等于确认「这条通知存在」）
    status, body = call("GET", "/notifications?unreadOnly=false&page=1&pageSize=50")
    mine = [row for row in records_of(body) if STAMP in str(row.get("title") or "")]
    if mine:
        target_id = mine[0].get("id")
        status, payload = raw_call(
            "GET", f"/notifications/{target_id}", None, {"nexora-token": other_token}
        )
        check(
            "⚠️ 别人的通知详情 → 404（不是 200 / 403）",
            status == 404,
            f"{status} {code_of(payload)}",
        )
    else:
        check("当前用户收件箱里有本次通知（用于详情断言）", False, str(other_titles[:3]))


# ── 主流程 ─────────────────────────────────────────────────────────────
def main():
    only = None
    args = sys.argv[1:]
    if "--list" in args:
        for func in SECTIONS:
            print(f"{func.__name__:32} {func.__doc__.splitlines()[0] if func.__doc__ else ''}")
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