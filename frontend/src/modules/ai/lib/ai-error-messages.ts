import { errorCodeOf } from "@/lib/api-client";

/**
 * M22 的展示层错误文案（**只补「然后我该做什么」**）。
 *
 * ⚠️ 没有映射的码回落后端 `message`（设计内行为）。
 * ⚠️ 这 16 条与后端 `AiErrorCode` 逐条对应，由
 * `src/guard/error-message-parity.test.ts` 的 `AI_` 前缀守着（`O-33` 纪律）。
 *
 * ## ⚠️ 两类最容易写错的文案
 * 1. **429**（日上限）：绝不能写「重试」——重试**一定**还是 429；
 * 2. **504**（超时）：要写「减少上下文」而不是「重试」——重试大概率还是慢。
 */
export const AI_ERROR_MESSAGES: Record<string, string> = {
  AI_PROVIDER_NOT_FOUND: "模型配置不存在。刷新列表；它可能已被删除。",
  AI_PROVIDER_DUPLICATE: "已存在同编码的模型配置。换个 code，或编辑已有的那个。",
  AI_PROVIDER_DISABLED: "这个模型配置已停用，不能发起调用。启用它，或换一个。",
  AI_PROVIDER_UNAVAILABLE: "平台还没有可用的模型（平台侧问题，不是你填错了）—— 请联系平台管理员。",
  AI_INVOCATION_NOT_FOUND: "调用记录不存在。刷新列表。",
  AI_ANALYSIS_NOT_FOUND: "分析结果不存在。刷新列表；它可能已被删除。",
  AI_SQL_PROPOSAL_NOT_FOUND: "SQL 提案不存在。刷新列表。",
  AI_CALL_LIMIT_EXCEEDED:
    "今日 AI 调用次数已达上限。⚠️ 重试不会成功 —— 请明天再来，或请管理员调整上限。",
  AI_CONTEXT_TOO_LARGE: "上下文太长了。删减后再分析（提示：输入框下方有字符数上限）。",
  AI_UPSTREAM_ERROR: "模型服务暂时不可用（平台侧问题）。稍后重试；反复失败请联系管理员。",
  AI_TIMEOUT: "模型响应超时。⚠️ 直接重试大概率还会超时 —— 请先减少上下文，或换更快的模型。",
  AI_OUTPUT_INVALID:
    "模型返回的内容无法解析（不是你的输入问题）。可以重试一次；持续出现请联系管理员。",
  AI_SQL_NOT_READ_ONLY: "只允许执行只读 SQL（SELECT / WITH / EXPLAIN）。这条提案不能执行。",
  AI_SQL_EXECUTION_FAILED: "SQL 执行失败（语法 / 权限 / 超时）。看返回信息里的原因，或换一条连接。",
  AI_ILLEGAL_TRANSITION: "当前状态不允许这一步。刷新页面看最新状态（终态不能重来）。",
  AI_VERSION_CONFLICT: "数据已被他人修改。刷新页面拿到最新版本号后重试。",
};

/**
 * 把任意错误翻成可操作的中文。
 *
 * @param error 错误
 * @returns 文案
 */
export function describeAiError(error: unknown): string {
  const code = errorCodeOf(error);
  if (code !== null) {
    const mapped = AI_ERROR_MESSAGES[code];
    if (mapped !== undefined) {
      return mapped;
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "请求未能完成，请稍后重试。";
}
