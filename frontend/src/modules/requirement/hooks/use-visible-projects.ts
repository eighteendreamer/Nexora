/**
 * 可见项目列表（供「项目」筛选器、项目选择器与模板作用域选择器使用）。
 *
 * ## 复用 M06 的接口与缓存
 *
 * 复用 `@/modules/project/hooks/use-projects` 的 `useProjectList`：
 * 它是**只读**的查询封装，复用让「可见项目怎么取」只有一份实现，
 * 并且**共享同一份缓存**（用户先访问过项目列表时，这里不会再发一次请求）。
 *
 * ## 「只列可见项目」是硬要求
 *
 * `07-ui-pages.md` §4.1 明确要求项目选择器「**只列可见项目**」。
 * 直接让用户手输项目 id 是不可用的：输入一个不可见的 id 会得到 404，
 * 而用户无法区分「输错了」与「没权限」。
 *
 * `GET /projects` 的可见范围由后端按数据范围计算，前端**不做任何过滤**
 * ——重复判定只会引入「前端看得见、后端 404」这类不一致。
 *
 * ## 为什么只取第一页（100 条）
 *
 * 这是筛选器 / 选择器的候选集，不是「项目列表页」。取 100 条（后端上限）
 * 覆盖绝大多数租户；超过时界面显示提示「可见项目超过 100 个，请用关键字
 * 缩小范围」——**不静默截断**，否则用户会以为某些项目不存在。
 * 需要看全部项目时走 `/projects`（M06 的分页列表）。
 */
import { useProjectList } from "@/modules/project/hooks/use-projects";
import type { ProjectListItem } from "@/modules/project/types";

/** 选择器候选集的上限（后端 `pageSize` 上限 100）。 */
export const VISIBLE_PROJECT_LIMIT = 100;

/** {@link useVisibleProjects} 的返回值。 */
export interface VisibleProjects {
  projects: ProjectListItem[];
  /** 是否仍在加载。 */
  isLoading: boolean;
  /** 失败原因。 */
  error: unknown;
  /** 可见项目数是否**可能**超过候选集上限（用于提示，不用于拦截）。 */
  possiblyTruncated: boolean;
}

/**
 * 读取可见项目（只看 `ACTIVE`）。
 *
 * **不含归档项目**：归档项目不能写需求（后端 409 `REQUIREMENT_PROJECT_ARCHIVED`），
 * 因此不把它放进「新建需求」的项目选择器里——那会引导用户走进一个必然失败的路径。
 * 后端把 `null` 与 `ALL` 都归一为 `ACTIVE`（M06 的已知实现），因此这里显式传 `ACTIVE`。
 */
export function useVisibleProjects(): VisibleProjects {
  const query = useProjectList({
    status: "ACTIVE",
    page: 1,
    pageSize: VISIBLE_PROJECT_LIMIT,
  });

  // ⚠️ `useProjectList` 返回的是**信封**（M06 的列表接口带 `degradations`），
  //    取数据要 `.data`。少写一层不会报错，只会让选择器**永远是空的**。
  const projects = query.data?.data?.records ?? [];
  const total = query.data?.data?.total ?? 0;

  return {
    projects,
    isLoading: query.isLoading,
    error: query.error,
    possiblyTruncated: total > projects.length,
  };
}
