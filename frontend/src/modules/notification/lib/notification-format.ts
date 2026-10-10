/**
 * Nexora_Notification 的展示格式化（**纯函数，可脱离组件测试**）。
 *
 * ## ⚠️ `formatDateTime` 在每个模块各有一份（既有约定，不是疏忽）
 *
 * M06 / M07 / M11 都各自实现了一份 `formatDateTime`。
 * 它确实是一处重复，但**本模块不顺手把它提到共享层** ——
 * 那会变成一次跨模块重构（`AGENTS.md`：不做无关重构、不污染 diff）。
 * ⚠️ 如实登记：这一处**存在多份实现**，将来若要统一，应作为独立任务。
 */
import type { NotificationChannel, NotificationStatus } from "../types";

/** 乐观锁冲突（409）。 */
export const NOTIFICATION_VERSION_CONFLICT = "NOTIFICATION_VERSION_CONFLICT";

/** 模板码已存在（409）。 */
export const NOTIFICATION_TEMPLATE_CODE_DUPLICATE = "NOTIFICATION_TEMPLATE_CODE_DUPLICATE";

/** 模板已停用，不能用于发送（409）。 */
export const NOTIFICATION_TEMPLATE_DISABLED = "NOTIFICATION_TEMPLATE_DISABLED";

/** 模板不存在（404）。 */
export const NOTIFICATION_TEMPLATE_NOT_FOUND = "NOTIFICATION_TEMPLATE_NOT_FOUND";

/** Provider 不存在（404）。 */
export const NOTIFICATION_PROVIDER_NOT_FOUND = "NOTIFICATION_PROVIDER_NOT_FOUND";

/** 该渠道没有可用的 Provider（409）。 */
export const NOTIFICATION_PROVIDER_NOT_CONFIGURED = "NOTIFICATION_PROVIDER_NOT_CONFIGURED";

/** 请求体里出现了凭据字段（400）。 */
export const NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED =
  "NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED";

/** Webhook 地址非法（400）。 */
export const NOTIFICATION_WEBHOOK_URL_INVALID = "NOTIFICATION_WEBHOOK_URL_INVALID";

/** 模板码 / 分类格式非法（400）。 */
export const NOTIFICATION_TEMPLATE_CODE_INVALID = "NOTIFICATION_TEMPLATE_CODE_INVALID";

/** 偏好分类格式非法（400）。 */
export const NOTIFICATION_CATEGORY_INVALID = "NOTIFICATION_CATEGORY_INVALID";

/** 平台级的二次确认（428）—— ⚠️ **不是**本模块的码，复用 Core 的。 */
export const CONFIRMATION_REQUIRED = "CONFIRMATION_REQUIRED";

/** 通知状态的中文名。 */
const STATUS_LABELS: Record<NotificationStatus, string> = {
  PENDING: "待投递",
  DELIVERING: "投递中",
  DELIVERED: "已送达",
  PARTIAL: "部分送达",
  FAILED: "投递失败",
};

/** 渠道的中文名。 */
const CHANNEL_LABELS: Record<NotificationChannel, string> = {
  EMAIL: "邮件",
  SMS: "短信",
  IN_APP: "站内信",
  WEBHOOK: "Webhook",
};

/**
 * 通知状态的中文名。
 *
 * @param status 状态
 * @returns 中文名
 */
export function statusLabel(status: NotificationStatus): string {
  return STATUS_LABELS[status];
}

/**
 * 渠道的中文名。
 *
 * @param channel 渠道
 * @returns 中文名
 */
export function channelLabel(channel: NotificationChannel): string {
  return CHANNEL_LABELS[channel];
}

/**
 * 未读数的展示文本（顶栏红点）。
 *
 * ## ⚠️ 超过 99 显示 `99+`
 *
 * 直接显示 `1024` 会把顶栏撑开（而顶栏高度是固定的）——
 * 表现为「红点把租户切换器挤出去了」。
 *
 * @param count 未读数
 * @returns 展示文本；`0` 时返回空串（**调用方据此不渲染红点**）
 */
export function formatUnreadCount(count: number): string {
  if (!Number.isFinite(count) || count <= 0) {
    return "";
  }
  return count > 99 ? "99+" : String(count);
}

/**
 * 「被偏好拦掉」的说明文本。
 *
 * ## ⚠️⚠️ 它是 `suppressedCount` 存在的<u>唯一</u>理由
 *
 * 没有它时，一条 `DELIVERED` 而实际一个渠道都没发的通知，
 * 在用户眼里与「正常送达」**完全一样**（`06` §3.2）。
 *
 * @param suppressedCount 被拦掉的渠道数
 * @returns 说明文本；为 0 时返回空串
 */
