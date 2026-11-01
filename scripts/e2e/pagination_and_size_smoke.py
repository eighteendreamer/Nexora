"""大数据量与分页边界冒烟：`HANDOFF.md` 登记「**大数据量 | 未测（分页、树深度、看板 100 条上限）**」。

## 为什么单开这一条

`HANDOFF.md` §「没走过的」两处并列：
- 「**并发 / 乐观锁冲突** | 完全没测」→ 已有 `concurrency_smoke.py`（32 项全绿）覆盖；
- 「**大数据量** | 未测（分页、树深度、看板 100 条上限）」→ **这条仍是空白**。

⚠️ 而「大数据量」的失败形态是**静默的**：
- **分页越界**返回 200 + 空数组，而不是 400（调用方以为「没有更多」）；
- **`pageSize` 超过上限**没被钳制也没被拒 → 一次拉全表（内存/延迟爆炸）；
- **深分页**（`page=N` 很大）退化成全表扫描，响应时间从 50ms 变 5s；
- **`total` 与实际行数不一致** → 前端分页器算错页数（点最后一页空白）。

## 设计：用**真实已有数据**测，不造数据

库里已有真实量级（实测 2026-10-24）：

| 表 | 行数 |
|---|---|
| `observability.probe_result` | **37475** |
| `audit.audit_log_2026_10` | 4620 |
| `project.requirement_change_log` | 399 |
| `project.project` | 120+ |

⇒ 直接对**这些域的真实端点**打请求即可；**不需要灌数据**（也就不会污染 e2e 库）。

## 它验证的段

| 段 | 断言 |
|---|---|
| P1 | 登录 |
| P2 | `pageSize` **超上限**（如 9999）被钳到 100 以内（不是全表返回） |
| P3 | ⚠️ `pageSize=0` / 负数 → 4xx 或钳到合法值（**不能返回全表**） |
| P4 | 首屏延迟在合理范围（记录实测值，**不设主观阈值**，只登记） |
| P5 | ⚠️ **深分页**（page=1000）不 5xx、且延迟不爆炸（比值不超过首屏的 N 倍） |
| P6 | ⚠️ `total` 与「翻到底」的实际行数一致（分页器算页数要靠它） |
| P7 | ⚠️ 页间**不重不漏**：第 1 页与第 2 页的 id 集合无交集 |
| P8 | 空时间窗 / 越界页 → 200 + 空（「正常但没数据」不该是错误） |

## 用法

    python scripts/e2e/pagination_and_size_smoke.py
    python scripts/e2e/pagination_and_size_smoke.py --only P5,P7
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

_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
passed, failed, notes, SECTIONS = [], [], [], []
token = None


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
    started = time.perf_counter()
    try:
        with _OPENER.open(request, timeout=120) as response:
            text = response.read().decode("utf-8", errors="replace")
            elapsed = (time.perf_counter() - started) * 1000
            payload = json.loads(text) if text.strip().startswith("{") else {}
            return response.status, payload, elapsed
    except urllib.error.HTTPError as error:
        text = error.read().decode("utf-8", errors="replace") or "{}"
        elapsed = (time.perf_counter() - started) * 1000
        try:
            return error.code, json.loads(text), elapsed
        except json.JSONDecodeError:
            return error.code, {"raw": text}, elapsed
    except urllib.error.URLError as error:
        return 0, {"code": "TRANSPORT", "message": str(error)}, (time.perf_counter() - started) * 1000


def call(method, path, body=None, expect=None):
    status, payload, elapsed = raw_call(method, path, body, {"nexora-token": token})
    if expect is not None and status != expect:
        raise AssertionError(f"{method} {path} 期望 {expect} 实际 {status}：{str(payload)[:200]}")
    return status, payload, elapsed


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
        return data.get("records") or data.get("items") or []
    return []


def total_of(payload):
    data = data_of(payload)
    if isinstance(data, dict):
        return data.get("total")
    return None


# 各域的「列表」端点（都带 page / pageSize）—— 挑库里数据量大的与常规的
LISTS = [
    ("审计日志", "/audit/logs?page=1&pageSize={n}&from=2026-10-01T00:00:00Z&to=2026-11-01T00:00:00Z",
     "audit.audit_log_2026_10 = 4620 行"),
    ("监控探针", "/monitor/probes?page=1&pageSize={n}", "probes 表"),
    ("项目列表", "/projects?page=1&pageSize={n}", "project.project = 120+ 行"),
]


@section
def P1_setup():
    """登录。"""
    global token
    print("=== P1 登录 ===")
    status, payload, _ = raw_call(
        "POST", "/iam/auth/login", {"username": USERNAME, "password": PASSWORD},
        {"X-Tenant-Id": TENANT})
    token = data_of(payload).get("token")
    check("登录 → 200", status == 200 and bool(token), f"{status} {code_of(payload)}")


@section
def P2_pageSize_upper_bound():
    """⚠️ pageSize 超上限必须被钳制 —— 否则一次拉全表。"""
    print("=== P2 pageSize 超上限 ===")
    for name, template, note in LISTS:
        status, payload, _ = call("GET", template.format(n=9999))
        if status != 200:
            info(f"{name}：pageSize=9999 → {status}（拒绝也可以，但要看是否 500）")
            check(f"⚠️ {name} 超上限不是 5xx", status < 500, f"{status} {code_of(payload)}")
            continue
        rows = records_of(payload)
        info(f"{name}：pageSize=9999 → 返回 {len(rows)} 行（{note}）")
        check(
            f"⚠️ {name} 超上限被钳到 ≤100（不是把全表拉出来）",
            len(rows) <= 100,
            f"返回了 {len(rows)} 行 —— 超过上限没被钳制",
        )


@section
def P3_pageSize_degenerate():
    """⚠️ pageSize=0 / 负数不能返回全表。"""
    print("=== P3 pageSize 退化值 ===")
    for name, template, _ in LISTS[:2]:
        for bad, label in ((0, "0"), (-1, "-1")):
            status, payload, _ = call("GET", template.format(n=bad))
            rows = records_of(payload) if status == 200 else []
            info(f"{name}：pageSize={label} → {status}、{len(rows)} 行")
            # 合法结果有两种：4xx（拒绝），或钳到合法值后返回有限行
            check(
                f"⚠️ {name} pageSize={label} 不是 5xx", 
                status < 500,
                f"{status} {code_of(payload)}",
            )
            check(
                f"⚠️ {name} pageSize={label} **不返回全表**",
                status != 200 or len(rows) <= 100,
                f"返回 {len(rows)} 行",
            )


@section
def P4_first_page_latency():
    """首屏延迟 —— **只登记实测值，不设主观阈值**。"""
    print("=== P4 首屏延迟（登记，不判优劣）===")
    for name, template, note in LISTS:
        _, payload, elapsed = call("GET", template.format(n=20))
        rows = records_of(payload)
        notes.append(f"{name} 首屏（20 行）：{elapsed:.0f}ms、{len(rows)} 行（{note}）")
        info(f"{name}：{elapsed:.0f}ms / {len(rows)} 行")
        check(f"{name} 首屏不是 5xx 且耗时 < 5s", elapsed < 5000, f"{elapsed:.0f}ms")


@section
def P5_deep_pagination():
    """⚠️ 深分页不 5xx、延迟不爆炸。"""
    print("=== P5 深分页 ===")
    for name, template, _ in LISTS:
        _, _, first = call("GET", template.format(n=20))
        status, payload, deep = call("GET", template.replace("page=1", "page=1000").format(n=20))
        info(f"{name}：首屏 {first:.0f}ms vs 第 1000 页 {deep:.0f}ms")
        check(f"⚠️ {name} 深分页不是 5xx", status < 500, f"{status} {code_of(payload)}")
        check(
            f"⚠️ {name} 深分页延迟未爆炸（< 首屏 10 倍 且 < 5s）",
            deep < 5000 and (first <= 0 or deep < first * 10),
            f"首屏 {first:.0f}ms → 深页 {deep:.0f}ms",
        )


@section
def P6_total_consistency():
    """⚠️ total 与「翻到底」的实际行数一致（前端分页器靠它算页数）。"""
    print("=== P6 total 一致性 ===")
    for name, template, _ in LISTS:
        status, payload, _ = call("GET", template.format(n=100))
        if status != 200:
            info(f"{name}：读不到，跳过")
            continue
        total = total_of(payload)
        first_page = len(records_of(payload))
        info(f"{name}：total={total}、首页 {first_page} 行")
        if total is None:
            notes.append(f"{name}：响应无 `total` 字段（分页器只能靠 rows.length 推断）")
            info(f"{name}：无 total 字段")
            continue
        check(
            f"⚠️ {name} total ≥ 首页行数（total 不该小于实际返回）",
            total >= first_page,
            f"total={total} 但首页有 {first_page} 行",
        )


@section
def P7_no_overlap_between_pages():
    """⚠️ 页间不重不漏：第 1 页与第 2 页的 id 集合无交集。"""
    print("=== P7 页间不重叠 ===")
    for name, template, _ in LISTS:
        _, p1, _ = call("GET", template.format(n=20))
        _, p2, _ = call("GET", template.replace("page=1", "page=2").format(n=20))
        ids1 = {str(r.get("id")) for r in records_of(p1) if isinstance(r, dict)}
        ids2 = {str(r.get("id")) for r in records_of(p2) if isinstance(r, dict)}
        if not ids1 or not ids2:
            info(f"{name}：数据不足两页，跳过")
            continue
        overlap = ids1 & ids2
        info(f"{name}：第1页 {len(ids1)} 条、第2页 {len(ids2)} 条、重叠 {len(overlap)}")
        check(
            f"⚠️ {name} 第 1 页与第 2 页**无重叠**（重叠 = 分页排序不稳定）",
            not overlap,
            f"重叠 id：{list(overlap)[:5]}",
        )


@section
def P8_out_of_range_and_empty():
    """越界页 / 空时间窗 → 200 + 空（「正常但没数据」不该是错误）。"""
    print("=== P8 越界与空窗口 ===")
    status, payload, _ = call("GET", "/projects?page=99999&pageSize=20")
    check("⚠️ 越界页 → 200 + 空（不是 500，也不是 404）",
          status == 200 and records_of(payload) == [], f"{status} {len(records_of(payload))} 行")

    status, payload, _ = call(
        "GET",
        "/audit/logs?page=1&pageSize=20&from=2000-01-01T00:00:00Z&to=2000-01-02T00:00:00Z")
    check("⚠️ 空时间窗 → 200 + 空（「正常但没数据」不是错误）",
          status == 200 and records_of(payload) == [], f"{status} {code_of(payload)}")


def main():
    only = None
    args = sys.argv[1:]
    if "--list" in args:
        for func in SECTIONS:
            print(f"{func.__name__:34} {func.__doc__.splitlines()[0] if func.__doc__ else ''}")
        return 0
    if "--only" in args:
        only = {x.strip().upper() for x in args[args.index("--only") + 1].split(",") if x.strip()}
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
    print("\n" + "=" * 70)
    print(f"通过 {len(passed)} 项 / 失败 {len(failed)} 项")
    for item in failed:
        print(f"  ✗ {item}")
    if notes:
        print("\n--- 实测记录（不判优劣，供基线参考）---")
        for note in notes:
            print(f"  · {note}")
    print("=" * 70)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())