"""M21 计费模块的真实 HTTP 冒烟（真库 nexora_e2e + 真 Flyway 迁移）。

覆盖 `09` §六 的 2174–2181：商品 → 套餐 → 订阅 → 出账 → 用券 → 开单 → 支付 → 确认 → 退款 → 取消 → 重新订阅。

⚠️ 与 MockMvc（`BillingApiIntegrationTest`）的分工：
MockMvc 验的是**契约细节**（状态码 / 信封 / 权限 403），走的是测试事务；
本脚本验的是**真实 HTTP + 真库 + 真迁移**——包括「jar 是不是最新的」
（`MEMORY.md` 2.1：改完模块只跑消费方会测到旧 jar，那种错只有真启动能发现）。

⚠️ 数据全部带时间戳后缀；跑完不清理也可以（e2e 库是消耗品），
但**不删**任何共享数据（商品/套餐是平台级，删了会影响别的手工验证）。

前置：
  1. 后端已启动（`nexora_e2e` 库，8086 端口）；
  2. 租户 1 的 `TENANT_OWNER` 已持有 `billing:*`（见 `m21_grant.sql`）——
     ⚠️ 内置角色**不会**自动刷新已存在租户（O-13 的边界），新模块必须手工补一次。
"""

import io
import json
import os
import sys
import time
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8086/api/v1"
# ⚠️ 绕开本机 HTTP 代理：不加这一行，127.0.0.1 也会被送进代理，症状是莫名的 502。
_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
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

passed = []
failed = []
token = None


def raw_call(method, path, body=None, headers=None):
    data = None if body is None else json.dumps(body).encode("utf-8")
    request = urllib.request.Request("http://127.0.0.1:8086/api/v1" + path, data=data, method=method)
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    if body is not None:
        request.add_header("Content-Type", "application/json")
    try:
        with _OPENER.open(request, timeout=30) as response:
            text = response.read().decode("utf-8")
            return response.status, (json.loads(text) if text.strip().startswith("{") else {})
    except urllib.error.HTTPError as error:
        text = error.read().decode("utf-8") or "{}"
        try:
            return error.code, json.loads(text)
        except json.JSONDecodeError:
            return error.code, {"raw": text}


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


def data_of(payload):
    return payload.get("data") or {}


STAMP = str(int(time.time() * 1000))

print("=== 0. 登录（真实登录接口）===")
status, body = raw_call(
    "POST",
    "/iam/auth/login",
    {"username": USERNAME, "password": PASSWORD},
    {"X-Tenant-Id": TENANT},
)
if status != 200:
    raise SystemExit(f"登录失败（{status}）：{body}")
token = data_of(body)["token"]
permissions = set(data_of(body).get("permissions") or [])
billing_points = sorted(code for code in permissions if code.startswith("billing:"))
check(
    "TENANT_OWNER 持有 billing:* 4 个点（⚠️ 缺了说明内置角色未刷新，先跑 m21_grant.sql）",
    billing_points == ["billing:invoice", "billing:manage", "billing:payment", "billing:view"],
    str(billing_points),
)

print("=== 1. 限额（端点 21）===")
status, body = call("GET", "/billing/limits", expect=200)
limits = data_of(body)
check(
    "limits 三个字段齐全",
    set(limits.keys()) == {"maxTrialDays", "maxGraceDays", "pageMaxSize"},
    str(limits),
)

print("=== 2. 商品（端点 2）===")
product_body = {"code": "prod-" + STAMP, "name": "冒烟商品 " + STAMP}
status, body = call("POST", "/billing/products", product_body)
check("缺 confirmed → 428", status == 428 and body.get("code") == "CONFIRMATION_REQUIRED", str(body))
status, body = call("POST", "/billing/products", {**product_body, "confirmed": True}, expect=201)
product_id = data_of(body)["id"]
check("建商品 → 201", product_id > 0, str(body))

print("=== 3. 套餐（端点 4）===")
status, body = call(
    "POST",
    "/billing/plans",
    {
        "productId": product_id,
        "code": "plan-" + STAMP,
        "name": "冒烟套餐（月付）",
        "priceMinor": 9900,
        "currency": "CNY",
        "billingPeriod": "MONTH",
        "trialDays": 14,
        "confirmed": True,
    },
    expect=201,
)
plan_id = data_of(body)["id"]
check("建套餐 → 201", plan_id > 0, str(body))
check("价格回读 = 9900 CNY", data_of(body).get("priceMinor") == 9900, str(body))