export function describeSuppressed(suppressedCount: number): string {
  if (!Number.isFinite(suppressedCount) || suppressedCount <= 0) {
    return "";
  }
  return `按你的偏好，${suppressedCount} 个渠道未发送`;
}

/**
 * 时间格式化。
 *
 * @param iso ISO 时间串，可为 `null` / 非法值
 * @returns 本地时间文本；`null` 或非法时返回 `—`
 */
export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "—";
  }
  return date.toLocaleString("zh-CN", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  });
}

/**
 * 轮询间隔（毫秒）。
 *
 * ## ⚠️ 它**可配置**
 *
 * 收件箱是**全局轮询**的（每个页面都在跑），因此间隔写死会让
 * 「想省流量」与「想更及时」两类用户都只能接受一个值。
 * 默认 30 秒（`09-test-plan` 用例 186 断言「间隔可配置」）。
 *
 * ⚠️ 取值来自 `VITE_NOTIFICATION_POLL_MS`；非法值回落到默认值
 * （**不抛错** —— 一个环境变量写错不该让整个应用白屏）。
 *
 * @returns 轮询间隔（毫秒）
 */
export function pollIntervalMs(): number {
  const raw = import.meta.env.VITE_NOTIFICATION_POLL_MS;
  const parsed = Number(raw);
  if (!Number.isFinite(parsed) || parsed < 5_000) {
    return 30_000;
  }
  return parsed;
}

/**
 * 展示层文案（**只覆盖「后端 message 不够可操作」的那些**）。
 *
 * ## ⚠️⚠️ 它不是后端文案的副本 —— 它在后端事实之外补「**然后我该做什么**」
 *
 * 与 M06/M07/M08 同一纪律（`ROADMAP` §5.2 自检第 4 条）：
 * 后端 `NotificationErrorCode` 的 `message` 已经是一句可读中文，而**它回答不了「我该改哪里」**。
 * 例如「模板码已存在」—— 用户需要知道「**模板码是工作流引用的键，不能重复**」。
 *
 * ⚠️ **没有映射的码回落到后端 `message`**（这是**设计内行为**，不是缺口）——
 * 见 {@link describeNotificationError}。
 *
 * ⚠️ **每一条与后端默认文案不同的差异都登记在
 * `frontend/src/guard/error-message-parity.test.ts` 的 `KNOWN_DIFFERENCES`** ——
 * 两侧的快照都被钉住：任一侧改动（后端改文案 / 前端改副本）都会让守卫失败。
 * **这正是 O-33 要防的「后端改了、界面没改」。**
 */
export const NOTIFICATION_ERROR_MESSAGES: Record<string, string> = {
  [NOTIFICATION_TEMPLATE_CODE_DUPLICATE]:
    "模板码已存在。换一个码，或直接编辑已有模板 —— 模板码是工作流引用的键，不能重复。",
  [NOTIFICATION_VERSION_CONFLICT]: "这条记录已被他人修改，你的操作尚未生效。请刷新后重试。",
  [NOTIFICATION_WEBHOOK_URL_INVALID]:
    "Webhook 地址非法 —— 必须是 https://，且不能带用户名密码（凭据请填「凭据引用」）。",
  [NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED]:
    "本接口只接受「凭据引用」（键名），不接受密码 / 密钥本身 —— 请把凭据存进密钥管理，这里只填它的名字。",
  [NOTIFICATION_CATEGORY_INVALID]:
    "分类格式非法 —— 它必须是模板码的第一段（小写字母开头，只含小写字母、数字与连字符）。",
  [NOTIFICATION_PROVIDER_NOT_CONFIGURED]:
    "这个渠道还没有可用的 Provider。请先在「Provider」页配一个（启用 + 填凭据引用）。",
};

/**
 * 把错误转成可展示的文案。
 *
 * ⚠️ 优先用本模块维护的文案（{@link NOTIFICATION_ERROR_MESSAGES}），
 * 没有映射时**回落到后端 `message`** —— 后端是事实来源，前端只补「怎么办」。
 *
 * @param error 错误
 * @returns 展示文案
 */
export function describeNotificationError(error: unknown): string {
  const code = errorCodeOf(error);
  if (code !== null) {
    const mapped = NOTIFICATION_ERROR_MESSAGES[code];
    if (mapped !== undefined) {
      return mapped;
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "请求未能完成，请稍后重试。";
}

/**
 * 从错误对象里取业务码（`ApiError` 的形状）。
 *
 * @param error 错误
 * @returns 业务码；取不到时返回 `null`
 */
export function errorCodeOf(error: unknown): string | null {
  if (typeof error !== "object" || error === null) {
    return null;
  }
  const candidate = (error as { code?: unknown }).code;
  return typeof candidate === "string" ? candidate : null;
}
