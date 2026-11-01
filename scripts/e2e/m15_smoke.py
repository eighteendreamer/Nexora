"""M15 部署模块的真实 HTTP 冒烟（重点：异步执行链）。

只做**能确定结果**的断言：
- 环境 / 目标 / 发布的创建与回显；
- 428（缺 confirmed）/ 409（并发闸门）/ 400（缺备份的受保护环境）；
- start 返回 202，之后**轮询到终态**（本机 e2e 服务器没有 SSH 凭据 → 必然 FAILED，
  但「失败也是真实路径」：阶段时间线要有记录、failedStage 要置位）。
"""

import io
import json
import sys
import time
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8086/api/v1"
# ⚠️ 绕开本机 HTTP 代理：不加这一行，127.0.0.1 也会被送进代理，症状是莫名的 502。
_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
TOKEN = io.open(".workbuddy-ai/e2e-state/token.txt", encoding="utf-8").read().strip()

passed = []
failed = []


def call(method, path, body=None, expect=None, headers=None):
    url = BASE + path
    data = None if body is None else json.dumps(body).encode("utf-8")
    request = urllib.request.Request(url, data=data, method=method)
    request.add_header("nexora-token", TOKEN)
    request.add_header("Content-Type", "application/json")
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    try:
        with _OPENER.open(request, timeout=20) as response:
            status = response.status
            payload = json.loads(response.read().decode("utf-8") or "{}")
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


print("=== 0. 限额 ===")
status, body = call("GET", "/deployment/limits", expect=200)
limits = body.get("data") or {}
check("limits 返回 5 个上限", set(limits.keys()) == {
    "maxOutputKb", "maxCommandLength", "maxHealthCheckRetries",
    "maxHealthCheckIntervalSeconds", "maxHealthCheckTotalSeconds"}, str(limits))

print("=== 1. 环境 ===")
stamp = str(int(time.time()))
status, body = call("POST", "/deployment/environments", {
    "name": "smoke-" + stamp, "protectionLevel": "NORMAL", "description": "冒烟",
    "confirmed": True,
}, expect=201)
env = body["data"]
check("建环境 → 201 且 protectionLevel=NORMAL", env["protectionLevel"] == "NORMAL", str(env))
check("环境 version = 0", env["version"] == 0, str(env["version"]))

status, body = call("POST", "/deployment/environments", {
    "name": "smoke-dup-" + stamp, "protectionLevel": "NORMAL",
})
check("缺 confirmed → 428", status == 428, f"{status} {body.get('code')}")

status, body = call("POST", "/deployment/environments", {
    "name": env["name"], "protectionLevel": "NORMAL", "confirmed": True,
})
check("同名环境 → 409", status == 409 and body.get("code") == "DEPLOY_ENVIRONMENT_NAME_DUPLICATE",
      f"{status} {body.get('code')}")

status, body = call("PATCH", f"/deployment/environments/{env['id']}", {
    "protectionLevel": "PROTECTED", "version": 0, "confirmed": True,
}, expect=200)
protected = body["data"]
check("升级为 PROTECTED → version 1", protected["protectionLevel"] == "PROTECTED"
      and protected["version"] == 1, str(protected))

status, body = call("PATCH", f"/deployment/environments/{env['id']}", {
    "protectionLevel": "NORMAL", "version": 0, "confirmed": True,
})
check("过期 version → 409 DEPLOY_VERSION_CONFLICT",
      status == 409 and body.get("code") == "DEPLOY_VERSION_CONFLICT", f"{status} {body.get('code')}")

print("=== 2. 部署目标（受保护环境）===")
status, body = call("POST", "/deployment/targets", {
    "environmentId": env["id"], "serverId": 1, "name": "web-" + stamp,
    "deployPath": "/tmp/nx-deploy", "deployCommand": "echo deploy \"$NX_RELEASE_VERSION\"",
    "healthCheckRetries": 1, "healthCheckIntervalSeconds": 1, "confirmed": True,
}, expect=201)
target = body["data"]
check("建目标 → 201（无备份命令也能存 —— 校验在发起时）",
      target["id"] > 0 and target["backupCommand"] is None, str(target.get("id")))
check("目标回显 serverName（M10 补齐）", target["serverName"] is not None, str(target["serverName"]))

