/**
 * 发布详情（`/deploy/releases/:id`）—— `07-ui-pages.md` §四（⭐ 主页面）。
 *
 * ## ⚠️⚠️ 动作区**按状态渲染**（本页最容易做错的地方）
 *
 * | 状态 | 动作 |
 * |---|---|
 * | `PENDING_APPROVAL` | 通过 / 拒绝（`release:approve`） |
 * | `APPROVED` | 开始执行 / 取消（`release:operate`） |
 * | `RUNNING` | ❌ 无动作 + 说明（执行中不能取消） |
 * | `SUCCEEDED` | 回滚（`release:create`） |
 * | `FAILED` / `ROLLED_BACK` | ❌ 无动作 + 说明 |
 * | `REJECTED` / `CANCELLED` | ❌ 无动作 |
 *
 * ⚠️⚠️ 本模块**唯一**的「禁用 + 说明」：审批按钮在**自己发起的发布**上禁用
 * （不渲染会让人以为「没有审批功能」；后端仍会 409，前端只是提前告知）。
 *
 * ## ⚠️ 阶段时间线按 `id` 平铺，**不按 stage 分组**
 *
 * 健康检查重试会产生多条 `HEALTH_CHECK` —— 分组会让「第 2 次才过」这件事看不出来。
 */
