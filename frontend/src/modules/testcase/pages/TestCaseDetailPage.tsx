/**
 * 用例详情页（`/test-cases/:testCaseId`）。
 *
 * ## 正文只在这里出现
 *
 * `04-api-contract.md` §4.4：**本页是唯一显示用例正文的界面**
 * （描述 / 前置条件 / 预期结果 / 步骤内容）。列表页不承载内容——
 * 把正文放进列表项会让列表接口成为一条**无校验的正文读取路径**。
 *
 * ## 动作按钮由 `allowedActions` + 权限点共同驱动
 *
 * 见 {@link TestCaseActionButtons} 的说明。本页只负责把它渲染在头部。
 */
import { useState } from "react";
import { useParams } from "react-router-dom";

import { usePermission } from "@/app/permissions/permission-context";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";

import { TestCaseActionButtons } from "../components/TestCaseActionButtons";
import { TestCaseDegradationNotice } from "../components/TestCaseDegradationNotice";
import { TestCaseAttachmentList } from "../components/TestCaseAttachmentList";
import { TestCaseFormDialog } from "../components/TestCaseFormDialog";
import { TestCaseLinkEditor } from "../components/TestCaseLinkEditor";
import { TestCaseLinkPanel } from "../components/TestCaseLinkPanel";
import { TestCaseStatusBadge } from "../components/TestCaseStatusBadge";
import { TestCaseStepEditor } from "../components/TestCaseStepEditor";
import { TestCaseTagEditor } from "../components/TestCaseTagEditor";
import { useTestCaseDetail } from "../hooks/use-test-cases";
import {
  useTestCaseAttachments,
  useTestCaseChangeLogs,
  useTestCaseLinks,
  useTestCaseVersions,
} from "../hooks/use-test-case-history";
import { describeChange, formatDateTime } from "../lib/testcase-format";
import { isActionAllowed } from "../lib/testcase-status-flow";
import { TESTCASE_PERMISSIONS } from "../permissions";
import { TEST_CASE_AUTOMATION_LABELS, TEST_CASE_TYPE_LABELS } from "../types";

/**
 * 用例详情页。
 */
