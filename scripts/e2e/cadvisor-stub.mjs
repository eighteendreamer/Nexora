/**
 * cAdvisor 桩（e2e 用）—— 模拟真实 `/metrics` 的 Prometheus 文本格式。
 *
 * ⚠️ 指标名与标签按 cAdvisor master 源码核实过的形状（见 `PrometheusTextParser` 的注释）：
 *    `name` = Docker 容器名、`id` = cgroup 名（含 64 位十六进制）、`image` = 镜像、
 *    `restartcount` 是**标签**（仅 > 0 时出现）。
 *
 * ⚠️ 每次请求**递增**计数值 —— 后端抓两次算差分，速率因此**每次刷新都有变化**，
 *    浏览器里能看出「实时」。
 */
import http from "node:http";

const PORT = 18091;
const HEX = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

let calls = 0;

function line(metric, extraLabels, value) {
  const labels = `id="/docker/${HEX}",image="nginx:1.27",name="web-1"${extraLabels}`;
  return `${metric}{${labels}} ${value}\n`;
}

const server = http.createServer((req, res) => {
  if (!req.url.startsWith("/metrics")) {
    res.writeHead(404);
    res.end();
    return;
  }
  calls += 1;
  const cpu = 10 + calls * 0.5;
  const memory = 52_428_800 + calls * 1024;
  const rx = 1000 * calls;
  const tx = 500 * calls;
  const fsRead = 100 * calls;
  const body =
    "# HELP container_cpu_usage_seconds_total Cumulative cpu time consumed\n" +
    "# TYPE container_cpu_usage_seconds_total counter\n" +
    line("container_cpu_usage_seconds_total", "", cpu.toFixed(2)) +
    // ⚠️ restartcount 放在**仪表**行上（放计数器行会让同一族两条序列被求和 → 值翻倍）。
    line("container_memory_usage_bytes", ',container_label_restartcount="2"', String(memory)) +
    line("container_spec_memory_limit_bytes", "", "268435456") +
    line("container_network_receive_bytes_total", ',interface="eth0"', String(rx)) +
    line("container_network_transmit_bytes_total", ',interface="eth0"', String(tx)) +
    line("container_fs_reads_bytes_total", ',device="/dev/sda"', String(fsRead)) +
    "machine_cpu_cores 8\n";
  res.writeHead(200, { "content-type": "text/plain; charset=utf-8" });
  res.end(body);
});

server.listen(PORT, "127.0.0.1", () => {
  console.log(`cadvisor stub listening on http://127.0.0.1:${PORT}/metrics`);
});
