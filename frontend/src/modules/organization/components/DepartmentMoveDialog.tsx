/**
 * 部门移动对话框（高危）。
 *
 * 移动会重建整棵子树的 `path` / `level`（后端事务内完成），一次误操作可能让
 * 几十个部门层级错乱，因此：
 * - 必须显式选择新父节点（不做拖拽，拖拽易误操作）；
 * - 必须填写原因并二次确认（`confirmed: true`）；
 * - 候选父节点排除自身与自身后代，避免部门树成环。
 */
import { z } from "zod";

import { FormDialog } from "@/components/form/form-dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { useDepartmentTree, useMoveDepartment } from "../hooks/use-departments";
import { movableParents } from "../lib/tree";
import type { Department } from "../types";

/** 根部门哨兵值：Radix Select 不允许用空串作为选项值。 */
const ROOT = "ROOT";

const moveSchema = z.object({
  newParentId: z.string(),
  reason: z.string().min(1, "请填写移动原因").max(255, "原因不能超过 255 个字符"),
});

type MoveFormValues = z.infer<typeof moveSchema>;

interface DepartmentMoveDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  organizationId: number;
  department: Department;
}

export function DepartmentMoveDialog({
  open,
  onOpenChange,
  organizationId,
  department,
}: DepartmentMoveDialogProps) {
  const tree = useDepartmentTree(organizationId);
  const moveDepartment = useMoveDepartment(organizationId);
  const candidates = tree.data ? movableParents(tree.data, department.id) : [];

  return (
    <FormDialog<MoveFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title="移动部门"
      description={`将「${department.name}」移动到新的上级部门下。该操作会重建整棵子树的层级路径，需二次确认。`}
      schema={moveSchema}
      defaultValues={{ newParentId: ROOT, reason: "" }}
      submitText="确认移动"
      submitting={moveDepartment.isPending}
      error={moveDepartment.error}
      onSubmit={(values) => {
        moveDepartment.mutate(
          {
            departmentId: department.id,
            payload: {
              newParentId: values.newParentId === ROOT ? null : Number(values.newParentId),
              reason: values.reason,
              confirmed: true,
            },
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="department-move-parent">新的上级部门</Label>
            <Select
              value={form.watch("newParentId")}
              onValueChange={(value) => form.setValue("newParentId", value)}
            >
              <SelectTrigger id="department-move-parent">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ROOT}>作为根部门</SelectItem>
                {candidates.map((node) => (
                  <SelectItem key={node.id} value={String(node.id)}>
                    {"　".repeat(Math.max(0, node.level - 1))}
                    {node.name}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            <p className="text-xs text-muted-foreground">
              候选列表已排除自身与自身后代，避免部门树成环
            </p>
          </div>

          <div className="space-y-2">
            <Label htmlFor="department-move-reason">移动原因</Label>
            <Input
              id="department-move-reason"
              placeholder="例如：组织架构调整"
              {...form.register("reason")}
            />
            {form.formState.errors.reason ? (
              <p className="text-xs text-destructive">{form.formState.errors.reason.message}</p>
            ) : null}
          </div>
        </>
      )}
    </FormDialog>
  );
}
