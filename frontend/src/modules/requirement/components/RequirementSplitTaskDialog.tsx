import { useState, type FormEvent } from "react";
import { toast } from "sonner";

import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { ApiError } from "@/lib/api-client";
import { taskApi } from "@/modules/task/api";
import type { TaskDetail } from "@/modules/task/types";

import type { RequirementDetail } from "../types";

import { RequirementTextarea } from "./RequirementTextarea";

export interface RequirementSplitTaskDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  requirement: RequirementDetail;
  onCreated: (task: TaskDetail) => void;
}

const SPLIT_TASK_TYPES = [
  { value: "TASK", label: "任务" },
  { value: "IMPROVEMENT", label: "改进" },
  { value: "BUG", label: "缺陷" },
  { value: "TECHNICAL_DEBT", label: "技术债" },
] as const;

/**
 * 将当前需求直接拆分为研发任务，并自动建立任务与需求的关联关系。
 */
export function RequirementSplitTaskDialog({
  open,
  onOpenChange,
  requirement,
  onCreated,
}: RequirementSplitTaskDialogProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>拆分为任务</DialogTitle>
        </DialogHeader>
        {open ? (
          <SplitTaskForm
            requirement={requirement}
            onClose={() => onOpenChange(false)}
            onCreated={onCreated}
          />
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

function SplitTaskForm({
  requirement,
  onClose,
  onCreated,
}: {
  requirement: RequirementDetail;
  onClose: () => void;
  onCreated: (task: TaskDetail) => void;
}) {
  const [title, setTitle] = useState(requirement.title);
  const [taskType, setTaskType] = useState<string>("TASK");
  const [description, setDescription] = useState(requirement.description ?? "");
  const [dueDate, setDueDate] = useState(requirement.dueDate ?? "");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (requirement.projectId === null) {
      setError("需求尚未关联项目，无法拆分任务。");
      return;
    }
    const trimmedTitle = title.trim();
    if (trimmedTitle === "") {
      setError("请填写任务标题。");
      return;
    }
    setSubmitting(true);
    setError(null);
    try {
      const created = await taskApi.create({
        projectId: requirement.projectId,
        title: trimmedTitle,
        description: description.trim() === "" ? undefined : description.trim(),
        taskType,
        priority: requirement.priority ?? undefined,
        dueDate: dueDate.trim() === "" ? undefined : dueDate.trim(),
      });
      try {
        await taskApi.replaceRequirements(created.id, {
          version: created.version,
          requirementIds: [requirement.id],
        });
      } catch {
        // 即使关联失败，任务本身已创建成功，仍交由外层展示任务入口
      }
      onCreated(created);
      onClose();
    } catch (err) {
      // 提交失败走全局提示：对话框里只留**字段级**校验（2026-12-17 口径）
      if (err instanceof ApiError) {
        toast.error(err.message);
      } else if (err instanceof Error) {
        toast.error(err.message);
      } else {
        toast.error("拆分任务失败，请稍后重试。");
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form className="space-y-4" onSubmit={(e) => void handleSubmit(e)}>
      <div className="space-y-1.5">
        <Label htmlFor="split-task-title">任务标题 *</Label>
        <Input
          id="split-task-title"
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          maxLength={256}
          required
        />
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-1.5">
          <Label htmlFor="split-task-type">任务类型</Label>
          <Select value={taskType} onValueChange={setTaskType}>
            <SelectTrigger id="split-task-type" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {SPLIT_TASK_TYPES.map((item) => (
                <SelectItem key={item.value} value={item.value}>
                  {item.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        <div className="space-y-1.5">
          <Label htmlFor="split-task-due">截止日期</Label>
          <Input
            id="split-task-due"
            type="date"
            value={dueDate}
            onChange={(e) => setDueDate(e.target.value)}
          />
        </div>
      </div>

      <div className="space-y-1.5">
        <Label htmlFor="split-task-desc">任务描述</Label>
        <RequirementTextarea
          id="split-task-desc"
          rows={4}
          value={description}
          onChange={(e) => setDescription(e.target.value)}
          placeholder="补充实现要点或验收标准"
        />
      </div>

      {error !== null ? <p className="text-sm text-destructive">{error}</p> : null}

      <DialogFooter>
        <Button type="button" variant="outline" onClick={onClose}>
          取消
        </Button>
        <Button type="submit" disabled={submitting}>
          {submitting ? "创建中…" : "创建并关联任务"}
        </Button>
      </DialogFooter>
    </form>
  );
}
