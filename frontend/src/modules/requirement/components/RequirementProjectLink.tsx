import { Link } from "react-router-dom";

import { displayProjectName } from "../lib/requirement-format";

/**
 * 需求归属项目（名称 + 跳转到 M06 的项目概览页）。
 *
 * 三件事：
 *
 * 1. **未关联项目**（`DRAFT` 允许无项目）显示「未关联项目」而不是 `—`：
 *    这是草稿的一个**有意义的状态**，也是「提交前必须关联项目」这条规则的伏笔；
 * 2. **降级时保留 id**（`项目 #12`）并加虚线下划线，理由同负责人显示；
 * 3. 跳转目标是 `/projects/{id}/overview`——**M06 的页面**（`07-ui-pages.md` §4.1
 *    的点击行为表）。跳到 `/projects/{id}` 会由 M06 的 index 重定向到 overview，
 *    多一次跳转；直接给最终地址对「复制链接」更友好。
 */
export function RequirementProjectLink({
  projectId,
  projectName,
}: {
  projectId: number | null;
  projectName: string | null;
}) {
  if (projectId === null) {
    return <span className="text-sm text-muted-foreground">未关联项目</span>;
  }

  const degraded = projectName === null || projectName === "";

  return (
    <Link
      to={`/projects/${projectId}/overview`}
      className={
        degraded
          ? "text-sm text-muted-foreground underline decoration-dotted"
          : "text-sm hover:underline"
      }
      title={degraded ? "项目名无法解析（项目模块降级），这里显示的是项目标识" : "打开项目概览"}
    >
      {displayProjectName(projectId, projectName)}
    </Link>
  );
}