status, body = call("POST", "/deployment/targets", {
    "environmentId": env["id"], "serverId": 999999, "name": "bad-" + stamp,
    "deployPath": "/tmp/x", "deployCommand": "echo x", "confirmed": True,
})
check("M10 里不存在的服务器 → 404", status == 404 and body.get("code") == "DEPLOY_SERVER_NOT_FOUND",
      f"{status} {body.get('code')}")

status, body = call("POST", "/deployment/targets", {
    "environmentId": env["id"], "serverId": 1, "name": "path-" + stamp,
    "deployPath": "relative/path", "deployCommand": "echo x", "confirmed": True,
})
check("相对路径 → 400 DEPLOY_TARGET_PATH_INVALID",
      status == 400 and body.get("code") == "DEPLOY_TARGET_PATH_INVALID",
      f"{status} {body.get('code')}")

print("=== 3. 发布（受保护环境：必须审批 + 必须备份）===")
status, body = call("POST", "/deployment/releases", {
    "targetId": target["id"], "versionLabel": "1.0.0", "confirmed": True,
})
check("受保护环境缺备份命令 → 400 DEPLOY_BACKUP_REQUIRED",
      status == 400 and body.get("code") == "DEPLOY_BACKUP_REQUIRED", f"{status} {body.get('code')}")

# 补上备份命令（version 现在是 0）
status, body = call("PATCH", f"/deployment/targets/{target['id']}", {
    "backupCommand": "tar czf /tmp/b.tgz \"$NX_DEPLOY_PATH\" 2>/dev/null || true",
    "version": target["version"], "confirmed": True,
}, expect=200)
target = body["data"]
check("补备份命令 → version 1", target["version"] == 1, str(target["version"]))

status, body = call("POST", "/deployment/releases", {
    "targetId": target["id"], "versionLabel": "1.0.0", "artifactRef": "harbor/app:1.0.0",
    "confirmed": True,
}, expect=201)
release = body["data"]
check("发起发布 → PENDING_APPROVAL（受保护环境）", release["status"] == "PENDING_APPROVAL",
      str(release["status"]))
check("快照 protectionSnapshot = PROTECTED", release["protectionSnapshot"] == "PROTECTED",
      str(release["protectionSnapshot"]))
check("NORMAL 之外的发起没有 approvedBy", release["approvedBy"] is None, str(release["approvedBy"]))

status, body = call("POST", "/deployment/releases", {
    "targetId": target["id"], "versionLabel": "1.0.1", "confirmed": True,
})
check("并发闸门：同目标第二条活跃发布 → 409 DEPLOY_RELEASE_ALREADY_ACTIVE",
      status == 409 and body.get("code") == "DEPLOY_RELEASE_ALREADY_ACTIVE",
      f"{status} {body.get('code')}")

status, body = call("POST", f"/deployment/releases/{release['id']}/start?confirmed=true")
check("未审批就 start → 409（状态机）", status == 409, f"{status} {body.get('code')}")

status, body = call("POST", f"/deployment/releases/{release['id']}/approve?confirmed=true")
check("自批 → 409 DEPLOY_SELF_APPROVAL",
      status == 409 and body.get("code") == "DEPLOY_SELF_APPROVAL", f"{status} {body.get('code')}")

print("=== 4. 取消 + 重新发起（NORMAL 环境走完整执行链）===")
status, body = call("POST", f"/deployment/releases/{release['id']}/cancel", expect=200)
check("取消待审批发布 → CANCELLED", body["data"]["status"] == "CANCELLED", str(body["data"]["status"]))

status, body = call("PATCH", f"/deployment/environments/{env['id']}", {
    "protectionLevel": "NORMAL", "version": protected["version"], "confirmed": True,
}, expect=200)
check("降级为 NORMAL（关掉审批）→ 允许", body["data"]["protectionLevel"] == "NORMAL",
      str(body["data"]["protectionLevel"]))

status, body = call("POST", "/deployment/releases", {
    "targetId": target["id"], "versionLabel": "1.0.0", "confirmed": True,
}, expect=201)
release = body["data"]
check("NORMAL 环境 → 直接 APPROVED，且 approvedBy == requestedBy",
      release["status"] == "APPROVED" and release["approvedBy"] == release["requestedBy"],
      f"{release['status']} / {release['approvedBy']} vs {release['requestedBy']}")