export function TestCaseDetailPage() {
  const params = useParams<{ testCaseId: string }>();
  const testCaseId = Number(params.testCaseId);
  const { can } = usePermission();
  // ⚠️ 详情 hook 返回**完整信封**：后端在 `GET /test-cases/{id}` 上带 degradations
  //    （M02 姓名 / M07 需求标题 / M08 任务标题），用 api.get 会在客户端丢掉。
  const detailQuery = useTestCaseDetail(testCaseId);
  const { isPending, isError, error } = detailQuery;
  const data = detailQuery.data?.data;
  const degradations = detailQuery.data?.degradations;

  const [showHistory, setShowHistory] = useState(false);
  const [editing, setEditing] = useState(false);
  /**
   * 是否可写（由后端的 `allowedActions` 决定）。
   *
   * ⚠️ **它不含权限判定**——后端返回的是「当前状态下业务上允许什么」。
   * 权限由路由上的 `RequirePermission` 与后端的 `@RequiresPermission` 拦。
   * 两者都不能省（见 `TestCaseActionButtons` 的说明）。
   */
  const writable =
    isActionAllowed(data?.allowedActions, "update") && can(TESTCASE_PERMISSIONS.UPDATE);
  const versions = useTestCaseVersions(testCaseId, { pageNumber: 1, pageSize: 20 });
  const changeLogs = useTestCaseChangeLogs(testCaseId, { pageNumber: 1, pageSize: 20 });
  const links = useTestCaseLinks(testCaseId);
  const attachments = useTestCaseAttachments(testCaseId);

  if (isPending) {
    return <p className="p-6 text-sm text-muted-foreground">加载中…</p>;
  }
  if (isError || !data) {
    return (
      <p className="p-6 text-sm text-destructive" role="alert">
        {/* ⚠️ 后端对「不存在」与「不可见」都返回 404，前端**不区分**它们——
            区分会泄露「这条用例存在」这一事实 */}
        用例不存在或无权访问。
        {error instanceof Error && (
          <span className="ml-2 text-muted-foreground">{error.message}</span>
        )}
      </p>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-wrap items-start justify-between gap-4">
        <div className="flex flex-col gap-1">
          <div className="flex items-center gap-2">
            <span className="font-mono text-xs text-muted-foreground">{data.code}</span>
            <TestCaseStatusBadge status={data.status} />
            {data.priorityLabel && (
              <span className="text-xs text-muted-foreground">{data.priorityLabel}</span>
            )}
            <span className="rounded border px-1.5 py-0.5 text-xs text-muted-foreground">
              {data.caseType ? (TEST_CASE_TYPE_LABELS[data.caseType] ?? data.caseType) : "功能测试"}
            </span>
            <span className="rounded border px-1.5 py-0.5 text-xs text-muted-foreground">
              {data.automationStatus
                ? (TEST_CASE_AUTOMATION_LABELS[data.automationStatus] ?? data.automationStatus)
                : "手工执行"}
            </span>
          </div>
          <h1 className="text-xl font-semibold tracking-tight">{data.title}</h1>
          <p className="text-xs text-muted-foreground">
            {data.testProjectName ?? "—"}
            {data.testSuiteName ? ` / ${data.testSuiteName}` : " / 未分组"}
            {` · 版本 ${data.versionNo}`}
          </p>
        </div>
        <div className="flex flex-col gap-2">
          <TestCaseActionButtons testCase={data} />
          {/* 「编辑」由 allowedActions 决定是否显示（后端按状态机算），
              而权限点决定「用户有没有权限点」——两者都要判 */}
          {writable && (
            <Button variant="outline" size="sm" onClick={() => setEditing(true)}>
              编辑基本信息
            </Button>
          )}
        </div>
      </header>

      <TestCaseFormDialog
        open={editing}
        onOpenChange={setEditing}
        testProjectId={data.testProjectId}
        existing={data}
      />

      {/* 降级条：姓名 / 需求标题 / 任务标题退回标识时，用户要能知道「为什么这列是数字」 */}
      <TestCaseDegradationNotice degradations={degradations} />

      <Separator />

      <section className="grid gap-3">
        <Field label="描述" value={data.description} />
        <Field label="前置条件" value={data.precondition} />
        <Field label="预期结果" value={data.expectedResult} />
      </section>

      <Separator />

      <section className="flex flex-col gap-2">
        <h2 className="text-sm font-semibold">测试步骤（{data.steps.total} 步）</h2>
        <TestCaseStepEditor
          key={`${data.id}-${data.version}`}
          testCaseId={data.id}
          version={data.version}
          steps={data.steps.items}
          disabled={!writable}
        />
      </section>

      <Separator />

      <section className="flex flex-col gap-2">
        <h2 className="text-sm font-semibold">跨模块关联</h2>
        <TestCaseLinkPanel
          testCaseId={data.id}
          projectId={data.projectId}
          version={data.version}
          requirementId={data.requirementId}
          requirementTitle={data.requirementTitle}
          taskId={data.taskId}
          taskTitle={data.taskTitle}
          disabled={!writable}
        />
      </section>

      <Separator />

      <section className="flex flex-col gap-2">
        <h2 className="text-sm font-semibold">标签</h2>
        <TestCaseTagEditor
          key={`${data.id}-${data.version}`}
          testCaseId={data.id}
          projectId={data.projectId}
          version={data.version}
          labelIds={data.labelIds}
          disabled={!writable}
        />
      </section>

      <Separator />

      <section className="flex flex-col gap-2">
        <h2 className="text-sm font-semibold">外部链接</h2>
        {links.isPending && <p className="text-sm text-muted-foreground">加载中…</p>}
        {links.data && (
          <TestCaseLinkEditor
            key={`${data.id}-${data.version}`}
            testCaseId={data.id}
            version={data.version}
            links={links.data}
            disabled={!writable}
          />
        )}
      </section>

      <Separator />

      <section className="flex flex-col gap-2">
        <h2 className="text-sm font-semibold">附件</h2>
        {attachments.isPending && <p className="text-sm text-muted-foreground">加载中…</p>}
        {attachments.data && (
          <TestCaseAttachmentList
            testCaseId={data.id}
            attachments={attachments.data}
            disabled={!writable}
          />
        )}
      </section>

      <Separator />

      <section className="flex flex-col gap-2">
        <button
          type="button"
          className="self-start rounded border px-3 py-1 text-sm"
          onClick={() => setShowHistory((value) => !value)}
        >
          {showHistory ? "收起历史" : "展开历史（版本 / 变更记录）"}
        </button>

        {showHistory && (
          <div className="grid gap-4 md:grid-cols-2">
            <div>
              <h3 className="mb-2 text-sm font-semibold">版本历史</h3>
              {versions.isPending && <p className="text-sm text-muted-foreground">加载中…</p>}
              {versions.data?.data.records.length === 0 && (
                <p className="text-sm text-muted-foreground">暂无版本快照</p>
              )}
              <ul className="flex flex-col gap-1 text-sm">
                {versions.data?.data.records.map((version) => (
                  <li key={version.versionNo} className="flex flex-col">
                    <span>
                      v{version.versionNo} · {version.changeSummary ?? "（无摘要）"}
                    </span>
                    <span className="text-xs text-muted-foreground">
                      {formatDateTime(version.createdAt)}
                      {version.createdByName ? ` · ${version.createdByName}` : ""}
                    </span>
                  </li>
                ))}
              </ul>
            </div>

            <div>
              <h3 className="mb-2 text-sm font-semibold">变更记录</h3>
              {changeLogs.isPending && <p className="text-sm text-muted-foreground">加载中…</p>}
              <ul className="flex flex-col gap-1 text-sm">
                {changeLogs.data?.data.records.map((log, index) => (
                  <li key={`${log.createdAt}-${index}`} className="flex flex-col">
                    <span>
                      {describeChange(log.changeType, log.fieldName, log.oldValue, log.newValue)}
                    </span>
                    <span className="text-xs text-muted-foreground">
                      {formatDateTime(log.createdAt)}
                      {log.createdByName ? ` · ${log.createdByName}` : ""}
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          </div>
        )}
      </section>
    </div>
  );
}

/**
 * 一个只读字段（值为空时显示「—」而不是留白）。
 *
 * @param props.label 字段名
 * @param props.value 字段值，可为 `null`
 */
function Field({ label, value }: { label: string; value: string | null }) {
  return (
    <div className="grid grid-cols-[6rem_1fr] gap-2 text-sm">
      <span className="text-muted-foreground">{label}</span>
      <span className="whitespace-pre-wrap">{value ?? "—"}</span>
    </div>
  );
}
