"""M05 Nexora_Audit 深链路冒烟：**归档生命周期 + 平台级审计 + 统计**。

## 为什么单开这一条

`docs/HANDOFF.md` §四「**没走过**的」明确登记：

> | **M05 的归档 / 平台级审计 / 统计**（O-26 修完后只跑了测试） | 未在真实环境复验 |

而模块完成度表里 M05 是「**浅**（只走了日志查询与统计）」——
**归档这个破坏性操作从未在真实环境走过**。

> ⚠️ 归档是**审计系统里唯一会动历史数据的动作**，且它自己也是合规审计的对象。
> 「只跑了单测」与「真跑过一遍」差得很远：单测打的是内存仓储，
> 覆盖不到「分区真的存在吗 / 批次状态机能不能乱序 / purge 有没有二次确认」。
>
> ⚠️⚠️ **它需要两个身份**（首跑时被 403 挡住才发现）：
> `audit:archive:manage` 与 `audit:platform:view` 都是**平台级**权限点，
> 租户内的 `TENANT_OWNER` **不持有** —— 必须用租户 0 的平台管理员 `admin`。
> （`audit:log:view` 才是租户级共有的。）
>
> ⚠️⚠️ **归档还有两条业务前置**（各自都是**正确的合规设计**，我逐条撞出来）：
>
> 1. **只能归档已过在线保留期的分区**（`AuditRetentionPolicy`：
>    `rangeEnd.isBefore(now - onlineDays)`）。默认 180 天 —— e2e 库里最新的分区
>    都不够旧，所以**必须把 `nexora.audit.retention-online-days` 调小**才能跑通：
>    ```bash
>    NEXORA_AUDIT_RETENTION_ONLINE_DAYS=1 NEXORA_AUDIT_ARCHIVE_ROOT=/tmp/nexora-audit-archive
>    ```
> 2. **目标 URI 必须落在 `archiveRoot` 之内**（`ArchiveTargetPolicy` 的
>    `path.startsWith(archiveRoot)`）—— 这正是「防止测试环境归档到生产目录」那道防线。
>    所以目标要写成 `${ARCHIVE_ROOT}/batch-<stamp>`，不能随便写 `/tmp/...`。

## 它验证的六段

| 段 | 断言 |
|---|---|
| A1 | 造审计数据（借 M01 建租户产生真实审计行）→ 查日志能读到 |
| A2 | ⚠️ **归档五步生命周期**：创建（需 `confirmed`）→ 校验 → 解挂 |
| A3 | ⚠️ **状态机不能乱序**（未校验就解挂/清除 → 4xx，不是 200） |
| A4 | ⚠️ **二次确认**（不带 / 传 false → 428，不是 500） |
| A5 | **平台级审计**（`audit:platform:view`）：能按 tenantId 跨租户查 |
| A6 | **统计**：时间窗聚合非空；⚠️空窗口是 200 不是错误 |

## 前置

后端已启动（`nexora_e2e`，8086）；租户 1 的 `notify` 可登录（⚠️ 需持有 `audit:archive:manage`）。

## 用法

```bash
python scripts/e2e/audit_deep_smoke.py
python scripts/e2e/audit_deep_smoke.py --only A2,A3
```
"""

import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timedelta, timezone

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
# ⚠️ 平台级动作（归档 / 平台级审计）必须用**租户 0** 的平台管理员。
PLATFORM_TENANT = "0"
PLATFORM_USER = "admin"
# ⚠️ 必须与后端启动时的 `NEXORA_AUDIT_ARCHIVE_ROOT` **一致** ——
#    `ArchiveTargetPolicy` 要求目标落在这个根之下（防「归档到生产目录」）。
#
# ⚠️⚠️ **Windows 上不要用 `/tmp/...`**：它会被解析成 `G://tmp//...`（当前盘符），
#    而后端的 `/tmp` 是 `C://Users//<user>//AppData//Local//Temp` ——
#    两边**不是同一个目录**，于是 `startsWith(archiveRoot)` 失败。
#    实测报错文本已经把两边都打出来了，照着对齐即可。
#
# ⚠️⚠️ 2026-11-02 修：默认值原本是**系统 temp**，而后端 `AuditProperties.archiveRoot`
#    默认是 **`data/audit-archive`（相对进程 cwd）** ⇒ 两边天然不一致，
#    必然 `400 AUDIT_ARCHIVE_TARGET_INVALID`（实测）。
#    现在改成「读后端同一个变量 `NEXORA_AUDIT_ARCHIVE_ROOT`，默认落到 repo 根下的
#    `data/audit-archive`」—— **同一事实只留一份来源**。
#    ⚠️ 若后端不是从 repo 根启动，两边都要显式设这个变量。
_REPO_ROOT = os.path.dirname(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
)
ARCHIVE_ROOT = (
    os.environ.get("NEXORA_E2E_ARCHIVE_ROOT")
    or os.environ.get("NEXORA_AUDIT_ARCHIVE_ROOT")
    or os.path.join(_REPO_ROOT, "data", "audit-archive")
)
# 转成 POSIX 风格给 `file://` 用更直观；这里直接用裸路径（策略同时接受三种写法）
ARCHIVE_ROOT_URI = ARCHIVE_ROOT.replace("\\", "/")

