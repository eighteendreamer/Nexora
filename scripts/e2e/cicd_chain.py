"""M14 前后端联调：真实调用主流程并断言可观察结果。

⚠️ 本脚本只打 e2e 库（nexora_e2e）与在线执行器 serverId=1。
"""
import io
import json
import time
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8086/api/v1"
# ⚠️ 绕开本机 HTTP 代理：不加这一行，127.0.0.1 也会被送进代理，症状是莫名的 502。
_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
TENANT = "1"
OUT = ".workbuddy-ai/e2e-state"

token = io.open(f"{OUT}/token.txt", encoding="utf-8").read().strip()
results = []


def call(method, path, body=None, expect=None):
    data = None if body is None else json.dumps(body).encode("utf-8")
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("nexora-token", token)
    req.add_header("X-Tenant-Id", TENANT)
    if body is not None:
        req.add_header("Content-Type", "application/json")
    try:
        with _OPENER.open(req, timeout=30) as resp:
            payload = json.loads(resp.read().decode("utf-8"))
            status = resp.status
    except urllib.error.HTTPError as error:
        payload = json.loads(error.read().decode("utf-8") or "{}")
        status = error.code
    if expect is not None and status != expect:
        raise AssertionError(f"{method} {path} 期望 HTTP {expect}，实际 {status}：{payload}")
    return status, payload


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("  PASS " if ok else "  FAIL ") + name + ((" :: " + detail) if detail else ""))


YAML_V1 = 'stages:\n  - name: build\n    steps:\n      - name: hello\n        run: echo "nexora-ci-e2e-ok"\n'
YAML_V2 = 'stages:\n  - name: build\n    steps:\n      - name: hello\n        run: echo "nexora-ci-e2e-v2"\n'

# ── 1. 建仓库（201 + 一次性 token）────────────────────────────
suffix = str(int(time.time()))[-6:]
status, body = call("POST", "/ci/repositories", {
    "name": "e2e-仓库-" + suffix,
    "providerKind": "GITEA",
    "repoUrl": "https://git.example.com/e2e/app-" + suffix + ".git",
    "defaultBranch": "main",
    "checkoutSecretKey": None,
    "confirmed": True,
}, expect=201)
repo = body["data"]
check("建仓库 201", status == 201)
check("响应回显 webhookToken（whk_ 前缀）", str(repo.get("webhookToken", "")).startswith("whk_"),
      str(repo.get("webhookToken"))[:14])
check("webhookUrl 是相对路径（不猜域名）", str(repo.get("webhookUrl", "")).startswith("/api/v1/ci/webhooks/"),
      str(repo.get("webhookUrl"))[:48])

# ── 2. 列表不含 token（形状即防线）───────────────────────────
_, listing = call("GET", "/ci/repositories?page=1&pageSize=50", expect=200)
rows = listing["data"]["records"]
leak = [r for r in rows if "webhookToken" in r or "webhookTokenHash" in r]
check("仓库列表没有任何 token 字段", len(leak) == 0, f"命中 {len(leak)} 行")
check("新建的仓库在列表里", any(r["id"] == repo["id"] for r in rows))

# ── 3. 建流水线（201，revisionNo=1）─────────────────────────
status, body = call("POST", "/ci/pipelines", {
    "name": "e2e-流水线-" + suffix,
    "repositoryId": repo["id"],
    "yamlText": YAML_V1,
    "triggers": {"manual": True, "webhook": None, "schedule": None},
    "runnerServerId": 1,
    "confirmed": True,
}, expect=201)
pipeline = body["data"]
check("建流水线 201", status == 201)
check("revisionNo = 1", pipeline["revisionNo"] == 1, str(pipeline["revisionNo"]))
check("执行器名被补齐（runnerServerName 非空）", pipeline.get("runnerServerName") is not None,
      str(pipeline.get("runnerServerName")))
check("仓库名被补齐", pipeline.get("repositoryName") is not None, str(pipeline.get("repositoryName")))

# ── 4. 乐观锁：过期 version 必须 409（45ab007 的修复）───────
status, body = call("PATCH", f"/ci/pipelines/{pipeline['id']}", {
    "yamlText": YAML_V2,
    "triggers": {"manual": True, "webhook": None, "schedule": None},
    "runnerServerId": 1,
    "version": 999, "confirmed": True,
})
check("过期 version 的 PATCH → 409 CI_VERSION_CONFLICT",
      status == 409 and body.get("code") == "CI_VERSION_CONFLICT", f"{status} {body.get('code')}")

