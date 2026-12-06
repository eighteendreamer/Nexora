/**
 * 项目内用例列表页（`/projects/:projectId/testcases`）。
 *
 * ⚠️ **它挂在 M06 的 `ProjectLayout` 之下**，因此项目上下文来自父路由的
 * `:projectId`——本页**不自己取项目**，也不重复做项目角色校验
 * （那是 M06 的 `ProjectRoleGuard` 的职责，重复包裹会让「M06 改了规则、
 * M09 没改」这类分叉出现）。
 *
 * ⚠️ **项目不可见时后端返回 404 而不是空列表**：
 * 空列表会让用户把「这个项目不归你」读成「这个项目还没有用例」。
 * 因此本页把 404 渲染成明确的「不存在或无权访问」。
 */
import { useMemo, useState } from "react";
import { Link, useParams } from "react-router-dom";

import { usePermission } from "@/app/permissions/permission-context";
import { ListPagination } from "@/components/list-pagination";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { TestCaseFormDialog } from "../components/TestCaseFormDialog";
import { TestCaseDegradationNotice } from "../components/TestCaseDegradationNotice";
import { TestCaseStatusBadge } from "../components/TestCaseStatusBadge";
import { useCreateTestProject } from "../hooks/use-test-case-mutations";
import { useProjectTestCases } from "../hooks/use-test-cases";
import { useTestProjects } from "../hooks/use-test-projects";
import { TESTCASE_PERMISSIONS } from "../permissions";
import { formatDateTime } from "../lib/testcase-format";
import { TESTCASE_PATHS } from "../lib/testcase-paths";
import type { TestCaseStatus } from "../types";

/**
 * 项目内用例列表页。
 */
