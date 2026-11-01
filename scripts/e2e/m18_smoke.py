"""M18 报表模块的真实 HTTP 冒烟（真库 nexora_e2e + M17 门面真连 nexora_m17_demo）。

覆盖「校验 → 渲染 → 导出」整条链 —— 这是本模块的全部价值所在，
也是单测覆盖不到的地方（单测里 M17 是替身）。

⚠️ 用的连接是 M17 的 e2e 遗留（`127.0.0.1:5432 / nexora_m17_demo`，表 `demo_user` 3 行）。
⚠️ 数据全部带时间戳后缀，跑完自己删。
"""

import io
import json
import time
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8086/api/v1"
# ⚠️ 绕开本机 HTTP 代理：不加这一行，127.0.0.1 也会被送进代理，症状是莫名的 502。
_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
TOKEN = io.open(".workbuddy-ai/e2e-state/token.txt", encoding="utf-8").read().strip()

passed = []
failed = []


def call(method, path, body=None, expect=None):
    url = BASE + path
    data = None if body is None else json.dumps(body).encode("utf-8")
    request = urllib.request.Request(url, data=data, method=method)
    request.add_header("nexora-token", TOKEN)
    request.add_header("Content-Type", "application/json")
    try:
        with _OPENER.open(request, timeout=30) as response:
            status = response.status
            raw = response.read().decode("utf-8")
            payload = json.loads(raw or "{}") if raw.strip().startswith(("{", "[")) else {"raw": raw}
    except urllib.error.HTTPError as error:
        status = error.code
        raw = error.read().decode("utf-8") or "{}"
        try:
            payload = json.loads(raw)
        except json.JSONDecodeError:
            payload = {"raw": raw}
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


STAMP = str(int(time.time() * 1000))
CONNECTION_ID = 1

print("=== 0. 限额 ===")
status, body = call("GET", "/report/limits", expect=200)
limits = body.get("data") or {}
check("limits 三个字段", set(limits.keys()) == {"maxRows", "maxGroups", "pageMaxSize"}, str(limits))

print("=== 1. 数据集：428 / 201 / 400 / 409 ===")
status, body = call("POST", "/report/datasets", {
    "name": "ds-" + STAMP, "connectionId": CONNECTION_ID,
    "sqlText": "select name, id from demo_user where name <> :excluded",
    "parameters": [{"name": "excluded", "type": "TEXT", "label": "排除", "required": True,
                    "defaultValue": "nobody"}],
})
check("缺 confirmed → 428", status == 428 and body.get("code") == "CONFIRMATION_REQUIRED",
      f"{status} {body.get('code')}")

status, body = call("POST", "/report/datasets", {
    "name": "ds-" + STAMP, "connectionId": CONNECTION_ID,
    "sqlText": "select name, id from demo_user where name <> :excluded",
    "parameters": [{"name": "excluded", "type": "TEXT", "label": "排除", "required": True,
                    "defaultValue": "nobody"}],
    "confirmed": True,
}, expect=201)
dataset = body.get("data") or {}
check("建数据集 → 201 且未校验", dataset.get("validated") is False, str(dataset.get("validated")))
check("未校验时 columns 为空", dataset.get("columns") == [], str(dataset.get("columns")))

status, body = call("POST", "/report/datasets", {
    "name": "bad-" + STAMP, "connectionId": CONNECTION_ID, "sqlText": "   ", "confirmed": True,
})
check("SQL 空白 → 400 SQL_INVALID", status == 400 and body.get("code") == "REPORT_SQL_INVALID",
      f"{status} {body.get('code')}")

status, body = call("POST", "/report/datasets", {
    "name": "ds-" + STAMP, "connectionId": CONNECTION_ID, "sqlText": "select 1", "confirmed": True,
})
check("重名 → 409", status == 409 and body.get("code") == "REPORT_DATASET_NAME_DUPLICATE",
      f"{status} {body.get('code')}")

print("=== 2. 图表：建 + 类型×载荷 400 ===")
status, body = call("POST", "/report/charts", {
    "name": "chart-" + STAMP, "datasetId": dataset["id"], "chartType": "BAR",
    "groupBy": ["name"], "metrics": [{"field": "id", "aggregate": "SUM", "label": "合计"}],
    "confirmed": True,
}, expect=201)
chart = body.get("data") or {}
check("建 BAR 图表 → 201", chart.get("chartType") == "BAR", str(chart.get("chartType")))

status, body = call("POST", "/report/charts", {
    "name": "bad-pie-" + STAMP, "datasetId": dataset["id"], "chartType": "PIE",
    "groupBy": ["name", "id"], "metrics": [{"field": "id", "aggregate": "SUM"}], "confirmed": True,
})
check("PIE 两维度 → 400 CHART_TYPE_INVALID",
      status == 400 and body.get("code") == "REPORT_CHART_TYPE_INVALID",
      f"{status} {body.get('code')}")

print("=== 3. ⚠️ 未校验就渲染 → 400（本模块的闸门） ===")
status, body = call("POST", f"/report/charts/{chart['id']}/data", {})
check("未校验渲染 → 400 NOT_VALIDATED",
      status == 400 and body.get("code") == "REPORT_DATASET_NOT_VALIDATED",
      f"{status} {body.get('code')}")

