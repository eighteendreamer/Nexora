"""M16 制品模块的真实 HTTP 冒烟（真库 nexora_e2e + Flyway 实跑 V1600）。

覆盖**不依赖真实字节**的全部路径（OCI 制品不需要 storageKey，因此整条登记链可跑通）：
限额 / 仓库 CRUD（428 / 409 重名 / 409 乐观锁）/ 登记（201 + 400 形状）/
列表筛选（含 `status=EXPIRED` 必须 400）/ 详情 / 引用 / 下载（OCI 给 pull 命令）/
核对（OCI → ready=null）/ 删除（428 → 409）/ 清理 / 软删后 404。

⚠️ **不覆盖**：FILE 制品的登记（需要 M19 真实签发 + 上传到 S3）、下载预签名、字节核对 ——
这些是「真 S3 冒烟」的范围，本轮未跑（已登记在 09 §十）。
"""

import io
import json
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


SHA = "9f2c4d1e8b7a6350f1e2d3c4b5a69788796a5b4c3d2e1f001122334455667788"
STAMP = str(int(__import__("time").time() * 1000))

print("=== 0. 限额 ===")
status, body = call("GET", "/artifact/limits", expect=200)
limits = body.get("data") or {}
check("limits 三个字段齐全", set(limits.keys()) == {"maxFileSizeBytes", "maxRetentionDays", "pageMaxSize"},
      str(limits))
check("maxFileSizeBytes 是 2 GiB（MiB 换算正确）",
      limits.get("maxFileSizeBytes") == 2048 * 1024 * 1024, str(limits.get("maxFileSizeBytes")))
check("maxRetentionDays = 3650", limits.get("maxRetentionDays") == 3650, str(limits.get("maxRetentionDays")))

print("=== 1. 仓库：428 / 201 / 409 重名 / 409 乐观锁 / 400 保留期 ===")
status, body = call("POST", "/artifact/repositories", {
    "name": "smoke-file-" + STAMP, "kind": "FILE", "retentionDays": 30,
})
check("缺 confirmed → 428 CONFIRMATION_REQUIRED",
      status == 428 and body.get("code") == "CONFIRMATION_REQUIRED", f"{status} {body.get('code')}")

status, body = call("POST", "/artifact/repositories", {
    "name": "smoke-file-" + STAMP, "kind": "FILE", "retentionDays": 30,
    "description": "冒烟", "confirmed": True,
}, expect=201)
file_repo = body.get("data") or {}
check("建 FILE 仓库 → 201 且 version=0", file_repo.get("version") == 0, str(file_repo.get("version")))
check("新建仓库 artifactCount/expiredCount = 0",
      file_repo.get("artifactCount") == 0 and file_repo.get("expiredCount") == 0,
      f"{file_repo.get('artifactCount')}/{file_repo.get('expiredCount')}")

status, body = call("POST", "/artifact/repositories", {
    "name": "smoke-file-" + STAMP, "kind": "FILE", "retentionDays": 0, "confirmed": True,
})
check("同租户重名 → 409 NAME_DUPLICATE",
      status == 409 and body.get("code") == "ARTIFACT_REPOSITORY_NAME_DUPLICATE",
      f"{status} {body.get('code')}")

status, body = call("POST", "/artifact/repositories", {
    "name": "smoke-oci-" + STAMP, "kind": "OCI", "retentionDays": 0, "confirmed": True,
}, expect=201)
oci_repo = body.get("data") or {}
check("建 OCI 仓库 → 201", oci_repo.get("kind") == "OCI", str(oci_repo.get("kind")))

status, body = call("PATCH", f"/artifact/repositories/{file_repo['id']}", {
    "name": "smoke-file-" + STAMP + "-v2", "version": 0, "confirmed": True,
}, expect=200)
check("改仓库（version=0）→ 200 且 version 涨到 1", body["data"]["version"] == 1,
      str(body["data"]["version"]))

status, body = call("PATCH", f"/artifact/repositories/{file_repo['id']}", {
    "retentionDays": 7, "version": 0, "confirmed": True,
})
check("过期 version → 409 VERSION_CONFLICT",
      status == 409 and body.get("code") == "ARTIFACT_VERSION_CONFLICT", f"{status} {body.get('code')}")

status, body = call("POST", "/artifact/repositories", {
    "name": "smoke-bad-" + STAMP, "kind": "FILE", "retentionDays": 999999, "confirmed": True,
})
check("保留期越界 → 400 RETENTION_INVALID",
      status == 400 and body.get("code") == "ARTIFACT_RETENTION_INVALID", f"{status} {body.get('code')}")

status, body = call("POST", "/artifact/repositories", {
    "name": "   ", "kind": "FILE", "retentionDays": 0, "confirmed": True,
})
check("空名称 → 400 NAME_INVALID",
      status == 400 and body.get("code") == "ARTIFACT_NAME_INVALID", f"{status} {body.get('code')}")

