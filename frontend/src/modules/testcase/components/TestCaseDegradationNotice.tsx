import { TriangleAlert } from "lucide-react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { DegradationNotice } from "@/modules/project/components/DegradationNotice";

import { describeDegradations } from "../lib/testcase-format";
import { DEGRADATION_IMPACTS, type Degradation } from "../types";

/**
 * 用例模块的降级提示条（`07-ui-pages.md` §6.3）。
 *
 * ## 为什么不直接用 M06 的 `DegradationNotice`
 *
 * 它的签名是 `({ text }: { text: string | null })` —— **只有一个中性变体**。
 * 而 §6.3 第 1 条要求「可见项目范围不可用」时给**错误级**提示：
 * 那种降级不是「少一列」，而是**整批用例可能没出现**。
 * 用中性提示会让用户以为「只是显示问题」，从而漏测 —— 后果比显示成数字严重得多。
 *
 * 因此这里只为一类额外加壳，其余（姓名 / 标签 / 需求 / 任务 / 优先级）
 * **交给 M06 的组件做中性渲染**，保证「中性降级提示长什么样」只有一份实现。
 *
 * ## ★ 降级态与空态必须区分
 *
 * M06 不可用时列表返回**空列表 + `degradations`**（不是 503）。
 * 若界面只看到空列表就渲染「还没有用例」，用户会以为**数据丢了**。
 * 调用点必须把本组件与空态**并列**渲染，而不是二选一。
 *
 * ## 同一页最多一条中性提示
 *
 * 子资源（版本 / 变更记录 / 附件）的降级与父级同源，因此只有**页面级**读请求
 * 才渲染本组件。重复提示只会制造噪音。
 */
export interface TestCaseDegradationNoticeProps {
  degradations: readonly Degradation[] | undefined;
}

export function TestCaseDegradationNotice({ degradations }: TestCaseDegradationNoticeProps) {
  if (degradations === undefined || degradations.length === 0) {
    return null;
  }

  // 先按 dependency|impact 去重：适配器可能对同一影响记多条
  const unique = dedupe(degradations);
  const scopeUnavailable = unique.filter(
    (item) => item.impact === DEGRADATION_IMPACTS.VISIBLE_SCOPE_UNAVAILABLE,
  );
  const others = unique.filter(
    (item) => item.impact !== DEGRADATION_IMPACTS.VISIBLE_SCOPE_UNAVAILABLE,
  );

  return (
    <div className="space-y-2">
      {/* 错误级在前：它比「某一列显示成原始值」更需要被看到 */}
      {scopeUnavailable.length === 0 ? null : (
        <Alert variant="destructive">
          <TriangleAlert />
          <AlertTitle>可见项目范围暂时不可用</AlertTitle>
          <AlertDescription>
            当前列表可能不完整 —— 它只包含已经确认与你相关的用例，而不是全部。
            这不是「系统里只有这些用例」。 稍后重试即可恢复。
          </AlertDescription>
        </Alert>
      )}

      <DegradationNotice text={describeDegradations(others)} />
    </div>
  );
}

/** 按 `dependency|impact` 去重，保留首次出现的顺序。 */
function dedupe(degradations: readonly Degradation[]): Degradation[] {
  const seen = new Set<string>();
  const unique: Degradation[] = [];
  for (const item of degradations) {
    const key = `${item.dependency}|${item.impact}`;
    if (seen.has(key)) {
      continue;
    }
    seen.add(key);
    unique.push(item);
  }
  return unique;
}
