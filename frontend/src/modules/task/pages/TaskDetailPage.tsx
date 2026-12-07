import { ArrowLeft, History, Link2, Move, UserCog } from "lucide-react";
import { useMemo, useState, type ReactNode } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { useProjectDetail } from "@/modules/project/hooks/use-project";
import { useCycleList } from "@/modules/project/hooks/use-project-cycles";

import { TaskActionButtons } from "../components/TaskActionButtons";
import { TaskAssignDialog } from "../components/TaskAssignDialog";
import { TaskAttachmentList } from "../components/TaskAttachmentList";
import { TaskChangeLogList } from "../components/TaskChangeLogList";
import { TaskChildrenPanel } from "../components/TaskChildrenPanel";
import { TaskCode } from "../components/TaskCode";
import { TaskCommentList } from "../components/TaskCommentList";
import { TaskCustomFieldPanel } from "../components/TaskCustomFieldPanel";
import { TaskDegradationNotice } from "../components/TaskDegradationNotice";
import { TaskErrorState } from "../components/TaskErrorState";
import { TaskFormDialog } from "../components/TaskFormDialog";
import { TaskLinkPanel } from "../components/TaskLinkPanel";
import { TaskMoveDialog } from "../components/TaskMoveDialog";
import { TaskPriorityBadge } from "../components/TaskPriorityBadge";
import { TaskRoleGuard } from "../components/TaskRoleGuard";
import { TaskSkeleton } from "../components/TaskSkeleton";
import { TaskStatusBadge } from "../components/TaskStatusBadge";
import { TaskTypeBadge } from "../components/TaskTypeBadge";
import { TaskTypeChangeDialog } from "../components/TaskTypeChangeDialog";
import { TaskWorkLogPanel } from "../components/TaskWorkLogPanel";
import { useCurrentEmployeeId } from "../hooks/use-current-employee";
import { useTaskPriorities } from "../hooks/use-task-priorities";
import { useTaskDetail } from "../hooks/use-task";
import {
  displayEmployeeName,
  formatDateTime,
  formatHoursWithUnit,
  formatLocalDate,
  parsePathIds,
} from "../lib/task-format";
import { TASK_PERMISSIONS } from "../permissions";
import { isReadOnlyTaskStatus } from "../types";

