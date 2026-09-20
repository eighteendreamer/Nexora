import { projectStatusLabel } from "../lib/project-format";

/**
 * 项目状态徽标（`ACTIVE` / `ARCHIVED`）。
 *
 * **用中性色圆点而不是红绿灯**（`07-ui-pages.md` §4.1.4）：
 * 归档是**状态**不是**错误**。把归档标成红色会让人以为出了问题，
 * 也会让列表的扫描效率下降——用户要看的是「有哪些项目」。
 *
 * 不认识的状态值**原样展示**而不是丢弃：后端将来新增状态时，
 * 界面应该显示「有个我没见过的状态」，而不是显示成空白。
 */
export function ProjectStatusBadge({ status }: { status: string }) {
  const archived = status === "ARCHIVED";
  const label = projectStatusLabel(status);

  return (
    <span className="inline-flex items-center gap-1.5 whitespace-nowrap text-sm">
      <span
        className={
          archived
            ? "size-2 shrink-0 rounded-full bg-muted-foreground/50"
            : "size-2 shrink-0 rounded-full bg-foreground/70"
        }
        aria-hidden
      />
      <span className={archived ? "text-muted-foreground" : undefined}>{label}</span>
    </span>
  );
}
