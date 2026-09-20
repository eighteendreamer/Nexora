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
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { ApiError } from "@/lib/api-client";

import { useTransferLead } from "../hooks/use-projects";
import { displayEmployeeName } from "../lib/project-format";
import type { ProjectDetail } from "../types";

/**
 * 转移负责人对话框（**高危，需二次确认**）。
 *
 * 三条必须做到的事：
 *
 * 1. **列出新负责人能获得的能力**：「新负责人可以修改项目设置、管理成员、归档项目」。
 *    不写清楚，操作者不知道自己在交出什么；
 * 2. **显示新旧负责人**，并要求**输入新负责人的姓名**确认（决策 D112：
 *    输入对象标识而不是勾选复选框——勾选会被无脑点掉）；
 * 3. **候选只能是该项目的在职成员**：后端要求 `newLeadEmployeeId` 是项目的
 *    `ACTIVE` 成员，否则返回 `PROJECT_LEAD_NOT_FOUND`。
 *    「把项目交给一个不在项目里的人」是一个可疑的操作——先加成员，再转移。
 *
 * 另一个必须说清的点：**这个操作不可撤销**（要撤销只能再转一次）。
 * 「原负责人保留负责人角色」开关决定了原负责人是留下还是降为普通成员；
 * 若他是唯一负责人，降级会被后端拒绝（`PROJECT_LAST_OWNER_REMOVAL`）。
 */
export interface ProjectTransferLeadDialogProps {
  /** 项目详情；`null` 表示对话框关闭。 */
  project: ProjectDetail | null;
  onOpenChange: (open: boolean) => void;
}

export function ProjectTransferLeadDialog({
  project,
  onOpenChange,
}: ProjectTransferLeadDialogProps) {
  const transferLead = useTransferLead();
  const [newLeadEmployeeId, setNewLeadEmployeeId] = useState("");
  const [keepOldLeadAsOwner, setKeepOldLeadAsOwner] = useState(true);
  const [typedName, setTypedName] = useState("");

  useEffect(() => {
    if (project === null) {
      setNewLeadEmployeeId("");
      setKeepOldLeadAsOwner(true);
      setTypedName("");
    }
  }, [project]);

  // 候选：在职成员（已离职成员不能成为负责人，后端也会拒绝）
  const candidates = (project?.members ?? []).filter((member) => member.status === "ACTIVE");
  const selected = candidates.find((member) => String(member.employeeId) === newLeadEmployeeId);
  const selectedName = selected?.employeeName ?? null;
  const selectedDisplay = selected
    ? displayEmployeeName(selected.employeeId, selected.employeeName)
    : "";

  const apiError = transferLead.error instanceof ApiError ? transferLead.error : undefined;
  const matched = selected !== undefined && typedName.trim() === (selectedName ?? selectedDisplay);

  return (
    <Dialog open={project !== null} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>转移项目负责人</DialogTitle>
          <DialogDescription>
            新负责人可以修改项目设置、管理成员、归档项目。此操作不可撤销——要撤销只能再转移一次。
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-1 text-sm">
          <p>
            当前负责人：
            <span className="ml-1">
              {displayEmployeeName(
                project?.leadEmployeeId ?? null,
                project?.leadEmployeeName ?? null,
              )}
            </span>
          </p>
        </div>

        <div className="space-y-2">
          <Label htmlFor="transfer-new-lead">新负责人</Label>
          <Select
            value={newLeadEmployeeId}
            onValueChange={(value) => {
              setNewLeadEmployeeId(value);
              setTypedName("");
            }}
          >
            <SelectTrigger id="transfer-new-lead">
              <SelectValue placeholder="选择一名在职成员" />
            </SelectTrigger>
            <SelectContent>
              {candidates.map((member) => (
                <SelectItem key={member.id} value={String(member.employeeId)}>
                  {displayEmployeeName(member.employeeId, member.employeeName)}
                  {member.role === "OWNER" ? "（已是负责人）" : ""}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          {candidates.length === 0 ? (
            <p className="text-xs text-muted-foreground">
              当前没有可选的在职成员：转移前请先在成员页把他加入项目。
            </p>
          ) : null}
        </div>

        <div className="flex items-center gap-3">
          <Switch
            id="transfer-keep-old-lead"
            checked={keepOldLeadAsOwner}
            onCheckedChange={setKeepOldLeadAsOwner}
          />
          <Label htmlFor="transfer-keep-old-lead">原负责人保留负责人角色</Label>
        </div>
        <p className="text-xs text-muted-foreground">
          关闭后原负责人降为普通成员；若他是唯一的负责人，后端会拒绝（项目必须至少有一个负责人）。
        </p>

        <div className="space-y-2">
          <Label htmlFor="transfer-confirm-name">
            请输入新负责人的姓名 <span className="font-mono">{selectedDisplay || "—"}</span> 以确认
          </Label>
          <Input
            id="transfer-confirm-name"
            value={typedName}
            autoComplete="off"
            disabled={selected === undefined}
            placeholder={selectedDisplay || "请先选择新负责人"}
            onChange={(event) => setTypedName(event.target.value)}
          />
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
            disabled={!matched || transferLead.isPending}
            onClick={() => {
              if (project !== null && selected !== undefined) {
                transferLead.mutate(
                  {
                    projectId: project.id,
                    payload: {
                      newLeadEmployeeId: selected.employeeId,
                      keepOldLeadAsOwner,
                      confirmed: true,
                    },
                  },
                  { onSuccess: () => onOpenChange(false) },
                );
              }
            }}
          >
            {transferLead.isPending ? "转移中…" : "确认转移"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
