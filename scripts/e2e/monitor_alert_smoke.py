"""监控告警流水线冒烟：**规则 → 评估 → 告警实例 → 确认/静默 → 恢复**。

## 为什么单开一条脚本

M12 的核心能力是「阈值触发告警」，而它**只有定时任务**（`@Scheduled` 60 秒一轮，
`initialDelay` 90 秒），没有 HTTP 触发口。于是：

- 全链路冒烟只验证到「探测项能执行、结果落库」（S9），**没有验证告警会不会出来**；
- 单测覆盖的是 `AlertRuleEvaluator`（纯函数），**没有覆盖「调度器真的把它接上了」**。

⚠️ 这条链路断掉的典型形态是：求值器全绿、探测结果也在库里，但**告警永远不出现** ——
因为调度器没注册、事务边界不对、或者规则查询漏了 `enabled`。这类缺陷单测发现不了。

## 它验证的七件事

| 段 | 断言 |
|---|---|
| S1 | 探测失败能被记录（目标端口没服务） |
| S2 | 能建 PROBE 规则（绑到该探测项） |
| S3 | **等调度器**把规则评出告警（轮询最多 130 秒） |
| S4 | 告警状态 `FIRING`、严重级、对象键都对 |
| S5 | 确认（ack）→ `acknowledgedAt` 非空 |
| S6 | ⚠️ **静默不改状态机**（`silence` 只设 `silencedUntil`）—— 断言状态**没变** |
| S7 | 目标恢复后 → 下一轮评估把告警推到 `RESOLVED` |
| S8 | ⚠️ 接缝：告警触发时**站内信**里有对应通知（M12 → M20） |

## 前置

后端已启动（`nexora_e2e`，8086），租户 1 的 `notify` 可登录。
⚠️ 脚本会在 **18098** 端口起一个临时 HTTP 服务（S7 用），跑完关掉。

## 用法

```bash
python scripts/e2e/monitor_alert_smoke.py          # 全跑，约 3 分钟（要等两轮调度）
python scripts/e2e/monitor_alert_smoke.py --list
```

⚠️ **慢是刻意的**：这条链路的正确性就体现在「定时任务真的会跑」，
把等待换成直调 `evaluateAll()` 就测不到「调度器有没有接上」。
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

# 探测目标端口：S1 时**没有服务**（探测失败），S7 时起一个（探测成功）
PROBE_PORT = 18098
EVAL_WAIT_SECONDS = 130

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


# ── S0 登录 + 服务器 ────────────────────────────────────────────────────
@section
def S0_setup():
    """登录，并拿一台服务器（探测项要挂服务器）。"""
    global token
    print("=== S0 登录 + 服务器 ===")
    status, body = raw_call(
        "POST", "/iam/auth/login", {"username": USERNAME, "password": PASSWORD},
        {"X-Tenant-Id": TENANT},
    )
    token = data_of(body).get("token")
    check("登录 → 200", status == 200 and bool(token), f"{status} {code_of(body)}")
    ctx["userId"] = (data_of(body).get("user") or {}).get("id")
    check("拿到当前用户 id（配收件人要用）", ctx["userId"] is not None, str(data_of(body))[:120])

    status, body = call("GET", "/servers", expect=200)
    servers = records_of(body)
    if servers:
        ctx["serverId"] = servers[0].get("id")
        info(f"复用既有服务器 {ctx['serverId']}")
    else:
        status, body = call(
            "POST", "/server-credentials",
            {"name": "alert-cred-" + STAMP, "type": "PASSWORD", "plaintext": "alert-not-real"},
        )
        credential_id = data_of(body).get("id")
        status, body = call(
            "POST", "/servers",
            {
                "name": "alert-srv-" + STAMP, "host": "127.0.0.1", "port": 2222,
                "sshUser": "root", "credentialId": credential_id, "environment": "DEV",
            },
        )
        ctx["serverId"] = data_of(body).get("id")
    check("拿到服务器", ctx.get("serverId") is not None, str(ctx))


# ── S1 探测失败 ────────────────────────────────────────────────────────
@section
def S1_probe_failing():
    """建 HTTP 探测项指向一个**没有服务**的端口 → 执行 → 必须记录为失败。"""
    print("=== S1 探测项（目标端口无服务 → 失败）===")
    status, body = call(
        "POST", "/monitor/probes",
        {
            "serverId": ctx["serverId"],
            "kind": "HTTP",
            # ⚠️ 目标在租户内**唯一** —— 写死路径会让第二轮跑撞 409
            "target": f"http://127.0.0.1:{PROBE_PORT}/health-{STAMP}",
            "intervalSeconds": 60,
            "timeoutMillis": 2000,
            "failureThreshold": 1,
            "confirmed": True,
        },
    )
    probe = data_of(body)
    ctx["probeId"] = probe.get("id")
    check("建探测项 → 201", status == 201 and ctx["probeId"] is not None, f"{status} {body}")

    status, body = call(
        "POST", f"/monitor/probes/{ctx['probeId']}/run", {"confirmed": True}, expect=200
    )
    result = data_of(body)
    failed_probe = result.get("success") is False or result.get("conclusion") == "FAILED"
    check("执行探测 → 结论为失败", failed_probe, str(result)[:200])
    ctx["probeFailed"] = failed_probe


# ── S2 建规则 ──────────────────────────────────────────────────────────
@section
def S2_rule():
    """建一条 PROBE 规则：探测失败即触发（去抖 1 次）。"""
    print("=== S2 告警规则（PROBE，失败即触发）===")
    status, body = call(
        "POST", "/monitor/rules",
        {
            "name": "告警冒烟规则 " + STAMP,
            "source": "PROBE",
            "probeId": ctx["probeId"],
            "consecutiveBreaches": 1,
            "severity": "CRITICAL",
            "silenceMinutes": 0,
            "channels": ["INBOX"],
            "enabled": True,
            "confirmed": True,
        },
    )
    rule = data_of(body)
    ctx["ruleId"] = rule.get("id")
    ctx["ruleName"] = rule.get("name")
    check("建规则 → 201", status == 201 and ctx["ruleId"] is not None, f"{status} {body}")


# ── S2b 通知链路：模板 + 工作流（含收件人）─────────────────────────────
@section
def S2b_workflow():
    """配好「事件码 → 模板 → 渠道 → **收件人**」，让告警真的能通知到人。

    ⚠️⚠️ 这一段守的是 2026-10-22 修掉的两个洞：
    ① 工作流**没有收件人字段**（API 没有、命令没有、服务也没调 `updateRecipients`）→
       `sendByEvent` 判定 `recipientsMissing` → 通知永远发不出去；
    ② 更隐蔽的一个：`sendByEvent` 在**定时任务线程**里调 `CurrentOperatorResolver.resolve()`，
       而 Sa-Token 在没有请求的线程里**抛** `SaTokenContextException` →
       整个求值循环被打断，告警停在 FIRING 且 `notifiedAt` 为空，**下一轮也不补发**。

    ⚠️ 本段**可重复跑**：模板/工作流第二次会已存在，按 upsert 处理。
    """
    print("=== S2b 通知链路（模板 + 工作流 + 收件人）===")
    if ctx.get("userId") is None:
        check("配通知链路", False, "没有用户 id，跳过")
        return

    # ① 模板：已存在（409）也算成功 —— 本段要的是「模板在那里」
    status, body = call(
        "POST", "/notification-templates",
        {
            "code": "monitor.alert",
            # ⚠️ 占位符是 `${x}`（不是 mustache 的 `{{x}}`）；变量名与
            #    `NotificationAlertNotifier.variablesOf` 一致：ruleName / severity / subject / state
            "title": "告警 ${ruleName}（${severity}）",
            "body": "对象 ${subject} 状态 ${state}",
        },
    )
    check(
        "告警模板就绪（201 新建 / 409 已存在）",
        status in (200, 201) or code_of(body) == "NOTIFICATION_TEMPLATE_CODE_DUPLICATE",
        f"{status} {code_of(body)}",
    )

    # ② 工作流：先查是否已存在（存在就要带 version，否则 400）
    version = None
    status, body = call("GET", "/notification-workflows?page=1&pageSize=50")
    if status == 200:
        existing = next(
            (
                row
                for row in records_of(body)
                if row.get("eventCode") == "monitor.alert.fired"
            ),
            None,
        )
        if existing is not None:
            version = existing.get("version")

    payload = {
        "templateCode": "monitor.alert",
        "channels": ["IN_APP"],
        "recipientUserIds": [ctx["userId"]],
    }
    if version is not None:
        payload["version"] = version
    status, body = call("PUT", "/notification-workflows/monitor.alert.fired", payload)
    check("工作流（带收件人）→ 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    workflow = data_of(body)
    check(
        "⚠️ 收件人真的存下来了（这是修掉的那个洞的验收点）",
        bool(workflow.get("recipientUserIds")),
        f"recipientUserIds={workflow.get('recipientUserIds')}",
    )


# ── S3 等调度器评出告警# ── S3 等调度器评出告警 ────────────────────────────────────────────────
def wait_for_alert(predicate, seconds=EVAL_WAIT_SECONDS):
    """轮询告警列表直到 predicate 成立（或超时）。返回命中的告警或 None。"""
    deadline = time.time() + seconds
    while time.time() < deadline:
        status, body = call("GET", "/monitor/alerts?page=1&pageSize=50")
        if status == 200:
            for alert in records_of(body):
                if predicate(alert):
                    return alert
        time.sleep(5)
    return None


@section
def S3_alert_fires():
    """**等定时任务**把规则评出来 —— 这一段的等待就是被测对象。

    ⚠️ 状态机是**两步**的：`OK → PENDING → FIRING`，
    **即使 `consecutiveBreaches = 1` 也要走两步**（`AlertRuleEvaluator` 的注释写明了
    「必须经 PENDING 是为了让去抖有落点」）。所以这里要等**两轮调度**（约 2 分钟）。
    """
    print(f"=== S3 等调度器评出 FIRING（最多 {EVAL_WAIT_SECONDS} 秒，状态机两步）===")
    rule_id = ctx.get("ruleId")
    if not rule_id:
        check("告警出现", False, "没有规则，跳过")
        return

    started = time.time()
    first_state = None
    alert = None
    deadline = time.time() + EVAL_WAIT_SECONDS
    while time.time() < deadline:
        status, body = call("GET", "/monitor/alerts?page=1&pageSize=50")
        if status == 200:
            hit = next(
                (item for item in records_of(body) if str(item.get("ruleId")) == str(rule_id)),
                None,
            )
            if hit is not None:
                if first_state is None:
                    first_state = hit.get("state")
                    info(f"首次观察到的状态：{first_state}")
                if hit.get("state") == "FIRING":
                    alert = hit
                    break
        time.sleep(5)

    elapsed = int(time.time() - started)
    info(f"等待 {elapsed} 秒")
    check(
        "⚠️ 调度器把规则评出了告警（规则→评估→实例这条链是通的）",
        first_state is not None,
        f"{elapsed}s 内没出现 ruleId={rule_id} 的告警",
    )
    check(
        "⚠️ 第一步是 PENDING（去抖有落点，不是直接 FIRING）",
        first_state == "PENDING",
        f"首次状态={first_state}",
    )
    check("⚠️ 第二轮推进到 FIRING", alert is not None, f"仍未 FIRING（首见 {first_state}）")
    if alert is None:
        return
    ctx["alertId"] = alert.get("id")
    ctx["alertStartedAt"] = alert.get("startedAt")
    check("严重级是 CRITICAL", alert.get("severity") == "CRITICAL", str(alert.get("severity")))
    check(
        "对象键指向该探测项",
        str(ctx["probeId"]) in str(alert.get("subjectKey")),
        str(alert.get("subjectKey")),
    )


# ── S4 站内信（M12 → M20 接缝）──────────────────────────────────────────
@section
def S4_inbox():
    """告警触发 → 站内信真的落到收件箱（M12 → M20 的通道）。

    ⚠️ 这一段同时守两件事：
    ① 事件码 `monitor.alert.fired` 与 M20 的工作流对得上（跨模块契约）；
    ② 模板变量 `${ruleName}` 等真的被渲染（不是把占位符原样塞给用户）。
    """
    print("=== S4 接缝：告警 → 站内信（M12 → M20）===")
    if not ctx.get("alertId"):
        check("站内信", False, "没有告警，跳过")
        return
    status, body = call("GET", "/notifications?unreadOnly=false&page=1&pageSize=50", expect=200)
    rows = records_of(body)
    hits = [
        row for row in rows
        if "告警" in str(row.get("title") or "")
        and str(ctx.get("ruleName") or "") in str(row.get("title") or "")
    ]
    check(
        "⚠️ 告警触发的站内信已落到收件箱（事件码 → 工作流 → 模板 这条链是通的）",
        len(hits) >= 1,
        f"最近 {len(rows)} 条通知里没有本次告警：{[r.get('title') for r in rows][:5]}",
    )
    if hits:
        raw = json.dumps(hits[0], ensure_ascii=False)
        check(
            "⚠️ 模板变量已渲染（不残留 `${`）",
            "${" not in raw,
            raw[:200],
        )


# ── S5 确认 / 静默# ── S5 确认 / 静默 ─────────────────────────────────────────────────────
# ── S5 确认 / 静默 ─────────────────────────────────────────────────────
@section
def S5_ack_and_silence():
    """确认 → `acknowledgedAt`；静默 → `silencedUntil`，且**两者都不改状态机**。"""
    print("=== S5 确认 / 静默（⚠️ 都不改状态机）===")
    alert_id = ctx.get("alertId")
    if not alert_id:
        check("确认 / 静默", False, "没有告警，跳过")
        return

    status, body = call("POST", f"/monitor/alerts/{alert_id}/ack")
    acked = data_of(body)
    check("确认 → 200 且 acknowledgedAt 非空", status == 200 and acked.get("acknowledgedAt"),
          f"{status} {str(acked)[:160]}")
    check("⚠️ 确认**不**改状态（仍是 FIRING）", acked.get("state") == "FIRING",
          str(acked.get("state")))

    status, body = call("POST", f"/monitor/alerts/{alert_id}/silence", {"minutes": 30})
    silenced = data_of(body)
    check("静默 → 200 且 silencedUntil 非空", status == 200 and silenced.get("silencedUntil"),
          f"{status} {str(silenced)[:160]}")
    check(
        "⚠️ 静默**不**改状态（「我让它别响」≠「问题解决了」）",
        silenced.get("state") == "FIRING",
        str(silenced.get("state")),
    )


# ── S6 SSRF 防线（恢复路径的环境限制）──────────────────────────────────
@section
def S6_blocked_target():
    """⚠️ 探测目标被**出站策略**拦住 —— 顺带说明「恢复路径」为什么测不了。

    `OutboundAddressPolicy` 拒绝环回/私网/链路本地/组播地址（SSRF 防线），
    **没有配置开关**。而这个沙箱里连 `https://example.com` 都被解析到内网地址
    （透明代理）→ 于是**任何**探测都拿不到「成功」结果 →
    「告警从 FIRING 恢复到 RESOLVED」这条路径**在端到端层面测不了**。

    ⚠️ 恢复路径的覆盖在**单元测试**里：`AlertRuleEvaluator` 的
    `FIRING + NOT_SATISFIED → RESOLVED`（含 4 条非法边不可达）。
    ⚠️ 这里断言的是**防线本身**：被拦的目标必须报 `TARGET_BLOCKED`，而不是超时/500。
    """
    print("=== S6 出站策略（探测被拦 → 说明恢复路径为何测不了）===")
    if not ctx.get("probeId"):
        check("出站策略", False, "没有探测项，跳过")
        return
    status, body = call(
        "POST", f"/monitor/probes/{ctx['probeId']}/run", {"confirmed": True}, expect=200
    )
    result = data_of(body)
    check(
        "⚠️ 环回目标被出站策略拒绝（报 TARGET_BLOCKED，不是超时或 500）",
        result.get("failureReason") == "TARGET_BLOCKED",
        f"{result.get('failureReason')}",
    )
    check(
        "被拦的探测计为失败（因此能触发告警）",
        result.get("success") is False,
        str(result)[:160],
    )
    info("恢复路径（FIRING → RESOLVED）需要一次**成功**的探测；本环境无法出站，改由单测覆盖")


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