print("=== 4. ⚠️ 改价即 409（端点 5）===")
status, body = call(
    "PATCH",
    f"/billing/plans/{plan_id}",
    {"priceMinor": 8800, "version": 0, "confirmed": True},
)
check(
    "带 priceMinor 改套餐 → 409 PLAN_PRICE_IMMUTABLE",
    status == 409 and body.get("code") == "BILLING_PLAN_PRICE_IMMUTABLE",
    str(body),
)

print("=== 5. 订阅（端点 7）===")
# ⚠️⚠️ **先清场**：本脚本最后一步是「取消 → 重新订阅」，会留下一个**活跃订阅** ⇒
#    下一次跑必然 `409 BILLING_SUBSCRIPTION_EXISTS`。
#    第一版直接 `expect=201` 建订阅，于是**第二次跑就中断在这一步**，
#    后面 10 个段（出账 / 用券 / 开单 / 支付 / 退款 / 用量 / 取消 / 重订阅）**全部消失** ——
#    汇总里只看得到一条红。这与 `full_chain` 的 `expect=200` 是同一个形态：
#    **`expect=` 用在「可能因上次遗留而失败」的端点上 = 静默丢失覆盖面。**
#    ⇒ 清场后再建，脚本变成**可重复运行**。
status, listing = call("GET", "/billing/subscriptions", expect=200)
rows = data_of(listing)
rows = rows if isinstance(rows, list) else (rows or {}).get("records") or []
for row in rows:
    if row.get("status") in ("TRIALING", "ACTIVE"):
        stale_id = row["id"]
        cancel_status, _ = call(
            "PATCH",
            f"/billing/subscriptions/{stale_id}",
            {"action": "CANCEL", "version": row.get("version", 0), "confirmed": True},
        )
        if cancel_status == 409:
            # 版本被中间推进过 —— 读一次当前值再试（与尾部同一手法）
            _, current = call("GET", "/billing/subscription", expect=200)
            cancel_status, _ = call(
                "PATCH",
                f"/billing/subscriptions/{stale_id}",
                {
                    "action": "CANCEL",
                    "version": data_of(current).get("version", 0),
                    "confirmed": True,
                },
            )
        print(f"  info 清场：取消上一跑遗留的活跃订阅 id={stale_id} → {cancel_status}")

status, body = call(
    "POST", "/billing/subscriptions", {"planId": plan_id, "confirmed": True}
)
check(
    "建订阅 → 201 TRIALING",
    status == 201 and data_of(body).get("status") == "TRIALING",
    f"{status} {(body or {}).get('code')}",
)
subscription_id = data_of(body)["id"]
check("周期已算出", bool(data_of(body).get("currentPeriodEnd")), str(body))
status, body = call(
    "POST", "/billing/subscriptions", {"planId": plan_id, "confirmed": True}
)
check(
    "已有活跃订阅再建 → 409",
    status == 409 and body.get("code") == "BILLING_SUBSCRIPTION_EXISTS",
    str(body),
)

print("=== 6. 出账幂等（端点 11）===")
status, first = call(
    "POST", f"/billing/subscriptions/{subscription_id}/invoices", {"confirmed": True}, expect=201
)
invoice_id = data_of(first)["id"]
check("首次出账 → 201", invoice_id > 0, str(first))
check("账单为 DRAFT", data_of(first).get("status") == "DRAFT", str(first))
check("小计 = 9900", data_of(first).get("subtotalMinor") == 9900, str(first))
status, second = call(
    "POST", f"/billing/subscriptions/{subscription_id}/invoices", {"confirmed": True}, expect=200
)
check(
    "⚠️ 同周期再出 → 200 且是同一张（不是 409、不是新的一张）",
    data_of(second).get("id") == invoice_id,
    str(second),
)

print("=== 7. 建券 + 用券（端点 23 / 20）===")
now = time.time()
status, body = call(
    "POST",
    "/billing/coupons",
    {
        "code": "SMOKE" + STAMP,
        "discountType": "PERCENT",
        "discountValue": 1000,
        "validFrom": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(now - 3600)),
        "validTo": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(now + 86400)),
        "maxRedemptions": 100,
        "confirmed": True,
    },
    expect=201,
)
coupon_code = data_of(body)["code"]
check("建券 → 201", coupon_code.startswith("SMOKE"), str(body))
status, body = call(
    "POST",
    f"/billing/invoices/{invoice_id}/coupon",
    {"code": coupon_code, "version": 0, "confirmed": True},
)
check("用券 → 200", status == 200, str(body))
check(
    "10% 折扣后应付 = 8910（9900 − 990）",
    data_of(body).get("discountMinor") == 990 and data_of(body).get("totalMinor") == 8910,
    str(body),
)
invoice_version = data_of(body).get("version")
status, body = call(
    "POST",
    f"/billing/invoices/{invoice_id}/coupon",
    {"code": coupon_code, "version": invoice_version, "confirmed": True},
)
check(
    "同一张券再用 → 409 ALREADY_REDEEMED（库层唯一索引兜底）",
    status == 409 and body.get("code") == "BILLING_COUPON_ALREADY_REDEEMED",
    str(body),
)

