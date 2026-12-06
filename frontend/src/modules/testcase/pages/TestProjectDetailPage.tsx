/**
 * 测试项目详情页（`/test-projects/:testProjectId`）。
 *
 * ## 布局：左侧套件树 + 右侧用例列表
 *
 * 这是「按测试项目浏览用例」的自然形态：
 *
 * | 区域 | 数据来源 |
 * |---|---|
 * | 顶部 | `GET /test-projects/{id}`（名称 / 状态 / 计数 / `version`） |
 * | 左栏 | `GET /test-projects/{id}/test-suites/tree`（**一次请求拿整棵树**） |
 * | 右栏 | `GET /test-projects/{id}/test-cases`（按选中的套件筛选） |
 *
 * ## ⚠️ 选中「未分组」时**不能**用 `testSuiteId` 筛
 *
 * 后端的 `ungrouped` 是一个**独立参数**，与 `testSuiteId` **互斥**：
 * 传 `testSuiteId: null` 的语义是「不筛」而不是「筛出未分组的」——
 * 后者需要 `ungrouped: true`。把两者混起来会让「未分组」显示成「全部用例」，
 * 而**不报错**。
 */
import { useState } from "react";
import { Link, useParams } from "react-router-dom";

import { Button } from "@/components/ui/button";
import { usePermission } from "@/app/permissions/permission-context";

import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { TestCaseFormDialog } from "../components/TestCaseFormDialog";
import { TestCaseStatusBadge } from "../components/TestCaseStatusBadge";
import { TestCaseDegradationNotice } from "../components/TestCaseDegradationNotice";
import { TestSuiteTree, type SuiteSelection } from "../components/TestSuiteTree";
import { useTestProjectTestCases } from "../hooks/use-test-cases";
import { useTestProject } from "../hooks/use-test-projects";
import { formatDateTime } from "../lib/testcase-format";
import { TESTCASE_PATHS } from "../lib/testcase-paths";
import { TESTCASE_PERMISSIONS } from "../permissions";

/**
 * 测试项目详情页。
 */
