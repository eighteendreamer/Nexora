/**
 * Docker 页（`/resources/docker`）—— 一台服务器上的 5 类 Docker 资源。
 *
 * ## ⚠️⚠️ 必须先选服务器
 *
 * 容器 / 镜像 / 卷 / 网络 / Compose 项目都是**某台机器上的**（`07-ui-pages` §2.2）。
 *
 * ## ⚠️⚠️ 一次请求给全部 5 类（不是 5 个请求）
 *
 * `GET /servers/{id}/resources` 一次返回 6 类（含 Nginx）——
 * 拆成多次请求会让页面**逐块闪烁**，且多次请求之间数据可能不一致
 * （第 3 次请求时刚好又跑了一轮发现）。
 * **判据：同一个页面同时展示的数据，应当来自同一次请求。**
 *
 * ## ⚠️ 清理是**服务器级**且**不可逆**
 *
 * 它可能删掉**别的项目**的镜像 —— 因此确认文案必须写清这一点，
 * 而不是一句「确定要清理吗？」。
 */
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { DataState } from "@/components/data-state";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { DiscoveryPanel } from "../components/DiscoveryPanel";
import { ContainerStateBadge } from "../components/ResourceBadges";
import { ResourceServerSelect, ServerRequiredHint } from "../components/ResourceServerSelect";
import { useResourceMutations } from "../hooks/use-resource-mutations";
import { useServerResources } from "../hooks/use-resources";
import {
  formatPorts,
  isConfirmationRequired,
  operationFailureData,
  shortId,
} from "../lib/resource-format";
import { RESOURCE_PERMISSIONS } from "../permissions";

/**
 * Docker 页。
 */
