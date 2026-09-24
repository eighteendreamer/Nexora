import { Info, TriangleAlert } from "lucide-react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { DegradationNotice } from "@/modules/project/components/DegradationNotice";

import { describeDegradations } from "../lib/task-format";
import { DEGRADATION_DEPENDENCIES, DEGRADATION_IMPACTS, type Degradation } from "../types";

/**
 * 降级提示（本模块的版本）。
 *
 * ## 为什么不能直接用 M06 的 `DegradationNotice`
 *
 * M06 的组件签名是 `({ text }: { text: string | null })`——**只有一个字符串**，
 * 既没有「动作」位置，也没有严重程度区分。而 `07-ui-pages.md` §6.3 要求
 * 本模块的降级态**表现不同**：
 *
 * | 降级 | 表现 |
 * |---|---|
 * | `project` + `VISIBLE_SCOPE_TRUNCATED` | 中性提示 + **「按项目筛选」按钮**（引导用户缩小范围） |
 * | `project` + `DEPENDENCY_UNAVAILABLE` | **错误级提示**：「可见项目范围暂时不可用，列表可能不完整」——**绝不是**「没有任务」 |
 * | `requirement` + `DEPENDENCY_UNAVAILABLE` | **错误级提示**：「需求数据暂时不可用」（关联需求区块） |
 * | `organization` / `system` | 中性提示（姓名 / 优先级退回原始取值） |
 *
 * 四种表现无法用「一个字符串」表达。因此这里**复用 M06 的组件做中性渲染**
 * （第四类直接交给它，保证「中性降级提示长什么样」只有一份实现），
 * 只为本模块能表达的三类额外加壳。
 *
 * ## ★ 降级态与空态必须区分
 *
 * 任务池在 M06 不可用时会返回**空列表 + `degradations`**（而不是 503）。
 * 若界面只看到「空列表」就渲染「没有符合条件的任务」，用户会以为**数据丢了**
 * ——这正是 `04-api-contract.md` §1.7 第 1 条要求前端读 `degradations` 的原因。
 * 因此本组件**必须渲染在空态之上**（调用点把两者都放在表格外，
 * 而不是二选一）。
 *
 * ## 同一页最多一条提示
 *
 * 子资源（评论 / 附件 / 变更记录）的降级与父级同源，因此**只有页面级读请求**
 * 才渲染本组件（`api.ts` 的 `api.getEnvelope` 也只用在页面级端点上）。
 * 重复提示只会制造噪音，并让用户以为出了好几件事。
 */
export interface TaskDegradationNoticeProps {
  degradations: readonly Degradation[] | undefined;
  /** 「按项目筛选」的动作；不传时不渲染该按钮。 */
  onFilterByProject?: () => void;
  /**
   * 可见范围被收窄时的补充说明。
   *
   * 任务池与项目内列表的原因不同（前者是「可见项目过多」，后者是「子树过大」），
   * 由调用方给出——同一句话会把用户引到错误的排查方向。
   */
  scopeHint?: string;
}

export function TaskDegradationNotice({
  degradations,
  onFilterByProject,
  scopeHint,
}: TaskDegradationNoticeProps) {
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
  const requirementUnavailable = unavailable.some(
    (item) => item.dependency === DEGRADATION_DEPENDENCIES.REQUIREMENT,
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
            {projectUnavailable
              ? "项目服务暂时不可用"
              : requirementUnavailable
                ? "需求服务暂时不可用"
                : "依赖服务暂时不可用"}
          </AlertTitle>
          <AlertDescription>
            {projectUnavailable
              ? "任务列表暂时无法按可见范围过滤，当前显示的是与你相关的任务（不是全部任务），列表可能不完整。稍后重试即可恢复。"
              : requirementUnavailable
                ? "关联需求暂时无法读取，当前区块可能不完整。任务本身的数据不受影响，稍后重试即可恢复。"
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
