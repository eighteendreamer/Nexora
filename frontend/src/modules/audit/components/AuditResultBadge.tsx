import { Badge } from "@/components/ui/badge";

import { AUDIT_RESULT_LABELS, type AuditResult } from "../types";

/**
 * 审计结果徽标：成功 / 失败 / **被拒绝**。
 *
 * 刻意**不用红绿灯式彩色**（决策 D85）：审计页是排障与取证工具，不是仪表盘。
 * 彩色会让人误以为「红色 = 有问题」，而「被拒绝」是**权限防护生效**，
 * 是系统正常工作的证据。因此三者都用中性色，只用**文字 + 描边强度**区分：
 * 「被拒绝」加粗描边，让它在扫描表格时能被挑出来，而不改变行高与列宽。
 */
const RESULT_HINTS: Record<AuditResult, string> = {
  SUCCEEDED: "操作已执行",
  FAILED: "操作执行失败（系统或业务原因，不是权限问题）",
  DENIED: "尝试执行但被权限校验拒绝——这是防护生效的信号，不是系统故障",
};

export function AuditResultBadge({ result }: { result: AuditResult }) {
  return (
    <Badge
      variant={result === "SUCCEEDED" ? "secondary" : "outline"}
      className={result === "DENIED" ? "border-foreground/50 font-medium" : undefined}
      title={RESULT_HINTS[result]}
    >
      {AUDIT_RESULT_LABELS[result]}
    </Badge>
  );
}