# ── 4b. ⚠️ 只给 yamlText 不给 triggers → 400（定义 = YAML + 触发配置，整体替换）
status, body = call("PATCH", f"/ci/pipelines/{pipeline['id']}", {
    "yamlText": YAML_V2, "version": pipeline["version"], "confirmed": True,
})
check("只改 YAML 不给 triggers → 400（提示必须给出触发配置）",
      status == 400 and "触发配置" in str(body.get("message")), f"{status} {body.get('message')}")

# ── 5. 正常保存 → revisionNo + 1 ────────────────────────────
status, body = call("PATCH", f"/ci/pipelines/{pipeline['id']}", {
    "yamlText": YAML_V2,
    "triggers": {"manual": True, "webhook": None, "schedule": None},
    "runnerServerId": 1,
    "version": pipeline["version"], "confirmed": True,
}, expect=200)
updated = body["data"]
check("保存后 revisionNo = 2", updated["revisionNo"] == 2, str(updated["revisionNo"]))
check("保存后 version + 1", updated["version"] == pipeline["version"] + 1,
      f"{pipeline['version']} -> {updated['version']}")

# ── 6. 触发（202 + runId）──────────────────────────────────
status, body = call("POST", f"/ci/pipelines/{pipeline['id']}/runs", {
    "confirmed": True,
}, expect=202)
run_id = body["data"]["runId"]
check("触发 202 且返回 runId", status == 202 and run_id > 0, str(run_id))
check("触发响应 status = PENDING", body["data"]["status"] == "PENDING", body["data"]["status"])

# ── 7. 轮询到终态（≤60s）───────────────────────────────────
terminal = {"SUCCEEDED", "FAILED", "CANCELLED"}
status_now = None
deadline = time.time() + 60
while time.time() < deadline:
    _, body = call("GET", f"/ci/runs/{run_id}")
    status_now = body["data"]["status"]
    if status_now in terminal:
        break
    time.sleep(1.0)
check("运行到达终态（60s 内）", status_now in terminal, str(status_now))

# ── 8. 日志段（四类 + 输出原文）─────────────────────────────
_, body = call("GET", f"/ci/runs/{run_id}/logs")
logs = body["data"]
kinds = [seg["kind"] for seg in logs["segments"]]
check("日志含 RUN_META", "RUN_META" in kinds, str(kinds))
check("日志含 STEP_STARTED", "STEP_STARTED" in kinds)
check("日志含 STEP_FINISHED", "STEP_FINISHED" in kinds)
outputs = "".join(seg["payload"] for seg in logs["segments"] if seg["kind"] == "STEP_OUTPUT")
finished = [seg["payload"] for seg in logs["segments"] if seg["kind"] == "STEP_FINISHED"]
check("有 STEP_FINISHED 段", len(finished) > 0, str(finished)[:100])

if status_now == "SUCCEEDED":
    # 成功路径：必须有输出段，且结束行是成功文案（以「结束」开头）
    check("成功：日志含 STEP_OUTPUT", "STEP_OUTPUT" in kinds, str(kinds))
    check("成功：输出里能看到脚本的 echo（v2 定义）", "nexora-ci-e2e-v2" in outputs, outputs[:80])
    check("成功：STEP_FINISHED 以「结束」开头", finished[0].startswith("结束"), finished[0][:80])
else:
    # ⚠️ 失败路径也是**真实路径**（§6.4 的三种文案）——本机 e2e 服务器未配 SSH 凭据，
    #    因此这里验的是「失败被如实表达」，而不是把它当成功。
    #    成功路径由 `CicdOrchestrationIntegrationTest`（门面替身 16 例）覆盖。
    documented = ("退出码", "步骤被平台拒绝", "无法连接执行器", "尚未配置凭据")
    check("失败：STEP_FINISHED 命中 §6.4 的文案族（退出码 / 危险命令 / 通道异常）",
          any(word in finished[0] for word in documented), finished[0][:120])
    _, detail = call("GET", f"/ci/runs/{run_id}")
    check("失败：failedStepName 已置位", detail["data"]["failedStepName"] == "hello",
          str(detail["data"]["failedStepName"]))
    check("失败：没有 STEP_OUTPUT（步骤未执行到产出）", "STEP_OUTPUT" not in kinds, str(kinds))
