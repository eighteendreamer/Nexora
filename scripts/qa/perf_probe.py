"""全面测试 · 性能基线：**只记录数字，不下结论**。

## 它测什么

1. **单请求延迟**：关键列表/详情端点各打 N 次，取 P50 / P95 / max。
2. **规模放大**：`pageSize=1` 与 `pageSize=100` 对比 —— 若后者慢 3 倍以上，
   通常意味着逐行补数据（N+1）或没做批量查询。
3. **并发**：10 线程 × 5 请求，看 P95 是否显著劣化（连接池/锁竞争）。

## 它**不**测什么（别把这里的绿当成性能没问题）

- 长稳压测（分钟级以上的内存/连接泄漏）
- 大数据量（本项目 e2e 库只有百级行；万级才是分页与索引的真实考验）
- 冷启动（JIT 预热已完成，第一次请求被丢弃）
- 前端首屏（那是构建体积与路由懒加载，见 UI 轮）

## 用法

```bash
export NEXORA_E2E_PASSWORD=...
python scripts/qa/perf_probe.py
python scripts/qa/perf_probe.py --rounds 30 --concurrency 20
```
"""

import json
import os
import statistics
import sys
import threading
import time
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8086/api/v1"
PASSWORD = os.environ.get("NEXORA_E2E_PASSWORD")
TENANT = "1"
USER = "notify"

_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
_token = None


def raw(method, path, body=None, headers=None, timeout=60):
    data = None if body is None else json.dumps(body).encode("utf-8")
    request = urllib.request.Request(BASE + path, data=data, method=method)
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    if body is not None:
        request.add_header("Content-Type", "application/json")
    started = time.perf_counter()
    try:
        with _OPENER.open(request, timeout=timeout) as response:
            response.read()
            return response.status, (time.perf_counter() - started) * 1000
    except urllib.error.HTTPError as error:
        error.read()
        return error.code, (time.perf_counter() - started) * 1000
    except urllib.error.URLError:
        return 0, (time.perf_counter() - started) * 1000


def call(method, path, body=None):
    return raw(method, path, body, {"nexora-token": _token or ""})


def login():
    global _token
    data = json.dumps({"username": USER, "password": PASSWORD}).encode("utf-8")
    request = urllib.request.Request(BASE + "/iam/auth/login", data=data, method="POST")
    request.add_header("Content-Type", "application/json")
    request.add_header("X-Tenant-Id", TENANT)
    with _OPENER.open(request, timeout=30) as response:
        payload = json.loads(response.read().decode("utf-8"))
    _token = (payload.get("data") or {}).get("token")
    return _token


def percentile(values, pct):
    if not values:
        return 0.0
    ordered = sorted(values)
    index = min(len(ordered) - 1, max(0, int(round((pct / 100.0) * len(ordered) + 0.5)) - 1))
    return ordered[index]


def measure(path, rounds, warmup=3):
    for _ in range(warmup):  # ⚠️ 丢弃预热：JIT / 连接池 / 页缓存的第一次总是慢
        call("GET", path)
    samples = []
    for _ in range(rounds):
        status, elapsed = call("GET", path)
        if status != 200:
            return None, status
        samples.append(elapsed)
    return samples, 200


def concurrent(path, threads, per_thread):
    latencies = []
    errors = []
    lock = threading.Lock()

    def worker():
        local = []
        local_errors = []
        for _ in range(per_thread):
            status, elapsed = call("GET", path)
            if status != 200:
                local_errors.append(status)
            else:
                local.append(elapsed)
        with lock:
            latencies.extend(local)
            errors.extend(local_errors)

    workers = [threading.Thread(target=worker) for _ in range(threads)]
    started = time.perf_counter()
    for worker_thread in workers:
        worker_thread.start()
    for worker_thread in workers:
        worker_thread.join()
    wall = (time.perf_counter() - started) * 1000
    return latencies, errors, wall


def fmt(samples):
    if not samples:
        return "n/a"
    return (f"P50 {percentile(samples, 50):6.0f}ms  "
            f"P95 {percentile(samples, 95):6.0f}ms  "
            f"max {max(samples):6.0f}ms")


def main():
    global _token
    if not PASSWORD:
        raise SystemExit("缺少环境变量 NEXORA_E2E_PASSWORD。")

    args = sys.argv[1:]
    rounds = int(args[args.index("--rounds") + 1]) if "--rounds" in args else 15
    concurrency = int(args[args.index("--concurrency") + 1]) if "--concurrency" in args else 10

    if not login():
        raise SystemExit("登录失败，无法测性能。")

    print(f"=== 单请求延迟（每项 {rounds} 次，已丢弃 3 次预热）===")
    endpoints = [
        ("项目列表 pageSize=1", "/projects?page=1&pageSize=1"),
        ("项目列表 pageSize=20", "/projects?page=1&pageSize=20"),
        ("项目列表 pageSize=100", "/projects?page=1&pageSize=100"),
        ("需求列表 pageSize=20", "/requirements?page=1&pageSize=20"),
        ("需求列表 pageSize=100", "/requirements?page=1&pageSize=100"),
        ("服务器列表 pageSize=100", "/servers?page=1&pageSize=100"),
        ("用户列表 pageSize=100", "/iam/users?page=1&pageSize=100"),
        ("租户详情", "/tenants/1"),
        ("租户当前", "/tenants/current"),
    ]
    table = []
    for label, path in endpoints:
        samples, status = measure(path, rounds)
        if samples is None:
            table.append((label, f"HTTP {status}", None, None))
            print(f"  {label:26} HTTP {status}")
            continue
        table.append((label, fmt(samples), percentile(samples, 95), len(samples)))
        print(f"  {label:26} {fmt(samples)}")

    # 规模放大：pageSize=100 与 20 的 P95 比值
    by_label = {label: p95 for label, _, p95, _ in table if p95 is not None}
    small = by_label.get("项目列表 pageSize=20")
    large = by_label.get("项目列表 pageSize=100")
    if small and large:
        ratio = large / small
        print(f"\n  规模放大（项目列表 100 vs 20 的 P95 比）= {ratio:.2f}×"
              + ("  ⚠️ >3× 需查 N+1" if ratio > 3 else ""))

    print(f"\n=== 并发（{concurrency} 线程 × 5 请求，项目列表 pageSize=20）===")
    latencies, errors, wall = concurrent("/projects?page=1&pageSize=20", concurrency, 5)
    total = concurrency * 5
    print(f"  成功 {len(latencies)} / {total}，失败 {len(errors)}"
          + (f"（{sorted(set(errors))}）" if errors else ""))
    print(f"  {fmt(latencies)}")
    if wall > 0:
        print(f"  吞吐 ≈ {len(latencies) / (wall / 1000):.1f} req/s（墙钟 {wall:.0f}ms）")

    print("\n" + "=" * 70)
    print("⚠️ 这些数字只代表**当前 e2e 库的数据量**（百级行），不能外推到生产。")
    print("=" * 70)
    return 0


if __name__ == "__main__":
    sys.exit(main())