/**
 * 任务详情 `/tasks/:taskId`（**本模块最核心的页面**；缺陷详情也是它）。
 *
 * 对应 `07-ui-pages.md` §4.2。
 *
 * ## 一次详情请求，七个标签共用
 *
 * 页面只发**一次** `GET /tasks/{taskId}`。子资源（评论 / 附件 / 工时 / 变更记录）
 * 各自在**被激活时**才请求自己的接口。这不只是为了少发请求：若每个标签都自己
 * 拉一次详情，七个标签会看到**七个不同的 `version`**，而 `version` 是乐观锁的
 * 依据——「在评论标签停留后去点完成」就会因为拿着旧版本号而 409。
 *
 * ## ★ 动作按钮由 `allowedActions` 驱动，其余写入口走「权限点 + 角色 + 状态」
 *
 * `07-ui-pages.md` §7.1 的三层判定是 **AND**：
 *
 * | 层 | 表达方式 | 用在哪 |
 * |---|---|---|
 * | ① 权限点 | `Can` / `RequirePermission` | 全部 |
 * | ② 项目角色 | `TaskRoleGuard`（含 `governor`，**O-25**） | 全部 |
 * | ③ 状态 | **`allowedActions`**（后端算） | **状态流转**（`TaskActionButtons`） |
 * | ③ 状态 | 显式条件（`readOnly` / `status !== "TODO"` / `!projectWritable`） | **非流转写操作** |
 *
 * 最后一行的存在理由：`allowedActions` **只表达 9 个状态流转动作**，而
 * 「编辑基本信息」「变更类型」「分配负责人」「移动」是**另外的端点**，它们
 * 各自的**前置条件**不在 `allowedActions` 里。这些前置条件逐条核对了后端：
 *
 * | 入口 | 后端前置条件 | 本页的禁用条件 |
 * |---|---|---|
 * | 编辑基本信息 | `Task.update` → `requireNotReadOnly("更新基本信息")` | `readOnly` |
 * | 变更类型 | `Task.update` → **`status != TODO` 即 409** `TASK_TYPE_CHANGE_NOT_ALLOWED` | `status !== "TODO"` |
 * | 分配负责人 | 走同一个 `Task.update`（`FIELD_ASSIGNEE_EMPLOYEE_ID`）→ 同样 `requireNotReadOnly` | `readOnly` |
 * | 移动 | `Task.move` → `requireNotReadOnly("移动任务")` | `readOnly` |
 * | 关联需求 / 标签 | `TaskLinkCommandService` → `requireNotReadOnly` | `readOnly` |
 * | 自定义字段 | **无** `requireNotReadOnly`（逐字核对命令服务） | 只受归档影响 |
 *
 * **归档（`projectWritable = false`）**由 `TaskAccessGuard` 统一拦在所有写命令之前，
 * 因此它把上面全部入口一并禁用。**注意**：`projectWritable` 在
 * `TaskActionButtons` 里**只用于解释、不用于判定**（§4.2.1 的例外条款），
 * 这里用它是因为这些入口**没有** `allowedActions` 可依据——两处的判据不同，
 * 不是不一致。
 *
 * ## 「变更类型」为什么必须提前禁用（而不是让用户填完再被拒）
 *
 * 后端只允许 `TODO` 状态变更类型，而 `TODO` 是**入口状态**：
 * 状态一旦离开 `TODO` 就再也回不去（`start` 是单向的，`reopen` 只回
 * `REOPENED`）。因此「改类型」对一个非 `TODO` 的任务是一个**死路**——
 * 用户没有任何办法让它变得可行。此时渲染一个可点的按钮、让他走完两步确认
 * 再收到 409，是纯粹的浪费。
 *
 * ## 标签数 / 评论数 / 附件数 / 子任务数**不需要额外请求**
 *
 * `TaskDetailResponse` 已带 `childCount` / `commentCount` / `attachmentCount`，
 * 而 `requirements` / `labels` 已内联。因此标签上的计数**立刻可用**。
 * 工时与变更记录**没有**对应的计数字段——本页**不为一个数字**再发两个请求
 * （多一条读路径就多一处不一致，§14 D46），因此这两个标签不显示计数。
 *
 * ## 关联与标签只在「关联」标签里编辑
 *
 * 设计稿把「标签」画在详情区、把「关联需求」画成独立标签；而
 * `TaskLinkPanel` 把两者放在一起（后端用**一个** `task:link:manage` 覆盖
 * 四个端点，决策 D65）。本页**照组件的边界组织**：两者都在「关联」标签里，
 * 详情区只在元信息里给一行只读摘要——否则同一个数据会有两处渲染，
 * 而「哪个才是编辑入口」会变得含糊。
 */
