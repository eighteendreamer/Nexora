import { useEffect, useState } from "react";

import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { ApiError } from "@/lib/api-client";

import { useArchiveProject } from "../hooks/use-projects";
import type { ProjectDetail } from "../types";

/**
 * 归档确认对话框（**高危，需二次确认**）。
 *
 * 两条规则（`07-ui-pages.md` §6.3、决策 D112）：
 *
 * 1. **确认方式是「输入项目编码」，不是勾选复选框**。勾选会被无脑点掉
 *    （尤其是键盘 Tab + 空格）；输入一个具体值迫使操作者**确认自己操作的是哪个对象**
 *    ——这才是「高危操作二次确认」的实质：不是让人多按一次，而是让人多确认一次对象；
 * 2. **文案必须说明影响面**：归档后所有内容（含任务、缺陷、需求、测试用例）变为只读，
 *    且**可恢复**。不写「可恢复」会让人以为这是删除，从而不敢用；
 *    不写影响面会让人以为只影响项目本身。
 *
 * 这里**不复用** `ConfirmDialog`：它的 `requireReason` 是「填写任意原因」，
 * 而本对话框要求「输入值与项目编码完全一致」，语义不同（复用会让调用方
 * 不得不在外面再拦一道，反而更易漏）。
 */
export interface ProjectArchiveDialogProps {
  /** 待归档项目；`null` 表示对话框关闭。 */
  project: ProjectDetail | null;
  onOpenChange: (open: boolean) => void;
}

export function ProjectArchiveDialog({ project, onOpenChange }: ProjectArchiveDialogProps) {
  const archiveProject = useArchiveProject();
  const [typedCode, setTypedCode] = useState("");

  useEffect(() => {
    if (project === null) {
      setTypedCode("");
    }
  }, [project]);

  const apiError = archiveProject.error instanceof ApiError ? archiveProject.error : undefined;
  const matched = project !== null && typedCode.trim().toUpperCase() === project.code.toUpperCase();

  return (
    <Dialog open={project !== null} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>归档项目</DialogTitle>
          <DialogDescription>
            归档后，本项目的所有内容将变为只读，包括任务、缺陷、需求、测试用例。归档可恢复。
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-2">
          <p className="text-sm">
            即将归档：
            <span className="ml-1 font-mono">{project?.code}</span>
            <span className="ml-2 text-muted-foreground">{project?.name}</span>
          </p>
          <Label htmlFor="archive-confirm-code">
            请输入项目编码 <span className="font-mono">{project?.code}</span> 以确认
          </Label>
          <Input
            id="archive-confirm-code"
            value={typedCode}
            autoComplete="off"
            className="font-mono"
            placeholder={project?.code}
            onChange={(event) => setTypedCode(event.target.value)}
          />
          <p className="text-xs text-muted-foreground">
            归档不做任何数据变更：不会关闭进行中的迭代，也不会移除成员。归档后写操作会被拒绝。
          </p>
        </div>

        {apiError ? (
          <p className="text-sm text-destructive">
            {apiError.message}（{apiError.code}）
          </p>
        ) : null}

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button
            variant="destructive"
            disabled={!matched || archiveProject.isPending}
            onClick={() => {
              if (project !== null) {
                archiveProject.mutate(project.id, { onSuccess: () => onOpenChange(false) });
              }
            }}
          >
            {archiveProject.isPending ? "归档中…" : "确认归档"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
