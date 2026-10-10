/**
 * Nexora_Notification 接口调用。
 *
 * 与后端 5 个 Controller（`NotificationInboxController` / `NotificationTemplateController` /
 * `NotificationWorkflowController` / `NotificationProviderController` /
 * `NotificationPreferenceController`）及 `04-api-contract.md` §2 的 **16 个端点**对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，不含业务判断。
 *
 * ## ⚠️⚠️ 所有路径都<u>不带</u> `/api/v1`
 *
 * 前缀由 `api-client` 的 `BASE` 统一加（`MEMORY.md` 5.3）。
 * 模块里再写一次会得到 `/api/v1/api/v1/...` ——
 * 而它**不在编译期报错**，只表现为「本模块所有接口 404」。
 * `api.test.ts` 断言这一点（用例 204）。
 *
 * ## ⚠️ 租户一律取自服务端上下文
 *
 * 所有调用都**不传 `tenantId`**。做成可传入的参数会让任何登录用户读到别的租户的通知。
 *
 * ## ⚠️ 收件箱的读**不带任何用户参数**
 *
 * 「只能看自己的」由服务端按会话里的用户 id 过滤（`04` §1.1）。
 * 前端若能传 `userId`，那它就**成了一个越权入口**（而接口看起来是正常的）。
 */
import { api, type PageResult } from "@/lib/api-client";

import type {
  CreateTemplateBody,
  MyPreferencesView,
  NotificationChannel,
  NotificationProviderView,
  NotificationTemplateView,
  NotificationView,
  NotificationWorkflowView,
  ReplacePreferencesBody,
  SaveProviderBody,
  UnreadCountView,
  UpdateTemplateBody,
  UpsertWorkflowBody,
} from "./types";

export const notificationApi = {
  // ── 收件箱（**自己的**，无权限点）────────────────────────────────

  /**
   * 我的通知列表。
   *
   * @param unreadOnly 只看未读
   * @param page       页码（从 1 开始）
   * @param pageSize   每页条数
   * @returns 分页结果
   */
  listInbox: (unreadOnly: boolean, page: number, pageSize: number) =>
    api.get<PageResult<NotificationView>>("/notifications", {
      query: { unreadOnly, page, pageSize },
    }),

  /**
   * 我的未读数（顶栏红点）。
   *
   * @returns 未读数
   */
  getUnreadCount: () => api.get<UnreadCountView>("/notifications/unread-count"),

  /**
   * 通知详情（只能看自己的）。
   *
   * @param id 通知标识
   * @returns 通知
   */
  getNotification: (id: number) => api.get<NotificationView>(`/notifications/${id}`),

  /**
   * 标记一条已读（幂等）。
   *
   * @param id 通知标识
   */
  markRead: (id: number) => api.post<void>(`/notifications/${id}/read`),

  /** 全部标记已读（**只影响自己**）。 */
  markAllRead: () => api.post<void>("/notifications/read-all"),

  // ── 模板 ───────────────────────────────────────────────────────

  /**
   * 模板列表。
   *
   * @param enabledOnly 只看启用的
   * @param page        页码
   * @param pageSize    每页条数
   * @returns 分页结果
   */
  listTemplates: (enabledOnly: boolean, page: number, pageSize: number) =>
    api.get<PageResult<NotificationTemplateView>>("/notification-templates", {
      query: { enabledOnly, page, pageSize },
    }),

  /**
   * 新建模板。
   *
   * @param body 请求体
   * @returns 模板
   */
  createTemplate: (body: CreateTemplateBody) =>
    api.post<NotificationTemplateView>("/notification-templates", { body }),

  /**
   * 更新模板（⚠️ **不能改模板码**）。
   *
   * @param id   模板标识
   * @param body 请求体（含 `version` 乐观锁）
   * @returns 模板
   */
  updateTemplate: (id: number, body: UpdateTemplateBody) =>
    api.patch<NotificationTemplateView>(`/notification-templates/${id}`, { body }),

  // ── 工作流 ─────────────────────────────────────────────────────

  /**
   * 工作流列表。
   *
   * @param page     页码
   * @param pageSize 每页条数
   * @returns 分页结果
   */
  listWorkflows: (page: number, pageSize: number) =>
    api.get<PageResult<NotificationWorkflowView>>("/notification-workflows", {
      query: { page, pageSize },
    }),

  /**
   * 新建 / 更新工作流（`PUT`，按事件码 upsert）。
   *
   * ⚠️ 事件码在**路径**里（它是工作流的身份）—— 用 id 会让「同一个事件建两条」
   * 在 API 上看起来合法。
   *
   * @param eventCode 事件码
   * @param body      请求体
   * @returns 工作流
   */
  upsertWorkflow: (eventCode: string, body: UpsertWorkflowBody) =>
    api.put<NotificationWorkflowView>(`/notification-workflows/${encodeURIComponent(eventCode)}`, {
      body,
    }),

  // ── Provider（⚠️ 高危）─────────────────────────────────────────

  /**
   * Provider 列表。
   *
   * @param channel  渠道筛选，可为 `null`
   * @param page     页码
   * @param pageSize 每页条数
   * @returns 分页结果
   */
  listProviders: (channel: NotificationChannel | null, page: number, pageSize: number) =>
    api.get<PageResult<NotificationProviderView>>("/notification-providers", {
      query: { channel, page, pageSize },
    }),

  /**
   * 新建 Provider（⚠️ **高危，必须 `confirmed`**）。
   *
   * @param body 请求体
   * @returns Provider
   */
  createProvider: (body: SaveProviderBody) =>
    api.post<NotificationProviderView>("/notification-providers", { body }),

  /**
   * 更新 Provider（⚠️ **高危，必须 `confirmed`**）。
   *
   * @param id   Provider 标识
   * @param body 请求体（含 `version`）
   * @returns Provider
   */
  updateProvider: (id: number, body: SaveProviderBody) =>
    api.patch<NotificationProviderView>(`/notification-providers/${id}`, { body }),

  // ── 偏好（**自己的**）──────────────────────────────────────────

  /**
   * 我的偏好。
   *
   * @returns 偏好（含 `defaultEnabled`）
   */
  getMyPreferences: () => api.get<MyPreferencesView>("/notification-preferences"),

  /**
   * 整体替换我的偏好。
   *
   * ⚠️ 语义是「这份清单**就是**全部」—— 不在清单里的组合 = **默认开启**。
   * 因此「取消勾选」必须**显式**发出 `enabled: false`。
   *
   * @param body 请求体
   */
  replaceMyPreferences: (body: ReplacePreferencesBody) =>
    api.put<void>("/notification-preferences", { body }),
} as const;