export function DockerPage() {
  const [serverId, setServerId] = useState<number | null>(null);
  const [cleanOpen, setCleanOpen] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const mutations = useResourceMutations();
  const { data, isPending, isError, error, refetch } = useServerResources(serverId ?? 0);

  const handleClean = () => {
    if (serverId === null) {
      return;
    }
    setFailure(null);
    mutations.clean.mutate(serverId, {
      onSuccess: () => setCleanOpen(false),
      onError: (cleanError) => {
        setCleanOpen(false);
        const detail = operationFailureData(cleanError);
        if (detail !== null) {
          // ⚠️ 失败的是**被管的机器**，不是平台 —— 展示它自己的 stderr
          setFailure(
            `清理命令在服务器上失败了（退出码 ${detail.exitCode}）${
              detail.stderrExcerpt === null ? "" : `：${detail.stderrExcerpt}`
            }`,
          );
          return;
        }
        setFailure(
          isConfirmationRequired(cleanError)
            ? "清理需要二次确认（前端漏了确认框，请重试）。"
            : cleanError instanceof Error
              ? cleanError.message
              : "清理失败",
        );
      },
    });
  };

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">Docker</h1>
          <p className="text-sm text-muted-foreground">
            一台服务器上的容器 / 镜像 / 卷 / 网络 / Compose 项目。数据来自最近一次发现。
          </p>
        </div>
        <div className="flex items-end gap-2">
          <ResourceServerSelect value={serverId} onChange={setServerId} />
          <Can permission={RESOURCE_PERMISSIONS.CLEAN}>
            <Button
              variant="destructive"
              disabled={serverId === null}
              onClick={() => setCleanOpen(true)}
            >
              清理未使用资源
            </Button>
          </Can>
        </div>
      </header>

      {failure !== null && (
        <Alert variant="destructive">
          <AlertDescription>{failure}</AlertDescription>
        </Alert>
      )}

      {serverId === null ? (
        <ServerRequiredHint />
      ) : (
        <>
          <DiscoveryPanel serverId={serverId} />

          <DataState
            loading={isPending}
            error={isError ? error : undefined}
            empty={
              data !== undefined &&
              data.containers.length === 0 &&
              data.images.length === 0 &&
              data.volumes.length === 0 &&
              data.networks.length === 0 &&
              data.composeProjects.length === 0
            }
            emptyText="这台服务器上还没有任何发现结果 —— 点上面的「立即发现」。"
            onRetry={() => void refetch()}
          >
            {data !== undefined && (
              <Tabs defaultValue="containers">
                <TabsList>
                  <TabsTrigger value="containers">容器（{data.containers.length}）</TabsTrigger>
                  <TabsTrigger value="images">镜像（{data.images.length}）</TabsTrigger>
                  <TabsTrigger value="volumes">卷（{data.volumes.length}）</TabsTrigger>
                  <TabsTrigger value="networks">网络（{data.networks.length}）</TabsTrigger>
                  <TabsTrigger value="compose">
                    Compose（{data.composeProjects.length}）
                  </TabsTrigger>
                </TabsList>

                <TabsContent value="containers">
                  <Table>
                    <TableHeader>
                      <TableRow>
                        <TableHead>名称</TableHead>
                        <TableHead>状态</TableHead>
                        <TableHead>镜像</TableHead>
                        <TableHead>端口</TableHead>
                        <TableHead>容器 id</TableHead>
                        <TableHead>操作</TableHead>
                      </TableRow>
                    </TableHeader>
                    <TableBody>
                      {data.containers.map((container) => (
                        <TableRow key={container.containerId}>
                          <TableCell className="font-medium">{container.name}</TableCell>
                          <TableCell>
                            <ContainerStateBadge
                              status={container.state}
                              statusText={container.statusText}
                            />
                          </TableCell>
                          <TableCell className="max-w-xs truncate font-mono text-xs">
                            {container.imageRef}
                          </TableCell>
                          <TableCell className="text-xs">
                            {formatPorts(container.publishedPorts)}
                          </TableCell>
                          <TableCell className="font-mono text-xs">
                            {shortId(container.containerId)}
                          </TableCell>
                          <TableCell>
                            {/* ⚠️ 这里没有行 id —— 操作按钮在「资源」页（它才返回 rowId） */}
                            <span className="text-xs text-muted-foreground">在「资源」页操作</span>
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TabsContent>

                <TabsContent value="images">
                  <Table>
                    <TableHeader>
                      <TableRow>
                        <TableHead>仓库</TableHead>
                        <TableHead>标签</TableHead>
                        <TableHead>大小</TableHead>
                        <TableHead>创建</TableHead>
                        <TableHead>镜像 id</TableHead>
                      </TableRow>
                    </TableHeader>
                    <TableBody>
                      {data.images.map((image) => (
                        <TableRow key={image.imageId}>
                          <TableCell className="font-mono text-xs">{image.repository}</TableCell>
                          <TableCell>{image.tag}</TableCell>
                          {/* ⚠️ 人读字段可为 null —— 显示「—」而不是 0 */}
                          <TableCell>{image.sizeText ?? "—"}</TableCell>
                          <TableCell>{image.createdText ?? "—"}</TableCell>
                          <TableCell className="font-mono text-xs" title={image.imageId}>
                            {shortId(image.imageId)}
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TabsContent>

                <TabsContent value="volumes">
                  <Table>
                    <TableHeader>
                      <TableRow>
                        <TableHead>名称</TableHead>
                        <TableHead>驱动</TableHead>
                        <TableHead>作用域</TableHead>
                        <TableHead>挂载点</TableHead>
                      </TableRow>
                    </TableHeader>
                    <TableBody>
                      {data.volumes.map((volume) => (
                        <TableRow key={volume.name}>
                          <TableCell className="font-medium">{volume.name}</TableCell>
                          <TableCell>{volume.driver ?? "—"}</TableCell>
                          <TableCell>{volume.scope ?? "—"}</TableCell>
                          <TableCell className="font-mono text-xs">
                            {volume.mountpoint ?? "—"}
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TabsContent>

                <TabsContent value="networks">
                  <Table>
                    <TableHeader>
                      <TableRow>
                        <TableHead>名称</TableHead>
                        <TableHead>驱动</TableHead>
                        <TableHead>作用域</TableHead>
                        <TableHead>内部</TableHead>
                      </TableRow>
                    </TableHeader>
                    <TableBody>
                      {data.networks.map((network) => (
                        <TableRow key={network.name}>
                          <TableCell className="font-medium">{network.name}</TableCell>
                          <TableCell>{network.driver ?? "—"}</TableCell>
                          <TableCell>{network.scope ?? "—"}</TableCell>
                          <TableCell>{network.internal ? "是" : "否"}</TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TabsContent>

                <TabsContent value="compose">
                  <Table>
                    <TableHeader>
                      <TableRow>
                        <TableHead>项目</TableHead>
                        <TableHead>状态</TableHead>
                        <TableHead>配置文件</TableHead>
                      </TableRow>
                    </TableHeader>
                    <TableBody>
                      {data.composeProjects.map((project) => (
                        <TableRow key={project.name}>
                          <TableCell className="font-medium">{project.name}</TableCell>
                          {/* ⚠️ status 是**带退出码的串**（`exited(14)`），不是枚举 */}
                          <TableCell className="font-mono text-xs">{project.status}</TableCell>
                          <TableCell className="font-mono text-xs">
                            {project.configFiles.join("，") || "—"}
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TabsContent>
              </Tabs>
            )}
          </DataState>
        </>
      )}

      <AlertDialog open={cleanOpen} onOpenChange={setCleanOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>清理未使用的资源</AlertDialogTitle>
            <AlertDialogDescription>
              它会执行 <code className="font-mono">docker system prune -f</code>， 删除
              <strong>未使用的容器、网络与镜像</strong>。 ⚠️ 它<strong>可能删掉别的项目</strong>
              还没跑起来的镜像 —— 这个操作<strong>不可逆</strong>。
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>取消</AlertDialogCancel>
            <AlertDialogAction onClick={handleClean}>确认清理</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  );
}