print("=== 2. 登记 OCI 制品（三段式里唯一不依赖字节的那条）===")
status, body = call("POST", "/artifact/artifacts", {
    "repositoryId": oci_repo["id"], "version": "1.0.0", "kind": "OCI", "sha256": SHA,
    "sizeBytes": 0, "ociRegistry": "harbor.example.com", "ociProject": "app",
    "ociRepository": "web", "ociTag": "1.0.0", "confirmed": True,
}, expect=201)
artifact = body.get("data") or {}
check("登记 OCI → 201 且 status=AVAILABLE", artifact.get("status") == "AVAILABLE",
      str(artifact.get("status")))
check("artifactRef = oci:registry/project/repo:tag",
      artifact.get("artifactRef") == "oci:harbor.example.com/app/web:1.0.0",
      str(artifact.get("artifactRef")))
check("OCI 的 fileType / storageKey 为空",
      artifact.get("fileType") is None and artifact.get("storageKey") is None,
      f"{artifact.get('fileType')}/{artifact.get('storageKey')}")
check("repositoryName 由后端补齐", artifact.get("repositoryName") == oci_repo["name"],
      str(artifact.get("repositoryName")))
check("永久仓库 → expiresAt 为 null（不是 1970）", artifact.get("expiresAt") is None,
      str(artifact.get("expiresAt")))
check("expired = false", artifact.get("expired") is False, str(artifact.get("expired")))

status, body = call("POST", "/artifact/artifacts", {
    "repositoryId": oci_repo["id"], "version": "1.0.0", "kind": "OCI", "sha256": SHA,
    "ociRegistry": "h", "ociProject": "p", "ociRepository": "r", "ociTag": "t", "confirmed": True,
})
check("同仓库同版本 → 409 VERSION_EXISTS",
      status == 409 and body.get("code") == "ARTIFACT_VERSION_EXISTS", f"{status} {body.get('code')}")

print("=== 3. 登记的形状拒绝（400）===")
cases = [
    ("类型与仓库不一致（FILE 仓库登记 OCI）", {
        "repositoryId": file_repo["id"], "version": "9.0.0", "kind": "OCI", "sha256": SHA,
        "ociRegistry": "h", "ociProject": "p", "ociRepository": "r", "ociTag": "t", "confirmed": True,
    }, "ARTIFACT_KIND_MISMATCH"),
    ("FILE 缺 storageKey", {
        "repositoryId": file_repo["id"], "version": "9.0.1", "kind": "FILE", "fileType": "JAR",
        "sha256": SHA, "sizeBytes": 1, "confirmed": True,
    }, "ARTIFACT_STORAGE_KEY_REQUIRED"),
    ("OCI 缺坐标", {
        "repositoryId": oci_repo["id"], "version": "9.0.2", "kind": "OCI", "sha256": SHA,
        "confirmed": True,
    }, "ARTIFACT_OCI_COORDINATE_INVALID"),
    ("sha256 长度 63", {
        "repositoryId": oci_repo["id"], "version": "9.0.3", "kind": "OCI", "sha256": SHA[:63],
        "ociRegistry": "h", "ociProject": "p", "ociRepository": "r", "ociTag": "t", "confirmed": True,
    }, "ARTIFACT_CHECKSUM_INVALID"),
    ("版本号带空格", {
        "repositoryId": oci_repo["id"], "version": "9.0 4", "kind": "OCI", "sha256": SHA,
        "ociRegistry": "h", "ociProject": "p", "ociRepository": "r", "ociTag": "t", "confirmed": True,
    }, "ARTIFACT_VERSION_INVALID"),
]
for name, payload, code in cases:
    status, body = call("POST", "/artifact/artifacts", payload)
    check(name + " → 400 " + code,
          status == 400 and body.get("code") == code, f"{status} {body.get('code')}")

status, body = call("POST", "/artifact/artifacts", {
    "repositoryId": 99999999, "version": "1.0.0", "kind": "OCI", "sha256": SHA,
    "ociRegistry": "h", "ociProject": "p", "ociRepository": "r", "ociTag": "t", "confirmed": True,
})
check("仓库不存在 → 404 REPOSITORY_NOT_FOUND",
      status == 404 and body.get("code") == "ARTIFACT_REPOSITORY_NOT_FOUND",
      f"{status} {body.get('code')}")

status, body = call("POST", "/artifact/artifacts", {
    "repositoryId": oci_repo["id"], "version": "9.0.5", "kind": "OCI", "sha256": SHA,
    "ociRegistry": "h", "ociProject": "p", "ociRepository": "r", "ociTag": "t",
    "sourceRunId": 99999999, "confirmed": True,
})
check("来源 run 不存在 → 404 SOURCE_RUN_NOT_FOUND",
      status == 404 and body.get("code") == "ARTIFACT_SOURCE_RUN_NOT_FOUND",
      f"{status} {body.get('code')}")

print("=== 4. ⚠️ 过期不是状态：status=EXPIRED 必须 400 ===")
status, body = call("GET", "/artifact/artifacts?status=EXPIRED")
check("status=EXPIRED → 400（不是静默返回全部）",
      status == 400 and "过期不是状态" in str(body.get("message")),
      f"{status} {body.get('message')}")
status, body = call("GET", "/artifact/artifacts?kind=OCL")
check("kind=OCL → 400（不静默忽略）", status == 400, f"{status} {body.get('code')}")

