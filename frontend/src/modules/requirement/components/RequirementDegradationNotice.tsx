import { Info, TriangleAlert } from "lucide-react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { DegradationNotice } from "@/modules/project/components/DegradationNotice";

import { describeDegradations } from "../lib/requirement-format";
import { DEGRADATION_DEPENDENCIES, DEGRADATION_IMPACTS, type Degradation } from "../types";

/**
 * 降级提示（本模块的版本）。
 *
 * ## 为什么不能直接用 M06 的 `DegradationNotice`
 *
 * M06 的组件签名是 `({ text }: { text: string | null })`——**只有一个字符串**，
 * 既没有「动作」位置，也没有严重程度区分。而 `07-ui-pages.md` §6.2 要求
 * 本模块的两个降级态**表现不同**：
 *
 * | 降级 | 表现 |
 * |---|---|
 * | `VISIBLE_SCOPE_TRUNCATED` | 中性提示 + **「按项目筛选」按钮**（引导用户缩小范围） |
 * | `DEPENDENCY_UNAVAILABLE`（`dependency = project`） | **错误级提示**：「显示的是与你相关的需求」 |
 * | `organization` / `system` 不可用 | 中性提示（姓名 / 优先级标签退回原始取值） |
 *
 * 三种表现无法用「一个字符串」表达。因此这里**复用 M06 的组件做中性渲染**
 * （第三类直接交给它，保证「中性降级提示长什么样」只有一份实现），
 * 只为本模块能表达的两类额外加壳。
 *
 * ## 同一页最多一条提示
 *
 * 子资源（评论 / 附件 / 变更记录）的降级与父级同源，因此**只有页面级读请求**
 * 才渲染本组件（`api.ts` 的 `getWithDegradations` 也只用在页面级端点上）。
 * 重复提示只会制造噪音，并让用户以为出了好几件事。
 */
export interface RequirementDegradationNoticeProps {
  degradations: readonly Degradation[] | undefined;
  /** 「按项目筛选」的动作；不传时不渲染该按钮。 */
  onFilterByProject?: () => void;
  /**
   * 可见范围被收窄时的补充说明。
   *
   * 需求池与项目内列表的原因不同（前者是「可见项目过多」，后者是「子树过大」），
   * 由调用方给出——同一句话会把用户引到错误的排查方向。
   */
  scopeHint?: string;
}

export function RequirementDegradationNotice({
  degradations,
  onFilterByProject,
  scopeHint,
}: RequirementDegradationNoticeProps) {
  if (degradations === undefined || degradations.length === 0) {
    return null;
  }

  const truncated = degradations.filter(
    (item) => item.impact === DEGRADATION_IMPACTS.VISIBLE_SCOPE_TRUNCATED,
  );
  const unavailable = degradations.filter(
    (item) => item.impact === DEGRADATION_IMPACTS.DEPENDENCY_UNAVAILABLE,
  );
  const others = degradations.filter(
    (item) =>
      item.impact !== DEGRADATION_IMPACTS.VISIBLE_SCOPE_TRUNCATED &&
      item.impact !== DEGRADATION_IMPACTS.DEPENDENCY_UNAVAILABLE,
  );

  const projectUnavailable = unavailable.some(
    (item) => item.dependency === DEGRADATION_DEPENDENCIES.PROJECT,
  );

  return (
    <div className="space-y-2">
      {truncated.length > 0 ? (
        <Alert>
          <Info />
          <AlertTitle>可见范围已被收窄</AlertTitle>
          <AlertDescription className="space-y-2">
            <span className="block">
              {describeDegradations(truncated)}
              {scopeHint === undefined ? "" : ` ${scopeHint}`}
            </span>
            {onFilterByProject === undefined ? null : (
              <Button variant="outline" size="sm" onClick={onFilterByProject}>
                按项目筛选
              </Button>
            )}
          </AlertDescription>
        </Alert>
      ) : null}

      {unavailable.length > 0 ? (
        <Alert variant="destructive">
          <TriangleAlert />
          <AlertTitle>
            {projectUnavailable ? "项目服务暂时不可用" : "依赖服务暂时不可用"}
          </AlertTitle>
          <AlertDescription>
            {projectUnavailable
              ? "需求列表暂时无法按可见范围过滤，当前显示的是与你相关的需求（不是全部需求）。稍后重试即可恢复。"
              : describeDegradations(unavailable)}
          </AlertDescription>
        </Alert>
      ) : null}

      {/* 其余（organization / system 不可用）：中性渲染交给 M06 的组件，
          保证「中性降级提示」的样式与措辞只有一份实现。 */}
      <DegradationNotice text={describeDegradations(others)} />
    </div>
  );
}
