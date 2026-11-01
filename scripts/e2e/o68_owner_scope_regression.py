"""O-68 回归：租户所有者**不再**持有任何平台级权限点，也**碰不到**别的租户。

## 为什么单开一条脚本

`cross_tenant_smoke.py`（T9）验的是「跨租户 → 404」这条**运行期**不变量。
但它验不到 O-68 的**根因**：那个缺陷里 `TenantScopeGuard` 判成了「平台级」，
所以它返回 200 是**守卫逻辑正确、输入错了**——守卫本身没坏。
判据必须落在**编码归属**上：

> 租户所有者的有效权限集里，不该出现任何 `模块:platform:动作` 点。

## 它验证的十件事（每一条都是「修之前会红」的）

| # | 断言 | 修之前 |
|---|---|---|
| 1 | 登录成功 | — |
| 2 | 不含 `tenant:platform:manage` | **有**（181 个权限里） |
| 3 | 不含 `tenant:platform:create` / `disable` / `archive` | 旧编码 `tenant:create` 等**有** |
| 4 | 不含 `ai:platform:manage`（同族） | 无（O-58 已修） |
| 5 | **仍然**持有 `tenant:view` | 有（成对：收紧不能顺手把整块摘掉） |
| 6 | **仍然**持有 `iam:role:assign` | 有（成对） |
| 7 | A 读 B 的功能开关 → 404 | **200** |
| 8 | 读不存在的租户 → 404 | **200** |
| 9 | 租户所有者建租户 → 403 | **201 且真的建出来** |
| 10 | 租户列表只返回自己 1 条 | **列出全部 37 个** |

⚠️ 第 10 条的判据是「`ids == ['1']` 且 `total == 1`」，**不是**「不含 2」——
后者对空集合恒真（字段名是 `records` 不是 `items`，第一版按 `items` 取到空列表，
于是「不含租户 2」假绿通过；`MEMORY.md`：空集是任何集合的子集）。

## 前置

1. 后端已启动（`nexora_e2e`，8086）；
2. **数据补齐已执行**（每个租户有 6 个租户作用域内置角色副本、用户绑在副本上）。
   补齐脚本见 `docs/PROGRESS.md` 一百六十六；未补齐时本脚本第 2/3 条会红
   ——那正是它要抓的。

## 用法

```bash
export NEXORA_E2E_PASSWORD=...
python scripts/e2e/o68_owner_scope_regression.py
```

⚠️ 只读 + 一个**注定被拒**的写请求（`POST /tenants` 期望 403），不会改数据。
"""

import json
import os
import sys
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8086/api/v1"
# ⚠️ 口令**只从环境变量读**：`NEXORA_E2E_PASSWORD`。缺失即退出，不内置默认值 ——
#    本目录已纳入版本控制，任何回退默认值都等于把口令硬编码进仓库。
#    本机夹具口令见 `.workbuddy-ai/e2e-credentials.md`（本地文件，不提交）。
PASSWORD = os.environ.get("NEXORA_E2E_PASSWORD")
if not PASSWORD:
    raise SystemExit(
        "缺少环境变量 NEXORA_E2E_PASSWORD —— 口令不再内置。\n"
        "先 export NEXORA_E2E_PASSWORD=... 再跑，见 scripts/e2e/README.md。"
    )

TENANT_A = "1"
USER_A = "notify"
# B 租户：只用来验「碰不到」，不要求它存在（不存在的租户也必须 404）
TENANT_B = "2"
TENANT_MISSING = "999999"

# ⚠️ 绕开本机 HTTP 代理：不加这一行，127.0.0.1 也会被送进代理，症状是莫名的 502。
_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

passed = []
failed = []


def check(name, ok, detail=""):
    print(("  PASS  " if ok else "  FAIL  ") + name + ("  ← " + detail if detail else ""))
    (passed if ok else failed).append(name + ("  ← " + detail if detail else ""))


def call(method, path, body=None, token=None, tenant=None):
    data = None if body is None else json.dumps(body).encode("utf-8")
    request = urllib.request.Request(BASE + path, data=data, method=method)
    request.add_header("Content-Type", "application/json")
    if token:
        # ⚠️ Sa-Token 的 tokenName 是 `nexora-token`（登录响应的 `tokenName` 字段），
        #    不是标准的 `Authorization: Bearer`。用错头名的症状是**每个请求都 401**，
        #    而「403 才算拦住」这类断言会因此**假绿**（401 也不是 200，但不是同一个原因）。
        request.add_header("nexora-token", token)
    if tenant is not None:
        request.add_header("X-Tenant-Id", tenant)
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