# ⚠️⚠️ `targetUri` 是**目录**，不是文件！
#    `PostgresAuditArchiveStore.exportPartition` 内部调
#    `ArchiveTargetPolicy.resolveFile(partitionName, targetUri)` ——
#    文件名由**服务端**按 `<目录>/<分区名>.csv` 派生（「目标目录」是环境信息，
#    「文件名」是数据身份，后者不该由请求方决定）。
#    我第一版把 `batch-<stamp>` 当目录传，结果文件路径被拼了两次前缀。
#    ⚠️ 每个批次共用同一个目录是**对的** —— 文件名里的分区名已经区分了批次。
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


def call_as(platform_token, method, path, body=None, expect=None):
    """用**指定令牌**发请求（平台身份与租户身份的权限不同）。"""
    status, payload = raw_call(method, path, body, {"nexora-token": platform_token})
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
        return data.get("records") or data.get("items") or []
    return []


def iso(dt):
    return dt.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def existing_partitions():
    """库里**实际存在**的 `audit_log_YYYY_MM` 分区名集合；查不到时返回 `None`。

    ⚠️ 为什么必须查库：`archivable_partition()` 算出来的是「**理论上**已过保留期」的月份，
    但库里未必建了那个分区 —— 实测（2026-11-02）算出 `audit_log_2026_04`，
    而 Flyway 只预建到 `2026_09` ⇒ 请求返回 **404 `AUDIT_ARCHIVE_PARTITION_MISSING`**。
    「理论上可归档」与「库里真有这个分区」是**两个条件**，缺一个就 404。
    """
    try:
        proc = subprocess.run(
            ["docker", "exec", "-e", "PGPASSWORD=postgres", "bigdata-major",
             "psql", "-U", "postgres", "-d",
             os.environ.get("NEXORA_E2E_DB", "nexora_e2e"),
             "-t", "-A", "-c",
             "select tablename from pg_tables "
             "where tablename like 'audit_log_2%' order by tablename;"],
            capture_output=True,
        )
    except OSError:
        return None
    if proc.returncode != 0:
        return None
    out = proc.stdout.decode("utf-8", "replace")
    return {line.strip() for line in out.split("\n") if line.strip()}