check("nextAfterSeq 覆盖全部段", logs["nextAfterSeq"] >= max(seg["seq"] for seg in logs["segments"]))

# ── 9. 增量拉取（afterSeq）只回新段 ─────────────────────────
_, body = call("GET", f"/ci/runs/{run_id}/logs?afterSeq={logs['nextAfterSeq']}")
check("afterSeq = 末尾时没有新段", len(body["data"]["segments"]) == 0,
      str(len(body["data"]["segments"])))

# ── 10. 运行列表按 pipelineId 过滤 ─────────────────────────
_, body = call("GET", f"/ci/runs?pipelineId={pipeline['id']}&page=1&pageSize=20")
check("运行列表能按 pipelineId 过滤到它",
      any(r["id"] == run_id for r in body["data"]["records"]))

# ── 11. 停用后触发 → 409 CI_PIPELINE_DISABLED ──────────────
_, body = call("GET", f"/ci/pipelines/{pipeline['id']}")
current = body["data"]
call("PATCH", f"/ci/pipelines/{pipeline['id']}", {
    "enabled": False, "version": current["version"], "confirmed": True,
}, expect=200)
status, body = call("POST", f"/ci/pipelines/{pipeline['id']}/runs", {"confirmed": True})
check("停用后触发 → 409 CI_PIPELINE_DISABLED",
      status == 409 and body.get("code") == "CI_PIPELINE_DISABLED", f"{status} {body.get('code')}")

# ── 12. 缺 confirmed → 428 ─────────────────────────────────
_, body = call("GET", f"/ci/pipelines/{pipeline['id']}")
current = body["data"]
status, body = call("POST", f"/ci/pipelines/{pipeline['id']}/runs", {})
check("缺 confirmed → 428 CONFIRMATION_REQUIRED",
      status == 428 and body.get("code") == "CONFIRMATION_REQUIRED", f"{status} {body.get('code')}")

# ── 13. 变量 / 秘密（同键冲突 + 秘密无值）──────────────────
key = "E2E_KEY_" + suffix
call("POST", "/ci/variables", {"key": key, "pipelineId": None, "value": "v1"}, expect=201)
status, body = call("POST", "/ci/secrets", {
    "key": key, "pipelineId": None, "value": "s1", "confirmed": True,
})
check("变量占用的键再建秘密 → 409 CI_SECRET_KEY_CONFLICT",
      status == 409 and body.get("code") == "CI_SECRET_KEY_CONFLICT", f"{status} {body.get('code')}")

status, body = call("POST", "/ci/secrets", {
    "key": "E2E_SEC_" + suffix, "pipelineId": None, "value": "s2", "confirmed": True,
}, expect=201)
check("建秘密 201 且响应无 value 字段", "value" not in body["data"], str(list(body["data"].keys())))
_, body = call("GET", "/ci/secrets?page=1&pageSize=50")
secret_rows = body["data"]["records"]
check("秘密列表没有任何值字段",
      all("value" not in row for row in secret_rows), str(list(secret_rows[0].keys())) if secret_rows else "空")

# ── 14. 收尾：删流水线 + 删仓库（query 的 version/confirmed）──
_, body = call("GET", f"/ci/pipelines/{pipeline['id']}")
current = body["data"]
call("DELETE", f"/ci/pipelines/{pipeline['id']}?version={current['version']}&confirmed=true", expect=200)
status, body = call("GET", f"/ci/pipelines/{pipeline['id']}")
check("删后详情 404 CI_PIPELINE_NOT_FOUND",
      status == 404 and body.get("code") == "CI_PIPELINE_NOT_FOUND", f"{status} {body.get('code')}")
call("DELETE", f"/ci/repositories/{repo['id']}?version={repo['version']}&confirmed=true", expect=200)

# ── 汇总 ───────────────────────────────────────────────────
failed = [name for name, ok, _ in results if not ok]
print()
print(f"共 {len(results)} 项断言，失败 {len(failed)} 项")
if failed:
    print("失败项：")
    for name in failed:
        print("  - " + name)
    raise SystemExit(1)
print("全部通过")
