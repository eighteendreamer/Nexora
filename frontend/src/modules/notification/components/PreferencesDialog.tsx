/**
 * 通知偏好对话框（`07-ui-pages.md` §四）。
 *
 * ## ⚠️⚠️ 它是<u>对话框</u>而不是第 2 个页面
 *
 * §34 的页面清单里**没有**「通知偏好」。而「文档说 N 个页面」与「功能需要第 N+1 个落点」
 * 冲突时，**优先保住文档的约束机制**（`MEMORY.md` 5.4）——
 * 直接加页面会让「§34 是页面清单的权威来源」这条机制失效，而机制比这一处功能更值钱。
 *
 * ## ⚠️⚠️ 保存必须发出<u>完整矩阵</u>，不是「只发改动的」
 *
 * 接口语义是「这份清单**就是**全部」（`04` §3.5）—— 不在清单里的组合 = **默认开启**。
 * 因此若只发「用户改动的那几格」，那么一条**先前显式关闭**的组合
 * 会因为「这次没发它」而**被删除** → 它退回默认值 → **悄悄变成开启**。
 * 而界面上看起来用户什么都没动。
 *
 * ## ⚠️ 必须显示「默认值来自哪里」
 *
 * `defaultEnabled` 由服务端回显（`04` §3.4）。界面上要说清「未显式设置 = 开启」——
 * 否则用户会以为「没勾 = 关闭」，而实际上他**根本没关掉**。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useMemo, useState } from "react";

import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Switch } from "@/components/ui/switch";

import { notificationApi } from "../api";
import { notificationKeys } from "../lib/notification-keys";
import {
  channelLabel,
  errorCodeOf,
  NOTIFICATION_CATEGORY_INVALID,
} from "../lib/notification-format";
import type { NotificationChannel, PreferenceItem } from "../types";

/** 参与偏好的渠道（⚠️ **不含 `IN_APP`** —— 站内信是收件箱本身，不该被关掉）。 */
const PREFERENCE_CHANNELS: NotificationChannel[] = ["EMAIL", "SMS", "WEBHOOK"];

/** 拉模板时用的页大小（分类由模板码的首段推导）。 */
const TEMPLATE_PAGE_SIZE = 100;

/** 单元格的键。 */
function cellKey(channel: NotificationChannel, category: string): string {
  return `${channel}|${category}`;
}

/**
 * 通知偏好对话框。
 *
 * @param props.open         是否打开
 * @param props.onOpenChange 打开状态变化
 * @returns 对话框
 */
