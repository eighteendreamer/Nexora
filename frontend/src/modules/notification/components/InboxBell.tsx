/**
 * 顶栏收件箱铃铛（`07-ui-pages.md` §三）。
 *
 * ## ⚠️⚠️ 收件箱<u>不是页面</u>，是顶栏组件
 *
 * §34 的页面清单里**没有**「收件箱」—— 它做成铃铛 + 下拉，
 * 挂在**全局布局**上（否则用户在别的页面收不到消息）。
 * ⚠️ 但它**属于本模块的前端目录**，由 `AppLayout` **import** 它 ——
 * 不把通知的代码写进 `AppLayout`（否则模块边界在 frontend 侧就断了）。
 *
 * ## ⚠️ 它**不需要**任何权限点
 *
 * 「看自己的通知」是登录用户的**固有能力**（`05` §一）——
 * 因此铃铛**始终可见**。⚠️ 不要给它加 `notification:view` 判断：
 * 那会让**普通成员看不到自己的收件箱**，而界面上看起来「就是没有消息」。
 *
 * ## ⚠️⚠️ 只轮询<u>未读数</u>，不轮询列表（用例 187⑥）
 *
 * 列表要拉正文（可能很大），而未读数只是一个数字。
 * 若连列表一起轮询，`pageSize=10` 的正文会**每 30 秒重新传输一次** ——
 * 而它在界面上根本不可见（下拉是关着的）。
 *
 * ## ⚠️ 乐观更新 + 失败回滚（用例 187③/④）
 *
 * 「点一下已读」要**立刻**看到红点少一个，否则用户会再点一次。
 * 而失败时必须**回滚** —— 否则红点数与真实状态不一致，
 * 而那种不一致**不会自己恢复**（除非刷新整页）。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Bell } from "lucide-react";
import { useState } from "react";

import { usePermission } from "@/app/permissions/permission-context";
import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";

import { notificationApi } from "../api";
import { notificationKeys } from "../lib/notification-keys";
import {
  describeSuppressed,
  formatDateTime,
  formatUnreadCount,
  pollIntervalMs,
  statusLabel,
} from "../lib/notification-format";
import { NOTIFICATION_PERMISSIONS } from "../permissions";
import type { NotificationView, UnreadCountView } from "../types";
import { PreferencesDialog } from "./PreferencesDialog";

/** 下拉里显示的条数。 */
const DROPDOWN_PAGE_SIZE = 10;

/**
 * 顶栏收件箱铃铛。
 *
 * @returns 铃铛 + 下拉
 */