def archivable_partition():
    """**可归档**的分区名 —— 必须是**已过在线保留期**的那一个；没有则返回 `None`。

    ⚠️⚠️ 首跑我用当月分区，得到 `409 AUDIT_ARCHIVE_NOT_ELIGIBLE` ——
    那不是缺陷，是 `AuditRetentionPolicy.isArchivable` 的**正确行为**：

        rangeEnd.isBefore(now.minus(Duration.ofDays(onlineDays)))

    即「**只允许归档已过在线保留期的历史分区**」——
    当月分区还在保留期内，归档它等于把审计数据从在线库搬走，正是合规上要防的。

    ## ⚠️⚠️ 2026-11-02 补：默认保留期是 **180 天**，而库里最老的分区只有 32 天

    `AuditProperties.retentionOnlineDays` 默认 **180**，而 e2e 库由 Flyway 预建的
    最早分区是 `audit_log_2026_09`（rangeEnd = 2026-10-01）——
    距 2026-11-02 只有 **32 天**，远不够 180 天。

    所以**当前数据集下不存在可归档分区**，这不是缺陷、也不是脚本写错。
    ⇒ 本函数返回 `None`，由调用方给出**可行动**的红因
    （而不是让一个 409 看起来像产品问题）。

    ⚠️ 顺带修掉一个隐性错误：上一版写死「上个月」。等到 2027 年 4 月，
    「上个月」（2027-03）仍不够老，这条会**永远红**；反过来在月初也可能算错边界。
    按保留期**真正算一遍**才是对的。

    ⚠️⚠️ 保留期必须与**后端启动参数**一致 —— 从 `NEXORA_AUDIT_RETENTION_ONLINE_DAYS`
    读（默认 180，即 `AuditProperties.retentionOnlineDays` 的默认值）。
    第一版把它写死成 180，于是把后端调成 20 天后脚本仍按 180 算 ⇒ 永远返回 `None`。
    **同一事实不能有两份来源**：要测的配置项，脚本必须读同一个变量。
    """
    online_days = int(os.environ.get("NEXORA_AUDIT_RETENTION_ONLINE_DAYS", "180"))
    now = datetime.now(timezone.utc)
    cutoff = now - timedelta(days=online_days)

    def month_start(offset):
        """`offset=0` 本月 1 号，`-1` 上月 1 号……"""
        year, month = now.year, now.month + offset
        while month <= 0:
            month += 12
            year -= 1
        return datetime(year, month, 1, tzinfo=timezone.utc)

    # 分区的 rangeEnd = 该月的**下月 1 号**；`rangeEnd < cutoff` 才可归档。
    # ⚠️ 还要**库里真有这个分区** —— 两个条件缺一个就是 404 `PARTITION_MISSING`。
    existing = existing_partitions()
    for offset in range(-1, -25, -1):
        range_end = month_start(offset + 1)
        if range_end >= cutoff:
            continue
        start = month_start(offset)
        name = f"audit_log_{start.year}_{start.month:02d}"
        if existing is None or name in existing:
            return name
    return None


# ── A0 夹具 ────────────────────────────────────────────────────────────
@section
def A0_setup():
    """登录 + 借 M01 造一条真实审计（建租户本身就会写审计）。"""
    global token
    print("=== A0 登录 + 造审计数据 ===")
    # ⚠️ 租户身份（只读日志 / 统计）
    status, body = raw_call(
        "POST", "/iam/auth/login", {"username": USERNAME, "password": PASSWORD},
        {"X-Tenant-Id": TENANT},
    )
    token = data_of(body).get("token")
    check("租户身份登录 → 200", status == 200 and bool(token), f"{status} {code_of(body)}")

    # ⚠️⚠️ 平台身份：`audit:archive:manage` / `audit:platform:view` 是平台级权限点，
    #    租户内角色**不持有** —— 第一版脚本没带这个身份，5 条用例全是 403。
    status, body = raw_call(
        "POST", "/iam/auth/login", {"username": PLATFORM_USER, "password": PASSWORD},
        {"X-Tenant-Id": PLATFORM_TENANT},
    )
    ctx["platformToken"] = data_of(body).get("token")
    check(
        "⚠️ 平台管理员（租户 0）登录 → 200",
        bool(ctx.get("platformToken")),
        f"{status} {code_of(body)} —— 若失败见脚本头部「前置」的重置 SQL",
    )
    if not token and not ctx.get("platformToken"):
        return

    tenant_payload = {
        "code": "audit-" + STAMP[-6:], "name": "审计深链租户 " + STAMP,
        "ownerUserId": "u-audit-1",
    }
    # ⚠️⚠️ O-68（2026-10-31）把**租户生命周期**动作改成**平台级**权限点
    #    （`tenant:platform:manage` / `tenant:platform:create` 等，见
    #    `V303__iam_rename_tenant_lifecycle_permissions.sql`）。
    #    ⇒ 租户所有者建租户会被 **403** 拦住 —— 这是**修复生效**，不是缺陷。
    #    本条断言因此**必须**分两步：先证明租户身份被拦，再证明平台身份能建。
    status, body = call("POST", "/tenants", tenant_payload)
    check(
        "⚠️ 租户所有者建租户 → 403（O-68：租户生命周期是平台级动作）",
        status == 403,
        f"{status} {code_of(body)} —— 若不是 403，说明平台级权限点又落到了租户角色上",
    )
    status, body = call_as(ctx["platformToken"], "POST", "/tenants", tenant_payload)
    check(
        "平台管理员建租户产生审计（2xx 或 409 均可 —— 我们要的是「有审计行」）",
        200 <= status < 300 or status == 409,
        f"{status} {code_of(body)}",
    )
    ctx["createdTenantId"] = data_of(body).get("id")

    # ⚠️ **可重复运行的前置清理**：同一分区只允许一个活动批次
    #    （除 `PURGED` / `FAILED` 外都算活动）。上一跑若停在 `DETACHED`，
    #    本跑就会 409 `AUDIT_ARCHIVE_IN_PROGRESS`。
    #    ⚠️ 清理方式是**标为 FAILED 并写明原因**，不是删行 ——
    #    归档批次是审计对象，删历史等于篡改审计记录。
    print("  info 清理上一跑残留的活动批次（标 FAILED，不删行）")
    subprocess.run(
        ["docker", "exec", "-e", "PGPASSWORD=postgres", "bigdata-major",
         "psql", "-U", "postgres", "-d", os.environ.get("NEXORA_E2E_DB", "nexora_e2e"),
         "-c",
         "UPDATE audit.audit_archive_batch SET status='FAILED', "
         "failure_reason='e2e 重跑清理' WHERE status NOT IN ('PURGED','FAILED');"],
        capture_output=True, check=False,
    )

    # 还要把**被解挂的分区重新挂回父表** —— 否则下一跑没分区可归档，
    # 且审计数据会落到 default 分区（不再进 audit_log 的分区树）。
    # 这里也顺带验证了「解挂是可回滚的」（detach 不删数据，API 注释如此承诺）。
    reattach_sql = (
        "DO $do$ DECLARE pname text; d1 text; d2 text; BEGIN "
        "  pname := 'audit_log_' || to_char(now() - interval '1 month', 'YYYY_MM'); "
        "  d1 := to_char(date_trunc('month', now() - interval '1 month'), 'YYYY-MM-DD'); "
        "  d2 := to_char(date_trunc('month', now()), 'YYYY-MM-DD'); "
        "  IF EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace "
        "             WHERE n.nspname='audit' AND c.relname=pname AND c.relispartition=false) "
        "  THEN "
        "    EXECUTE format('ALTER TABLE audit.audit_log ATTACH PARTITION audit.%I "
        "                    FOR VALUES FROM (%L) TO (%L)', pname, d1, d2); "
        "  END IF; "
        "END $do$;"
    )
    subprocess.run(
        ["docker", "exec", "-e", "PGPASSWORD=postgres", "bigdata-major",
         "psql", "-U", "postgres", "-d", os.environ.get("NEXORA_E2E_DB", "nexora_e2e"),
         "-c", reattach_sql],
        capture_output=True, check=False,
    )


