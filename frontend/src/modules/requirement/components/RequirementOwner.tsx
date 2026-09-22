import { displayEmployeeName } from "../lib/requirement-format";

/**
 * 负责人显示。
 *
 * M02（组织）不可用时，后端把 `ownerName` 降级为 `null`，此时显示
 * `员工 #88` 而不是 `—`（`07-ui-pages.md` §6.4）：
 *
 * | 显示 | 用户的理解 |
 * |---|---|
 * | `—` | 「这条需求没有负责人」——**错误**，它有，只是查不到名字 |
 * | `员工 #88` | 「我知道它指向 88 号员工，只是查不到名字」——**正确** |
 *
 * 因此降级时额外加虚线下划线 + `title`，把「这是降级」表达出来，
 * 而不是让用户以为员工真的叫「#88」。
 *
 * 负责人为空（真的没设）时才显示 `—`。
 */
export function RequirementOwner({
  employeeId,
  name,
  className,
}: {
  employeeId: number | null;
  name: string | null;
  className?: string;
}) {
  if (employeeId === null && (name === null || name === "")) {
    return <span className={className ?? "text-sm text-muted-foreground"}>—</span>;
  }

  const degraded = name === null || name === "";

  return (
    <span
      className={
        degraded
          ? "text-sm text-muted-foreground underline decoration-dotted"
          : (className ?? "text-sm")
      }
      title={degraded ? "组织模块不可用，姓名无法解析，这里显示的是员工标识" : undefined}
    >
      {displayEmployeeName(employeeId, name)}
    </span>
  );
}
