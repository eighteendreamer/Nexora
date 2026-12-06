/**
 * Nexora_Notification 的前端类型。
 *
 * 与 `docs/modules/Nexora_Notification/04-api-contract.md` §3 的响应形状**逐字段对应**。
 *
 * ## ⚠️ 字段名与后端 DTO 一致，不做「前端友好化」重命名
 *
 * 重命名（如 `templateCode` → `template`）会让「契约 vs 实现」的对照需要一次人工翻译，
 * 而那个翻译**不在任何测试的覆盖范围里**。
 *
 * ## ⚠️⚠️ `NotificationProviderView` 里<u>没有</u>凭据
 *
 * 后端只回显 `hasSecret`（**它是否存在**），不回显凭据本身、也不回显掩码
 * （`04` §3.3）。因此本文件里**不存在** `secret` 字段 ——
 * 一旦有人加上它，就是「前端开始期望一个后端不会给的字段」，
 * 而症状是**表单永远显示为空**（不报错）。
 *
 * <p>⚠️ 2026-10-31（O-49）：凭据从「密钥管理里的键名」改成了
 * **加密存库的口令**（`encrypted_secret`）。`hasCredentialRef` 是旧字段，
 * 仅为兼容保留，界面**不再读它**。
 */

/** 通知渠道（与后端枚举逐字一致）。 */
export type NotificationChannel = "EMAIL" | "SMS" | "IN_APP" | "WEBHOOK";

/** 通知汇总状态。 */
export type NotificationStatus = "PENDING" | "DELIVERING" | "DELIVERED" | "PARTIAL" | "FAILED";

/** 收件箱里的一条通知。 */
export interface NotificationView {
  id: number;
  /** ⚠️ 渲染后的**快照** —— 模板后来改了也不影响它。 */
  title: string;
  body: string;
  templateCode: string;
  status: NotificationStatus;
  /**
   * ⚠️ 被偏好拦掉的渠道数。
   *
   * 它是「你关掉了邮件，所以只发了站内信」这句话的**唯一数据来源** ——
   * 没有它时，`DELIVERED` 而实际一个渠道都没发会被当成故障。
   */
  suppressedCount: number;
  readAt: string | null;
  createdAt: string;
}

/** 未读数（顶栏红点）。 */
export interface UnreadCountView {
  unread: number;
}

/** 模板。 */
export interface NotificationTemplateView {
  id: number;
  code: string;
  title: string;
  body: string;
  /**
   * ⚠️ **服务端算出来的**「本模板声明的变量名」（`04` §3.4）。
   *
   * 前端**不要**自己去 `body` 里正则匹配 —— 那会让占位符规则出现**第二份实现**，
   * 而症状是「界面提示的变量与实际能用的不一致」，**不报错**。
   */
  variables: string[];
  enabled: boolean;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** 工作流。 */
export interface NotificationWorkflowView {
  id: number;
  /** 身份（`PUT` 的路径参数就是它）。 */
  eventCode: string;
  templateCode: string;
  channels: NotificationChannel[];
  /** 收件人账号 ID 列表（`sendByEvent` 投递对象）。 */
  recipientUserIds?: number[];
  enabled: boolean;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** Provider。 */
export interface NotificationProviderView {
  id: number;
  /** ⚠️ 不含 `IN_APP` —— 站内信不经过外部服务。 */
  channel: Exclude<NotificationChannel, "IN_APP">;
  code: string;
  /** 非敏感配置（EMAIL 是 `host`/`port`/`from`；WEBHOOK 是 `url`）。 */
  config: Record<string, string>;
  /** ⚠️ **只回显「有没有」**，不回显它的值（连掩码都不给）。 */
  hasSecret: boolean;
  /** ⚠️ 已废弃（O-49）：旧的「密钥引用键名」标志位，界面不再读它。 */
  hasCredentialRef: boolean;
  enabled: boolean;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** 一条偏好。 */
export interface PreferenceItem {
  channel: NotificationChannel;
  category: string;
  enabled: boolean;
}

/** 自己的偏好。 */
export interface MyPreferencesView {
  items: PreferenceItem[];
  /**
   * ⚠️ **必须回显**：不在 `items` 里的组合默认是**开启**。
   * 界面若不说清这一点，用户会以为「没勾 = 关闭」。
   */
  defaultEnabled: boolean;
}

// ── 请求体 ────────────────────────────────────────────────────────

/** 新建模板。 */
export interface CreateTemplateBody {
  code: string;
  title: string;
  body: string;
}

/** 更新模板（⚠️ **不含模板码** —— 它是被引用的一端）。 */
export interface UpdateTemplateBody {
  title: string;
  body: string;
  /**
   * ⚠️ 是否启用；**省略 = 不改**（PATCH 语义）。
   *
   * 它是 `04` §六 第 4 条「用停用代替删除」的入口 —— 本模块**不提供** `DELETE`
   * （删除会让历史通知的 `templateCode` 悬空）。
   */
  enabled?: boolean;
  version: number;
}

/** 新建 / 更新工作流（`PUT`，按事件码 upsert）。 */
export interface UpsertWorkflowBody {
  templateCode: string;
  channels: NotificationChannel[];
  /** 收件人账号 ID 列表（省略 = 沿用原配置；传空数组 = 清空）。 */
  recipientUserIds?: number[];
  /** ⚠️ 是否启用；**省略 = 不改**（新建时忽略 —— 新工作流恒为启用）。 */
  enabled?: boolean;
  /** ⚠️ 新建时**不要传**（传了说明以为在改一条已存在的记录）。 */
  version?: number;
}

/** 新建 / 更新 Provider（⚠️ 高危，必须 `confirmed`）。 */
export interface SaveProviderBody {
  channel: string;
  code?: string;
  config?: Record<string, string>;
  /**
   * 凭据口令（**明文只在这一次请求里出现**，后端加密后存库）。
   *
   * ⚠️ 三种语义，界面上必须分开表达：
   * - **省略** = 不改（编辑时最常见 —— 响应不回显，前端拿不到原值）；
   * - **空串** = 清空凭据（`hasSecret` 变 false，该 Provider 立刻不再「可用」）；
   * - **非空** = 覆盖为新口令。
   *
   * ⚠️⚠️ 若「省略 = 清空」，那么「改一次端口」就会**静默清掉凭据**，
   * 投递开始失败，而**没有人动过凭据**。
   */
  secret?: string;
  /** ⚠️ 已废弃（O-49）：旧字段，后端仍接受但只写库留痕，前端不再发送。 */
  credentialRef?: string | null;
  /** ⚠️ 是否启用；**省略 = 不改**（新建时忽略）。 */
  enabled?: boolean;
  confirmed: boolean;
  version?: number;
}

/** 整体替换偏好。 */
export interface ReplacePreferencesBody {
  items: PreferenceItem[];
}