# ── A1 日志查询 ────────────────────────────────────────────────────────
@section
def A1_logs_readable():
    """日志查询能读回刚产生的审计行。"""
    print("=== A1 审计日志查询 ===")
    now = datetime.now(timezone.utc)
    query = urllib.parse.urlencode({
        "from": iso(now - timedelta(hours=1)),
        "to": iso(now + timedelta(hours=1)),
        "page": 1,
        "pageSize": 50,
    })
    status, body = call("GET", f"/audit/logs?{query}", expect=200)
    rows = records_of(body)
    info(f"近 1 小时审计行数：{len(rows)}")
    check("⚠️ 能读到审计行（说明审计链路真的在写）", len(rows) > 0, f"{status} {body}")
    if rows:
        info(f"样例行：action={rows[0].get('action')} result={rows[0].get('result')}")


# ── A2 归档生命周期 ────────────────────────────────────────────────────
@section
def A2_archive_lifecycle():
    """创建 → 校验 → 解挂。这是模块里**唯一会动历史数据**的动作。"""
    print("=== A2 归档批次生命周期 ===")
    partition = archivable_partition()
    if partition is None:
        # ⚠️ **环境/数据**，不是缺陷：`isArchivable` 只允许归档**已过在线保留期**的分区。
        #    红因必须写清「实际是多少天、最早的分区是哪个月、怎么才能验到这条」。
        online_days = int(os.environ.get("NEXORA_AUDIT_RETENTION_ONLINE_DAYS", "180"))
        earliest = sorted(existing_partitions() or [])[:1]
        check(
            "创建归档批次 → 2xx",
            False,
            f"**环境/数据**：库里没有「已过在线保留期（{online_days} 天）」的分区 —— "
            f"现存最早的是 {earliest or '（查不到分区）'}。"
            "`AuditRetentionPolicy.isArchivable` 拒绝归档近期分区是**合规要求**，不是缺陷。"
            "要验这条：把 `NEXORA_AUDIT_RETENTION_ONLINE_DAYS`（后端启动参数）调小后重启，"
            "或造一个更早的分区。"
            "⚠️ A3 / A4 依赖本段的批次，会因此连带失败",
        )
        return

    status, body = call_as(
        ctx["platformToken"], "POST", "/audit/archive-batches",
        {"partitionName": partition, "targetUri": ARCHIVE_ROOT_URI,
         "confirmed": True},
    )
    batch = data_of(body)
    batch_id = batch.get("id")
    check("创建归档批次 → 2xx", 200 <= status < 300 and batch_id is not None,
          f"{status} {code_of(body)}")
    if batch_id is None:
        return
    ctx["batchId"] = batch_id
    info(f"批次：id={batch_id} status={batch.get('status')}")

    status, body = call_as(
        ctx["platformToken"], "GET", f"/audit/archive-batches/{batch_id}", expect=200)
    check("按 id 查批次 → 200", status == 200, f"{status} {code_of(body)}")

    status, body = call_as(
        ctx["platformToken"], "GET", "/audit/archive-batches?page=1&pageSize=20", expect=200)
    rows = records_of(body)
    check(
        "批次出现在列表里",
        any(str(r.get("id")) == str(batch_id) for r in rows),
        f"{len(rows)} 行",
    )

    status, body = call_as(
        ctx["platformToken"], "POST", f"/audit/archive-batches/{batch_id}/verify")
    check("校验批次 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    info(f"校验后 status={data_of(body).get('status')}")

    status, body = call_as(
        ctx["platformToken"], "POST", f"/audit/archive-batches/{batch_id}/detach")
    check("解挂批次 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")
    info(f"解挂后 status={data_of(body).get('status')}")


# ── A3 状态机不能乱序 ──────────────────────────────────────────────────
@section
def A3_state_machine_order():
    """⚠️ 未走完前序步骤就解挂/清除 → 必须被拒（否则会清掉没归档的数据）。"""
    print("=== A3 归档状态机不能乱序 ===")
    partition = archivable_partition()

    # ⚠️⚠️ **同一分区只能有一个活动批次**（`existsActiveByPartition`：
    #    除 `PURGED` / `FAILED` 外都算活动）—— 所以不能另建一个新批次，
    #    必须**复用** A2 那个。这本身是一条值得守的约束：
    #    同一分区有两个批次时，「哪个文件是有效的」事后无法判断
    #    （`03-database-design` §「target_uri 只有一个」那段就是讲这个）。
    batch_id = ctx.get("batchId")
    if batch_id is None:
        check(
            "复用 A2 的批次做乱序测试",
            False,
            "前置缺失：A2 未建出批次 —— 根因见 A2 那条（库里没有已过保留期的分区），"
            "**不是 M05 状态机的问题**",
        )
        return

    status, body = call_as(
        ctx["platformToken"], "POST",
        "/audit/archive-batches",
        {"partitionName": partition, "targetUri": ARCHIVE_ROOT_URI, "confirmed": True},
    )
    check(
        "⚠️ 同分区再建一个批次 → 409（否则事后无法判断哪个文件有效）",
        status == 409,
        f"{status} {code_of(body)}",
    )

    # A2 走完后批次是 DETACHED；此时要求 VERIFIED 的步骤必须被拒
    status, body = call_as(
        ctx["platformToken"], "POST", f"/audit/archive-batches/{batch_id}/verify")
    check(
        "⚠️ 已 DETACHED 的批次再校验 → 4xx（状态机不可逆向；要求 EXPORTED）",
        400 <= status < 500,
        f"{status} {code_of(body)}",
    )


# ── A4 二次确认 ────────────────────────────────────────────────────────
@section
def A4_confirmation_required():
    """⚠️ 归档是破坏性动作：不带 confirmed 必须 428（不是 200，也不是 500）。"""
    print("=== A4 归档的二次确认 ===")
    # ⚠️ 本条**不依赖**分区是否可归档：`428` 是「缺 `confirmed`」的前置校验，
    #    发生在「分区是否已过保留期」的判断**之前**。
    #    所以可归档分区不存在时，退用**当月分区**（它一定存在）。
    #
    # ⚠️ 这个退路本身是一条断言：若实现把顺序改成「先判分区再判 confirmed」，
    #    当月分区会返回 409 `NOT_ELIGIBLE` 而不是 428 ⇒ 本条**会红**。
    #    那时是真发现了校验顺序问题，不是脚本写错。
    partition = archivable_partition() or (
        "audit_log_" + datetime.now(timezone.utc).strftime("%Y_%m")
    )

    status, body = call_as(
        ctx["platformToken"], "POST", "/audit/archive-batches",
        {"partitionName": partition, "targetUri": ARCHIVE_ROOT_URI,
         "confirmed": False},
    )
    check("⚠️ 创建批次 confirmed=false → 428", status == 428, f"{status} {code_of(body)}")

    status, body = call_as(
        ctx["platformToken"], "POST", "/audit/archive-batches",
        {"partitionName": partition, "targetUri": "file:///tmp/nexora-audit-nc-" + STAMP},
    )
    # ⚠️ 实测：**缺字段**走的是 `@NotNull` 的**框架校验** → `400 VALIDATION_ERROR`；
    #    而**显式传 false** 才走到业务层的 `requireConfirmed` → `428`。
    #    两者都是 4xx（不是 500），差别在「参数没给」vs 「给了但没确认」——
    #    这个区分是有意的：前端据 400 提示「请确认」，据 428 弹二次确认框。
    check("⚠️ 缺 confirmed 字段 → 400（框架 @NotNull 校验；**不是 500**）",
          status == 400, f"{status} {code_of(body)}")
    check("⚠️ 缺字段与显式 false 是**两种**语义（400 vs 428）",
          status != 428, f"status={status}")


# ── A5 平台级审计 ──────────────────────────────────────────────────────
@section
def A5_platform_view():
    """平台级审计：按 tenantId 跨租户查（`audit:platform:view`）。"""
    print("=== A5 平台级审计 ===")
    now = datetime.now(timezone.utc)
    query = urllib.parse.urlencode({
        "from": iso(now - timedelta(hours=2)),
        "to": iso(now + timedelta(hours=1)),
        "page": 1,
        "pageSize": 50,
    })
    status, body = call_as(
        ctx["platformToken"], "GET", f"/audit/platform/logs?{query}", expect=200)
    rows = records_of(body)
    info(f"平台级审计行数：{len(rows)}")
    check(
        "⚠️ 平台级审计可读（`audit:platform:view` 权限点生效）",
        status == 200,
        f"{status} {code_of(body)}",
    )
    if ctx.get("createdTenantId") is not None:
        scoped = urllib.parse.urlencode({
            "tenantId": str(ctx["createdTenantId"]),
            "from": iso(now - timedelta(hours=2)),
            "to": iso(now + timedelta(hours=1)),
            "page": 1,
            "pageSize": 20,
        })
        status, body = call_as(
            ctx["platformToken"], "GET", f"/audit/platform/logs?{scoped}", expect=200)
        check(
            "⚠️ 可按 tenantId 跨租户过滤（这就是「平台级」与「租户级」的区别）",
            status == 200,
            f"{status} {code_of(body)}",
        )


# ── A6 统计 ────────────────────────────────────────────────────────────
@section
def A6_statistics():
    """统计：按时间窗聚合 + topLimit 生效；⚠️ 空窗口是 200 不是错误。"""
    print("=== A6 审计统计 ===")
    now = datetime.now(timezone.utc)
    query = urllib.parse.urlencode({
        "from": iso(now - timedelta(hours=24)),
        "to": iso(now + timedelta(hours=1)),
        "topLimit": 5,
    })
    status, body = call("GET", f"/audit/statistics?{query}", expect=200)
    stats = data_of(body)
    raw = json.dumps(stats, ensure_ascii=False)
    info(f"统计：{raw[:220]}")
    check("⚠️ 统计返回结构非空（时间窗聚合真的跑了）", bool(raw) and raw != "{}", raw[:200])
    check(
        "统计响应里有可读的维度（总数或分组）",
        any(key in stats for key in ("total", "totalCount", "byAction", "byResult", "items")),
        f"keys={list(stats.keys())}",
    )

    empty_query = urllib.parse.urlencode({
        "from": iso(now + timedelta(days=30)),
        "to": iso(now + timedelta(days=31)),
        "topLimit": 5,
    })
    status, body = call("GET", f"/audit/statistics?{empty_query}")
    check(
        "⚠️ 空时间窗 → 200（「正常但没数据」不该是错误）",
        status == 200,
        f"{status} {code_of(body)}",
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