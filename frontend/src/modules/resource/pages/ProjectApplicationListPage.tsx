/**
 * 项目详情页内的「应用」Tab（`/projects/:id/applications`）。
 *
 * ## ⚠️⚠️ 它**不是** 5 个顶层页面之一
 *
 * `07-ui-pages` §一 的 5 个页面是「Docker / Nginx / Processes / Applications / Resources」；
 * 本页是**项目详情页内**的一个 Tab（§五 的 `projectTabs` + `projectRoutes`）。
 *
 * ## ⚠️ 为什么 M11 有 projectTabs 而 M10 没有
 *
 * **资源（应用）可以归属于项目**（`ResourceApplication.projectId`），
 * 而**服务器不属于任何项目**。
 * 在项目详情页挂一个「应用」Tab 是**对的**（那个项目确实有应用）；
 * 挂一个「服务器」Tab 是**错的**（服务器不属于项目）。
 *
 * ## ⚠️ `order: 30` 是**留间隔**的取值
 *
 * M06 自己的 Tab 用 5/10/20/25/30/…，M11 用 30 可以插进它们之间而不必改别人的文件。
 *
 * ## ⚠️ 它复用与「应用」页**同一个表格组件**
 *
 * 三种「所属项目」状态的渲染只有一处实现 —— 见 `ApplicationTable` 的说明。
 */
import { useState } from "react";
import { useParams } from "react-router-dom";

import { Button } from "@/components/ui/button";
import { DataState } from "@/components/data-state";

import { ApplicationTable } from "../components/ApplicationTable";
import { useApplicationList } from "../hooks/use-resources";

/**
 * 项目详情页的「应用」Tab。
 */
export function ProjectApplicationListPage() {
  // ⚠️ 参数名是 `id`（M06 的项目路由是 `/projects/:id`），不是 `projectId`
  const params = useParams<{ id: string }>();
  const projectId = Number(params.id);
  const [pageNumber, setPageNumber] = useState(1);

  const query = { projectId, pageNumber, pageSize: 20 };
  const { data, isPending, isError, error, refetch } = useApplicationList(
    query,
    Number.isFinite(projectId) && projectId > 0,
  );
  const records = data?.records ?? [];

  return (
    <div className="flex flex-col gap-4">
      <header>
        <h2 className="text-lg font-semibold">应用</h2>
        <p className="text-sm text-muted-foreground">
          归属于这个项目的应用。⚠️ <strong>未确认关联的应用不在这里</strong> ——
          它们还没有归属，去「应用」页确认。
        </p>
      </header>

      <DataState
        loading={isPending}
        error={isError ? error : undefined}
        empty={records.length === 0}
        emptyText="这个项目还没有关联任何应用 —— 去「应用」页把发现出来的应用关联过来。"
        onRetry={() => void refetch()}
      >
        <ApplicationTable applications={records} />
      </DataState>

      <div className="flex items-center justify-between text-sm text-muted-foreground">
        <span>
          共 {data?.total ?? 0} 条，第 {pageNumber} 页
        </span>
        <div className="flex gap-2">
          <Button
            variant="outline"
            size="sm"
            disabled={pageNumber <= 1}
            onClick={() => setPageNumber((page) => Math.max(1, page - 1))}
          >
            上一页
          </Button>
          <Button
            variant="outline"
            size="sm"
            disabled={records.length < (data?.pageSize ?? 20)}
            onClick={() => setPageNumber((page) => page + 1)}
          >
            下一页
          </Button>
        </div>
      </div>
    </div>
  );
}
