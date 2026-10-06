/**
 * 文件管理页（`/servers/:serverId/files`）。
 *
 * ## ⚠️⚠️ 页面上**不显示**删除 / 移动 / 重命名 / 改权限
 *
 * `00-scope.md` D8：那些操作**绕过命令审计**，且后果不可逆。
 *
 * ⚠️ 是「**不显示**」，不是「显示了但点击报错」——
 * 后者会让用户以为功能坏了，然后去找客服（而客服也无能为力）。
 * 因此页面底部附一句说明：要删文件请在**终端**里执行命令（那样会被记录）。
 *
 * 后端那一侧是**结构性保障**：`SftpSession` 接口**根本没有**删除方法，
 * 因此「某条路径忘了做审计」在类型层面不可能。
 *
 * ## ⚠️ 路径含 `..` 会被后端拒绝（400）
 *
 * `ServerFilePath` 校验「绝对路径 + 无 `..` 段」——
 * 因为 `..` 能绕过上传白名单（`/tmp/../../etc/passwd` 以 `/tmp` 开头却指向 `/etc`）。
 * 前端**不做**这份校验（那会是同一规则的第二份实现），
 * 只在收到 400 时如实展示。
 */
import { useState } from "react";
import { Link, useParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { DataState } from "@/components/data-state";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "@/lib/api-client";

import { serverApi } from "../api";
import { useServerDetail } from "../hooks/use-servers";
import { serverKeys } from "../hooks/use-server-keys";
import { SERVER_PATHS } from "../lib/server-paths";
import { formatBytes, formatDateTime } from "../lib/server-format";
import { SERVER_PERMISSIONS } from "../permissions";

/**
 * 文件管理页。
 */
export function ServerFilesPage() {
  const params = useParams();
  const serverId = Number(params.serverId);
  const queryClient = useQueryClient();
  const { data: server } = useServerDetail(serverId);

  const [path, setPath] = useState("/");
  const [draftPath, setDraftPath] = useState("/");
  const [previewPath, setPreviewPath] = useState<string | null>(null);
  const [uploadFile, setUploadFile] = useState<File | null>(null);

  const enabled = Number.isFinite(serverId) && serverId > 0 && server?.credentialId !== null;

  const listQuery = useQuery({
    queryKey: [...serverKeys.all, "files", serverId, path],
    queryFn: () => serverApi.listFiles(serverId, path),
    enabled,
  });

  const previewQuery = useQuery({
    queryKey: [...serverKeys.all, "file-content", serverId, previewPath],
    queryFn: () => serverApi.readFile(serverId, previewPath ?? "/"),
    enabled: enabled && previewPath !== null,
  });

  const uploadMutation = useMutation({
    mutationFn: ({ target, file }: { target: string; file: File }) =>
      serverApi.uploadFile(serverId, target, file),
    onSuccess: () => {
      setUploadFile(null);
      void queryClient.invalidateQueries({ queryKey: [...serverKeys.all, "files", serverId] });
    },
  });

  /**
   * 跳到一个路径。
   *
   * @param next 目标路径
   */
  const go = (next: string) => {
    setPath(next);
    setDraftPath(next);
    setPreviewPath(null);
  };

  /** 面包屑分段。 */
  const segments = path.split("/").filter((segment) => segment !== "");

  return (
    <div className="flex flex-col gap-4 p-6">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold">文件管理 · {server?.name ?? ""}</h1>
          <p className="text-sm text-muted-foreground">
            只读 + 受限上传。删除 / 移动请在终端里执行命令（那样会被记录）
          </p>
        </div>
        <Button variant="outline" asChild>
          <Link to={SERVER_PATHS.detail(serverId)}>返回详情</Link>
        </Button>
      </header>

      {/* 路径面包屑 */}
      <div className="flex flex-wrap items-center gap-1 text-sm">
        <button
          type="button"
          className="text-primary hover:underline"
          onClick={() => go("/")}
        >
          /
        </button>
        {segments.map((segment, index) => {
          const target = `/${segments.slice(0, index + 1).join("/")}`;
          return (
            <span key={target} className="flex items-center gap-1">
              <span className="text-muted-foreground">/</span>
              <button
                type="button"
                className="text-primary hover:underline"
                onClick={() => go(target)}
              >
                {segment}
              </button>
            </span>
          );
        })}
      </div>

      <div className="flex flex-wrap items-end gap-2">
        <div className="grow space-y-2">
          <Input
            aria-label="路径"
            className="font-mono"
            value={draftPath}
            onChange={(event) => setDraftPath(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                go(draftPath);
              }
            }}
          />
        </div>
        <Button variant="outline" onClick={() => go(draftPath)}>
          打开
        </Button>
      </div>

      {!enabled ? (
        <Alert>
          <AlertDescription>
            该服务器尚未配置凭据，无法打开 SFTP 会话。请先在详情页绑定一个凭据。
          </AlertDescription>
        </Alert>
      ) : null}

      <DataState
        loading={listQuery.isPending}
        error={listQuery.isError ? listQuery.error : null}
        empty={(listQuery.data ?? []).length === 0}
        emptyText="这个目录是空的"
        onRetry={() => void listQuery.refetch()}
      >
        <table className="w-full text-sm">
          <thead className="text-muted-foreground">
            <tr className="border-b">
              <th className="py-1 text-left font-medium">名称</th>
              <th className="py-1 text-left font-medium">大小</th>
              <th className="py-1 text-left font-medium">权限</th>
              <th className="py-1 text-left font-medium">修改时间</th>
              <th className="py-1 text-right font-medium">操作</th>
            </tr>
          </thead>
          <tbody>
            {(listQuery.data ?? []).map((entry) => {
              const target = path.endsWith("/") ? `${path}${entry.name}` : `${path}/${entry.name}`;
              return (
                <tr key={target} className="border-b last:border-0">
                  <td className="py-1.5">
                    {entry.directory ? (
                      <button
                        type="button"
                        className="text-primary hover:underline"
                        onClick={() => go(target)}
                      >
                        {entry.name}/
                      </button>
                    ) : (
                      entry.name
                    )}
                  </td>
                  <td className="py-1.5">{entry.directory ? "—" : formatBytes(entry.sizeBytes)}</td>
                  <td className="py-1.5 font-mono text-xs">{entry.permissions}</td>
                  <td className="py-1.5 text-xs text-muted-foreground">
                    {formatDateTime(entry.modifiedAt)}
                  </td>
                  <td className="py-1.5 text-right">
                    {/* ⚠️ 只有「预览」—— 没有删除 / 移动 / 改权限 */}
                    {!entry.directory ? (
                      <Button
                        size="sm"
                        variant="ghost"
                        onClick={() => setPreviewPath(target)}
                      >
                        预览
                      </Button>
                    ) : null}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </DataState>

      <Can permission={SERVER_PERMISSIONS.FILE_WRITE}>
        <section className="space-y-2 rounded-lg border p-4">
          <h2 className="text-sm font-medium">上传文件</h2>
          <p className="text-xs text-muted-foreground">
            目标目录必须在白名单内（默认 <code className="font-mono">/tmp</code>、
            <code className="font-mono">/var/tmp</code>、<code className="font-mono">/home</code>、
            <code className="font-mono">/opt/nexora</code>）。
          </p>
          <div className="flex flex-wrap items-center gap-2">
            <Input
              type="file"
              className="w-72"
              onChange={(event) => setUploadFile(event.target.files?.[0] ?? null)}
            />
            <Button
              disabled={uploadFile === null || uploadMutation.isPending}
              onClick={() => {
                if (uploadFile) {
                  uploadMutation.mutate({ target: path, file: uploadFile });
                }
              }}
            >
              上传到当前目录
            </Button>
          </div>
          {uploadMutation.error ? (
            <Alert variant="destructive">
              <AlertDescription>
                {uploadMutation.error instanceof ApiError
                  ? uploadMutation.error.message
                  : "上传失败"}
              </AlertDescription>
            </Alert>
          ) : null}
        </section>
      </Can>

      {previewPath ? (
        <section className="space-y-2 rounded-lg border p-4">
          <div className="flex items-center justify-between">
            <h2 className="font-mono text-sm">{previewPath}</h2>
            <Button size="sm" variant="ghost" onClick={() => setPreviewPath(null)}>
              关闭
            </Button>
          </div>
          {previewQuery.isPending ? (
            <p className="text-sm text-muted-foreground">加载中…</p>
          ) : previewQuery.isError ? (
            <Alert variant="destructive">
              <AlertDescription>
                {previewQuery.error instanceof ApiError
                  ? previewQuery.error.message
                  : "读取失败"}
              </AlertDescription>
            </Alert>
          ) : previewQuery.data?.binary ? (
            <p className="text-sm text-muted-foreground">
              这是二进制文件（{formatBytes(previewQuery.data.sizeBytes)}），不做文本预览。
            </p>
          ) : (
            <>
              {previewQuery.data?.truncated ? (
                <p className="text-xs text-muted-foreground">
                  仅显示前 {formatBytes(previewQuery.data.sizeBytes)}（文件更大）
                </p>
              ) : null}
              <pre className="max-h-96 overflow-auto rounded bg-muted p-2 text-xs whitespace-pre-wrap">
                {previewQuery.data?.content}
              </pre>
            </>
          )}
        </section>
      ) : null}

      <Alert>
        <AlertDescription>
          ⚠️ 本页<strong>不提供</strong>删除 / 移动 / 重命名 / 改权限 —— 那些操作会绕过命令审计。
          要删文件请在<strong>终端</strong>里执行命令（那样会被记录）。
        </AlertDescription>
      </Alert>
    </div>
  );
}