export function TaskDetailPage() {
  const params = useParams();
  const taskId = Number(params.taskId);
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const { can } = usePermission();

  const tab = normalizeTab(searchParams.get("tab"));

  const query = useTaskDetail(taskId);
  // ⚠️ 详情接口返回的是**信封**（`{data, degradations, traceId}`），
  //    这里取 `.data`；直接写 `query.data` 会把信封当载荷，`task.labels.length`
  //    立刻 `TypeError`（本轮 3 条页面用例就是这么红的）。
  const task = query.data?.data;
  const degradations = query.data?.degradations;

  const priorities = useTaskPriorities();
  const currentEmployee = useCurrentEmployeeId(task?.projectId ?? null);
  const projectDetailQuery = useProjectDetail(task?.projectId ?? 0, true);
  const cyclesQuery = useCycleList(task?.projectId ?? 0);

  const projectDetail = projectDetailQuery.data?.data;
  const projectLabel = projectDetail
    ? `${projectDetail.code} · ${projectDetail.name}`
    : task
      ? `项目 #${task.projectId}`
      : "";

  const employeeNameMap = useMemo(() => {
    const map = new Map<number, string>();
    for (const member of projectDetail?.members ?? []) {
      if (member.employeeName) {
        map.set(member.employeeId, member.employeeName);
      }
    }
    return map;
  }, [projectDetail?.members]);

  const cycleNameMap = useMemo(() => {
    const map = new Map<number, string>();
    for (const cycle of cyclesQuery.data ?? []) {
      map.set(cycle.id, cycle.name);
    }
    return map;
  }, [cyclesQuery.data]);

  const [editOpen, setEditOpen] = useState(false);
  const [typeOpen, setTypeOpen] = useState(false);
  const [assignOpen, setAssignOpen] = useState(false);
  const [moveOpen, setMoveOpen] = useState(false);
  const [createChildOpen, setCreateChildOpen] = useState(false);
  /** 移动成功后如实反馈影响面（后端返回的 `affectedCount`）。 */
  const [movedCount, setMovedCount] = useState<number | null>(null);

  const back = (
    <Button variant="outline" size="sm" onClick={() => void navigate(-1)}>
      <ArrowLeft />
      返回
    </Button>
  );

  if (query.isPending) {
    return (
      <div className="space-y-4">
        {back}
        <TaskSkeleton variant="detail" />
      </div>
    );
  }

  if (query.isError || task === undefined) {
    return (
      <div className="space-y-4">
        {back}
        <TaskErrorState
          error={query.error}
          onRetry={() => void query.refetch()}
          retrying={query.isFetching}
        />
      </div>
    );
  }

  const readOnly = isReadOnlyTaskStatus(task.status);
  const archived = !task.projectWritable;
  const typeChangeable = task.status === "TODO";
  const refresh = () => void query.refetch();

  const archivedReason = "项目已归档：所有写操作都会被后端拒绝（409 TASK_PROJECT_ARCHIVED）。";
  const readOnlyReason = "任务处于「已取消」或「已验证」状态，不能再修改基本信息、负责人或层级。";
  const typeReason = typeChangeable
    ? undefined
    : `只有「待办」状态的任务可以变更类型（当前：${task.status}）。状态离开「待办」后无法回到「待办」，因此这个操作对该任务不可用。`;

  /** 与 `!projectWritable` 组合后的禁用原因（归档优先说明）。 */
  const disabledReason = (base: string | undefined): string | undefined =>
    archived ? archivedReason : base;

  return (
    <div className="space-y-4">
      <header className="space-y-2">
        <div className="flex flex-wrap items-center gap-3">
          {back}
          <TaskCode id={task.id} code={task.code} linked={false} />
          <span className="text-lg font-medium">{task.title}</span>
          <TaskStatusBadge status={task.status} />
          <TaskTypeBadge taskType={task.taskType} />
        </div>

        <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-muted-foreground">
          <span>
            项目：
            <Link to={`/projects/${task.projectId}/overview`} className="hover:underline">
              {projectLabel}
            </Link>
          </span>
          <span>
            负责人：
            {displayEmployeeName(
              task.assigneeEmployeeId,
              task.assigneeEmployeeId !== null
                ? (employeeNameMap.get(task.assigneeEmployeeId) ?? null)
                : null,
            )}
            {task.assigneeEmployeeId !== null && !task.assigneeActive ? "（已不在项目内）" : ""}
          </span>
          <span>
            报告人：
            {displayEmployeeName(
              task.reporterEmployeeId,
              task.reporterEmployeeId !== null
                ? (employeeNameMap.get(task.reporterEmployeeId) ?? null)
                : null,
            )}
          </span>
          <span>截止：{formatLocalDate(task.dueDate)}</span>
          <span>
            优先级：
            <TaskPriorityBadge
              code={task.priority}
              label={priorities.labelOf(task.priority)}
              dictionaryUnavailable={priorities.unavailable}
            />
          </span>
          <span>预估：{formatHoursWithUnit(task.estimatedHours)}</span>
          <span title="后端按工时明细汇总，前端不自己求和">
            实际：{formatHoursWithUnit(task.actualHours)}
          </span>
          {task.storyPoints != null ? <span>故事点：{task.storyPoints} SP</span> : null}
          {task.severity ? (
            <Badge variant="outline">
              严重程度：
              {
                ({
                  BLOCKER: "阻塞",
                  CRITICAL: "严重",
                  MAJOR: "主要",
                  MINOR: "次要",
                  TRIVIAL: "轻微",
                }[task.severity] ?? task.severity)
              }
            </Badge>
          ) : null}
          {task.resolution ? (
            <Badge variant="secondary">
              结论：
              {
                ({
                  FIXED: "已修复",
                  WONT_FIX: "不予修复",
                  DUPLICATE: "重复缺陷",
                  CANNOT_REPRODUCE: "无法复现",
                  BY_DESIGN: "设计如此",
                  DONE: "已完成",
                }[task.resolution] ?? task.resolution)
              }
            </Badge>
          ) : null}
          <span>
            我的角色：
            {task.myRole ?? (task.governor ? "治理者（数据范围 ALL）" : "非成员")}
          </span>
          <span title="乐观锁版本号：每次写入都必须带上它，不匹配会被拒绝（409）">
            版本 v{task.version}
          </span>
        </div>

        <PathBreadcrumb path={task.path} currentId={task.id} currentTitle={task.title} />
      </header>

      {/* ★ 降级提示必须渲染在这里（页头之下、各区块之上）。
          详情里的 `myRole`、`assigneeActive`、`labels`、`requirements` 在
          M02 / M06 读失败时会退化成「看起来正常但其实是空」的值——没有这一行，
          「我的角色：非成员」与「确实不是成员」在界面上完全一样。
          与 M09 同型：后端把 `degradations` 送到了响应，前端不接就等于没做。 */}
      <TaskDegradationNotice degradations={degradations} />

      {archived ? (
        <Alert variant="destructive">
          <AlertTitle>项目已归档：任务只读</AlertTitle>
          <AlertDescription>
            所有写操作在后端都会被拒绝（{`TASK_PROJECT_ARCHIVED`}）。下方的写入口已禁用；
            评论与工时的输入框仍可填写，但提交时会收到同一条拒绝——这一点如实说明，
            而不是把它们伪装成可用的。
          </AlertDescription>
        </Alert>
      ) : null}

      {movedCount !== null ? (
        <Alert>
          <AlertTitle>移动已完成</AlertTitle>
          <AlertDescription className="flex items-center justify-between gap-2">
            <span>
              这条任务已移动，连带改动了 <strong>{movedCount}</strong> 个后代任务的层级与路径。
            </span>
            <Button variant="outline" size="sm" onClick={() => setMovedCount(null)}>
              知道了
            </Button>
          </AlertDescription>
        </Alert>
      ) : null}

      {task.status === "CANCELLED" ? (
        <Alert variant="destructive">
          <AlertTitle>这条任务已取消（终态，不可逆）</AlertTitle>
          <AlertDescription>
            取消理由：{task.cancelledReason ?? "（未记录）"}
            {task.cancelledAt === null ? "" : ` · 取消时间 ${formatDateTime(task.cancelledAt)}`}
          </AlertDescription>
        </Alert>
      ) : null}

      {task.status === "REOPENED" && task.reopenReason !== null ? (
        <Alert variant="destructive">
          <AlertTitle>这条任务被重新打开</AlertTitle>
          <AlertDescription>
            重新打开理由：{task.reopenReason}
            {task.reopenedAt === null ? "" : ` · 时间 ${formatDateTime(task.reopenedAt)}`}
          </AlertDescription>
        </Alert>
      ) : null}

      {task.status === "VERIFIED" ? (
        <Alert>
          <AlertTitle>这条缺陷已验证（终态）</AlertTitle>
          <AlertDescription>
            验证人：
            {displayEmployeeName(
              task.verifiedByEmployeeId,
              task.verifiedByEmployeeId !== null
                ? (employeeNameMap.get(task.verifiedByEmployeeId) ?? null)
                : null,
            )}
            {task.verifiedAt === null ? "" : ` · 时间 ${formatDateTime(task.verifiedAt)}`}
            。「确认修复」受四眼原则约束：验证人不能是负责人本人。
          </AlertDescription>
        </Alert>
      ) : null}

      {/*
        第 ③ 层（状态流转）——<strong>唯一依据是后端的 allowedActions</strong>。
        本组件不包 Can、不包 TaskRoleGuard：后端已经把权限点与角色算进去了，
        前端再判一次就是第二套真相（§4.2.1 的规则 3，O-25 的反面）。
      */}
      <TaskActionButtons task={task} onRefresh={refresh} refreshing={query.isFetching} />

      {/*
        非流转写入口：它们<strong>没有</strong> allowedActions 可依据，因此走
        「① 权限点（Can）+ ② 项目角色（TaskRoleGuard，含 governor）+
        ③ 显式前置条件（disabled + Tooltip）」三层。
      */}
      <div className="flex flex-wrap gap-2">
        <Can permission={TASK_PERMISSIONS.UPDATE}>
          <TaskRoleGuard atLeast="MEMBER" role={task.myRole} asGovernor={task.governor}>
            {() => (
              <>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={readOnly || archived}
                  title={
                    disabledReason(readOnly ? readOnlyReason : undefined) ??
                    "修改标题 / 描述 / 优先级 / 截止 / 预估 / 迭代"
                  }
                  onClick={() => setEditOpen(true)}
                >
                  编辑基本信息
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={!typeChangeable || archived}
                  title={disabledReason(typeReason) ?? "变更任务类型（高危：会改变可执行的动作）"}
                  onClick={() => setTypeOpen(true)}
                >
                  变更类型
                </Button>
              </>
            )}
          </TaskRoleGuard>
        </Can>

        <Can permission={TASK_PERMISSIONS.ASSIGN}>
          <TaskRoleGuard atLeast="MEMBER" role={task.myRole} asGovernor={task.governor}>
            {() => (
              <Button
                variant="outline"
                size="sm"
                disabled={readOnly || archived}
                title={
                  disabledReason(readOnly ? readOnlyReason : undefined) ??
                  "分配 / 变更 / 取消负责人（独立权限点 task:assign）"
                }
                onClick={() => setAssignOpen(true)}
              >
                <UserCog />
                分配负责人
              </Button>
            )}
          </TaskRoleGuard>
        </Can>

        <Can permission={TASK_PERMISSIONS.MOVE}>
          <TaskRoleGuard atLeast="MEMBER" role={task.myRole} asGovernor={task.governor}>
            {() => (
              <Button
                variant="outline"
                size="sm"
                disabled={readOnly || archived}
                title={
                  disabledReason(readOnly ? readOnlyReason : undefined) ??
                  "改变它在任务树里的位置（会连带改动所有后代）"
                }
                onClick={() => setMoveOpen(true)}
              >
                <Move />
                移动任务
              </Button>
            )}
          </TaskRoleGuard>
        </Can>
      </div>

      <Separator />

      <Tabs
        value={tab}
        onValueChange={(value) => {
          const next = new URLSearchParams(searchParams);
          if (value === "detail") {
            next.delete("tab");
          } else {
            next.set("tab", value);
          }
          setSearchParams(next, { replace: true });
        }}
      >
        <TabsList variant="line" className="flex-wrap">
          <TabsTrigger value="detail">详情</TabsTrigger>
          <TabsTrigger value="children">子任务 ({task.childCount})</TabsTrigger>
          <TabsTrigger value="comments">评论 ({task.commentCount})</TabsTrigger>
          <TabsTrigger value="attachments">附件 ({task.attachmentCount})</TabsTrigger>
          <TabsTrigger value="links">
            <Link2 className="size-3.5" />
            关联 ({task.requirements.length})
          </TabsTrigger>
          <TabsTrigger value="worklogs">工时</TabsTrigger>
          <TabsTrigger value="history">
            <History className="size-3.5" />
            变更
          </TabsTrigger>
        </TabsList>

        <TabsContent value="detail" className="space-y-4">
          <section className="space-y-2">
            <h2 className="text-sm font-medium">描述</h2>
            {task.description === null || task.description.trim() === "" ? (
              <p className="text-sm text-muted-foreground">（没有填写描述）</p>
            ) : (
              <p className="whitespace-pre-wrap text-sm">{task.description}</p>
            )}
          </section>

          {task.environment || task.reproductionSteps ? (
            <section className="space-y-2">
              <h2 className="text-sm font-medium">复现信息</h2>
              {task.environment ? (
                <p className="text-sm">
                  <span className="text-muted-foreground">复现环境：</span>
                  {task.environment}
                </p>
              ) : null}
              {task.reproductionSteps ? (
                <p className="whitespace-pre-wrap rounded-md border bg-muted/30 p-3 text-sm">
                  {task.reproductionSteps}
                </p>
              ) : null}
            </section>
          ) : null}

          <section className="space-y-2">
            <h2 className="text-sm font-medium">自定义字段</h2>
            {/*
              自定义字段走<strong>独立接口</strong>（详情响应不含它，与 M07 不同），
              且写入必须<strong>单独一次提交</strong>（PUT 的响应不返回新的 version）。
              任务只读（已取消 / 已验证）<strong>不</strong>禁用它——后端没有这条限制。
            */}
            <TaskCustomFieldPanel
              task={task}
              enabled={tab === "detail"}
              disabled={archived}
              disabledReason={archived ? archivedReason : undefined}
            />
          </section>

          <section className="space-y-2">
            <h2 className="text-sm font-medium">关联与标签</h2>
            {task.labels.length === 0 && task.requirements.length === 0 ? (
              <p className="text-sm text-muted-foreground">暂无标签和关联需求</p>
            ) : (
              <div className="space-y-2 text-sm">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-muted-foreground">标签：</span>
                  {task.labels.length === 0 ? (
                    <span className="text-muted-foreground">—</span>
                  ) : (
                    task.labels.map((label) => (
                      <Badge key={label.id} variant="outline" title={`code: ${label.code}`}>
                        {label.name}
                        {label.deleted ? "（已删除）" : ""}
                      </Badge>
                    ))
                  )}
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-muted-foreground">关联需求：</span>
                  {task.requirements.length === 0 ? (
                    <span className="text-muted-foreground">—</span>
                  ) : (
                    task.requirements.map((item) => (
                      <span key={item.id} className="font-mono text-xs">
                        {item.code}
                      </span>
                    ))
                  )}
                </div>
              </div>
            )}
          </section>

          <section className="space-y-2">
            <h2 className="text-sm font-medium">元信息</h2>
            <dl className="grid gap-x-6 gap-y-1 text-sm sm:grid-cols-2">
              <Meta label="创建者">{task.createdBy}</Meta>
              <Meta label="创建时间">{formatDateTime(task.createdAt)}</Meta>
              <Meta label="最后更新">{formatDateTime(task.updatedAt)}</Meta>
              <Meta label="更新者">{task.updatedBy}</Meta>
              <Meta label="完成时间">{formatDateTime(task.completedAt)}</Meta>
              <Meta label="树深">第 {task.depth + 1} 层</Meta>
              <Meta label="迭代">
                {task.cycleId === null
                  ? "未加入迭代"
                  : (cycleNameMap.get(task.cycleId) ?? `迭代 #${task.cycleId}`)}
              </Meta>
              <Meta label="父任务">
                {task.parentId === null ? "顶层任务" : `任务 #${task.parentId}`}
              </Meta>
            </dl>
          </section>
        </TabsContent>

        <TabsContent value="children">
          <TaskChildrenPanel
            taskId={task.id}
            projectId={task.projectId}
            enabled={tab === "children"}
            onCreateChild={() => setCreateChildOpen(true)}
            createDisabledReason={archived ? archivedReason : undefined}
          />
        </TabsContent>

        <TabsContent value="comments">
          <TaskCommentList taskId={task.id} enabled={tab === "comments"} />
        </TabsContent>

        <TabsContent value="attachments">
          <TaskAttachmentList taskId={task.id} enabled={tab === "attachments"} />
        </TabsContent>

        <TabsContent value="links">
          <TaskLinkPanel
            task={task}
            disabled={readOnly || archived}
            disabledReason={
              disabledReason(
                readOnly ? "任务处于只读状态（已取消 / 已验证），不能修改关联与标签。" : undefined,
              ) ?? undefined
            }
          />
        </TabsContent>

        <TabsContent value="worklogs">
          <TaskWorkLogPanel
            taskId={task.id}
            enabled={tab === "worklogs"}
            currentEmployeeId={currentEmployee.employeeId}
          />
        </TabsContent>

        <TabsContent value="history">
          <TaskChangeLogList taskId={task.id} enabled={tab === "history"} />
        </TabsContent>
      </Tabs>

      <TaskFormDialog open={editOpen} onOpenChange={setEditOpen} task={task} />

      <TaskFormDialog
        open={createChildOpen}
        onOpenChange={setCreateChildOpen}
        defaults={{ projectId: task.projectId, parentId: task.id }}
      />

      <TaskTypeChangeDialog
        open={typeOpen}
        onOpenChange={setTypeOpen}
        task={task}
        onRefresh={refresh}
        refreshing={query.isFetching}
      />

      <TaskAssignDialog open={assignOpen} onOpenChange={setAssignOpen} task={task} />

      <TaskMoveDialog
        open={moveOpen}
        onOpenChange={setMoveOpen}
        task={task}
        onRefresh={refresh}
        refreshing={query.isFetching}
        onMoved={setMovedCount}
      />

      {/* 权限不足时的可读说明：整页不空白，也不让用户对着一堆消失的按钮猜测 */}
      {can(TASK_PERMISSIONS.VIEW) ? null : (
        <Alert variant="destructive">
          <AlertTitle>你没有查看任务的权限</AlertTitle>
          <AlertDescription>
            需要权限「查看任务」（{TASK_PERMISSIONS.VIEW}），请联系管理员。
          </AlertDescription>
        </Alert>
      )}
    </div>
  );
}

