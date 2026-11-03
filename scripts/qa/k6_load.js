// 全面测试 · 性能压测（k6）
//
// 为什么用 k6 而不是自己写 python 线程：k6 是**真正的 VU 模型**（每个 VU 独立
// 协程 + 连接复用），能给出稳定的 P95/P99 与吞吐；python 的 threading 受 GIL 与
// 连接建立开销影响，测出来的「并发」经常只是「排队」。
//
// 用法（镜像已在本机，不拉新的）：
//   docker run --rm -i -e PASSWORD=... -e BASE=http://host.docker.internal:8086/api/v1 \
//     grafana/k6 run -
//   ⚠️ 容器内访问宿主机要用 host.docker.internal（Docker Desktop 自带解析）
//
// 判据说明：
//   - thresholds 里给的是**当前基线 + 余量**，不是「生产可接受」的标准；
//   - `projects` 的 P95 阈值刻意设得宽（2000ms），因为 PERF-01 的 N+1 已知未修 ——
//     这一轮的目的是**量化**，不是卡门禁。等 PERF-01 修完再收紧。

import http from "k6/http";
import { check, sleep } from "k6";
import { Trend, Rate } from "k6/metrics";

const BASE = __ENV.BASE || "http://host.docker.internal:8086/api/v1";

const projectsTrend = new Trend("projects_ms", true);
const errorRate = new Rate("biz_errors");
// ⚠️ 刻意**没有** login Trend：登录发生在 `setup()` 里，只执行一次，
//    而 `Trend.add()` 只能在 default 函数里调 —— 放一个永远 0 的指标
//    比不放更糟（读者会以为「登录 0ms」）。登录耗时用 console.log 输出。

export const options = {
  scenarios: {
    // 阶梯：10 VU 稳态 → 50 VU 稳态 → 归零。两个平台段之间要留足时间，
    // 否则「50 VU 的 P95」里混着 10 VU 的样本，看不出拐点。
    ramp: {
      executor: "ramping-vus",
      startVUs: 0,
      stages: [
        { duration: "10s", target: 10 },
        { duration: "25s", target: 10 },
        { duration: "10s", target: 50 },
        { duration: "25s", target: 50 },
        { duration: "10s", target: 0 },
      ],
      gracefulRampDown: "5s",
    },
  },
  thresholds: {
    // ⚠️ 这两条是「别崩」的底线，不是性能目标
    http_req_failed: ["rate<0.05"],
    projects_ms: ["p(95)<3000"],
  },
};

export function setup() {
  const res = http.post(
    `${BASE}/iam/auth/login`,
    JSON.stringify({ username: __ENV.USER || "notify", password: __ENV.PASSWORD }),
    {
      headers: { "Content-Type": "application/json", "X-Tenant-Id": __ENV.TENANT || "1" },
      tags: { name: "login" },
    },
  );
  const token = res.json("data.token");
  if (!token) {
    throw new Error(`登录失败：${res.status} ${res.body}`);
  }
  console.log(`登录耗时 ${res.timings.duration.toFixed(0)}ms`);
  return { token };
}

export default function (data) {
  const auth = { headers: { "nexora-token": data.token } };

  // ① 项目列表 20 条 —— 已知 N+1（PERF-01），这是本轮要量化的主要对象
  let res = http.get(`${BASE}/projects?page=1&pageSize=20`, {
    ...auth,
    tags: { name: "projects" },
  });
  projectsTrend.add(res.timings.duration);
  const okProjects = check(res, { "projects 200": (r) => r.status === 200 });
  if (!okProjects) errorRate.add(1);

  // ② 服务器列表 —— 对照组：同一框架、同样 20 条、已知很快
  res = http.get(`${BASE}/servers?page=1&pageSize=20`, {
    ...auth,
    tags: { name: "servers" },
  });
  check(res, { "servers 200": (r) => r.status === 200 });

  // ③ 需求列表 —— 另一个已知 N+1（PERF-02）
  res = http.get(`${BASE}/requirements?page=1&pageSize=20`, {
    ...auth,
    tags: { name: "requirements" },
  });
  check(res, { "requirements 200": (r) => r.status === 200 });

  sleep(0.2);
}

export function teardown(data) {
  // 不主动登出：Sa-Token 的会话由服务端过期策略管理，
  // 压测期间反复登录/登出会把「登录耗时」也混进主流程。
}
