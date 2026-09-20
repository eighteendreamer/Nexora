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
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";
import { ApiError } from "@/lib/api-client";

import { useRemoveMember } from "../hooks/use-project-members";
import { displayEmployeeName } from "../lib/project-format";
import type { ProjectMember } from "../types";

/**
 * 移除成员对话框（**高危，需二次确认**）。
 *
 * 文案必须说清三件事（`07-ui-pages.md` §6.3）：
 *
 * 1. **移除后他将看不到本项目**——这是一次**隐性权限变更**：移除会同时收窄
 *    他的数据范围（`SELF` 数据范围下「我参与的项目」不再包含本项目）。
 *    不写这一句，操作者会以为只是「从名单里去掉一个名字」；
 * 2. **若他是负责人需先转移**：最后一个负责人的移除会被后端拒绝
 *    （`PROJECT_LAST_OWNER_REMOVAL`）。前端也禁用了按钮，但**前端禁用只是体验**，
 *    真正的拒绝在后端；
 * 3. **不会动他名下的工作**：移除不做任何跨模块副作用（不动他在任务 / 缺陷里
 *    已指派的工作，那需要 M06 依赖 M08，禁止）。说清这一点可以避免
 *    「移除后任务丢了吗」的疑虑。
 *
 * 确认方式是**勾选**（不是输入姓名）：移除单个成员的影响面明确且可逆
 * （重新加入即可），与归档 / 转移负责人这两处「输入对象标识」的严格度不同。
 */
export interface ProjectMemberRemoveDialogProps {
  /** 待移除成员；`null` 表示对话框关闭。 */
  member: ProjectMember | null;
  projectId: number;
  onOpenChange: (open: boolean) => void;
}

export function ProjectMemberRemoveDialog({
  member,
  projectId,
  onOpenChange,
}: ProjectMemberRemoveDialogProps) {
  const removeMember = useRemoveMember(projectId);
  const [confirmed, setConfirmed] = useState(false);

  useEffect(() => {
    if (member === null) {
      setConfirmed(false);
    }
  }, [member]);

  const apiError = removeMember.error instanceof ApiError ? removeMember.error : undefined;
  const displayName = displayEmployeeName(member?.employeeId ?? null, member?.employeeName ?? null);

  return (
    <Dialog open={member !== null} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>移除项目成员</DialogTitle>
          <DialogDescription>
            移除后他将不再属于本项目，并会看不到本项目的内容（数据范围会随之收窄）。
            移除不会影响他在任务 / 缺陷中已指派的工作，那需要在对应模块里重新指派。
          </DialogDescription>
        </DialogHeader>

        <p className="text-sm">
          即将移除：<span className="font-medium">{displayName}</span>
          <span className="ml-2 text-muted-foreground">员工标识 #{member?.employeeId}</span>
        </p>

        <p className="text-xs text-muted-foreground">
          成员记录不会被删除，只会标记为「已离职（被移出项目）」——「谁曾经在这个项目里」
          需要可追溯。若他是项目负责人，请先转移负责人。
        </p>

        <div className="flex items-center gap-3">
          <Switch id="member-remove-confirm" checked={confirmed} onCheckedChange={setConfirmed} />
          <Label htmlFor="member-remove-confirm">我已确认该成员将失去本项目的访问权限</Label>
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
            disabled={!confirmed || removeMember.isPending}
            onClick={() => {
              if (member !== null) {
                removeMember.mutate(member.id, { onSuccess: () => onOpenChange(false) });
              }
            }}
          >
            {removeMember.isPending ? "移除中…" : "确认移除"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
