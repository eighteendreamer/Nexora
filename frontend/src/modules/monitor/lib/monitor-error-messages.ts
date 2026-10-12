/**
 * Nexora_Monitor 的展示层错误文案（**只补「然后我该做什么」**）。
 *
 * ## ⚠️⚠️ 它不是后端文案的副本
 *
 * 与 M06/M07/M08/M20 同一纪律（`ROADMAP` §5.2 自检第 4 条）：
 * 后端 `MonitorErrorCode` 的 `message` 已经是一句可读中文，而**它回答不了「我该改哪里」**。
 * 例如「探测目标解析到内网地址，已拒绝」—— 用户需要知道
 * 「**这是 SSRF 防护，换公网地址**」。
 *
 * ⚠️ **没有映射的码回落到后端 `message`**（**设计内行为**，不是缺口）——
 * 见 {@link describeMonitorError}。
 *
 * ⚠️ **每一条与后端默认文案不同的差异都登记在
 * `frontend/src/guard/error-message-parity.test.ts` 的 `KNOWN_DIFFERENCES`** ——
 * 两侧的快照都被钉住：任一侧改动（后端改文案 / 前端改副本）都会让守卫失败。
 * **这正是 O-33 要防的「后端改了、界面没改」。**
 */
import { errorCodeOf, type Degradation } from "@/lib/api-client";

/** SSRF 防护拒绝（400）。 */
export const MONITOR_PROBE_TARGET_BLOCKED = "MONITOR_PROBE_TARGET_BLOCKED";

/** 同类型 + 同目标的探测已存在（409）。 */
export const MONITOR_PROBE_TARGET_DUPLICATE = "MONITOR_PROBE_TARGET_DUPLICATE";

/** 超时不短于间隔（400）。 */
export const MONITOR_PROBE_TIMEOUT_INVALID = "MONITOR_PROBE_TIMEOUT_INVALID";

/** TCP / PORT 探测缺服务器（400）。 */
export const MONITOR_PROBE_SERVER_REQUIRED = "MONITOR_PROBE_SERVER_REQUIRED";

/** 规则来源与条件字段不匹配（400）。 */
export const MONITOR_RULE_SOURCE_MISMATCH = "MONITOR_RULE_SOURCE_MISMATCH";

/** 通知渠道非法（400）。 */
export const MONITOR_RULE_CHANNEL_INVALID = "MONITOR_RULE_CHANNEL_INVALID";

/** 指标查询参数非法（400）。 */
export const MONITOR_METRIC_QUERY_INVALID = "MONITOR_METRIC_QUERY_INVALID";

/** 服务器不存在或不属于本租户（404，容器端点的前置）。 */
export const MONITOR_SERVER_NOT_FOUND = "MONITOR_SERVER_NOT_FOUND";

/** 乐观锁冲突（409）。 */
export const MONITOR_VERSION_CONFLICT = "MONITOR_VERSION_CONFLICT";

/**
 * 展示层文案（**只覆盖「后端 message 不够可操作」的那些**）。
 *
 * 键与 `MonitorErrorCode` 的枚举名**逐字一致**；
 * 值与后端默认文案的差异逐条登记在守卫测试里（见文件头注释）。
 */
export const MONITOR_ERROR_MESSAGES: Record<string, string> = {
  [MONITOR_PROBE_TARGET_BLOCKED]:
    "目标解析到内网 / 回环 / 链路本地地址，平台不会向内网发起探测（SSRF 防护）。请改用公网可达的地址。",
  [MONITOR_PROBE_TARGET_DUPLICATE]:
    "同一类型、同一目标的探测已存在。到列表里找到它改，而不是新建第二条 —— 重复的探测会让同一目标被探测两次。",
  [MONITOR_PROBE_TIMEOUT_INVALID]: "超时必须短于探测间隔：否则上一轮还没结束，下一轮就开始了。",
  [MONITOR_PROBE_SERVER_REQUIRED]:
    "TCP / PORT 探测必须指定服务器（HTTP 可以不填 —— 它探的就是那个地址本身）。",
  [MONITOR_RULE_SOURCE_MISMATCH]:
    "规则的「来源」与条件字段对不上：指标规则只填指标 + 比较符 + 阈值，探测规则只填探测项。",
  [MONITOR_RULE_CHANNEL_INVALID]:
    "通知渠道不能为空、也不能重复。渠道名以通知模块的 Provider 为准。",
  [MONITOR_METRIC_QUERY_INVALID]:
    "指标查询参数不对：maxPoints 与 granularity 只能给一个；按维度的指标必须给 dimension。",
  [MONITOR_VERSION_CONFLICT]: "这条记录已被他人修改，你的操作尚未生效。请刷新后重试。",
  [MONITOR_SERVER_NOT_FOUND]: "服务器不存在，或它不属于当前租户。请回到总览重新选择一台。",
};

/**
 * 把错误转成可展示的文案。
 *
 * ⚠️ 优先用本模块维护的文案（{@link MONITOR_ERROR_MESSAGES}），
 * 没有映射时**回落到后端 `message`** —— 后端是事实来源，前端只补「怎么办」。
 *
 * @param error 错误
 * @returns 展示文案
 */
export function describeMonitorError(error: unknown): string {
  const code = errorCodeOf(error);
  if (code !== null) {
    const mapped = MONITOR_ERROR_MESSAGES[code];
    if (mapped !== undefined) {
      return mapped;
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "请求未能完成，请稍后重试。";
}

/** 容器页用到的降级标识（与后端 `ContainerQueryService` 的 `impact` 一致）。 */
export const MONITOR_CADVISOR_UNAVAILABLE_IMPACT = "MONITOR_CADVISOR_UNAVAILABLE";

/**
 * 把「容器页用到的那条降级」转成展示文案。
 *
 * ## ⚠️ 只认**本页用到**的 impact（不是「有降级就提示」）
 *
 * 与 M06 `DegradationNotice` 的约定一致：**只提示当前页面用到的降级项** ——
 * 后端将来给别的端点加的降级不该在这个页面上弹出来
 * （用户会去找一个与本页无关的问题）。不认识的 impact **静默跳过**，
 * 那属于「别的页面 / 将来的功能」，不是本页的缺口。
 *
 * ## ⚠️ 反馈的是**稳定标识**（`impact`），不是文案
 *
 * 后端提示词（`hint`）变了不影响本函数是否命中 —— 判据是 `impact === "MONITOR_CADVISOR_UNAVAILABLE"`。
 *
 * @param degradations 信封上的降级记录（可能 `undefined` / 空）
 * @returns 文案；没有相关降级时 `null`
 */
export function describeCadvisorDegradation(
  degradations: readonly Degradation[] | undefined | null,
): string | null {
  const found = degradations?.find(
    (degradation) => degradation.impact === MONITOR_CADVISOR_UNAVAILABLE_IMPACT,
  );
  if (!found) {
    return null;
  }
  return found.hint ?? "在这台服务器上读取 cAdvisor 失败 —— 请确认已部署 cAdvisor 且端口可访问。";
}
