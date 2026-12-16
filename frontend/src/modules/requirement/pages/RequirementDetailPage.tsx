import { ArrowLeft, History, ListPlus, Move } from "lucide-react";
import { useState, type ReactNode } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";

import { RequirementActionBar } from "../components/RequirementActionBar";
import { RequirementAttachmentList } from "../components/RequirementAttachmentList";
import { RequirementChangeLogList } from "../components/RequirementChangeLogList";
import { RequirementChildrenPanel } from "../components/RequirementChildrenPanel";
import { RequirementCode } from "../components/RequirementCode";
import { RequirementCommentList } from "../components/RequirementCommentList";
import { RequirementCustomFieldPanel } from "../components/RequirementCustomFieldPanel";
import { RequirementDegradationNotice } from "../components/RequirementDegradationNotice";
import { RequirementErrorState } from "../components/RequirementErrorState";
import { RequirementFormDialog } from "../components/RequirementFormDialog";
import { RequirementMoveDialog } from "../components/RequirementMoveDialog";
import { RequirementOwner } from "../components/RequirementOwner";
import { RequirementPathBreadcrumb } from "../components/RequirementPathBreadcrumb";
import { RequirementPriorityBadge } from "../components/RequirementPriorityBadge";
import { RequirementProjectLink } from "../components/RequirementProjectLink";
import { RequirementRoleGuard } from "../components/RequirementRoleGuard";
import { RequirementSkeleton } from "../components/RequirementSkeleton";
import { RequirementSplitTaskDialog } from "../components/RequirementSplitTaskDialog";
import { RequirementStatusBadge } from "../components/RequirementStatusBadge";
import { RequirementTraceabilityPanel } from "../components/RequirementTraceabilityPanel";
import { RequirementTypeBadge } from "../components/RequirementTypeBadge";
import { useRequirementAttachments } from "../hooks/use-requirement-attachments";
import { useRequirementChangeLogs } from "../hooks/use-requirement-change-logs";
import { useRequirementComments } from "../hooks/use-requirement-comments";
import { useRequirementTree } from "../hooks/use-requirement-tree";
import { useRequirementDetail } from "../hooks/use-requirement";
import { displayPriority, formatDateTime, formatLocalDate } from "../lib/requirement-format";
import { REQUIREMENT_PERMISSIONS } from "../permissions";
import { REQUIREMENT_SUB_PAGE_SIZE, isReadOnlyRequirementStatus } from "../types";

/**
 * 需求详情 `/requirements/:id`（**本模块最核心的页面**）。
 *
 * 对应 `07-ui-pages.md` §4.2。
 *
 * ## 一次详情请求，五个标签共用
 *
 * 页面只发**一次** `GET /requirements/{id}`，评论 / 附件 / 历史 / 子需求四个标签
 * 各自在自己被激活时才请求自己的子资源。这不只是为了少发请求：若每个标签都自己
 * 拉一次详情，五个标签会看到**五个不同的 `version`**，而 `version` 是乐观锁的依据
 * ——「在评论标签停留后去点批准」就会因为拿着旧版本号而 409。
 *
 * ## 标签计数是「懒」的
 *
 * 设计稿的标签上带计数（评论 5 / 附件 2 / 历史 24 / 子需求 3）。这些数字
 * **都不在详情响应里**，只能靠各自的子资源接口拿到。为了不在每次打开详情时
 * 多发 4 个请求，这里用**同一个 query key** 调用各子资源的 hook，并把 `enabled`
 * 设为「该标签已激活」：数据一旦取回就留在缓存里，因此**计数会在标签被访问过之后
 * 出现并保留**。界面不假装它一直都有——没访问过的标签不显示计数。
 *
 * ## 五个标签的顺序与权限
 *
 * | 标签 | 数据来源 | 权限 |
 * |---|---|---|
 * | 详情 | 详情响应（描述 + 自定义字段 + 元信息） | `requirement:view` |
 * | 评论 | 评论接口（顶层 + 一级回复） | 读 `view`，写 `comment` |
 * | 附件 | 附件接口 | 读 `view`，写 `attachment` |
 * | 历史 | 变更记录接口 | `requirement:view` |
 * | 子需求 | 需求树（`rootId` + `maxDepth=1`） | 读 `view`，写 `create` |
 *
 * ## 编辑 / 移动 / 添加子需求三个入口
 *
 * `move` **不在 `allowedActions` 里**（它只表达 9 个状态流转动作），因此「移动」
 * 是一个独立按钮，只在详情页提供（树视图不做拖拽，决策 D100）。三个入口都走
 * 「权限点 AND 项目角色（≥ MEMBER）」两层——角色不足时按钮**渲染为禁用并给出原因**，
 * 而不是直接消失（用户已经能看到这条需求了，抹掉按钮只会让他以为「这条需求没救了」）。
 */
