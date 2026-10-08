/**
 * 容器操作按钮组（启动 / 停止 / 重启 / 删除 / 重建 / 日志 / 详情 / 终端）。
 *
 * ## ⚠️⚠️ 「权限决定看不看得见，属性决定能不能点」（`07-ui-pages` §3.1）
 *
 * - **权限点**（`resource:container:rebuild` 等）→ 按钮**是否存在**；
 * - **资源属性**（`composeProject != null`）→ 按钮**是否可点**。
 *
 * ⚠️ 这两件事**不能混**：把「非 Compose 容器不能重建」做成一个权限判断，
 * 会让「有权限的人看不出为什么不能点」。
 * 因此重建按钮对非 Compose 容器**照常显示但禁用**，并用 `title` 说明原因。
 *
 * ## ⚠️⚠️ 502（命令在被管的机器上失败）**不是「服务器错误」**
 *
 * 失败的是**被管的机器**（上游），不是平台自己。
 * 因此错误提示必须展示 `stderrExcerpt`（Docker 自己说的话），
 * 而不是一句笼统的「请求失败」—— 后者会让用户以为平台坏了。
 *
 * ## ⚠️ 终端**跳转到 M10 的宿主机终端**，不做 `docker exec`
 *
 * `docker exec` 会**绕过 M10 的命令审计**（`00-scope` §五 第 9 条）——
 * 审计只记「在宿主机上执行了 `docker exec …`」，容器里做了什么**完全没有记录**。
 * 因此这里只有一个**跳转**，没有终端组件。
 */
import { useState } from "react";
import { useNavigate } from "react-router-dom";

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
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";

import { useResourceMutations } from "../hooks/use-resource-mutations";
import { resourceApi } from "../api";
import {
  formatDurationMs,
  isConfirmationRequired,
  operationFailureData,
} from "../lib/resource-format";
import { serverTerminalPath } from "../lib/resource-paths";
import { RESOURCE_PERMISSIONS } from "../permissions";
import type { OperationOutcome, ResourceContainerRef } from "../types";

/** 需要二次确认的动作（**不可逆或会中断服务**）。 */
type ConfirmableAction = "remove" | "rebuild";

/** 动作的中文名与说明。 */
const CONFIRM_TEXT: Record<ConfirmableAction, { title: string; body: string }> = {
  remove: {
    title: "删除容器",
    // ⚠️ 这里是**字符串**（不是 JSX），因此不能写 `<strong>` ——
    //    也**不能**写 markdown 的 `**`：JSX 不会解析它，用户会看到字面上的星号。
    body:
      "删除后不可逆，容器内的临时数据会丢失。若它是 Compose 管理的，" + "下次 up 会重新创建它。",
  },
  rebuild: {
    title: "重建容器",
    body:
      "重建会销毁并新建容器，期间服务会短暂中断。" +
      "它使用 Compose 文件与工作目录，因此只会对 Compose 容器生效。",
  },
};

/**
 * 容器操作按钮组。
 *
 * @param props.container 容器（**含行 id** —— 操作端点用的是行 id）
 */
