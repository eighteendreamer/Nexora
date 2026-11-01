"""清理 M14 在 e2e 库里的联调夹具（仓库 / 流水线 / 变量 / 秘密）。

⚠️ 只打 e2e 库（nexora_e2e，租户 1）；这是本地一次性数据库。
"""
import io
import json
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
            return resp.status, json.loads(resp.read().decode("utf-8") or "{}")
    except urllib.error.HTTPError as error:
        return error.code, json.loads(error.read().decode("utf-8") or "{}")


def drain(list_path, delete_path, with_version=False, with_confirm=False):
    _, body = call("GET", list_path)
    rows = body.get("data", {}).get("records", [])
    deleted = 0
    for row in rows:
        if with_version:
            _, detail = call("GET", delete_path.format(id=row["id"]))
            version = (detail.get("data") or {}).get("version", 0)
            status, _ = call(
                "DELETE",
                f"{delete_path.format(id=row['id'])}?version={version}&confirmed=true",
            )
        elif with_confirm:
            status, _ = call("DELETE", f"{delete_path.format(id=row['id'])}?confirmed=true")
        else:
            status, _ = call("DELETE", delete_path.format(id=row["id"]))
        if status in (200, 204):
            deleted += 1
    return len(rows), deleted


print("流水线：", drain("/ci/pipelines?page=1&pageSize=200", "/ci/pipelines/{id}", with_version=True))
print("仓库：", drain("/ci/repositories?page=1&pageSize=200", "/ci/repositories/{id}", with_version=True))
print("变量：", drain("/ci/variables?page=1&pageSize=200", "/ci/variables/{id}"))
print("秘密：", drain("/ci/secrets?page=1&pageSize=200", "/ci/secrets/{id}", with_confirm=True))

print()
for path in ("/ci/pipelines?page=1&pageSize=5", "/ci/repositories?page=1&pageSize=5",
             "/ci/variables?page=1&pageSize=5", "/ci/secrets?page=1&pageSize=5"):
    _, body = call("GET", path)
    print(f"{path:44s} total={body.get('data', {}).get('total')}")