export function PreferencesDialog({
  open,
  onOpenChange,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const queryClient = useQueryClient();
  const [draft, setDraft] = useState<Record<string, boolean>>({});

  const preferencesQuery = useQuery({
    queryKey: notificationKeys.myPreferences(),
    queryFn: notificationApi.getMyPreferences,
    enabled: open,
  });

  // ⚠️ 分类来自**模板码的首段**（`02` §四 第 2 条：分类就是模板码的第一段）——
  //    没有「列出分类」的接口，而自己拼一份清单会让它成为**第二份实现**
  const templatesQuery = useQuery({
    queryKey: notificationKeys.templates(false, 1, TEMPLATE_PAGE_SIZE),
    queryFn: () => notificationApi.listTemplates(false, 1, TEMPLATE_PAGE_SIZE),
    enabled: open,
  });

  const categories = useMemo(() => {
    const derived = new Set<string>();
    for (const template of templatesQuery.data?.records ?? []) {
      const segment = template.code.split(".")[0];
      if (segment) {
        derived.add(segment);
      }
    }
    // 已有偏好行里的分类也要在（模板可能已被删，但偏好还在）
    for (const item of preferencesQuery.data?.items ?? []) {
      derived.add(item.category);
    }
    return [...derived].sort();
  }, [templatesQuery.data, preferencesQuery.data]);

  const defaultEnabled = preferencesQuery.data?.defaultEnabled ?? true;

  // ⚠️ 每次打开都用服务端的值重建草稿 —— 关掉再打开必须回到服务端状态，
  //    否则上一次的未保存改动会**看起来像已经生效了**
  useEffect(() => {
    if (!open) {
      return;
    }
    const explicit = new Map<string, boolean>();
    for (const item of preferencesQuery.data?.items ?? []) {
      explicit.set(cellKey(item.channel, item.category), item.enabled);
    }
    const next: Record<string, boolean> = {};
    for (const category of categories) {
      for (const channel of PREFERENCE_CHANNELS) {
        next[cellKey(channel, category)] =
          explicit.get(cellKey(channel, category)) ?? defaultEnabled;
      }
    }
    setDraft(next);
  }, [open, preferencesQuery.data, categories, defaultEnabled]);

  const save = useMutation({
    mutationFn: (items: PreferenceItem[]) => notificationApi.replaceMyPreferences({ items }),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: notificationKeys.myPreferences() });
      onOpenChange(false);
    },
  });

  /**
   * 提交完整矩阵。
   *
   * ⚠️ 每一格都**显式**带 `enabled` —— 包括 `false`。
   * 「不传」与「传 false」在服务端是**两件事**（前者 = 恢复默认 = 开启）。
   */
  const handleSave = () => {
    const items: PreferenceItem[] = [];
    for (const category of categories) {
      for (const channel of PREFERENCE_CHANNELS) {
        items.push({
          channel,
          category,
          enabled: draft[cellKey(channel, category)] ?? defaultEnabled,
        });
      }
    }
    save.mutate(items);
  };

  const errorCode = errorCodeOf(save.error);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-2xl">
        <DialogHeader>
          <DialogTitle>通知设置</DialogTitle>
          <DialogDescription>
            只影响<strong>你自己</strong>收到的通知。
          </DialogDescription>
        </DialogHeader>

        {/* ⚠️ 必须说清默认值的方向 —— 否则用户以为「没勾 = 关闭」 */}
        <Alert>
          <AlertDescription>
            未在此处显式设置的组合<strong>默认开启</strong>。
            {defaultEnabled ? "" : "（当前服务端回显的默认值是关闭）"}
          </AlertDescription>
        </Alert>

        {preferencesQuery.isLoading || templatesQuery.isLoading ? (
          <div className="py-6 text-center text-sm text-muted-foreground">加载中…</div>
        ) : categories.length === 0 ? (
          <div className="py-6 text-center text-sm text-muted-foreground">
            还没有任何模板分类 —— 先建一个模板，它的首段就是分类。
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr className="border-b">
                  <th className="py-2 text-left font-medium">分类</th>
                  {PREFERENCE_CHANNELS.map((channel) => (
                    <th key={channel} className="py-2 text-center font-medium">
                      {channelLabel(channel)}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {categories.map((category) => (
                  <tr key={category} className="border-b last:border-0">
                    <td className="py-2 font-mono text-xs">{category}</td>
                    {PREFERENCE_CHANNELS.map((channel) => {
                      const key = cellKey(channel, category);
                      return (
                        <td key={channel} className="py-2 text-center">
                          <Switch
                            aria-label={`${category} 的 ${channelLabel(channel)}`}
                            checked={draft[key] ?? defaultEnabled}
                            onCheckedChange={(checked) =>
                              setDraft((previous) => ({ ...previous, [key]: checked }))
                            }
                          />
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {errorCode === NOTIFICATION_CATEGORY_INVALID ? (
          <Alert variant="destructive">
            <AlertDescription>分类格式非法 —— 它必须是模板码的第一段。</AlertDescription>
          </Alert>
        ) : null}

        <DialogFooter className="gap-2">
          <Button variant="ghost" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button
            onClick={handleSave}
            disabled={save.isPending || categories.length === 0}
            data-testid="preferences-save"
          >
            保存
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