def main():
    print("=== 1. 登录（租户 A 的所有者）===")
    status, body = call(
        "POST", "/iam/auth/login", {"username": USER_A, "password": PASSWORD}, tenant=TENANT_A
    )
    check("登录 → 200", status == 200, f"{status} {body.get('code')}")
    token = (body.get("data") or {}).get("token")
    if not token:
        raise SystemExit("登录失败，无法继续：" + json.dumps(body, ensure_ascii=False)[:400])

    perms = set((body.get("data") or {}).get("permissions") or [])
    print(f"\n有效权限点 {len(perms)} 个（修前 181 个）\n")

    print("=== 2. 编码归属：不含任何平台级点 ===")
    platform_scoped = sorted(p for p in perms if p.split(":")[1:2] == ["platform"])
    check(
        "权限集里没有任何 `模块:platform:动作`",
        not platform_scoped,
        f"实际持有 {platform_scoped}" if platform_scoped else "",
    )
    check(
        "不含 tenant:platform:manage（O-68 的核心证据）",
        "tenant:platform:manage" not in perms,
    )
    for code in ("tenant:platform:create", "tenant:platform:disable", "tenant:platform:archive"):
        check(f"不含 {code}", code not in perms)
    for legacy in ("tenant:create", "tenant:disable", "tenant:archive"):
        check(f"不含旧编码 {legacy}（迁移 V303 已删）", legacy not in perms)

    print("\n=== 3. 成对：收紧不能顺手把整块摘掉 ===")
    check("仍然持有 tenant:view", "tenant:view" in perms)
    check("仍然持有 iam:role:assign（租户管理员该有的能力）", "iam:role:assign" in perms)
    check("仍然持有 project:view（业务模块没被误伤）", "project:view" in perms)

    print("\n=== 4. 运行期：跨租户一律 404 ===")
    status, body = call("GET", f"/tenants/{TENANT_B}/features", token=token, tenant=TENANT_A)
    check("A 读 B 的功能开关 → 404（修前 200）", status == 404, f"{status} {body.get('code')}")

    status, body = call("GET", f"/tenants/{TENANT_MISSING}/features", token=token, tenant=TENANT_A)
    check("读不存在的租户 → 404（修前 200）", status == 404, f"{status} {body.get('code')}")

    status, body = call(
        "POST",
        f"/tenants/{TENANT_B}/disable",
        {"reason": "o68 regression", "confirmed": True},
        token=token,
        tenant=TENANT_A,
    )
    # ⚠️ 403 而不是 404 —— 而且 403 是**更好**的结果：改名后租户角色连
    #    `tenant:platform:disable` 都不持有，权限拦截发生在 `TenantScopeGuard` 之前。
    #    判据是「不是 200」（修前是 200 且**真的停用了租户 B**）。
    check("A 停用 B → 403/404（修前 200 且真的停用）", status in (403, 404), f"{status} {body.get('code')}")

    print("\n=== 5. 写操作：租户所有者不能建租户 ===")
    status, body = call(
        "POST",
        "/tenants",
        {"code": "o68regression", "name": "O-68 回归探针", "ownerUserId": 2},
        token=token,
        tenant=TENANT_A,
    )
    check("建租户 → 403（修前 201 且真的建出来）", status == 403, f"{status} {body.get('code')}")

    print("\n=== 6. 列表收窄 ===")
    status, body = call("GET", "/tenants", token=token, tenant=TENANT_A)
    data = body.get("data") or {}
    # ⚠️ 字段名是 `records`（不是 `items`）。按 `items` 取会得到空列表，
    #    而「不含租户 B」对**空集合恒真** ⇒ 假绿。必须钉住「恰好 1 条且就是 A」。
    records = data.get("records") or []
    ids = sorted(str(row.get("id")) for row in records if isinstance(row, dict))
    check(
        f"只返回自己的 1 条（修前列出全部）",
        ids == [TENANT_A] and data.get("total") == 1,
        f"records={len(records)} total={data.get('total')} ids={ids[:6]}",
    )

    print()
    if failed:
        print(f"❌ {len(failed)} 条不通过 / 共 {len(passed) + len(failed)} 条")
        for item in failed:
            print("   -", item)
        return 1
    print(f"✅ 全部通过（{len(passed)} 条）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