export function ContainerActions({ container }: { container: ResourceContainerRef }) {
  const navigate = useNavigate();
  const mutations = useResourceMutations();
  const [confirming, setConfirming] = useState<ConfirmableAction | null>(null);
  const [outcome, setOutcome] = useState<OperationOutcome | null>(null);
  const [failure, setFailure] = useState<string | null>(null);

  const rowId = container.rowId;
  const isCompose = container.container.composeProject !== null;

  /** 统一处理一次操作的结果（**502 要展示 Docker 自己说的话**）。 */
  const handleError = (error: unknown) => {
    const data = operationFailureData(error);
    if (data !== null) {
      // ⚠️ 失败的是**被管的机器** —— 展示它的 stderr，而不是「服务器错误」
      setFailure(
        `命令在被管的机器上失败了（退出码 ${data.exitCode}）${
          data.stderrExcerpt === null ? "" : `：${data.stderrExcerpt}`
        }`,
      );
      return;
    }
    if (isConfirmationRequired(error)) {
      setFailure("这个操作需要二次确认（前端漏了确认框，请重试）。");
      return;
    }
    setFailure(error instanceof Error ? error.message : "操作失败");
  };

  const runSimple = (mutate: (id: number) => void) => {
    setFailure(null);
    setOutcome(null);
    mutate(rowId);
  };

  /**
   * 执行一次「读」操作（日志 / 详情）。
   *
   * ⚠️ 它们走 `resourceApi` 而**不是** mutation —— 它们是**读**，
   * 只是返回的形状与写操作相同（都是 `OperationOutcome`）。
   *
   * @param action 取结果的函数
   */
  const runRead = async (action: () => Promise<OperationOutcome>) => {
    setFailure(null);
    setOutcome(null);
    try {
      setOutcome(await action());
    } catch (error) {
      handleError(error);
    }
  };

  const confirmAndRun = () => {
    if (confirming === "remove") {
      mutations.removeContainer.mutate(rowId, { onError: handleError });
    } else if (confirming === "rebuild") {
      mutations.rebuildContainer.mutate(rowId, { onError: handleError });
    }
    setConfirming(null);
  };

  return (
    <div className="flex flex-wrap items-center gap-2">
      <Can permission={RESOURCE_PERMISSIONS.CONTAINER_START}>
        <Button
          size="sm"
          variant="outline"
          onClick={() => runSimple(mutations.startContainer.mutate)}
        >
          启动
        </Button>
      </Can>
      <Can permission={RESOURCE_PERMISSIONS.CONTAINER_STOP}>
        <Button
          size="sm"
          variant="outline"
          onClick={() => runSimple(mutations.stopContainer.mutate)}
        >
          停止
        </Button>
      </Can>
      <Can permission={RESOURCE_PERMISSIONS.CONTAINER_RESTART}>
        <Button
          size="sm"
          variant="outline"
          onClick={() => runSimple(mutations.restartContainer.mutate)}
        >
          重启
        </Button>
      </Can>
      <Can permission={RESOURCE_PERMISSIONS.CONTAINER_REBUILD}>
        <Button
          size="sm"
          variant="outline"
          disabled={!isCompose}
          // ⚠️ 属性决定「能不能点」，权限决定「看不看得见」
          title={
            isCompose ? undefined : "只有 Compose 管理的容器才能重建（需要 compose 文件与工作目录）"
          }
          onClick={() => setConfirming("rebuild")}
        >
          重建
        </Button>
      </Can>
      <Can permission={RESOURCE_PERMISSIONS.CONTAINER_LOGS}>
        <Button
          size="sm"
          variant="outline"
          onClick={() => void runRead(() => resourceApi.containerLogs(rowId, 200))}
        >
          日志
        </Button>
      </Can>
      <Can permission={RESOURCE_PERMISSIONS.CONTAINER_INSPECT}>
        <Button
          size="sm"
          variant="outline"
          onClick={() => void runRead(() => resourceApi.containerInspect(rowId))}
        >
          详情
        </Button>
      </Can>
      <Can permission={RESOURCE_PERMISSIONS.CONTAINER_REMOVE}>
        <Button size="sm" variant="destructive" onClick={() => setConfirming("remove")}>
          删除
        </Button>
      </Can>
      {/* ⚠️ 终端跳转到 M10 的宿主机终端（用的是 M10 的 server:terminal 权限） */}
      <Button
        size="sm"
        variant="ghost"
        onClick={() => navigate(serverTerminalPath(container.serverId))}
      >
        终端
      </Button>

      {failure !== null && (
        <Alert variant="destructive" className="w-full">
          <AlertDescription>{failure}</AlertDescription>
        </Alert>
      )}

      <AlertDialog open={confirming !== null} onOpenChange={(open) => !open && setConfirming(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>
              {confirming === null ? "" : CONFIRM_TEXT[confirming].title}
            </AlertDialogTitle>
            <AlertDialogDescription>
              {confirming === null ? "" : CONFIRM_TEXT[confirming].body}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>取消</AlertDialogCancel>
            <AlertDialogAction onClick={confirmAndRun}>确认</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <Dialog open={outcome !== null} onOpenChange={(open) => !open && setOutcome(null)}>
        <DialogContent className="max-w-3xl">
          <DialogHeader>
            <DialogTitle>{outcome?.action ?? ""} 结果</DialogTitle>
            <DialogDescription>
              退出码 {outcome?.exitCode ?? "—"} · 耗时{" "}
              {formatDurationMs(outcome?.durationMs ?? null)}
              {" · "}
              <span className="text-muted-foreground">
                输出<strong>原样返回，不做脱敏</strong>（那是这台机器上服务自己的输出）
              </span>
            </DialogDescription>
          </DialogHeader>
          {/* ⚠️ 独立的滚动区 —— 与页面共用滚动条会让「滚到日志结尾」变成「滚动了整个页面」 */}
          <pre className="max-h-[60vh] overflow-auto rounded-md bg-muted p-3 text-xs">
            {outcome?.stdout === "" ? "（无输出）" : outcome?.stdout}
            {outcome !== null && outcome.stderr !== "" ? `\n--- stderr ---\n${outcome.stderr}` : ""}
          </pre>
        </DialogContent>
      </Dialog>
    </div>
  );
}
