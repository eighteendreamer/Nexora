/**
 * 用例池页（`/testcases`）——本模块的入口页。
 *
 * ## 为什么「池」是本模块的入口而不是「先选项目」
 *
 * `01-module-design.md` §4.3：测试用例的自然入口是<strong>池视图</strong>
 * （跨项目，按可见性收窄）。理由与 M08 的任务池相同：
 * 「我今天要看/改哪些用例」通常<strong>不先选项目</strong>——
 * 先选项目会让「跨项目找一条用例」变成 N 次操作。
 *
 * ## 三个列表入口在这里只用了池视图
 *
 * 项目内视图（`/projects/:id/testcases`）与测试项目内视图
 * （`/test-projects/:id/test-cases`）由 {@link TESTCASE_PROJECT_ROUTES}
 * 贡献给 M06 的项目容器——它们**必须**挂在 `ProjectLayout` 之下，
 * 否则拿不到项目上下文与归档横幅。
 */
import { useMemo, useState } from "react";
import { Link } from "react-router-dom";

import { Input } from "@/components/ui/input";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { useQueryErrorToast } from "@/lib/use-error-toast";

import { TestCaseStatusBadge } from "../components/TestCaseStatusBadge";
import { TestCaseDegradationNotice } from "../components/TestCaseDegradationNotice";
import { usePoolTestCases } from "../hooks/use-test-cases";
import { formatDateTime } from "../lib/testcase-format";
import { TESTCASE_PATHS } from "../lib/testcase-paths";
import type { TestCaseStatus } from "../types";

/** 状态筛选项（**单值**——后端不接受多值）。 */
const STATUS_OPTIONS: Array<{ value: "" | TestCaseStatus; label: string }> = [
  { value: "", label: "全部状态" },
  { value: "DRAFT", label: "草稿" },
  { value: "ACTIVE", label: "生效" },
  { value: "DEPRECATED", label: "已过时" },
  { value: "ARCHIVED", label: "已归档" },
];

/**
 * 用例池页。
 */
