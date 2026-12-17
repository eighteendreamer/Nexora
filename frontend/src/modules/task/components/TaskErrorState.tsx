import { ApiError } from "@/lib/api-client";
import { useErrorToast } from "@/lib/use-error-toast";

import {
  describeTaskError,
  isForbidden,
  isProjectArchived,
  isProjectRoleInsufficient,
  isTaskNotFound,
} from "../lib/task-format";
import { TASK_PERMISSIONS } from "../permissions";

/**
 * 任务相关页面的错误提示。
 *
 * ## 走全局 toast，不占页面（2026-12-17 口径）
 * 这里原来是页面上的一块红色 `Alert`。同一段信息占了整块版面，却只在出错的那几秒有用；
 * 改成常驻 toast 后，标题是「为什么不能看」，正文给出**去找谁**与追踪号。
 *
 * `07-ui-pages.md` §6.2 列了五个本模块特有的错误态，其中四个由本组件承载：
 *
 * | 场景 | 提示内容 |
 * |---|---|
 * | 403（无权限点） | 「你没有查看任务的权限」+ 说明**去找谁**（管理员），并显示追踪号 |
 * | 403（项目角色不足） | 「你不是这个项目的成员」——与「无权限点」**分开解释**：前者要找项目负责人，后者要找管理员，混成一句会让用户找错人 |
 * | 404（不存在或不可见） | **刻意不区分两种情况**（与 M06 的 D58 同构）：区分它等于确认「这个 id 存在」，可被用来枚举任务 id 空间 |
 * | 409（项目已归档） | 「项目已归档，任务只读」——读接口不会返回它，但**写操作失败**时会，因此也在这里兜住 |
 *
 * 另两个（状态流转非法、并发冲突）由**对话框与动作按钮组**承载，不在这里：
 * 它们是「操作失败」而不是「页面加载失败」，与页面错误态混在一起会丢掉用户已经填好的输入。
 *
 * 追踪号必须带上：它是把前端现象与后端日志对上的唯一线索，用户报障时截图即可定位。
 */
export interface TaskErrorStateProps {
  error: unknown;
  /** 重试回调；不传则提示里没有「重试」操作。 */
  onRetry?: () => void;
  /** 补充说明（由调用方按页面语境给出）。 */
  hint?: string;
}

export function TaskErrorState({ error, onRetry, hint }: TaskErrorStateProps) {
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

  const details = [
    describeTaskError(error),
    notFound
      ? "出于安全考虑，「不存在」与「不可见」返回同一个提示——区分它们等于确认「这个任务标识存在」，而那足以被用来枚举任务。请确认链接是否正确。"
      : undefined,
    forbidden
      ? `需要权限「查看任务」（${TASK_PERMISSIONS.VIEW}）。请联系管理员开通；若你认为已有权限，请把追踪号一并提供。`
      : undefined,
    roleInsufficient
      ? "查看任务要求你是该项目成员（或观察者及以上）。请联系项目负责人把你加为成员；这与「权限点」是两回事，管理员开通权限点并不能让你看到非成员项目的任务。"
      : undefined,
    archived
      ? "归档项目下的任务只能查看，不能修改、流转或新增子任务。如需继续推进，请先让项目负责人恢复归档（M06 的项目页面）。"
      : undefined,
    hint,
    apiError
      ? `错误码 ${apiError.code}${apiError.traceId ? ` · 追踪号 ${apiError.traceId}` : ""}`
      : undefined,
  ].filter((line): line is string => Boolean(line));

  useErrorToast(error, error ? title : undefined, {
    duration: Infinity,
    id: `task-error:${apiError?.code ?? "UNKNOWN"}`,
    description: details.join(" "),
    action: onRetry ? { label: "重试", onClick: () => onRetry() } : undefined,
  });

  return null;
}