export function RequirementDetailPage() {
  const params = useParams();
  const requirementId = Number(params.id);
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const { can } = usePermission();

  const tab = normalizeTab(searchParams.get("tab"));

  const query = useRequirementDetail(requirementId);
  const requirement = query.data?.data;

  const [editOpen, setEditOpen] = useState(false);
  const [moveOpen, setMoveOpen] = useState(false);
  const [createChildOpen, setCreateChildOpen] = useState(false);
  const [splitTaskOpen, setSplitTaskOpen] = useState(false);
  const [createdTask, setCreatedTask] = useState<{
    id: number;
    code: string;
    title: string;
  } | null>(null);
  /** 移动成功后如实反馈影响面（后端返回的 `affectedDescendants`）。 */
  const [movedCount, setMovedCount] = useState<number | null>(null);

  // 各标签的计数（只在该标签激活时请求；与标签内部组件用同一 query key，不会重复请求）
  const comments = useRequirementComments(
    requirementId,
    { page: 1, pageSize: REQUIREMENT_SUB_PAGE_SIZE },
    tab === "comments",
  );
  const attachments = useRequirementAttachments(requirementId, tab === "attachments");
  const changeLogs = useRequirementChangeLogs(
    requirementId,
    { page: 1, pageSize: REQUIREMENT_SUB_PAGE_SIZE },
    tab === "history",
  );
  const children = useRequirementTree(
    requirement?.projectId ?? 0,
    { rootId: requirementId, maxDepth: 1 },
    tab === "children" && requirement?.projectId !== null && requirement !== undefined,
  );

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
        <RequirementSkeleton variant="detail" />
      </div>
    );
  }

  if (query.isError || requirement === undefined) {
    return (
      <div className="space-y-4">
        {back}
        <RequirementErrorState
          error={query.error}
          onRetry={() => void query.refetch()}
          retrying={query.isFetching}
        />
      </div>
    );
  }

  const readOnly = isReadOnlyRequirementStatus(requirement.status);
  const refresh = () => void query.refetch();

  /** 标签计数：只有拿到数据才显示，避免「假装一直有」。 */
  const commentCount = comments.data?.total;
  const attachmentCount = attachments.data?.length;
  const changeLogCount = changeLogs.data?.total;
  const childCount = children.data?.data.items[0]?.childCount;

  return (
    <div className="space-y-4">
      <header className="space-y-2">
        <div className="flex flex-wrap items-center gap-3">
          {back}
          <RequirementCode id={requirement.id} code={requirement.code} linked={false} />
          <span className="text-lg font-medium">{requirement.title}</span>
          <RequirementStatusBadge status={requirement.status} />
          <RequirementTypeBadge requirementType={requirement.requirementType} />
        </div>

        <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-muted-foreground">
          <span>
            项目：
            <RequirementProjectLink
              projectId={requirement.projectId}
              projectName={requirement.projectName}
            />
          </span>
          <span>
            负责人：
            <RequirementOwner
              employeeId={requirement.ownerEmployeeId}
              name={requirement.ownerName}
            />
          </span>
          <span>截止：{formatLocalDate(requirement.dueDate)}</span>
          <span>
            优先级：
            <RequirementPriorityBadge
              priority={requirement.priority}
              priorityLabel={requirement.priorityLabel}
            />
          </span>
          {requirement.storyPoints != null ? (
            <span>故事点：{requirement.storyPoints} SP</span>
          ) : null}
          <span>我的角色：{requirement.myRole}</span>
          <span title="乐观锁版本号：每次写入都必须带上它，不匹配会被拒绝（409）">
            版本 v{requirement.version}
          </span>
        </div>

        <RequirementPathBreadcrumb
          path={requirement.path}
          currentId={requirement.id}
          currentTitle={requirement.title}
        />
      </header>

      {requirement.asGovernor ? (
        <Alert>
          <AlertTitle>你正以治理者身份操作</AlertTitle>
          <AlertDescription>
            你的数据范围不受项目成员关系限制，因此项目角色不足时后端仍会放行写操作。
            这一点会记入审计（批准动作会记为 <code>approve-as-governor</code>）。
          </AlertDescription>
        </Alert>
      ) : null}

      <RequirementDegradationNotice degradations={query.data?.degradations} />

      {movedCount !== null ? (
        <Alert>
          <AlertTitle>移动已完成</AlertTitle>
          <AlertDescription className="flex items-center justify-between gap-2">
            <span>
              这条需求已移动，连带改动了 <strong>{movedCount}</strong> 个后代需求的层级与路径。
            </span>
            <Button variant="outline" size="sm" onClick={() => setMovedCount(null)}>
              知道了
            </Button>
          </AlertDescription>
        </Alert>
      ) : null}

      {createdTask !== null ? (
        <Alert>
          <AlertTitle>已拆分为研发任务</AlertTitle>
          <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
            <span>
              已创建任务 <strong>{createdTask.code}</strong>「{createdTask.title}
              」并自动关联当前需求。
            </span>
            <div className="flex items-center gap-2">
              <Button variant="default" size="sm" asChild>
                <Link to={`/tasks/${createdTask.id}`}>查看任务</Link>
              </Button>
              <Button variant="outline" size="sm" onClick={() => setCreatedTask(null)}>
                关闭
              </Button>
            </div>
          </AlertDescription>
        </Alert>
      ) : null}

      {requirement.status === "REJECTED" && requirement.rejectReason !== null ? (
        <Alert variant="destructive">
          <AlertTitle>这条需求被驳回</AlertTitle>
          <AlertDescription>驳回理由：{requirement.rejectReason}</AlertDescription>
        </Alert>
      ) : null}

      {requirement.status === "CANCELLED" ? (
        <Alert variant="destructive">
          <AlertTitle>这条需求已取消（终态）</AlertTitle>
          <AlertDescription>
            取消理由：{requirement.cancelledReason ?? "（未记录）"}
            {requirement.cancelledAt === null
              ? ""
              : ` · 取消时间 ${formatDateTime(requirement.cancelledAt)}`}
          </AlertDescription>
        </Alert>
      ) : null}

      <RequirementActionBar
        requirement={requirement}
        onRefresh={refresh}
        refreshing={query.isFetching}
      />

      <div className="flex flex-wrap gap-2">
        <Can permission={REQUIREMENT_PERMISSIONS.UPDATE}>
          <RequirementRoleGuard
            atLeast="MEMBER"
            role={requirement.myRole}
            asGovernor={requirement.asGovernor}
          >
            {() => (
              <Button
                variant="outline"
                size="sm"
                disabled={readOnly}
                title={readOnly ? "已完成或已取消的需求不能再修改基本信息" : undefined}
                onClick={() => setEditOpen(true)}
              >
                编辑基本信息
              </Button>
            )}
          </RequirementRoleGuard>
        </Can>

        <Can permission={REQUIREMENT_PERMISSIONS.MOVE}>
          <RequirementRoleGuard
            atLeast="MEMBER"
            role={requirement.myRole}
            asGovernor={requirement.asGovernor}
          >
            {() => (
              <Button
                variant="outline"
                size="sm"
                disabled={readOnly || requirement.projectId === null}
                title={
                  readOnly
                    ? "已完成或已取消的需求不能移动"
                    : requirement.projectId === null
                      ? "没有关联项目就无法列出候选父需求"
                      : "改变它在需求树里的位置（会连带改动所有后代）"
                }
                onClick={() => setMoveOpen(true)}
              >
                <Move />
                移动需求
              </Button>
            )}
          </RequirementRoleGuard>
        </Can>

        <Can permission="task:create">
          <RequirementRoleGuard
            atLeast="MEMBER"
            role={requirement.myRole}
            asGovernor={requirement.asGovernor}
          >
            {() => (
              <Button
                variant="outline"
                size="sm"
                disabled={readOnly || requirement.projectId === null}
                title={
                  readOnly
                    ? "已完成或已取消的需求不能再拆分任务"
                    : requirement.projectId === null
                      ? "请先在「编辑基本信息」中绑定所属项目后再拆分任务"
                      : "基于当前需求创建一个项目任务并自动关联"
                }
                onClick={() => setSplitTaskOpen(true)}
              >
                <ListPlus />
                拆分为任务
              </Button>
            )}
          </RequirementRoleGuard>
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
          <TabsTrigger value="comments">
            评论{commentCount === undefined ? "" : ` (${commentCount})`}
          </TabsTrigger>
          <TabsTrigger value="attachments">
            附件{attachmentCount === undefined ? "" : ` (${attachmentCount})`}
          </TabsTrigger>
          <TabsTrigger value="history">
            <History className="size-3.5" />
            历史{changeLogCount === undefined ? "" : ` (${changeLogCount})`}
          </TabsTrigger>
          <TabsTrigger value="children">
            子需求{childCount === undefined ? "" : ` (${childCount})`}
          </TabsTrigger>
          <TabsTrigger value="traceability">关联溯源</TabsTrigger>
        </TabsList>

        <TabsContent value="detail" className="space-y-4">
          <section className="space-y-2">
            <h2 className="text-sm font-medium">描述</h2>
            {requirement.description === null || requirement.description.trim() === "" ? (
              <p className="text-sm text-muted-foreground">（没有填写描述）</p>
            ) : (
              <p className="whitespace-pre-wrap text-sm">{requirement.description}</p>
            )}
          </section>

          {requirement.acceptanceCriteria ? (
            <section className="space-y-2">
              <h2 className="text-sm font-medium">验收标准</h2>
              <p className="whitespace-pre-wrap rounded-md border bg-muted/30 p-3 text-sm">
                {requirement.acceptanceCriteria}
              </p>
            </section>
          ) : null}

          <section className="space-y-2">
            <h2 className="text-sm font-medium">自定义字段</h2>
            <RequirementCustomFieldPanel
              requirement={requirement}
              readOnly={readOnly}
              onRefresh={refresh}
              refreshing={query.isFetching}
            />
          </section>

          <section className="space-y-2">
            <h2 className="text-sm font-medium">元信息</h2>
            <dl className="grid gap-x-6 gap-y-1 text-sm sm:grid-cols-2">
              <Meta label="创建者">
                <RequirementOwner
                  employeeId={requirement.createdByEmployeeId}
                  name={requirement.createdByName}
                />
              </Meta>
              <Meta label="创建时间">{formatDateTime(requirement.createdAt)}</Meta>
              <Meta label="提交时间">{formatDateTime(requirement.submittedAt)}</Meta>
              <Meta label="批准时间">{formatDateTime(requirement.approvedAt)}</Meta>
              <Meta label="完成时间">{formatDateTime(requirement.completedAt)}</Meta>
              <Meta label="最后更新">{formatDateTime(requirement.updatedAt)}</Meta>
              <Meta label="树深">第 {requirement.depth + 1} 层</Meta>
              <Meta label="优先级">
                {displayPriority(requirement.priority, requirement.priorityLabel)}
              </Meta>
            </dl>
          </section>
        </TabsContent>

        <TabsContent value="comments">
          <RequirementCommentList requirementId={requirement.id} enabled={tab === "comments"} />
        </TabsContent>

        <TabsContent value="attachments">
          <RequirementAttachmentList
            requirementId={requirement.id}
            enabled={tab === "attachments"}
          />
        </TabsContent>

        <TabsContent value="history">
          <RequirementChangeLogList requirementId={requirement.id} enabled={tab === "history"} />
        </TabsContent>

        <TabsContent value="children">
          <RequirementChildrenPanel
            requirement={requirement}
            active={tab === "children"}
            onAddChild={() => setCreateChildOpen(true)}
          />
        </TabsContent>

        <TabsContent value="traceability">
          <RequirementTraceabilityPanel
            requirementId={requirement.id}
            enabled={tab === "traceability"}
            canSplitTask={can("task:create") && requirement.projectId !== null}
            onSplitTask={() => setSplitTaskOpen(true)}
          />
        </TabsContent>
      </Tabs>

      <RequirementFormDialog
        open={editOpen}
        onOpenChange={setEditOpen}
        requirement={requirement}
        fetchLatestVersion={async () => (await query.refetch()).data?.data.version ?? null}
      />

      <RequirementFormDialog
        open={createChildOpen}
        onOpenChange={setCreateChildOpen}
        defaults={{ projectId: requirement.projectId, parentId: requirement.id }}
        fallbackOrganizationId={null}
      />

      <RequirementMoveDialog
        open={moveOpen}
        onOpenChange={setMoveOpen}
        requirement={requirement}
        onRefresh={refresh}
        refreshing={query.isFetching}
        onMoved={setMovedCount}
      />

      <RequirementSplitTaskDialog
        open={splitTaskOpen}
        onOpenChange={setSplitTaskOpen}
        requirement={requirement}
        onCreated={(task) => setCreatedTask({ id: task.id, code: task.code, title: task.title })}
      />

      {/* 权限不足时的可读说明：整页不空白，也不让用户对着一堆消失的按钮猜测 */}
      {can(REQUIREMENT_PERMISSIONS.VIEW) ? null : (
        <Alert variant="destructive">
          <AlertTitle>你没有查看需求的权限</AlertTitle>
          <AlertDescription>
            需要权限「查看需求」（requirement:view），请联系管理员。
          </AlertDescription>
        </Alert>
      )}
    </div>
  );
}

/** 元信息的一行（`dt` / `dd` 成对，便于读屏与紧凑排版）。 */
function Meta({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex gap-2">
      <dt className="w-20 shrink-0 text-muted-foreground">{label}</dt>
      <dd className="min-w-0">{children}</dd>
    </div>
  );
}

/** 合法的标签取值。 */
const TABS = ["detail", "comments", "attachments", "history", "children", "traceability"] as const;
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
