/**
 * 监控页的**轮询间隔**（毫秒）—— 可配置。
 *
 * ## ⚠️ 为什么需要它（`09-test-plan` 用例 514）
 *
 * 告警是「**需要及时看到**」的数据：运维盯着告警页等一条 P1，
 * 手动刷新是不现实的。但间隔写死会让「想省流量」与「想更及时」两类环境
 * 都只能接受一个值 —— 所以做成可配。
 *
 * ## 与 M20 同一手法
 *
 * 照 `modules/notification/lib/notification-format.ts` 的 `pollIntervalMs()`：
 * 取值来自环境变量，**非法值回落到默认值**。
 *
 * ⚠️ **不抛错**：一个环境变量写错不该让整个应用白屏。
 * `Number(undefined)` / `Number("")` / `Number("abc")` 都落进回落分支。
 *
 * ⚠️ **下限 5000ms**：探测数据本身是按分钟级采集的，比这更快的轮询
 * 拿不到新数据，只是自己打自己的监控端点。
 *
 * @returns 轮询间隔（毫秒），默认 30 秒
 */
export function monitorPollIntervalMs(): number {
  const parsed = Number(import.meta.env.VITE_MONITOR_POLL_MS);
  if (!Number.isFinite(parsed) || parsed < 5_000) {
    return 30_000;
  }
  return parsed;
}