export function TestProjectDetailPage() {
  const params = useParams<{ testProjectId: string }>();
  const testProjectId = Number(params.testProjectId);

  const { can } = usePermission();
  const [selection, setSelection] = useState<SuiteSelection>(undefined);
  const [pageNumber, setPageNumber] = useState(1);
  const [creating, setCreating] = useState(false);

  const testProject = useTestProject(testProjectId);

  /**
   * 把「选中状态」翻译成查询参数。
   *
   * ⚠️ 三个分支的语义**互不相同**（见文件头注释）：
   * - `undefined`：不筛套件（全部）
   * - `null`：**只看未分组**（必须用 `ungrouped: true`，不能靠 `testSuiteId: null`）
   * - 数字：看该套件下的用例
   */
  const listQuery = {
    pageNumber,
    pageSize: 20,
    ...(selection === undefined
      ? {}
      : selection === null
        ? { ungrouped: true }
        : { testSuiteId: selection }),
  };

  const cases = useTestProjectTestCases(testProjectId, listQuery);

  // ⚠️ 两个读请求都返回**完整信封**（第 99 轮起后端在这两个端点上带 degradations）
  const testProjectDetail = testProject.data?.data;
  const casePage = cases.data?.data;
  const degradations = [
    ...(testProject.data?.degradations ?? []),
    ...(cases.data?.degradations ?? []),
  ];

  if (testProject.isError) {
    return (
      <p className="p-6 text-sm text-destructive" role="alert">
        测试项目不存在或无权访问。
      </p>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-col gap-1">
        <div className="flex items-center gap-2">
          <h1 className="text-xl font-semibold tracking-tight">
            {testProjectDetail?.name ?? "加载中…"}
          </h1>
          {testProjectDetail && (
            <span className="text-xs text-muted-foreground">
              {testProjectDetail.status === "ARCHIVED" ? "已归档" : "进行中"} ·{" "}
              {testProjectDetail.caseCount} 条用例 · {testProjectDetail.suiteCount} 个套件
            </span>
          )}
        </div>
        {testProjectDetail?.description && (
          <p className="text-sm text-muted-foreground">{testProjectDetail.description}</p>
        )}
        {testProjectDetail?.status === "ARCHIVED" && (
          <p className="rounded border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
            该测试项目已归档，其下的用例<strong>只能查看不能修改</strong>。
          </p>
        )}
      </header>

      <div className="grid gap-6 md:grid-cols-[16rem_1fr]">
        <aside className="flex flex-col gap-2">
          <h2 className="text-sm font-semibold">套件</h2>
          <TestSuiteTree
            testProjectId={testProjectId}
            selected={selection}
            onSelect={(next) => {
              setSelection(next);
              setPageNumber(1);
            }}
          />
        </aside>

        <section className="flex flex-col gap-2">
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-semibold">
              用例
              {selection === null && "（未分组）"}
              {typeof selection === "number" && "（当前套件）"}
            </h2>
            {/* 新建时把当前选中的套件作为默认归属；
                选「全部」时默认未分组（`null`） */}
            {can(TESTCASE_PERMISSIONS.CREATE) && (
              <Button size="sm" onClick={() => setCreating(true)}>
                新建用例
              </Button>
            )}
          </div>

          <TestCaseFormDialog
            open={creating}
            onOpenChange={setCreating}
            testProjectId={testProjectId}
            testSuiteId={typeof selection === "number" ? selection : null}
          />

          {cases.isPending && <p className="text-sm text-muted-foreground">加载中…</p>}
          {cases.isError && (
            <p className="text-sm text-destructive" role="alert">
              用例列表加载失败。
            </p>
          )}
          {/* 降级条与空态并列：降级时列表可能整批缺失（§6.3） */}
          <TestCaseDegradationNotice degradations={degradations} />

          {casePage && casePage.records.length === 0 && (
            <p className="text-sm text-muted-foreground">暂无用例</p>
          )}

          {casePage && casePage.records.length > 0 && (
            <>
              <Table>
                <TableHeader>
                  <TableRow>
                    <TableHead className="w-32">编码</TableHead>
                    <TableHead>标题</TableHead>
                    <TableHead className="w-24">状态</TableHead>
                    <TableHead className="w-24">优先级</TableHead>
                    <TableHead className="w-40">更新时间</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {casePage.records.map((testCase) => (
                    <TableRow key={testCase.id}>
                      <TableCell className="font-mono text-xs">{testCase.code}</TableCell>
                      <TableCell>
                        <Link
                          className="hover:underline"
                          to={TESTCASE_PATHS.caseDetail(testCase.id)}
                        >
                          {testCase.title}
                        </Link>
                      </TableCell>
                      <TableCell>
                        <TestCaseStatusBadge status={testCase.status} />
                      </TableCell>
                      <TableCell>{testCase.priorityLabel ?? "—"}</TableCell>
                      <TableCell className="text-xs text-muted-foreground">
                        {formatDateTime(testCase.updatedAt)}
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>

              <div className="flex items-center justify-between text-sm">
                <span className="text-muted-foreground">
                  共 {casePage.total} 条，第 {casePage.page} 页
                </span>
                <div className="flex gap-2">
                  <button
                    type="button"
                    className="rounded border px-3 py-1 disabled:opacity-50"
                    disabled={pageNumber <= 1}
                    onClick={() => setPageNumber((page) => Math.max(1, page - 1))}
                  >
                    上一页
                  </button>
                  <button
                    type="button"
                    className="rounded border px-3 py-1 disabled:opacity-50"
                    disabled={pageNumber * casePage.pageSize >= casePage.total}
                    onClick={() => setPageNumber((page) => page + 1)}
                  >
                    下一页
                  </button>
                </div>
              </div>
            </>
          )}
        </section>
      </div>
    </div>
  );
}
