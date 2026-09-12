/**
 * 数据视图的四态封装。
 *
 * 实施文档 §52 要求每个数据视图都必须实现 loading / error / empty / success
 * 四种状态。这里统一封装，避免每个页面各写一套导致表现不一致。
 *
 * 错误态刻意展示 traceId —— 它是把前端现象与后端日志对上的唯一线索，
 * 用户报障时直接截图即可定位。
 */
import type { ReactNode } from "react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiError } from "@/lib/api-client";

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
    const apiError = error instanceof ApiError ? error : undefined;
    return (
      <Alert variant="destructive">
        <AlertTitle>加载失败</AlertTitle>
        <AlertDescription className="space-y-2">
          <p>{apiError?.message ?? "请求未能完成，请稍后重试。"}</p>
          {apiError ? (
            <p className="text-xs opacity-80">
              错误码 {apiError.code}
              {apiError.traceId ? ` · 追踪号 ${apiError.traceId}` : ""}
            </p>
          ) : null}
          {onRetry ? (
            <Button variant="outline" size="sm" onClick={onRetry}>
              重试
            </Button>
          ) : null}
        </AlertDescription>
      </Alert>
    );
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
