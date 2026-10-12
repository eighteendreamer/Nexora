/**
 * Nexora_Log 的展示层错误文案（**只补「然后我该做什么」**）。
 *
 * ## ⚠️⚠️ 它不是后端文案的副本
 *
 * 与 M06/M07/M08/M12/M20 同一纪律（`ROADMAP` §5.2 自检第 4 条）：
 * 后端 `LogErrorCode` 的 `message` 已经是一句可读中文，而**它回答不了「我该改哪里」**。
 * 例如「日志类型不可修改」—— 用户需要知道「**请新建一条并停用旧的**」。
 *
 * ⚠️ **没有映射的码回落到后端 `message`**（**设计内行为**，不是缺口）——
 * 见 {@link describeLogError}。
 *
 * ⚠️ **每一条与后端默认文案不同的差异都登记在
 * `frontend/src/guard/error-message-parity.test.ts` 的 `KNOWN_DIFFERENCES`** ——
 * 两侧的快照都被钉住（O-33 要防的「后端改了、界面没改」）。
 */
import { errorCodeOf, type Degradation } from "@/lib/api-client";

/** 类型不可改（400）。 */
export const LOG_SOURCE_KIND_IMMUTABLE = "LOG_SOURCE_KIND_IMMUTABLE";

/** 类型与配置字段不恰好匹配（400）。 */
export const LOG_SOURCE_KIND_MISMATCH = "LOG_SOURCE_KIND_MISMATCH";

/** 目标参数（单元 / 路径 / 容器名）非法（400）。 */
export const LOG_SOURCE_TARGET_INVALID = "LOG_SOURCE_TARGET_INVALID";

/** 同服务器内源名重复（409）。 */
export const LOG_SOURCE_NAME_DUPLICATE = "LOG_SOURCE_NAME_DUPLICATE";

/** 采集间隔越界（400）。 */
export const LOG_SOURCE_INTERVAL_INVALID = "LOG_SOURCE_INTERVAL_INVALID";

/** 条件类型与匹配模式不匹配（400）。 */
export const LOG_RULE_CONDITION_MISMATCH = "LOG_RULE_CONDITION_MISMATCH";

/** 正则编译失败 / 超长（400）。 */
export const LOG_RULE_PATTERN_INVALID = "LOG_RULE_PATTERN_INVALID";

/** 规则参数越界（400）。 */
export const LOG_RULE_PARAM_INVALID = "LOG_RULE_PARAM_INVALID";

/** 渠道非法（400）。 */
export const LOG_RULE_CHANNEL_INVALID = "LOG_RULE_CHANNEL_INVALID";

/** 检索参数非法（400）。 */
export const LOG_QUERY_INVALID = "LOG_QUERY_INVALID";

/** 乐观锁冲突（409）。 */
export const LOG_VERSION_CONFLICT = "LOG_VERSION_CONFLICT";

/**
 * 展示层文案（**只覆盖「后端 message 不够可操作」的那些**）。
 *
 * 键与 `LogErrorCode` 的枚举名**逐字一致**；
 * 值与后端默认文案的差异逐条登记在守卫测试里（见文件头注释）。
 */
export const LOG_ERROR_MESSAGES: Record<string, string> = {
  [LOG_SOURCE_KIND_IMMUTABLE]:
    "日志类型不可修改：换类型 = 新建一条源并停用旧的 —— 请「新建」而不是改这条。",
  [LOG_SOURCE_KIND_MISMATCH]:
    "按类型恰好填一个：SYSTEMD 填系统单元名、FILE 填绝对路径、DOCKER 填容器名；其余两个留空。",
  [LOG_SOURCE_TARGET_INVALID]:
    "目标参数不合法：单元名只允许字母数字与 @ . _ -；路径必须是绝对路径且不含换行；容器名首字符不能是 -。",
  [LOG_SOURCE_NAME_DUPLICATE]:
    "这台服务器上已经有同名的源了 —— 到列表里找到它改，而不是新建第二条。",
  [LOG_SOURCE_INTERVAL_INVALID]:
    "采集间隔必须在 30 到 3600 秒之间：更密会造成 SSH 风暴，更疏基本没有意义。",
  [LOG_RULE_CONDITION_MISMATCH]:
    "条件与模式不匹配：「日志条数」不需要匹配模式；「关键字 / 正则」必须填写。",
  [LOG_RULE_PATTERN_INVALID]:
    "正则写错了（编译失败）：存进去会让每一次评估都失败 —— 请先在本地验证正则。",
  [LOG_RULE_PARAM_INVALID]: "规则参数越界：回看窗口 60–3600 秒、阈值 1–100000、冷却 0–1440 分钟。",
  [LOG_RULE_CHANNEL_INVALID]: "通知渠道不能为空、不能重复、单个不超过 16 字符。",
  [LOG_QUERY_INVALID]: "查询参数不对：时间区间跨度超出上限时请缩小范围；起始时间不能晚于结束时间。",
  [LOG_VERSION_CONFLICT]: "这条记录已被他人修改，你的操作尚未生效。请刷新后重试。",
};

/**
 * 把错误转成可展示的文案。
 *
 * ⚠️ 优先用本模块维护的文案（{@link LOG_ERROR_MESSAGES}），
 * 没有映射时**回落到后端 `message`** —— 后端是事实来源，前端只补「怎么办」。
 *
 * @param error 错误
 * @returns 展示文案
 */
export function describeLogError(error: unknown): string {
  const code = errorCodeOf(error);
  if (code !== null) {
    const mapped = LOG_ERROR_MESSAGES[code];
    if (mapped !== undefined) {
      return mapped;
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "请求未能完成，请稍后重试。";
}

/** 检索页用到的降级标识（与后端 `LogSearchController` 的 `impact` 一致）。 */
export const LOG_STORAGE_UNAVAILABLE_IMPACT = "LOG_STORAGE_UNAVAILABLE";

/**
 * 把「检索页用到的那条降级」转成展示文案。
 *
 * ⚠️ 只认**本页用到**的 impact（不是「有降级就提示」）—— 与 M12 的
 * `describeCadvisorDegradation` 同一手法；不认识的 impact **静默跳过**。
 *
 * @param degradations 信封上的降级记录
 * @returns 文案；没有相关降级时 `null`
 */
export function describeStorageDegradation(
  degradations: readonly Degradation[] | undefined | null,
): string | null {
  const found = degradations?.find(
    (degradation) => degradation.impact === LOG_STORAGE_UNAVAILABLE_IMPACT,
  );
  if (!found) {
    return null;
  }
  return (
    found.hint ?? "日志存储当前不可用（Loki 不可达）—— 这里的「空结果」不代表没有日志，请稍后重试。"
  );
}