import { useMemo, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { useErrorToast, useQueryErrorToast } from "@/lib/use-error-toast";
import { useAuthStore } from "@/modules/iam/auth/auth-store";

import { ReleaseStatusBadge } from "../components/ReleaseStatusBadge";
import {
  useApproveRelease,
  useCancelRelease,
  useRejectRelease,
  useRelease,
  useRollbackRelease,
  useStartRelease,
  useSteps,
} from "../hooks/use-deployment";
import {
  DEPLOY_TONE_CLASS,
  describeActionHint,
  describeProtection,
  formatDeployTime,
  formatDuration,
  formatStage,
  formatStepStatus,
  stepStatusTone,
} from "../lib/deploy-display";
import { describeDeployError } from "../lib/deploy-error-messages";
import { DEPLOY_PERMISSIONS } from "../permissions";

export function ReleaseDetailPage() {
  const navigate = useNavigate();
  const params = useParams<{ id: string }>();
  const id = params.id === undefined ? null : Number(params.id);
  const release = useRelease(id);
  const steps = useSteps(id, release.data?.status === "RUNNING");
  // ⚠️ 当前用户 id 来自会话 store（平台既有入口 —— audit/project 页同样用它）。
  //    四眼判定需要它：「我是不是这条发布的发起人」。
  const currentUser = useAuthStore((state) => state.user);

  const approve = useApproveRelease();
  const reject = useRejectRelease();
  const cancel = useCancelRelease();
  const start = useStartRelease();
  const rollback = useRollbackRelease();

  const [approveOpen, setApproveOpen] = useState(false);
  const [rejectOpen, setRejectOpen] = useState(false);
  const [cancelOpen, setCancelOpen] = useState(false);
  const [startOpen, setStartOpen] = useState(false);
  const [rollbackOpen, setRollbackOpen] = useState(false);

  const detail = release.data;
  const timeline = steps.data?.steps ?? [];

  /** ⚠️ 四眼的证据：发起人是不是「我」—— 是则审批按钮**禁用 + 说明**。 */
  const isOwnRelease = useMemo(() => {
    if (detail === undefined || currentUser === null) {
      return false;
    }
    return String(detail.requestedBy) === String(currentUser.id);
  }, [detail, currentUser]);

  const error =
    approve.error ?? reject.error ?? cancel.error ?? start.error ?? rollback.error ?? null;

  // 加载失败与写操作失败都走全局消息提示（2026-12-17 口径），页面上只留发布本身。
  useQueryErrorToast(release, (caught) => `发布不存在：${describeDeployError(caught)}`, {
    action: { label: "回发布列表", onClick: () => navigate("/deploy") },
  });
  useErrorToast(error, error ? describeDeployError(error) : undefined);

  if (release.isLoading) {
    return <p className="text-muted-foreground text-sm">加载中…</p>;
  }
  if (detail === undefined) {
    // 原因与「回发布列表」的出口都由上面的常驻提示承载；没有可信数据可画。
    return null;
  }

  const actionHint = describeActionHint(detail.status);

  return (
    <div className="space-y-4">
      {/* ① 头部：状态 + 快照 + 四眼证据 */}
      <div className="space-y-2">
        <div className="flex flex-wrap items-center gap-2">
          <Link
            to="/deploy"
            className="text-muted-foreground text-sm underline-offset-4 hover:underline"
          >
            发布
          </Link>
          <span className="text-muted-foreground text-sm">/</span>
          <h1 className="font-mono text-lg font-semibold">{detail.versionLabel}</h1>
          <ReleaseStatusBadge status={detail.status} />
          {detail.kind === "ROLLBACK" ? (
            <Badge variant="outline">
              <span className={DEPLOY_TONE_CLASS.warning}>回滚</span>
            </Badge>
          ) : null}
        </div>
        <p className="text-muted-foreground text-sm">
          {detail.environmentNameSnapshot} / {detail.targetNameSnapshot} ·{" "}
          {describeProtection(detail.protectionSnapshot)}
          {" · "}发起人 {detail.requestedBy}（{formatDeployTime(detail.requestedAt)}）
          {detail.approvedBy === null
            ? " · 尚无审批人"
            : ` · 审批人 ${detail.approvedBy}（${formatDeployTime(detail.approvedAt)}）`}
        </p>
        {detail.rollbackOfReleaseId === null ? null : (
          <p className="text-muted-foreground text-sm">
            回滚自{" "}
            <Link
              to={`/deploy/releases/${detail.rollbackOfReleaseId}`}
              className="underline-offset-4 hover:underline"
            >
              发布 #{detail.rollbackOfReleaseId}
            </Link>
          </p>
        )}
        {detail.artifactRef === null ? null : (
          <p className="text-muted-foreground font-mono text-xs">制品：{detail.artifactRef}</p>
        )}
      </div>

      {detail.rejectReason === null ? null : (
        <Alert variant="destructive">
          <AlertTitle>被拒绝</AlertTitle>
          <AlertDescription>{detail.rejectReason}</AlertDescription>
        </Alert>
      )}

      {detail.failedStage === null ? null : (
        <Alert variant="destructive">
          <AlertTitle>
            失败于「{formatStage(detail.failedStage)}」
            {detail.status === "ROLLED_BACK" ? "（已自动回滚）" : ""}
          </AlertTitle>
          <AlertDescription>详细输出见下方阶段时间线。</AlertDescription>
        </Alert>
      )}

      {/* ② 动作区（按状态渲染） */}
      <div className="flex flex-wrap items-center gap-2">
        {detail.status === "PENDING_APPROVAL" ? (
          <Can permission={DEPLOY_PERMISSIONS.RELEASE_APPROVE}>
            <Button
              disabled={isOwnRelease}
              title={isOwnRelease ? "不能审批自己发起的发布（四眼原则）" : undefined}
              onClick={() => setApproveOpen(true)}
            >
              通过
            </Button>
            <Button
              variant="outline"
              disabled={isOwnRelease}
              title={isOwnRelease ? "不能审批自己发起的发布（四眼原则）" : undefined}
              onClick={() => setRejectOpen(true)}
            >
              拒绝
            </Button>
          </Can>
        ) : null}

        {detail.status === "APPROVED" ? (
          <Can permission={DEPLOY_PERMISSIONS.RELEASE_OPERATE}>
            <Button onClick={() => setStartOpen(true)}>开始执行</Button>
          </Can>
        ) : null}

        {detail.status === "PENDING_APPROVAL" || detail.status === "APPROVED" ? (
          <Can permission={DEPLOY_PERMISSIONS.RELEASE_OPERATE}>
            <Button variant="outline" onClick={() => setCancelOpen(true)}>
              取消
            </Button>
          </Can>
        ) : null}

        {detail.status === "SUCCEEDED" ? (
          <Can permission={DEPLOY_PERMISSIONS.RELEASE_OPERATE}>
            <Button variant="outline" onClick={() => setRollbackOpen(true)}>
              回滚
            </Button>
          </Can>
        ) : null}

        {actionHint === null ? null : <p className="text-muted-foreground text-xs">{actionHint}</p>}
      </div>

      {/* ③ 阶段时间线 */}
      <div className="space-y-2">
        <h2 className="text-sm font-semibold">阶段时间线</h2>
        {timeline.length === 0 ? (
          <p className="text-muted-foreground text-sm">
            {detail.status === "RUNNING" ? "正在执行…" : "暂无执行记录"}
          </p>
        ) : (
          <div className="space-y-2">
            {timeline.map((step) => (
              <div
                key={step.id}
                className={`rounded-md border p-3 ${
                  detail.failedStage === step.stage && step.status === "FAILED"
                    ? "border-destructive/60"
                    : ""
                }`}
              >
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-sm font-medium">{formatStage(step.stage)}</span>
                  <span className={`text-xs ${DEPLOY_TONE_CLASS[stepStatusTone(step.status)]}`}>
                    {formatStepStatus(step.status)}
                  </span>
                  {step.exitCode === null ? null : (
                    <span className="text-muted-foreground font-mono text-xs">
                      退出码 {step.exitCode}
                    </span>
                  )}
                  <span className="text-muted-foreground text-xs">
                    耗时 {formatDuration(step.startedAt, step.finishedAt)}
                  </span>
                  <span className="text-muted-foreground text-xs" title={step.startedAt}>
                    {formatDeployTime(step.startedAt)}
                  </span>
                </div>
                {step.output === null || step.output === "" ? null : (
                  <pre className="bg-muted mt-2 max-h-64 overflow-auto rounded p-2 font-mono text-xs whitespace-pre-wrap break-all">
                    {step.output}
                  </pre>
                )}
                {step.truncated ? (
                  <p className="text-muted-foreground mt-1 text-xs">本段输出已截断</p>
                ) : null}
              </div>
            ))}
          </div>
        )}
      </div>

      {/* ④ 动作的确认弹窗 */}
      <ConfirmDialog
        open={approveOpen}
        onOpenChange={(open) => {
          if (!open) {
            approve.reset();
            setApproveOpen(false);
          }
        }}
        title="审批通过"
        confirmText="通过"
        description="通过后该发布进入「已批准」，可执行部署。"
        submitting={approve.isPending}
        error={approve.error}
        onConfirm={() => {
          approve.mutate(
            { id: detail.id, confirmed: true },
            { onSuccess: () => setApproveOpen(false) },
          );
        }}
      />

      <ConfirmDialog
        open={rejectOpen}
        onOpenChange={(open) => {
          if (!open) {
            reject.reset();
            setRejectOpen(false);
          }
        }}
        title="拒绝发布"
        destructive
        requireReason
        reasonLabel="拒绝理由（必填）"
        confirmText="拒绝"
        description="拒绝后将终止本次发布，此操作不可撤销。"
        submitting={reject.isPending}
        error={reject.error}
        onConfirm={(reason) => {
          reject.mutate({ id: detail.id, reason }, { onSuccess: () => setRejectOpen(false) });
        }}
      />

      <ConfirmDialog
        open={cancelOpen}
        onOpenChange={(open) => {
          if (!open) {
            cancel.reset();
            setCancelOpen(false);
          }
        }}
        title="取消发布"
        destructive
        confirmText="取消发布"
        description="取消后该发布将终止，不会对目标机产生变更。"
        submitting={cancel.isPending}
        error={cancel.error}
        onConfirm={() => {
          cancel.mutate(detail.id, { onSuccess: () => setCancelOpen(false) });
        }}
      />

      <ConfirmDialog
        open={startOpen}
        onOpenChange={(open) => {
          if (!open) {
            start.reset();
            setStartOpen(false);
          }
        }}
        title="开始执行"
        confirmText="开始执行"
        description={
          <span>
            将按{" "}
            <strong>
              {formatStage("PRE_CHECK")} → {formatStage("BACKUP")} →{" "}
              {detail.kind === "ROLLBACK" ? formatStage("ROLLBACK") : formatStage("DEPLOY")} →{" "}
              {formatStage("HEALTH_CHECK")}
            </strong>{" "}
            的顺序在目标机上执行，执行期间不可取消。
          </span>
        }
        submitting={start.isPending}
        error={start.error}
        onConfirm={() => {
          start.mutate(
            { id: detail.id, confirmed: true },
            { onSuccess: () => setStartOpen(false) },
          );
        }}
      />

      <ConfirmDialog
        open={rollbackOpen}
        onOpenChange={(open) => {
          if (!open) {
            rollback.reset();
            setRollbackOpen(false);
          }
        }}
        title="发起回滚"
        confirmText="发起回滚发布"
        description={
          <span>
            将对「{detail.environmentNameSnapshot} / {detail.targetNameSnapshot}
            」发起回滚发布（回到上一个成功版本），需按发布流程审批与执行。
          </span>
        }
        submitting={rollback.isPending}
        error={rollback.error}
        onConfirm={() => {
          rollback.mutate(
            { id: detail.id, confirmed: true },
            {
              onSuccess: (created) => {
                setRollbackOpen(false);
                navigate(`/deploy/releases/${created.id}`);
              },
            },
          );
        }}
      />
    </div>
  );
}
