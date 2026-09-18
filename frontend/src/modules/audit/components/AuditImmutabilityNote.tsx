import { cn } from "@/lib/utils";

/**
 * 「审计不可修改」说明（决策 D90，**每个页面与详情抽屉都要有**）。
 *
 * 为什么必须写出来：**没有删除按钮时，用户会去找它**。
 * 找不到就会认为「功能没做完」，然后去提需求，或者自己想办法（比如直接改库）。
 * 明确说出「这是刻意的」，比让人猜要好。
 *
 * 同一句话只在这里出现一次——六个页面各写一遍必然会漂移成六种说法。
 */
export function AuditImmutabilityNote({ className }: { className?: string }) {
  return (
    <p className={cn("text-xs text-muted-foreground", className)}>
      审计记录<span className="font-medium text-foreground">不可修改、不可删除</span>
      。这是审计制度的必要设计——如果记录能被改动，它就不能作为依据。
    </p>
  );
}
