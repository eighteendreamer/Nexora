/**
 * 「关联项目」对话框（`07-ui-pages` §2.5）。
 *
 * ## ⚠️⚠️ 「建议」与「已确认」必须看起来不同
 *
 * 建议是**平台推的**，它会随项目列表变化；而确认是**用户的决定**，它不会变。
 * 若两者看起来一样，用户会以为「已经定好了」—— 而它其实还会变。
 *
 * 因此本对话框：
 * 1. 有建议时，把它**置顶并标注「建议」**；
 * 2. `reason` **必须能看见**（悬浮提示）——「为什么它觉得这是项目 A 的容器」
 *    是用户能否**信任**这条建议的唯一依据（`00-scope` D3 硬规则 3）。
 *
 * ## ⚠️ `version` 必须随请求发（乐观锁）
 *
 * 两个用户同时确认不同项目时，后一个应收到 **409** 而不是**静默覆盖**。
 * 界面在 409 时提示「已被他人修改，请刷新」——**并让调用方重新拉取**。
 *
 * ## ⚠️ 「取消关联」只对已确认的应用显示
 *
 * 而它**也是「用户的决定」** —— 后端会写 `confirmedAt`，
 * 因此它同样需要 `version`。
 */
import { useState } from "react";

import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { useErrorToast, useQueryErrorToast } from "@/lib/use-error-toast";
import { useProjectList } from "@/modules/project/hooks/use-projects";

import { useResourceMutations } from "../hooks/use-resource-mutations";
import { conflictSnapshot, isVersionConflict } from "../lib/resource-format";
import type { ApplicationView } from "../types";

/**
 * 关联项目对话框。
 *
 * @param props.application 应用
 * @param props.open        是否打开
 * @param props.onOpenChange 开关回调
 */
export function LinkProjectDialog({
  application,
  open,
  onOpenChange,
}: {
  application: ApplicationView;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const [selected, setSelected] = useState<number | null>(application.projectId);
  const [message, setMessage] = useState<{ error: unknown; text: string } | null>(null);
  const mutations = useResourceMutations();

  // 对话框里的失败（校验、版本冲突、关联/取消关联）与项目列表读取失败都走全局消息提示。
  useErrorToast(message?.error, message?.text);

  // ⚠️ 复用 M06 的项目列表接口（不新造一个「可选项目」端点）
  const projects = useProjectList({ page: 1, pageSize: 100 });
  useQueryErrorToast(projects, () => "项目列表加载失败，无法关联。");
  // ⚠️ 信封 → 取 `.data`（M06 的列表接口带 `degradations`）
  const records = projects.data?.data?.records ?? [];

  // ⚠️ 有建议时把它**置顶** —— 用户最可能选的就是它
  const suggestedId = application.suggestion?.projectId ?? null;
  const ordered = [...records].sort((left, right) => {
    if (left.id === suggestedId) {
      return -1;
    }
    if (right.id === suggestedId) {
      return 1;
    }
    return 0;
  });

  const handleVersionConflict = (error: unknown) => {
    if (!isVersionConflict(error)) {
      return false;
    }
    const snapshot = conflictSnapshot(error);
    setMessage({
      error,
      text:
        snapshot === null
          ? "这个应用已被他人修改，请关闭后刷新再试。"
          : `这个应用已被他人修改（当前版本 ${snapshot.version}），请关闭后刷新再试。`,
    });
    return true;
  };

  const handleConfirm = () => {
    if (selected === null) {
      setMessage({ error: null, text: "请先选择一个项目。" });
      return;
    }
    setMessage(null);
    mutations.confirmLink.mutate(
      { applicationId: application.id, projectId: selected, version: application.version },
      {
        onSuccess: () => onOpenChange(false),
        onError: (error) => {
          if (!handleVersionConflict(error)) {
            setMessage({ error, text: error instanceof Error ? error.message : "关联失败" });
          }
        },
      },
    );
  };

  const handleUnlink = () => {
    setMessage(null);
    mutations.unlink.mutate(
      { applicationId: application.id, version: application.version },
      {
        onSuccess: () => onOpenChange(false),
        onError: (error) => {
          if (!handleVersionConflict(error)) {
            setMessage({ error, text: error instanceof Error ? error.message : "取消关联失败" });
          }
        },
      },
    );
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-lg">
        <DialogHeader>
          <DialogTitle>关联项目：{application.displayName}</DialogTitle>
          <DialogDescription>
            关联是<strong>用户的决定</strong> —— 平台只给建议，不会替你确认。
          </DialogDescription>
        </DialogHeader>

        {/* 失败（校验 / 版本冲突 / 关联失败）与项目列表读取失败都由全局消息提示承载 */}

        <div className="max-h-[50vh] space-y-1 overflow-auto">
          {projects.isPending && <p className="text-sm text-muted-foreground">加载项目中…</p>}
          {ordered.map((project) => {
            const isSuggestion = project.id === suggestedId;
            return (
              <button
                key={project.id}
                type="button"
                onClick={() => setSelected(project.id)}
                className={`flex w-full items-center justify-between rounded-md border px-3 py-2 text-left text-sm ${
                  selected === project.id ? "border-primary bg-muted" : ""
                }`}
              >
                <span>
                  <span className="font-medium">{project.name}</span>
                  <span className="ml-2 text-muted-foreground">{project.code}</span>
                  {isSuggestion && (
                    <span
                      className="ml-2 rounded bg-amber-100 px-1.5 py-0.5 text-xs text-amber-800"
                      // ⚠️ reason 必须能看见 —— 它是用户能否信任这条建议的唯一依据
                      title={application.suggestion?.reason ?? ""}
                    >
                      建议
                    </span>
                  )}
                </span>
                {selected === project.id && <span className="text-xs text-primary">已选择</span>}
              </button>
            );
          })}
          {!projects.isPending && !projects.isError && records.length === 0 && (
            <p className="text-sm text-muted-foreground">暂无可选项目</p>
          )}
        </div>

        {application.suggestion !== null && (
          <Alert>
            <AlertDescription>
              建议关联「{application.suggestion.projectName}」：
              {application.suggestion.reason}（把握：{application.suggestion.confidence}）
            </AlertDescription>
          </Alert>
        )}

        <DialogFooter className="gap-2">
          {/* ⚠️ 只有已确认的应用才有「取消关联」 */}
          {application.projectId !== null && (
            <Button variant="outline" onClick={handleUnlink}>
              取消关联
            </Button>
          )}
          <Button onClick={handleConfirm} disabled={selected === null}>
            确认关联
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