export function ProjectTestCaseListPage() {
  const params = useParams<{ projectId: string }>();
  const projectId = Number(params.projectId);
  const [keyword, setKeyword] = useState("");
  const [status, setStatus] = useState<"" | TestCaseStatus>("");
  const [pageNumber, setPageNumber] = useState(1);

  const query = useMemo(
    () => ({
      pageNumber,
      pageSize: 20,
      ...(status === "" ? {} : { status }),
      ...(keyword.trim() === "" ? {} : { keyword: keyword.trim() }),
    }),
    [pageNumber, status, keyword],
  );

  // ⚠️ 两个读请求都返回**完整信封**（第 99 轮起后端在这两个端点上带 degradations）
  const casesQuery = useProjectTestCases(projectId, query);
  const { isPending, isError } = casesQuery;
  const data = casesQuery.data?.data;
  const { can } = usePermission();
  const testProjects = useTestProjects(projectId, { pageNumber: 1, pageSize: 50 });
  const testProjectPage = testProjects.data?.data;

  // 两个请求的降级合并成一条提示：同一个依赖挂了不该弹两次
  const degradations = [
    ...(casesQuery.data?.degradations ?? []),
    ...(testProjects.data?.degradations ?? []),
  ];
  const [creatingUnder, setCreatingUnder] = useState<number | null>(null);
  const [createProjectOpen, setCreateProjectOpen] = useState(false);
  const [projectName, setProjectName] = useState("");
  const [projectDescription, setProjectDescription] = useState("");
  const [projectError, setProjectError] = useState<string | null>(null);
  const createTestProject = useCreateTestProject(projectId);

  const handleCreateTestProject = async () => {
    setProjectError(null);
    const trimmedName = projectName.trim();
    if (trimmedName === "") {
      setProjectError("请输入测试项目名称。");
      return;
    }
    try {
      await createTestProject.mutateAsync({
        name: trimmedName,
        description: projectDescription.trim() === "" ? null : projectDescription.trim(),
      });
      setProjectName("");
      setProjectDescription("");
      setCreateProjectOpen(false);
    } catch (cause) {
      setProjectError(cause instanceof Error ? cause.message : "创建测试项目失败");
    }
  };

  if (isError) {
    return (
      <p className="p-6 text-sm text-destructive" role="alert">
        项目不存在或无权访问。
      </p>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-xl font-semibold tracking-tight">测试用例</h1>
        <div className="flex flex-wrap items-end gap-2">
          {can(TESTCASE_PERMISSIONS.PROJECT_CREATE) && (
            <Button
              variant="outline"
              size="sm"
              onClick={() => {
                setProjectError(null);
                setCreateProjectOpen(true);
              }}
            >
              新建测试项目
            </Button>
          )}
          {/* 新建时必须先选一个测试项目——用例必然属于一个测试项目。
              这里让用户在已有测试项目里选一个，而不是替他猜。 */}
          {can(TESTCASE_PERMISSIONS.CREATE) &&
            testProjectPage &&
            testProjectPage.records.length > 0 && (
              <label className="grid gap-1 text-xs" htmlFor="create-test-project">
                新建到
                <select
                  id="create-test-project"
                  className="h-9 rounded-md border border-input bg-transparent px-3 text-sm"
                  value={creatingUnder === null ? "" : String(creatingUnder)}
                  onChange={(event) =>
                    setCreatingUnder(event.target.value === "" ? null : Number(event.target.value))
                  }
                >
                  <option value="">选择测试项目…</option>
                  {testProjectPage.records.map((testProject) => (
                    <option key={testProject.id} value={testProject.id}>
                      {testProject.name}
                    </option>
                  ))}
                </select>
              </label>
            )}
        </div>
      </header>

      {/* 降级条放在列表之前、与空态并列：降级时列表可能整批缺失（§6.3） */}
      <TestCaseDegradationNotice degradations={degradations} />

      {creatingUnder !== null && (
        <TestCaseFormDialog
          open
          onOpenChange={(open) => !open && setCreatingUnder(null)}
          testProjectId={creatingUnder}
        />
      )}

      <Dialog open={createProjectOpen} onOpenChange={setCreateProjectOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>新建测试项目</DialogTitle>
          </DialogHeader>
          <div className="grid gap-3">
            <div className="grid gap-1">
              <Label htmlFor="new-test-project-name">名称</Label>
              <Input
                id="new-test-project-name"
                value={projectName}
                onChange={(event) => setProjectName(event.target.value)}
                placeholder="例如：核心功能回归"
              />
            </div>
            <div className="grid gap-1">
              <Label htmlFor="new-test-project-desc">描述（可选）</Label>
              <Input
                id="new-test-project-desc"
                value={projectDescription}
                onChange={(event) => setProjectDescription(event.target.value)}
              />
            </div>
            {projectError && (
              <p className="text-sm text-destructive" role="alert">
                {projectError}
              </p>
            )}
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setCreateProjectOpen(false)}>
              取消
            </Button>
            <Button
              disabled={createTestProject.isPending}
              onClick={() => void handleCreateTestProject()}
            >
              创建
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* 测试项目入口：套件树与「按测试项目浏览」都在那一页上。
          没有它，`/test-projects/:id` 是一条**无法到达**的路由。 */}
      {testProjectPage && testProjectPage.records.length > 0 && (
        <div className="flex flex-col gap-1">
          <h2 className="text-sm font-semibold">按测试项目浏览</h2>
          <div className="flex flex-wrap gap-2">
            {testProjectPage.records.map((testProject) => (
              <Link
                key={testProject.id}
                to={TESTCASE_PATHS.testProjectDetail(testProject.id)}
                className="rounded border px-3 py-1 text-sm hover:bg-muted"
              >
                {testProject.name}
                <span className="ml-2 text-xs text-muted-foreground">
                  {testProject.caseCount} 条
                </span>
                {testProject.status === "ARCHIVED" && (
                  <span className="ml-2 text-xs text-muted-foreground">已归档</span>
                )}
              </Link>
            ))}
          </div>
        </div>
      )}

      <div className="flex flex-wrap gap-2">
        <Input
          className="max-w-xs"
          placeholder="按标题搜索"
          value={keyword}
          onChange={(event) => {
            setKeyword(event.target.value);
            setPageNumber(1);
          }}
        />
        <select
          className="h-9 rounded-md border border-input bg-transparent px-3 text-sm"
          value={status}
          onChange={(event) => {
            setStatus(event.target.value as "" | TestCaseStatus);
            setPageNumber(1);
          }}
        >
          <option value="">全部状态</option>
          <option value="DRAFT">草稿</option>
          <option value="ACTIVE">生效</option>
          <option value="DEPRECATED">已过时</option>
          <option value="ARCHIVED">已归档</option>
        </select>
      </div>

      {isPending && <p className="text-sm text-muted-foreground">加载中…</p>}

      {data && data.records.length === 0 && (
        <p className="text-sm text-muted-foreground">暂无用例</p>
      )}

      {data && data.records.length > 0 && (
        <>
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead className="w-32">编码</TableHead>
                <TableHead>标题</TableHead>
                <TableHead className="w-24">状态</TableHead>
                <TableHead className="w-40">测试项目</TableHead>
                <TableHead className="w-40">更新时间</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {data.records.map((testCase) => (
                <TableRow key={testCase.id}>
                  <TableCell className="font-mono text-xs">{testCase.code}</TableCell>
                  <TableCell>
                    <Link className="hover:underline" to={TESTCASE_PATHS.caseDetail(testCase.id)}>
                      {testCase.title}
                    </Link>
                  </TableCell>
                  <TableCell>
                    <TestCaseStatusBadge status={testCase.status} />
                  </TableCell>
                  <TableCell>{testCase.testProjectName ?? "—"}</TableCell>
                  <TableCell className="text-xs text-muted-foreground">
                    {formatDateTime(testCase.updatedAt)}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
          <ListPagination
            page={pageNumber}
            pageSize={data.pageSize}
            total={data.total}
            onChange={setPageNumber}
            loading={isPending}
          />
        </>
      )}
    </div>
  );
}
