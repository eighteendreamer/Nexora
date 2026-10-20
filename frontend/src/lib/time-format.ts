/**
 * 时间格式化的**唯一实现**（跨模块共享）。
 *
 * ## ⚠️ 为什么上提（`ROADMAP` `TD-18`）
 *
 * M13（日志）/ M14（CI/CD）/ M15（部署）各有一份**字节级相同**的相对时间与耗时格式化；
 * M16（制品）是第 4 个需要它的模块。按「第 2 份就该上提」的纪律，这里补上
 * （`MEMORY.md` 1.8①：同一形状多处 → 抽「形状的家」）。
 *
 * ## ⚠️ 三条行为必须逐字保持（否则 M13–M15 的既有测试会变红）
 *
 * 1. **未来时间**（`iso` 晚于 `now`）→ 回落**绝对时间**，不显示「-3 分钟前」；
 * 2. `null` → `—`；
 * 3. 非法日期 → 绝对时间路径里 `toLocaleString` 的 `Invalid Date` 原样透出
 *    （不吞掉、不改写成「未知」—— 静默降级会掩盖上游的时间格式缺陷）。
 *
 * ⚠️ 时区：一律**本地时区**（`toLocaleString` 的默认行为）。平台其余模块同款；
 * 不在这里做 UTC 归一 —— 那会让「用户看到的登记时间」与他所在时区不符。
 */

/**
 * 绝对时间（`zh-CN`，24 小时制 —— 与平台其余模块一致）。
 *
 * @param iso ISO 时间（`null` → `—`）
 * @returns 文案
 */
export function formatAbsoluteTime(iso: string | null): string {
  if (iso === null) {
    return "—";
  }
  return new Date(iso).toLocaleString("zh-CN", { hour12: false });
}

/**
 * 相对时间（`刚刚` / `3 分钟前` / `2 天前`）。
 *
 * @param iso ISO 时间（`null` → `—`）
 * @param now 当前时间（测试注入 —— 不注入就无法断言「3 分钟前」）
 * @returns 文案
 */
export function formatRelativeTime(iso: string | null, now: Date = new Date()): string {
  if (iso === null) {
    return "—";
  }
  const millis = now.getTime() - new Date(iso).getTime();
  const seconds = Math.round(millis / 1000);
  if (seconds < 0) {
    // ⚠️ 未来时间（时钟偏差 / 服务端时间超前）→ 绝对时间，不显示负数
    return formatAbsoluteTime(iso);
  }
  if (seconds < 60) {
    return "刚刚";
  }
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) {
    return `${minutes} 分钟前`;
  }
  const hours = Math.floor(minutes / 60);
  if (hours < 24) {
    return `${hours} 小时前`;
  }
  const days = Math.floor(hours / 24);
  if (days < 30) {
    return `${days} 天前`;
  }
  return formatAbsoluteTime(iso);
}

/**
 * 耗时（`12s` / `3m 5s` / `1h 2m`）。
 *
 * @param startedAt 开始（`null` → `—`）
 * @param finishedAt 结束（`null` = 还在跑 → 用 `now`）
 * @param now 当前时间（测试注入）
 * @returns 文案
 */
export function formatDuration(
  startedAt: string | null,
  finishedAt: string | null,
  now: Date = new Date(),
): string {
  if (startedAt === null) {
    return "—";
  }
  const start = new Date(startedAt).getTime();
  const end = finishedAt === null ? now.getTime() : new Date(finishedAt).getTime();
  // ⚠️ 负数（结束早于开始）夹到 0：显示 `-3s` 只会让用户以为界面坏了
  const seconds = Math.max(0, Math.round((end - start) / 1000));
  if (seconds < 60) {
    return `${seconds}s`;
  }
  if (seconds < 3600) {
    const minutes = Math.floor(seconds / 60);
    const rest = seconds % 60;
    return rest === 0 ? `${minutes}m` : `${minutes}m ${rest}s`;
  }
  const hours = Math.floor(seconds / 3600);
  const minutes = Math.floor((seconds % 3600) / 60);
  return minutes === 0 ? `${hours}h` : `${hours}h ${minutes}m`;
}
