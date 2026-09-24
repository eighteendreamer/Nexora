import { AlertCircle } from "lucide-react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { ApiError } from "@/lib/api-client";

import {
  describeTaskError,
  isForbidden,
  isProjectArchived,
  isProjectRoleInsufficient,
  isTaskNotFound,
} from "../lib/task-format";
import { TASK_PERMISSIONS } from "../permissions";

/**
 * 任务相关页面的错误态（整块，不是行内提示）。
 *
 * `07-ui-pages.md` §6.2 列了五个本模块特有的错误态，其中四个由本组件承载：
 *
 * | 场景 | 表现 |
 * |---|---|
 * | 403（无权限点） | 「你没有查看任务的权限」+ 说明**去找谁**（管理员），并显示追踪号 |
 * | 403（项目角色不足） | 「你不是这个项目的成员」——与「无权限点」**分开解释**：前者要找项目负责人，后者要找管理员，混成一句会让用户找错人 |
 * | 404（不存在或不可见） | **刻意不区分两种情况**（与 M06 的 D58 同构）：区分它等于确认「这个 id 存在」，可被用来枚举任务 id 空间 |
 * | 409（项目已归档） | 「项目已归档，任务只读」——读接口不会返回它，但**写操作失败**时会，因此也在这里兜住 |
 *
 * 另两个（状态流转非法、并发冲突）由**对话框与动作按钮组**承载，不在这里：
 * 它们是「操作失败」而不是「页面加载失败」，用整块错误态会丢掉用户已经填好的输入
 * 与页面上下文。
 *
 * 追踪号必须显示：它是把前端现象与后端日志对上的唯一线索，用户报障时截图即可定位。
 */
export interface TaskErrorStateProps {
  error: unknown;
  /** 重试回调；不传则不显示重试按钮。 */
  onRetry?: () => void;
  /** 重试是否正在进行。 */
  retrying?: boolean;
  /** 补充说明（由调用方按页面语境给出）。 */
  hint?: string;
}

export function TaskErrorState({ error, onRetry, retrying = false, hint }: TaskErrorStateProps) {
  const apiError = error instanceof ApiError ? error : undefined;

  const notFound = isTaskNotFound(error);
  const forbidden = isForbidden(error);
  const roleInsufficient = isProjectRoleInsufficient(error);
  const archived = isProjectArchived(error);

  const title = notFound
    ? "任务不存在或你没有访问权限"
    : roleInsufficient
      ? "你不是这个项目的成员"
      : forbidden
        ? "你没有查看任务的权限"
        : archived
          ? "项目已归档，任务只读"
          : "加载失败";

  return (
    <Alert variant="destructive">
      <AlertCircle />
      <AlertTitle>{title}</AlertTitle>
      <AlertDescription className="space-y-2">
        <p>{describeTaskError(error)}</p>

        {notFound ? (
          <p className="text-xs opacity-80">
            出于安全考虑，「不存在」与「不可见」返回同一个提示——区分它们等于确认
            「这个任务标识存在」，而那足以被用来枚举任务。请确认链接是否正确。
          </p>
        ) : null}

        {forbidden ? (
          <p className="text-xs opacity-80">
            需要权限「查看任务」（{TASK_PERMISSIONS.VIEW}）。请联系管理员开通；
            若你认为已有权限，请把下面的追踪号一并提供。
          </p>
        ) : null}

        {roleInsufficient ? (
          <p className="text-xs opacity-80">
            查看任务要求你是该项目成员（或观察者及以上）。请联系项目负责人把你加为成员；
            这与「权限点」是两回事，管理员开通权限点并不能让你看到非成员项目的任务。
          </p>
        ) : null}

        {archived ? (
          <p className="text-xs opacity-80">
            归档项目下的任务只能查看，不能修改、流转或新增子任务。如需继续推进，
            请先让项目负责人恢复归档（M06 的项目页面）。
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