print("=== 4. 校验（真连 M17 → nexora_m17_demo） ===")
status, body = call("POST", f"/report/datasets/{dataset['id']}/validate", {}, expect=200)
validation = body.get("data") or {}
columns = validation.get("columns") or []
check("校验返回 2 列", len(columns) == 2, str([c.get("name") for c in columns]))
kinds = {c.get("name"): c.get("kind") for c in columns}
check("name → TEXT、id → NUMBER", kinds.get("name") == "TEXT" and kinds.get("id") == "NUMBER",
      str(kinds))

print("=== 5. 渲染（服务端聚合） ===")
status, body = call("POST", f"/report/charts/{chart['id']}/data", {}, expect=200)
data = body.get("data") or {}
rows = data.get("rows") or []
check("渲染返回 3 组", len(rows) == 3, str(rows))
check("源行数 = 3", data.get("sourceRows") == 3, str(data.get("sourceRows")))
total = sum(float(row[1]) for row in rows if row[1] is not None)
check("SUM 合计 = 6（1+2+3）", total == 6.0, str(rows))
check("未被截断", data.get("truncated") is False and data.get("sourceTruncated") is False,
      f"{data.get('truncated')}/{data.get('sourceTruncated')}")

status, body = call("POST", f"/report/charts/{chart['id']}/data",
                    {"params": {"excluded": "alice"}}, expect=200)
rows = (body.get("data") or {}).get("rows") or []
check("参数生效（排除 alice）→ 2 组", len(rows) == 2, str(rows))

print("=== 6. 度量列不是数字 → 400 METRIC_NOT_NUMERIC ===")
status, body = call("POST", "/report/charts", {
    "name": "text-metric-" + STAMP, "datasetId": dataset["id"], "chartType": "BAR",
    "groupBy": ["name"], "metrics": [{"field": "name", "aggregate": "SUM"}], "confirmed": True,
}, expect=201)
text_chart = body.get("data") or {}
status, body = call("POST", f"/report/charts/{text_chart['id']}/data", {})
check("对文本列 SUM → 400 METRIC_NOT_NUMERIC",
      status == 400 and body.get("code") == "REPORT_METRIC_NOT_NUMERIC",
      f"{status} {body.get('code')}")

print("=== 7. 导出 CSV（BOM + 行数） ===")
status, body = call("POST", f"/report/charts/{chart['id']}/export.csv", {})
raw = body.get("raw") if isinstance(body, dict) else None
if raw is None:
    # 二进制/文本响应：重新用 urllib 取一次原文
    request = urllib.request.Request(
        BASE + f"/report/charts/{chart['id']}/export.csv", data=b"{}", method="POST")
    request.add_header("nexora-token", TOKEN)
    request.add_header("Content-Type", "application/json")
    with _OPENER.open(request, timeout=30) as response:
        raw = response.read().decode("utf-8")
check("CSV 以 UTF-8 BOM 开头", raw.startswith("\ufeff"), repr(raw[:12]))
check("CSV 含表头 name,合计", "name,合计" in raw, raw.splitlines()[0] if raw else "")
check("CSV 数据行 3 行", len([line for line in raw.splitlines() if line.strip()]) == 4, str(len(raw.splitlines())))

print("=== 8. 看板：建 + 渲染 + 单图失败不拖垮 ===")
status, body = call("POST", "/report/dashboards", {
    "name": "db-" + STAMP,
    "items": [{"chartId": chart["id"], "x": 0, "y": 0, "w": 6, "h": 4}],
    "confirmed": True,
}, expect=201)
dashboard = body.get("data") or {}
check("建看板 → 201", len(dashboard.get("items") or []) == 1, str(dashboard.get("items")))

status, body = call("POST", "/report/dashboards", {
    "name": "db-bad-" + STAMP, "items": [{"chartId": 99999999, "x": 0, "y": 0, "w": 6, "h": 4}],
    "confirmed": True,
})
check("引用不存在的图表 → 400 ITEM_INVALID",
      status == 400 and body.get("code") == "REPORT_DASHBOARD_ITEM_INVALID",
      f"{status} {body.get('code')}")

status, body = call("POST", f"/report/dashboards/{dashboard['id']}/data", {}, expect=200)
blocks = (body.get("data") or {}).get("charts") or []
check("看板渲染 1 块且 ok=true", len(blocks) == 1 and blocks[0].get("ok") is True, str(blocks))

print("=== 9. 删数据集被引用 → 409 ===")
status, body = call("DELETE", f"/report/datasets/{dataset['id']}?confirmed=true")
check("数据集被图表引用 → 409 DATASET_IN_USE",
      status == 409 and body.get("code") == "REPORT_DATASET_IN_USE",
      f"{status} {body.get('code')}")

print("=== 10. 清理（删图表 → 删数据集 → 删看板） ===")
status, _ = call("DELETE", f"/report/charts/{chart['id']}?confirmed=true", expect=200)
status, _ = call("DELETE", f"/report/charts/{text_chart['id']}?confirmed=true", expect=200)
status, _ = call("DELETE", f"/report/datasets/{dataset['id']}?confirmed=true", expect=200)
status, _ = call("DELETE", f"/report/dashboards/{dashboard['id']}?confirmed=true", expect=200)
status, body = call("GET", f"/report/datasets/{dataset['id']}")
check("软删后详情 → 404", status == 404, str(status))

status, body = call("POST", f"/report/dashboards/{dashboard['id']}/data", {})
check("看板已删 → 404", status == 404, str(status))

print()
print(f"通过 {len(passed)} / 共 {len(passed) + len(failed)}")
if failed:
    print("失败项：")
    for item in failed:
        print("  -", item)
    raise SystemExit(1)
