import { AlertCircle } from "lucide-react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { ApiError } from "@/lib/api-client";

import {
  describeRequirementError,
  isDependencyUnavailable,
  isForbidden,
  isRequirementNotFound,
} from "../lib/requirement-format";

/**
 * 需求相关页面的错误态（整块，不是行内提示）。
 *
 * `07-ui-pages.md` §6.2 列了五个本模块特有的错误态，其中三个由本组件承载：
 *
 * | 场景 | 表现 |
 * |---|---|
 * | 403（无权限点） | 「你没有查看需求的权限」+ 说明**去找谁**（管理员），并显示追踪号 |
 * | 404（不存在或不可见） | **刻意不区分两种情况**（与 M06 的 D58 同构）：区分它等于确认「这个 id 存在」，可被用来枚举需求 id 空间 |
 * | 503（依赖不可用） | 说明**是哪个依赖挂了**（M06 项目 / M02 组织 / M04 字典），而不是笼统的「加载失败」——笼统的提示会让用户去排查一个正常的东西 |
 *
 * 另两个（状态流转非法、并发冲突）由**对话框**承载，不在这里：
 * 它们是「操作失败」而不是「页面加载失败」，用整块错误态会丢掉用户已经填好的输入。
 *
 * 追踪号必须显示：它是把前端现象与后端日志对上的唯一线索，用户报障时截图即可定位。
 */
export interface RequirementErrorStateProps {
  error: unknown;
  /** 重试回调；不传则不显示重试按钮。 */
  onRetry?: () => void;
  /** 重试是否正在进行。 */
  retrying?: boolean;
  /** 补充说明（由调用方按页面语境给出）。 */
  hint?: string;
}

export function RequirementErrorState({
  error,
  onRetry,
  retrying = false,
  hint,
}: RequirementErrorStateProps) {
  const apiError = error instanceof ApiError ? error : undefined;

  const notFound = isRequirementNotFound(error);
  const forbidden = isForbidden(error);
  const dependencyDown = isDependencyUnavailable(error);

  const title = notFound
    ? "需求不存在或你没有访问权限"
    : forbidden
      ? "你没有查看需求的权限"
      : dependencyDown
        ? "依赖模块暂时不可用"
        : "加载失败";

  return (
    <Alert variant="destructive">
      <AlertCircle />
      <AlertTitle>{title}</AlertTitle>
      <AlertDescription className="space-y-2">
        <p>{describeRequirementError(error)}</p>

        {notFound ? (
          <p className="text-xs opacity-80">
            出于安全考虑，「不存在」与「不可见」返回同一个提示——区分它们等于确认
            「这个需求标识存在」，而那足以被用来枚举需求。请确认链接是否正确。
          </p>
        ) : null}

        {forbidden ? (
          <p className="text-xs opacity-80">
            需要权限「查看需求」（requirement:view）。请联系管理员开通；若你认为已有权限，
            请把下面的追踪号一并提供。
          </p>
        ) : null}

        {dependencyDown ? (
          <p className="text-xs opacity-80">
            这不是需求数据本身的问题：依赖模块恢复后本页会自动可用，无需其它处理。
          </p>
        ) : null}

        {hint !== undefined ? <p className="text-xs opacity-80">{hint}</p> : null}

        {apiError ? (
          <p className="text-xs opacity-80">
            错误码 {apiError.code}
            {apiError.traceId ? ` · 追踪号 ${apiError.traceId}` : ""}
          </p>
        ) : null}

        {onRetry ? (
          <Button variant="outline" size="sm" disabled={retrying} onClick={onRetry}>
            {retrying ? "重试中…" : "重试"}
          </Button>
        ) : null}
      </AlertDescription>
    </Alert>
  );
}