export function TestCasePoolPage() {
  const [keyword, setKeyword] = useState("");
  const [status, setStatus] = useState<"" | TestCaseStatus>("");
  const [testProjectId, setTestProjectId] = useState("");
  const [testSuiteId, setTestSuiteId] = useState("");
  const [requirementId, setRequirementId] = useState("");
  const [selectedIds, setSelectedIds] = useState<Set<number>>(new Set());
  const [pageNumber, setPageNumber] = useState(1);

  const query = useMemo(
    () => ({
      pageNumber,
      pageSize: 20,
      ...(status === "" ? {} : { status }),
      ...(keyword.trim() === "" ? {} : { keyword: keyword.trim() }),
      ...(testProjectId.trim() === "" ? {} : { testProjectId: Number(testProjectId) }),
      ...(testSuiteId.trim() === "" ? {} : { testSuiteId: Number(testSuiteId) }),
      ...(requirementId.trim() === "" ? {} : { requirementId: Number(requirementId) }),
    }),
    [pageNumber, status, keyword, testProjectId, testSuiteId, requirementId],
  );

  // ⚠️ hook 返回的是**完整信封**（`data` + `degradations`）：第 99 轮起后端在
  //    9 个读端点上都会带降级记录，用 `api.get` 会在客户端这一层把它丢掉。
  const poolQuery = usePoolTestCases(query);
  const { isPending } = poolQuery;
  const data = poolQuery.data?.data;
  const degradations = poolQuery.data?.degradations;

  // 失败提示走 toast（常驻），列表区只有数据本身
  useQueryErrorToast(
    poolQuery,
    (error) => `加载失败：${error instanceof Error ? error.message : "未知错误"}`,
  );

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-xl font-semibold tracking-tight">测试用例</h1>
      </header>

      <div className="flex flex-wrap gap-2">
        <Input
          className="max-w-xs"
          placeholder="按标题搜索"
          value={keyword}
          onChange={(event) => {
            setKeyword(event.target.value);
            setSelectedIds(new Set());
            setPageNumber(1);
          }}
        />
        <Input
          className="w-40"
          type="number"
          min="1"
          placeholder="测试项目 ID"
          value={testProjectId}
          onChange={(event) => {
            setTestProjectId(event.target.value);
            setPageNumber(1);
            setSelectedIds(new Set());
          }}
        />
        <Input
          className="w-40"
          type="number"
          min="1"
          placeholder="测试套件 ID"
          value={testSuiteId}
          onChange={(event) => {
            setTestSuiteId(event.target.value);
            setPageNumber(1);
            setSelectedIds(new Set());
          }}
        />
        <Input
          className="w-40"
          type="number"
          min="1"
          placeholder="需求 ID"
          value={requirementId}
          onChange={(event) => {
            setRequirementId(event.target.value);
            setPageNumber(1);
            setSelectedIds(new Set());
          }}
        />
        <select
          className="h-9 rounded-md border border-input bg-transparent px-3 text-sm"
          value={status}
          onChange={(event) => {
            setStatus(event.target.value as "" | TestCaseStatus);
            setSelectedIds(new Set());
            setPageNumber(1);
          }}
        >
          {STATUS_OPTIONS.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>
      </div>

      {isPending && <p className="text-sm text-muted-foreground">加载中…</p>}

      {/* 降级条必须与空态**并列**渲染：M06 不可用时列表是「空 + degradations」，
          只渲染空态会让用户以为用例丢了（§6.3） */}
      <TestCaseDegradationNotice degradations={degradations} />

      {data && data.records.length === 0 && (
        <p className="text-sm text-muted-foreground">没有符合条件的用例</p>
      )}

      {data && data.records.length > 0 && (
        <>
          <p className="text-sm text-muted-foreground">当前页已选择 {selectedIds.size} 条用例</p>
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead className="w-12">
                  <input
                    aria-label="选择当前页全部用例"
                    type="checkbox"
                    checked={data.records.every((testCase) => selectedIds.has(testCase.id))}
                    onChange={(event) => {
                      setSelectedIds((current) => {
                        const next = new Set(current);
                        data.records.forEach((testCase) =>
                          event.target.checked ? next.add(testCase.id) : next.delete(testCase.id),
                        );
                        return next;
                      });
                    }}
                  />
                </TableHead>
                <TableHead className="w-32">编码</TableHead>
                <TableHead>标题</TableHead>
                <TableHead className="w-24">状态</TableHead>
                <TableHead className="w-24">优先级</TableHead>
                <TableHead className="w-40">测试项目</TableHead>
                <TableHead className="w-40">更新时间</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {data.records.map((testCase) => (
                <TableRow key={testCase.id}>
                  <TableCell>
                    <input
                      aria-label={`选择用例 ${testCase.code}`}
                      type="checkbox"
                      checked={selectedIds.has(testCase.id)}
                      onChange={(event) => {
                        setSelectedIds((current) => {
                          const next = new Set(current);
                          if (event.target.checked) next.add(testCase.id);
                          else next.delete(testCase.id);
                          return next;
                        });
                      }}
                    />
                  </TableCell>
                  <TableCell className="font-mono text-xs">{testCase.code}</TableCell>
                  <TableCell>
                    <Link className="hover:underline" to={TESTCASE_PATHS.caseDetail(testCase.id)}>
                      {testCase.title}
                    </Link>
                  </TableCell>
                  <TableCell>
                    <TestCaseStatusBadge status={testCase.status} />
                  </TableCell>
                  <TableCell>{testCase.priorityLabel ?? "—"}</TableCell>
                  <TableCell>{testCase.testProjectName ?? "—"}</TableCell>
                  <TableCell className="text-xs text-muted-foreground">
                    {formatDateTime(testCase.updatedAt)}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>

          <div className="flex items-center justify-between text-sm">
            <span className="text-muted-foreground">
              共 {data.total} 条，第 {data.page} 页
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
                disabled={pageNumber * data.pageSize >= data.total}
                onClick={() => setPageNumber((page) => page + 1)}
              >
                下一页
              </button>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
