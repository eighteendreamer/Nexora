/**
 * 截断 / 脱敏提示（决策 D89）。
 *
 * 不显示这两条提示会怎样：用户看到「说明只有半句话」，会以为**审计漏记了内容**，
 * 进而怀疑记录的完整性——而这正是审计最不能失去的东西。
 * 明确说出「它被截断过」「原文含敏感值已替换」，比让人猜要好。
 */
export function RedactedHint({
  truncated,
  redacted,
}: {
  /** 说明是否被截断（后端字段 `detailTruncated`）。 */
  truncated: boolean;
  /** 说明是否发生过脱敏替换（后端字段 `detailRedacted`）。 */
  redacted: boolean;
}) {
  if (!truncated && !redacted) {
    return null;
  }

  return (
    <div className="space-y-0.5 text-xs text-muted-foreground">
      {truncated ? <p>说明被截断，仅显示前 2000 字符</p> : null}
      {redacted ? <p>原文含敏感值，已替换为 ***</p> : null}
    </div>
  );
}