export function InboxBell() {
  const [open, setOpen] = useState(false);
  const [preferencesOpen, setPreferencesOpen] = useState(false);
  const queryClient = useQueryClient();
  const { can } = usePermission();

  // ⚠️ 只轮询未读数（用例 187⑥）
  const unreadQuery = useQuery({
    queryKey: notificationKeys.unreadCount(),
    queryFn: notificationApi.getUnreadCount,
    refetchInterval: pollIntervalMs(),
  });

  // ⚠️ 列表只在**下拉打开时**才拉（用例 181③）
  const listQuery = useQuery({
    queryKey: notificationKeys.inbox(false, 1, DROPDOWN_PAGE_SIZE),
    queryFn: () => notificationApi.listInbox(false, 1, DROPDOWN_PAGE_SIZE),
    enabled: open,
  });

  const unread = unreadQuery.data?.unread ?? 0;
  const badge = formatUnreadCount(unread);

  /**
   * 标记一条已读。
   *
   * ⚠️ 参数带 `wasUnread` —— 对**已读**的那条不该再减未读数（用例 187②）：
   * 后端是幂等的（重复标记不报错），但前端的乐观更新**不是**，
   * 重复点会让红点数越减越少。
   */
  const markOneRead = useMutation({
    mutationFn: ({ id }: { id: number; wasUnread: boolean }) => notificationApi.markRead(id),
    onMutate: async ({ wasUnread }) => {
      if (!wasUnread) {
        return { previous: undefined };
      }
      await queryClient.cancelQueries({ queryKey: notificationKeys.unreadCount() });
      const previous = queryClient.getQueryData<UnreadCountView>(notificationKeys.unreadCount());
      // ⚠️ 减 1 但**不超过 0**（用例 187③）—— 否则红点会显示成负数
      queryClient.setQueryData<UnreadCountView>(notificationKeys.unreadCount(), (old) => ({
        unread: Math.max(0, (old?.unread ?? 0) - 1),
      }));
      return { previous };
    },
    onError: (_error, _variables, context) => {
      // ⚠️ 失败回滚（用例 187④）—— 否则红点数与真实状态不一致，且**不会自己恢复**
      if (context?.previous !== undefined) {
        queryClient.setQueryData(notificationKeys.unreadCount(), context.previous);
      }
    },
    onSettled: () => {
      void queryClient.invalidateQueries({
        queryKey: notificationKeys.inbox(false, 1, DROPDOWN_PAGE_SIZE),
      });
      void queryClient.invalidateQueries({ queryKey: notificationKeys.unreadCount() });
    },
  });

  const markEverythingRead = useMutation({
    mutationFn: () => notificationApi.markAllRead(),
    onSuccess: () => {
      // ⚠️ 直接置 0（而不是再拉一次）—— 界面要立刻响应；随后的失效会校准
      queryClient.setQueryData<UnreadCountView>(notificationKeys.unreadCount(), { unread: 0 });
    },
    onSettled: () => {
      void queryClient.invalidateQueries({
        queryKey: notificationKeys.inbox(false, 1, DROPDOWN_PAGE_SIZE),
      });
      void queryClient.invalidateQueries({ queryKey: notificationKeys.unreadCount() });
    },
  });

  const items = listQuery.data?.records ?? [];

  return (
    <>
      <DropdownMenu open={open} onOpenChange={setOpen}>
        <DropdownMenuTrigger asChild>
          <Button variant="ghost" size="icon" aria-label="我的通知" className="relative">
            <Bell className="size-4" />
            {/* ⚠️ 未读数为 0 时**不渲染**红点（用例 181①） */}
            {badge ? (
              <span
                data-testid="notification-badge"
                className="absolute -top-0.5 -right-0.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-destructive px-1 text-[10px] leading-none font-medium text-white"
              >
                {badge}
              </span>
            ) : null}
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end" className="w-80">
          <DropdownMenuLabel className="flex items-center justify-between">
            <span>我的通知</span>
            <Button
              variant="ghost"
              size="sm"
              className="h-6 px-2 text-xs"
              disabled={unread === 0 || markEverythingRead.isPending}
              onClick={() => markEverythingRead.mutate()}
            >
              全部已读
            </Button>
          </DropdownMenuLabel>
          <DropdownMenuSeparator />

          {listQuery.isLoading ? (
            <div className="px-3 py-4 text-center text-xs text-muted-foreground">加载中…</div>
          ) : items.length === 0 ? (
            <div className="px-3 py-4 text-center text-xs text-muted-foreground">暂无通知</div>
          ) : (
            items.map((item) => (
              <NotificationRow
                key={item.id}
                item={item}
                onRead={() => markOneRead.mutate({ id: item.id, wasUnread: item.readAt === null })}
              />
            ))
          )}

          {can(NOTIFICATION_PERMISSIONS.PREFERENCE) ? (
            <>
              <DropdownMenuSeparator />
              <DropdownMenuItem onSelect={() => setPreferencesOpen(true)}>
                通知设置
              </DropdownMenuItem>
            </>
          ) : null}
        </DropdownMenuContent>
      </DropdownMenu>

      <PreferencesDialog open={preferencesOpen} onOpenChange={setPreferencesOpen} />
    </>
  );
}

/**
 * 下拉里的一条通知。
 *
 * @param props.item   通知
 * @param props.onRead 点击时标记已读
 * @returns 行
 */
function NotificationRow({ item, onRead }: { item: NotificationView; onRead: () => void }) {
  const suppressed = describeSuppressed(item.suppressedCount);
  return (
    <DropdownMenuItem
      className="flex flex-col items-start gap-1 py-2"
      onSelect={() => {
        if (item.readAt === null) {
          onRead();
        }
      }}
    >
      <div className="flex w-full items-center justify-between gap-2">
        <span className="truncate text-sm font-medium">{item.title}</span>
        {item.readAt === null ? (
          <span className="size-2 shrink-0 rounded-full bg-destructive" aria-label="未读" />
        ) : null}
      </div>
      <span className="line-clamp-2 text-xs text-muted-foreground">{item.body}</span>
      <div className="flex w-full items-center justify-between gap-2 text-[10px] text-muted-foreground">
        <span>{statusLabel(item.status)}</span>
        <span>{formatDateTime(item.createdAt)}</span>
      </div>
      {/* ⚠️ 被偏好拦掉时必须说清 —— 否则「已送达但一条都没发」看起来与正常一样 */}
      {suppressed ? <span className="text-[10px] text-amber-600">{suppressed}</span> : null}
    </DropdownMenuItem>
  );
}
