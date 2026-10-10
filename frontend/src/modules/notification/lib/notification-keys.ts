/**
 * Nexora_Notification 的 queryKey 工厂。
 *
 * **所有 key 都以 `["notification", ...]` 开头**，因此「失效整个模块的缓存」
 * 只需要 `notificationKeys.all`。
 *
 * ## ⚠️⚠️ 收件箱的 key 必须与「管理页」的 key 分开
 *
 * 收件箱是**每个页面都在轮询**的（顶栏铃铛），而管理页只在打开时拉一次。
 * 若它们共用一个 key，那么「打开管理页」会让铃铛**跟着重新请求一次** ——
 * 而铃铛是**全局**的，症状是「切到通知管理页时顶栏闪一下」。
 *
 * ## ⚠️ 列表 key 必须带完整筛选条件
 *
 * 模板列表带 `enabledOnly`、Provider 列表带 `channel` ——
 * 若 key 只带页码，切换筛选时会**命中上一次的缓存**，
 * 表现为「切了筛选但列表没变」。
 */
import type { NotificationChannel } from "../types";

export const notificationKeys = {
  /** 本模块所有缓存的根。写操作一律失效它。 */
  all: ["notification"] as const,

  // ── 收件箱（**顶栏铃铛专用**）──────────────────────────────────
  inbox: (unreadOnly: boolean, page: number, pageSize: number) =>
    [...notificationKeys.all, "inbox", { unreadOnly, page, pageSize }] as const,
  unreadCount: () => [...notificationKeys.all, "unread-count"] as const,

  // ── 管理页 ────────────────────────────────────────────────────
  templates: (enabledOnly: boolean, page: number, pageSize: number) =>
    [...notificationKeys.all, "templates", { enabledOnly, page, pageSize }] as const,

  workflows: (page: number, pageSize: number) =>
    [...notificationKeys.all, "workflows", { page, pageSize }] as const,

  providers: (channel: NotificationChannel | null, page: number, pageSize: number) =>
    [...notificationKeys.all, "providers", { channel, page, pageSize }] as const,

  // ── 自己的偏好（**与收件箱同属「我的」**，但独立成 key）────────
  myPreferences: () => [...notificationKeys.all, "my-preferences"] as const,
} as const;
