/**
 * 制品详情（`/artifacts/:id`）—— `07` §四（本模块的主页面）。
 *
 * ## ⚠️ 头部必须显示的事实（`07` §4.2）
 *
 * `sha256`（校验和是**制品的身份**）/ `expiresAt`（**时间**，不是「已过期」三个字）/
 * `sourceRunId`（「这是哪次构建出来的」）/ `kind`（决定显示存储键还是坐标）。
 *
 * ## ⚠️⚠️ 下载是**两道门**
 *
 * 本模块的 `artifact:download`（证明「你能要这个制品」）+ M19 的 `storage:download`
 * （证明「你能拿这个对象」）。文案里要说清 —— 否则用户拿到 403 会以为是本模块的错。
 *
 * ## ⚠️ 删除的确认文案必须写「字节不会在这里删」
 *
 * 设计稿原本写「删记录 + 删字节」，实现期发现**做不到**（M19 门面没有删除方法，
 * 且它的删除要求 objectId + version + storage:delete 权限）→ 本模块只删登记记录。
 * 文案如实说：字节需在「存储」页清理（`02` §3.5 的实现期修正）。
 */
import { ArrowLeft, ClipboardCopy, Download, ShieldCheck, Trash2 } from "lucide-react";
import { useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { formatAbsoluteTime, formatRelativeTime } from "@/lib/time-format";
import { storageApi } from "@/modules/storage";

import { ArtifactStatusBadge, ArtifactTypeBadge } from "../components/ArtifactTypeBadge";
import { useArtifact, useDeleteArtifact, useVerifyArtifact } from "../hooks/use-artifact";
import { artifactApi } from "../api";
import { describeExpiry, formatOciCoordinate, formatSize } from "../lib/artifact-display";
import { describeArtifactError } from "../lib/artifact-error-messages";
import { ARTIFACT_PERMISSIONS } from "../permissions";

export function ArtifactDetailPage() {
  const params = useParams();
  const navigate = useNavigate();
  const id = Number(params.id ?? 0);
  const artifact = useArtifact(id);
  const deleteArtifact = useDeleteArtifact();
  const verify = useVerifyArtifact();

  const [deleteOpen, setDeleteOpen] = useState(false);
  const [downloadError, setDownloadError] = useState<unknown>(null);
  const [copied, setCopied] = useState(false);
  const [verifyHint, setVerifyHint] = useState<string | null>(null);

  const detail = artifact.data;

  const copyReference = async () => {
    try {
      const reference = await artifactApi.reference(id);
      try {
        await navigator.clipboard.writeText(reference.artifactRef);
        setCopied(true);
      } catch {
        // ⚠️ 剪贴板不可用（http / 权限）→ 回落到显示文本供手选，**不静默失败**
        setVerifyHint(`复制失败 —— 请手动复制：${reference.artifactRef}`);
      }
    } catch (error) {
      setVerifyHint(describeArtifactError(error));
    }
  };

  const download = async () => {
    setDownloadError(null);
    try {
      const result = await artifactApi.download(id);
      if (result.kind === "OCI" && result.pullReference !== null) {
        setVerifyHint(`镜像请执行：docker pull ${result.pullReference}`);
        return;
      }
      if (result.storageKey !== null) {
        // ⚠️ 字节走 M19（本模块不代理）—— 这里只取预签名地址并跳转
        const url = await storageApi.downloadUrlByKey(result.storageKey);
        window.location.href = url.url;
      }
    } catch (error) {
      setDownloadError(error);
    }
  };

  if (artifact.isLoading) {
    return <p className="text-muted-foreground text-sm">加载中…</p>;
  }

  if (artifact.error !== null) {
    return (
      <Alert variant="destructive">
        <AlertTitle>打不开这个制品</AlertTitle>
        <AlertDescription>{describeArtifactError(artifact.error)}</AlertDescription>
      </Alert>
    );
  }

  if (detail === undefined) {
    return <p className="text-muted-foreground text-sm">制品不存在。</p>;
  }

  const expiryHint = describeExpiry(detail);

  return (
    <div className="space-y-4">
      <a
        className="text-muted-foreground inline-flex items-center gap-1 text-sm hover:underline"
        href="/artifacts"
      >
        <ArrowLeft className="size-4" />
        返回制品列表
      </a>

      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-xl font-semibold tracking-tight">{detail.version}</h1>
        <ArtifactTypeBadge kind={detail.kind} fileType={detail.fileType} />
        <ArtifactStatusBadge status={detail.status} expired={detail.expired} />
        <span className="text-muted-foreground text-sm">
          {detail.repositoryName ?? "—"} · {formatSize(detail.sizeBytes, detail.kind)}
        </span>
      </div>

      {expiryHint !== null ? (
        <Alert>
          <AlertDescription>{expiryHint}</AlertDescription>
        </Alert>
      ) : null}

      <div className="flex flex-wrap items-center gap-2">
        <Can permission={ARTIFACT_PERMISSIONS.DOWNLOAD}>
          <Button onClick={() => void download()}>
            <Download />
            下载
          </Button>
        </Can>
        <Can permission={ARTIFACT_PERMISSIONS.VIEW}>
          <Button variant="outline" onClick={() => void copyReference()}>
            <ClipboardCopy />
            {copied ? "已复制引用" : "复制 artifactRef"}
          </Button>
          <Button
            variant="outline"
            onClick={() =>
              verify.mutate(id, {
                onSuccess: (result) => {
                  setVerifyHint(
                    result.ready === null
                      ? (result.hint ?? "无法核对")
                      : result.ready
                        ? `对象状态：${result.objectStatus ?? "READY"}（字节在位）`
                        : `对象状态：${result.objectStatus ?? "不存在"} —— ${result.hint ?? ""}`,
                  );
                },
                onError: (error) => setVerifyHint(describeArtifactError(error)),
              })
            }
          >
            <ShieldCheck />
            核对字节
          </Button>
        </Can>
        <Can permission={ARTIFACT_PERMISSIONS.MANAGE}>
          <Button variant="destructive" onClick={() => setDeleteOpen(true)}>
            <Trash2 />
            删除
          </Button>
        </Can>
      </div>

      {downloadError !== null ? (
        <Alert variant="destructive">
          <AlertDescription>{describeArtifactError(downloadError)}</AlertDescription>
        </Alert>
      ) : null}

      {verifyHint !== null ? (
        <Alert>
          <AlertDescription>{verifyHint}</AlertDescription>
        </Alert>
      ) : null}

      <dl className="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <div className="space-y-1">
          <dt className="text-muted-foreground text-xs">校验和（sha256）</dt>
          <dd className="font-mono text-xs break-all">{detail.sha256}</dd>
        </div>
        <div className="space-y-1">
          <dt className="text-muted-foreground text-xs">
            {detail.kind === "FILE" ? "存储键" : "OCI 坐标"}
          </dt>
          <dd className="font-mono text-xs break-all">
            {detail.kind === "FILE" ? (detail.storageKey ?? "—") : formatOciCoordinate(detail)}
          </dd>
        </div>
        <div className="space-y-1">
          <dt className="text-muted-foreground text-xs">来源构建</dt>
          <dd className="text-sm">
            {detail.sourceRunId === null ? (
              "—"
            ) : (
              <a className="hover:underline" href={`/ci/runs/${detail.sourceRunId}`}>
                #{detail.sourceRunId}
              </a>
            )}
          </dd>
        </div>
        <div className="space-y-1">
          <dt className="text-muted-foreground text-xs">过期时间</dt>
          <dd className="text-sm">
            {detail.expiresAt === null ? (
              <Badge variant="outline">永久保留</Badge>
            ) : (
              <span title={formatAbsoluteTime(detail.expiresAt)}>
                {formatAbsoluteTime(detail.expiresAt)}
              </span>
            )}
          </dd>
        </div>
        <div className="space-y-1">
          <dt className="text-muted-foreground text-xs">登记时间</dt>
          <dd className="text-sm" title={formatAbsoluteTime(detail.createdAt)}>
            {formatRelativeTime(detail.createdAt)}
          </dd>
        </div>
        <div className="space-y-1">
          <dt className="text-muted-foreground text-xs">描述</dt>
          <dd className="text-sm">{detail.description ?? "—"}</dd>
        </div>
      </dl>

      <ConfirmDialog
        open={deleteOpen}
        onOpenChange={(open) => {
          setDeleteOpen(open);
          if (!open) {
            deleteArtifact.reset();
          }
        }}
        title="删除这个制品？"
        destructive
        confirmText="确认删除"
        description={
          <>
            将删除「{detail.version}」的登记记录。对象存储中的文件不会一并删除，需在「
            <Link to="/storage" className="underline">
              对象存储
            </Link>
            」页清理。
          </>
        }
        submitting={deleteArtifact.isPending}
        error={deleteArtifact.error}
        onConfirm={() => {
          deleteArtifact.mutate(
            { id, confirmed: true },
            {
              onSuccess: () => {
                setDeleteOpen(false);
                navigate("/artifacts", { replace: true });
              },
            },
          );
        }}
      />
    </div>
  );
}