/** 元信息的一行（`dt` / `dd` 成对，便于读屏与紧凑排版）。 */
function Meta({ label, hint, children }: { label: string; hint?: string; children: ReactNode }) {
  return (
    <div className="flex gap-2">
      <dt className="w-20 shrink-0 text-muted-foreground" title={hint}>
        {label}
      </dt>
      <dd className="min-w-0">{children}</dd>
    </div>
  );
}

/**
 * 父任务链（由物化路径切分而来）。
 *
 * `path` 形如 `/12/7/78/`。**只做 id 切分，不推断层级**——层级由 `depth` 表达
 * （决策 D91）。最后一个 id 就是当前任务，因此它显示为当前项而不是链接。
 *
 * 树节点响应**不含 `path`**，因此这个组件只在详情页用得上。
 * 祖先的标题拿不到（没有批量接口），因此显示为 `任务 #id`——
 * 这比留空更容易排查，也比逐条请求省下 N 次往返。
 */
function PathBreadcrumb({
  path,
  currentId,
  currentTitle,
}: {
  path: string | null;
  currentId: number;
  currentTitle: string;
}) {
  const ids = parsePathIds(path);
  if (ids.length <= 1) {
    return null;
  }

  const ancestors = ids.filter((id) => id !== currentId);

  return (
    <nav className="text-xs text-muted-foreground" aria-label="父任务链">
      层级：
      {ancestors.map((id) => (
        <span key={id}>
          <Link to={`/tasks/${id}`} className="hover:underline">
            任务 #{id}
          </Link>
          <span className="mx-1">/</span>
        </span>
      ))}
      <span className="text-foreground">{currentTitle}</span>
    </nav>
  );
}

/** 合法的标签取值。 */
const TABS = [
  "detail",
  "children",
  "comments",
  "attachments",
  "links",
  "worklogs",
  "history",
] as const;
type DetailTab = (typeof TABS)[number];

/**
 * 归一标签取值。
 *
 * URL 里的 `tab` 是用户可编辑的（也是可分享的），因此必须**校验后再用**：
 * 一个不认识的取值会让 `Tabs` 渲染出「没有任何标签被选中」的空壳，
 * 而用户只会看到页面下半部分一片空白。
 */
function normalizeTab(value: string | null): DetailTab {
  return value !== null && (TABS as readonly string[]).includes(value)
    ? (value as DetailTab)
    : "detail";
}