status, body = call("POST", f"/deployment/releases/{release['id']}/start?confirmed=true", expect=202)
check("start → 202 且状态 RUNNING", body["data"]["status"] == "RUNNING", str(body["data"]["status"]))

# ⚠️ 轮询到终态（异步链：afterCommit 投递 → 五段）
final = None
for _ in range(40):
    time.sleep(1)
    status, body = call("GET", f"/deployment/releases/{release['id']}", expect=200)
    final = body["data"]
    if final["status"] not in ("PENDING_APPROVAL", "APPROVED", "RUNNING"):
        break

check("异步执行链真的跑起来了（不再是 RUNNING —— afterCommit 投递生效）",
      final is not None and final["status"] != "RUNNING", str(final and final["status"]))
check("终态是 FAILED（本机 e2e 服务器无 SSH 凭据 —— 失败也是真实路径）",
      final is not None and final["status"] == "FAILED", str(final and final["status"]))
check("failedStage 已置位", final is not None and final["failedStage"] is not None,
      str(final and final["failedStage"]))
check("startedAt / finishedAt 都有值",
      final is not None and final["startedAt"] is not None and final["finishedAt"] is not None,
      str(final and (final["startedAt"], final["finishedAt"])))

status, body = call("GET", f"/deployment/releases/{release['id']}/steps", expect=200)
steps = body["data"]["steps"]
check("部署历史有记录（至少 PRE_CHECK 一条）", len(steps) >= 1, str(len(steps)))
check("历史按 id 升序", [s["id"] for s in steps] == sorted(s["id"] for s in steps),
      str([s["id"] for s in steps]))
first = steps[0] if steps else {}
check("第一条是 PRE_CHECK（未配置 → SKIPPED，退出码为 null）",
      first.get("stage") == "PRE_CHECK" and first.get("status") == "SKIPPED"
      and first.get("exitCode") is None, str(first))

status, body = call("POST", f"/deployment/releases/{release['id']}/cancel")
check("对终态发布 cancel → 409（状态机）", status == 409, f"{status} {body.get('code')}")

status, body = call("POST", f"/deployment/releases/{release['id']}/rollback?confirmed=true")
check("目标没配回滚命令 → 400 DEPLOY_TARGET_COMMAND_INVALID（工厂里就拒，不是执行期）",
      status == 400 and body.get("code") == "DEPLOY_TARGET_COMMAND_INVALID",
      f"{status} {body.get('code')}")

# 补上回滚命令，再发起回滚（这时应该成功创建一条新发布）
status, body = call("GET", f"/deployment/targets/{target['id']}", expect=200)
target = body["data"]
status, body = call("PATCH", f"/deployment/targets/{target['id']}", {
    "rollbackCommand": "echo rollback \"$NX_ROLLBACK_TO\"", "version": target["version"],
    "confirmed": True,
}, expect=200)
target = body["data"]
status, body = call("POST", f"/deployment/releases/{release['id']}/rollback?confirmed=true", expect=201)
rolled = body["data"]
check("对 FAILED 发布发起回滚 → 201（一次新发布，kind=ROLLBACK）",
      rolled["kind"] == "ROLLBACK" and rolled["rollbackOfReleaseId"] == release["id"],
      f"{rolled['kind']} / {rolled['rollbackOfReleaseId']}")
check("回滚发布同样落 PENDING/APPROVED（走一遍审批，不是瞬时撤销）",
      rolled["status"] in ("PENDING_APPROVAL", "APPROVED"), str(rolled["status"]))

print("=== 5. 清理（软删目标；环境不可删）===")
status, body = call("GET", f"/deployment/targets/{target['id']}", expect=200)
current = body["data"]
status, body = call("DELETE", f"/deployment/targets/{target['id']}?version={current['version']}&confirmed=true",
                    expect=200)
check("软删目标 → 200", status == 200, str(status))
status, body = call("GET", f"/deployment/targets/{target['id']}")
check("软删后详情 → 404", status == 404, f"{status} {body.get('code')}")

print()
print(f"通过 {len(passed)} / 失败 {len(failed)}")
for item in failed:
    print("  ✗", item)
sys.exit(0 if not failed else 1)
