import { ApiError } from "@/lib/api-client";
import { useErrorToast } from "@/lib/use-error-toast";

import {
  describeRequirementError,
  isDependencyUnavailable,
  isForbidden,
  isRequirementNotFound,
} from "../lib/requirement-format";

/**
 * 需求相关页面的错误提示。
 *
 * ## 走全局 toast，不占页面（2026-12-17 口径）
 * 与任务模块的 `TaskErrorState` 同款处理：红色 `Alert` 整块下线，改成常驻 toast，
 * 标题说「为什么不能看」，正文说**去找谁**并带上追踪号。
 *
 * `07-ui-pages.md` §6.2 列了五个本模块特有的错误态，其中三个由本组件承载：
 *
 * | 场景 | 提示内容 |
 * |---|---|
 * | 403（无权限点） | 「你没有查看需求的权限」+ 说明**去找谁**（管理员），并显示追踪号 |
 * | 404（不存在或不可见） | **刻意不区分两种情况**（与 M06 的 D58 同构）：区分它等于确认「这个 id 存在」，可被用来枚举需求 id 空间 |
 * | 503（依赖不可用） | 说明**是哪个依赖挂了**（M06 项目 / M02 组织 / M04 字典），而不是笼统的「加载失败」——笼统的提示会让用户去排查一个正常的东西 |
 *
 * 另两个（状态流转非法、并发冲突）由**对话框**承载：
 * 它们是「操作失败」而不是「页面加载失败」，与页面错误态混在一起会丢掉用户已经填好的输入。
 *
 * 追踪号必须带上：它是把前端现象与后端日志对上的唯一线索，用户报障时截图即可定位。
 */
export interface RequirementErrorStateProps {
  error: unknown;
  /** 重试回调；不传则提示里没有「重试」操作。 */
  onRetry?: () => void;
  /** 补充说明（由调用方按页面语境给出）。 */
  hint?: string;
}

export function RequirementErrorState({ error, onRetry, hint }: RequirementErrorStateProps) {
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

  const details = [
    describeRequirementError(error),
    notFound
      ? "出于安全考虑，「不存在」与「不可见」返回同一个提示——区分它们等于确认「这个需求标识存在」，而那足以被用来枚举需求。请确认链接是否正确。"
      : undefined,
    forbidden
      ? "需要权限「查看需求」（requirement:view）。请联系管理员开通；若你认为已有权限，请把追踪号一并提供。"
      : undefined,
    dependencyDown
      ? "这不是需求数据本身的问题：依赖模块恢复后本页会自动可用，无需其它处理。"
      : undefined,
    hint,
    apiError
      ? `错误码 ${apiError.code}${apiError.traceId ? ` · 追踪号 ${apiError.traceId}` : ""}`
      : undefined,
  ].filter((line): line is string => Boolean(line));

  useErrorToast(error, error ? title : undefined, {
    duration: Infinity,
    id: `requirement-error:${apiError?.code ?? "UNKNOWN"}`,
    description: details.join(" "),
    action: onRetry ? { label: "重试", onClick: () => onRetry() } : undefined,
  });

  return null;
}
