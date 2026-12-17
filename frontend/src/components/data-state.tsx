/**
 * 数据视图的四态封装。
 *
 * 实施文档 §52 要求每个数据视图都必须实现 loading / error / empty / success
 * 四种状态。这里统一封装，避免每个页面各写一套导致表现不一致。
 *
 * ## 错误态走 toast，不占页面（2026-12-17 口径）
 * 失败提示统一用消息提示组件，页面上不再出现「加载失败」红块 —— 它会把页面内容
 * 整体挤下去，且与真正的数据区域争夺注意力。这里改为发一条**常驻** toast：
 *
 * - 常驻（`duration: Infinity`）：错误消失前它一直在，用户随时能看到原因，不会
 *   在「页面空白 + 提示已消失」之间失忆；
 * - 带「重试」操作：内联块被移除后，重试入口不能跟着消失；
 * - 第二行给错误码与 traceId —— 它是把前端现象与后端日志对上的唯一线索。
 *
 * 错误期间组件本身渲染 `null`：此时没有可信数据可画，画空态会说成「没有数据」，
 * 画骨架会说成「还在加载」，两者都是假话。
 */
import type { ReactNode } from "react";

import { Skeleton } from "@/components/ui/skeleton";
import { ApiError } from "@/lib/api-client";
import { useErrorToast } from "@/lib/use-error-toast";

interface DataStateProps {
  /** 是否加载中。 */
  loading: boolean;
  /** 错误对象。 */
  error: unknown;
  /** 数据是否为空。 */
  empty: boolean;
  /** 空状态文案。 */
  emptyText: string;
  /** 空状态主操作。 */
  emptyAction?: ReactNode;
  /** 重试回调。 */
  onRetry?: () => void;
  /** 加载态骨架屏行数。 */
  skeletonRows?: number;
  /** 正常内容。 */
  children: ReactNode;
}

export function DataState({
  loading,
  error,
  empty,
  emptyText,
  emptyAction,
  onRetry,
  skeletonRows = 5,
  children,
}: DataStateProps) {
  const apiError = error instanceof ApiError ? error : undefined;
  useErrorToast(error, error ? (apiError?.message ?? "请求未能完成，请稍后重试。") : undefined, {
    duration: Infinity,
    id: error ? `data-state:${apiError?.code ?? "UNKNOWN"}` : undefined,
    description: apiError
      ? `错误码 ${apiError.code}${apiError.traceId ? ` · 追踪号 ${apiError.traceId}` : ""}`
      : undefined,
    action: onRetry
      ? {
          label: "重试",
          onClick: () => onRetry(),
        }
      : undefined,
  });

  if (loading) {
    return (
      <div className="space-y-2">
        {Array.from({ length: skeletonRows }, (_, index) => (
          <Skeleton key={index} className="h-9 w-full" />
        ))}
      </div>
    );
  }

  if (error) {
    return null;
  }

  if (empty) {
    return (
      <div className="flex flex-col items-center justify-center gap-3 rounded-lg border border-dashed py-16">
        <p className="text-sm text-muted-foreground">{emptyText}</p>
        {emptyAction}
      </div>
    );
  }

  return <>{children}</>;
}
