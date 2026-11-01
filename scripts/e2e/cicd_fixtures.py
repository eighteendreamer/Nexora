"""为浏览器联调准备夹具（仓库 + 流水线 + 一次运行），**不清理**。

⚠️ 只打 e2e 库；跑完由 `cicd_cleanup.py` 收尾。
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


def call(method, path, body=None):
    data = None if body is None else json.dumps(body).encode("utf-8")
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("nexora-token", token)
    req.add_header("X-Tenant-Id", TENANT)
    if body is not None:
        req.add_header("Content-Type", "application/json")
    try:
        with _OPENER.open(req, timeout=30) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as error:
        return error.code, json.loads(error.read().decode("utf-8") or "{}")


suffix = str(int(time.time()))[-6:]
YAML = (
    'stages:\n  - name: build\n    steps:\n'
    '      - name: hello\n        run: echo "browser-e2e-' + suffix + '"\n'
)

_, body = call("POST", "/ci/repositories", {
    "name": "浏览器-仓库-" + suffix,
    "providerKind": "GITEA",
    "repoUrl": "https://git.example.com/e2e/ui-" + suffix + ".git",
    "defaultBranch": "main",
    "checkoutSecretKey": None,
    "confirmed": True,
})
repo = body["data"]

_, body = call("POST", "/ci/pipelines", {
    "name": "浏览器-流水线-" + suffix,
    "repositoryId": repo["id"],
    "yamlText": YAML,
    "triggers": {"manual": True, "webhook": {"events": ["push"], "branches": ["main"]}, "schedule": None},
    "runnerServerId": 1,
    "confirmed": True,
})
pipeline = body["data"]

_, body = call("POST", f"/ci/pipelines/{pipeline['id']}/runs", {"confirmed": True})
run_id = body["data"]["runId"]

# 等它到终态（页面才有 failedStepName / finishedAt 可显示）
for _ in range(40):
    _, body = call("GET", f"/ci/runs/{run_id}")
    if body["data"]["status"] in ("SUCCEEDED", "FAILED", "CANCELLED"):
        break
    time.sleep(1.0)

_, body = call("POST", "/ci/variables", {"key": "UI_VAR_" + suffix, "pipelineId": None, "value": "ui-value"})
_, body = call("POST", "/ci/secrets", {
    "key": "UI_SEC_" + suffix, "pipelineId": None, "value": "ui-secret", "confirmed": True,
})

fixtures = {
    "suffix": suffix,
    "repositoryId": repo["id"],
    "repositoryVersion": repo["version"],
    "pipelineId": pipeline["id"],
    "runId": run_id,
}
io.open(f"{OUT}/fixtures.json", "w", encoding="utf-8").write(json.dumps(fixtures, ensure_ascii=False))
print(json.dumps(fixtures, ensure_ascii=False))