print("=== 5. 列表筛选（expired 是服务端派生）===")
status, body = call("GET", f"/artifact/artifacts?repositoryId={oci_repo['id']}", expect=200)
page = body.get("data") or {}
check("按仓库筛选 → 命中那条 OCI 制品", page.get("total") == 1, str(page.get("total")))
status, body = call("GET", f"/artifact/artifacts?repositoryId={oci_repo['id']}&expired=true", expect=200)
check("expired=true → 0 条（永久仓库里不存在过期）", body["data"]["total"] == 0,
      str(body["data"]["total"]))
status, body = call("GET", f"/artifact/artifacts?repositoryId={oci_repo['id']}&expired=false", expect=200)
check("expired=false → 1 条", body["data"]["total"] == 1, str(body["data"]["total"]))
status, body = call("GET", f"/artifact/artifacts?repositoryId={oci_repo['id']}&q=1.0", expect=200)
check("q=1.0 模糊匹配版本", body["data"]["total"] == 1, str(body["data"]["total"]))
status, body = call("GET", f"/artifact/artifacts?repositoryId={oci_repo['id']}&pageSize=9999", expect=200)
check("pageSize 超上限 → 夹取（不是 400）", body["data"]["pageSize"] <= 500,
      str(body["data"]["pageSize"]))

print("=== 6. 详情 / 引用 / 下载 / 核对 ===")
status, body = call("GET", f"/artifact/artifacts/{artifact['id']}", expect=200)
check("详情回显 sha256", body["data"]["sha256"] == SHA, str(body["data"]["sha256"]))

status, body = call("GET", f"/artifact/artifacts/{artifact['id']}/reference", expect=200)
check("reference 返回 artifactRef",
      body["data"]["artifactRef"] == "oci:harbor.example.com/app/web:1.0.0",
      str(body["data"].get("artifactRef")))

status, body = call("GET", f"/artifact/artifacts/{artifact['id']}/download", expect=200)
download = body.get("data") or {}
check("OCI 下载 → downloadUrl=null 且给 pullReference",
      download.get("downloadUrl") is None
      and download.get("pullReference") == "harbor.example.com/app/web:1.0.0",
      f"{download.get('downloadUrl')} / {download.get('pullReference')}")

status, body = call("POST", f"/artifact/artifacts/{artifact['id']}/verify", expect=200)
check("OCI 核对 → ready=null（核不了，不是 false）", body["data"].get("ready") is None,
      str(body["data"].get("ready")))

print("=== 7. 删除（428 → 200 → 409 → 404）===")
status, body = call("DELETE", f"/artifact/artifacts/{artifact['id']}")
check("删除缺 confirmed → 428", status == 428 and body.get("code") == "CONFIRMATION_REQUIRED",
      f"{status} {body.get('code')}")
status, body = call("DELETE", f"/artifact/artifacts/{artifact['id']}?confirmed=true", expect=200)
check("删除 → 200 且 status=DELETED", body["data"]["status"] == "DELETED",
      str(body["data"].get("status")))
check("删除后 deletedAt 有值", body["data"].get("deletedAt") is not None,
      str(body["data"].get("deletedAt")))
status, body = call("DELETE", f"/artifact/artifacts/{artifact['id']}?confirmed=true")
check("再删 → 404（已软删的查不到）", status == 404 and body.get("code") == "ARTIFACT_NOT_FOUND",
      f"{status} {body.get('code')}")
status, body = call("GET", f"/artifact/artifacts/{artifact['id']}")
check("软删后详情 → 404", status == 404, str(status))
status, body = call("GET", f"/artifact/artifacts?repositoryId={oci_repo['id']}&status=DELETED", expect=200)
check("status=DELETED 能查到已删除的", body["data"]["total"] == 1, str(body["data"]["total"]))

print("=== 8. 软删后同版本可重发（部分唯一索引）===")
status, body = call("POST", "/artifact/artifacts", {
    "repositoryId": oci_repo["id"], "version": "1.0.0", "kind": "OCI", "sha256": SHA,
    "ociRegistry": "harbor.example.com", "ociProject": "app", "ociRepository": "web",
    "ociTag": "1.0.1", "confirmed": True,
}, expect=201)
again = body.get("data") or {}
check("软删后同版本 201（版本号已释放）", again.get("id") != artifact["id"],
      f"{again.get('id')} vs {artifact['id']}")

print("=== 9. 批量清理（无可清理 → 200 purged:0）===")
status, body = call("POST", "/artifact/artifacts/purge?confirmed=true", expect=200)
purge = body.get("data") or {}
check("无可清理 → 200 purged=0（不是错误）", purge.get("purged") == 0, str(purge.get("purged")))
check("bytesRetained 恒 true（本模块不删字节）", purge.get("bytesRetained") is True,
      str(purge.get("bytesRetained")))
status, body = call("POST", "/artifact/artifacts/purge")
check("清理缺 confirmed → 428", status == 428, str(status))

print()
print(f"通过 {len(passed)} / 共 {len(passed) + len(failed)}")
if failed:
    print("失败项：")
    for item in failed:
        print("  -", item)
    raise SystemExit(1)