print("=== 8. 开单（端点 12）===")
status, body = call(
    "PATCH",
    f"/billing/invoices/{invoice_id}",
    {"action": "OPEN", "version": invoice_version, "confirmed": True},
    expect=200,
)
check("DRAFT → OPEN", data_of(body).get("status") == "OPEN", str(body))
invoice_version = data_of(body).get("version")

print("=== 9. 支付（端点 13 / 14）===")
status, body = call(
    "POST", f"/billing/invoices/{invoice_id}/payments", {"confirmed": True}, expect=201
)
payment_id = data_of(body)["id"]
check("发起支付 → 201 PENDING", data_of(body).get("status") == "PENDING", str(body))
check(
    "MANUAL 流水号已生成",
    str(data_of(body).get("externalId", "")).startswith("MANUAL-"),
    str(body),
)
status, body = call(
    "PATCH", f"/billing/payments/{payment_id}", {"action": "CONFIRM", "confirmed": True}, expect=200
)
check("确认到账 → 200 SUCCEEDED", data_of(body).get("status") == "SUCCEEDED", str(body))

print("=== 10. ⚠️ 确认后账单变 PAID（从账单侧读回来）===")
status, body = call("GET", "/billing/invoices?page=1&pageSize=20", expect=200)
records = data_of(body).get("records") or []
paid = [item for item in records if item.get("id") == invoice_id]
check("账单已 PAID", paid and paid[0].get("status") == "PAID", str(paid))
check("paidAt 非空", paid and bool(paid[0].get("paidAt")), str(paid))

print("=== 11. 退款累计（端点 16 / 22）===")
status, body = call(
    "POST",
    f"/billing/payments/{payment_id}/refunds",
    {"amountMinor": 8910, "reason": "冒烟：全额退款", "confirmed": True},
    expect=201,
)
check("全额退款 → 201", data_of(body).get("status") == "PENDING", str(body))
status, body = call(
    "POST",
    f"/billing/payments/{payment_id}/refunds",
    {"amountMinor": 1, "reason": "冒烟：多退一分", "confirmed": True},
)
check(
    "⚠️ 再退 1 分 → 400（累计含在途）",
    status == 400 and body.get("code") == "BILLING_REFUND_EXCEEDS_PAID",
    str(body),
)
status, body = call("GET", f"/billing/payments/{payment_id}/refunds", expect=200)
check(
    "被拒后累计没被推进（只有 1 条）",
    len(data_of(body) if isinstance(data_of(body), list) else []) == 1
    or len(body.get("data") or []) == 1,
    str(body),
)

print("=== 12. 用量（端点 17 / 18）===")
status, body = call(
    "POST", "/billing/usage", {"metric": "api.calls", "quantity": 42}, expect=201
)
check("记用量 → 201（不确认、不出账）", data_of(body).get("quantity") == 42, str(body))
status, body = call("GET", "/billing/usage?limit=5", expect=200)
check("用量列表有界（≤5）", len(body.get("data") or []) <= 5, str(body))

print("=== 13. 取消 + 重新订阅（端点 8 / 7）===")
status, body = call(
    "PATCH",
    f"/billing/subscriptions/{subscription_id}",
    {"action": "CANCEL", "version": data_of(first).get("version", 0) or 0, "confirmed": True},
)
if status == 409:
    # 版本号在中间被推进过，读一次当前值再试（真实使用里前端也是这么做的）
    status2, current = call("GET", "/billing/subscription", expect=200)
    version = data_of(current).get("version", 0)
    status, body = call(
        "PATCH",
        f"/billing/subscriptions/{subscription_id}",
        {"action": "CANCEL", "version": version, "confirmed": True},
    )
check("取消订阅 → 200 CANCELLED", status == 200 and data_of(body).get("status") == "CANCELLED", str(body))
status, body = call(
    "POST", "/billing/subscriptions", {"planId": plan_id, "confirmed": True}, expect=201
)
check(
    "⚠️ 取消后可以重新订阅（CANCELLED 不占活跃位）",
    data_of(body).get("id", 0) > 0,
    str(body),
)

print()
print(f"通过 {len(passed)} 项，失败 {len(failed)} 项")
if failed:
    for item in failed:
        print("  - " + item)
    raise SystemExit(1)
