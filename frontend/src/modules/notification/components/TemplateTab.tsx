/**
 * 模板 Tab（`07-ui-pages` §二）。
 *
 * ## ⚠️⚠️ 变量提示来自**服务端**（用例 195④）
 *
 * `variables` 由后端的渲染器算出（`04` §3.4）。前端**不解析 `body`** ——
 * 那会让占位符规则出现**第二份实现**，而症状是
 * 「界面提示的变量与实际能用的不一致」，**不报错**。
 *
 * ## ⚠️ 正文用 `NotificationTextarea`，**不引 Monaco**（`07` §六）
 *
 * 模板正文是**纯文本 + `${变量}` 替换**（`01` D104），不是代码。
 * 引 Monaco 会让它看起来像「可以写代码的地方」—— 而 D104 的边界正是「不做模板语言」。
 *
 * ## ⚠️ 编辑时**不能改模板码**
 *
 * 模板码是**被引用的一端**（工作流指向它）。改了会让已配置的工作流指向不存在的模板，
 * 而那个错误**只在发送时**才暴露。要换码 = 新建 + 改工作流。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Pencil, Plus } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { Alert, AlertDescription } from "@/components/ui/alert";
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
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { notificationApi } from "../api";
import { notificationKeys } from "../lib/notification-keys";
import { describeNotificationError, formatDateTime } from "../lib/notification-format";
import { NOTIFICATION_PERMISSIONS } from "../permissions";
import type { NotificationTemplateView } from "../types";
import { NotificationTextarea } from "./NotificationTextarea";

/** 每页条数。 */
const PAGE_SIZE = 20;

/**
 * 模板 Tab。
 *
 * @returns 表格 + 新建 / 编辑对话框
 */
export function TemplateTab() {
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState<NotificationTemplateView | null>(null);
  const [creating, setCreating] = useState(false);

  const query = useQuery({
    queryKey: notificationKeys.templates(false, 1, PAGE_SIZE),
    queryFn: () => notificationApi.listTemplates(false, 1, PAGE_SIZE),
  });

  const invalidate = () =>
    queryClient.invalidateQueries({
      queryKey: notificationKeys.templates(false, 1, PAGE_SIZE),
    });

  /**
   * 停用 / 启用（⚠️ `04` §六 第 4 条「用停用代替删除」的入口）。
   *
   * ⚠️ 必须把 `title`/`body` **一起带上**（PATCH 是全量替换，不是部分更新）——
   *    只发 `enabled` 会让标题与正文被写成空值。
   */
  const toggleEnabled = useMutation({
    mutationFn: (template: NotificationTemplateView) =>
      notificationApi.updateTemplate(template.id, {
        title: template.title,
        body: template.body,
        enabled: !template.enabled,
        version: template.version,
      }),
    onSuccess: invalidate,
  });

  const rows = query.data?.records ?? [];

  return (
    <div className="space-y-3">
      <Can permission={NOTIFICATION_PERMISSIONS.TEMPLATE_MANAGE}>
        <div className="flex justify-end">
          <Button size="sm" onClick={() => setCreating(true)} data-testid="template-create">
            <Plus className="size-4" />
            新建模板
          </Button>
        </div>
      </Can>

      {query.isLoading ? (
        <div className="py-6 text-center text-sm text-muted-foreground">加载中…</div>
      ) : rows.length === 0 ? (
        <div className="py-6 text-center text-sm text-muted-foreground">还没有模板。</div>
      ) : (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>模板码</TableHead>
              <TableHead>标题</TableHead>
              <TableHead>变量</TableHead>
              <TableHead>更新于</TableHead>
              <TableHead className="w-16" />
            </TableRow>
          </TableHeader>
          <TableBody>
            {rows.map((template) => (
              <TableRow key={template.id}>
                <TableCell className="font-mono text-xs">{template.code}</TableCell>
                <TableCell>{template.title}</TableCell>
                <TableCell>
                  {/* ⚠️ 服务端算出来的变量清单 —— 前端不解析 body */}
                  <span className="font-mono text-xs text-muted-foreground">
                    {template.variables.length === 0 ? "—" : template.variables.join(", ")}
                  </span>
                </TableCell>
                <TableCell className="text-xs text-muted-foreground">
                  {formatDateTime(template.updatedAt)}
                </TableCell>
                <TableCell>
                  <Can permission={NOTIFICATION_PERMISSIONS.TEMPLATE_MANAGE}>
                    <Button
                      variant="ghost"
                      size="icon"
                      aria-label={`编辑 ${template.code}`}
                      onClick={() => setEditing(template)}
                    >
                      <Pencil className="size-4" />
                    </Button>
                    <Button
                      variant="ghost"
                      size="sm"
                      className="h-7 px-2 text-xs"
                      disabled={toggleEnabled.isPending}
                      onClick={() => toggleEnabled.mutate(template)}
                    >
                      {template.enabled ? "停用" : "启用"}
                    </Button>
                  </Can>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}

      <TemplateFormDialog
        open={creating}
        onOpenChange={setCreating}
        onSaved={invalidate}
        template={null}
      />
      <TemplateFormDialog
        open={editing !== null}
        onOpenChange={(next) => {
          if (!next) {
            setEditing(null);
          }
        }}
        onSaved={invalidate}
        template={editing}
      />
    </div>
  );
}

/**
 * 模板的新建 / 编辑对话框。
 *
 * @param props.open         是否打开
 * @param props.onOpenChange 打开状态变化
 * @param props.onSaved      保存成功后的回调
 * @param props.template     `null` 表示新建，否则为编辑
 * @returns 对话框
 */
function TemplateFormDialog({
  open,
  onOpenChange,
  onSaved,
  template,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onSaved: () => void;
  template: NotificationTemplateView | null;
}) {
  const isEdit = template !== null;
  const [code, setCode] = useState("");
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");

  // 每次打开时用当前值重建 —— 关掉再打开必须回到服务端状态
  const [lastKey, setLastKey] = useState<string | null>(null);
  const currentKey = `${open}|${template?.id ?? "new"}|${template?.version ?? 0}`;
  if (open && lastKey !== currentKey) {
    setLastKey(currentKey);
    setCode(template?.code ?? "");
    setTitle(template?.title ?? "");
    setBody(template?.body ?? "");
  }

  const save = useMutation({
    mutationFn: () =>
      isEdit
        ? notificationApi.updateTemplate(template.id, { title, body, version: template.version })
        : notificationApi.createTemplate({ code, title, body }),
    onSuccess: () => {
      onSaved();
      onOpenChange(false);
    },
  });

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-xl">
        <DialogHeader>
          <DialogTitle>{isEdit ? `编辑模板：${template.code}` : "新建模板"}</DialogTitle>
          <DialogDescription>
            正文只做 <code className="font-mono">{"${name}"}</code> 变量替换，不做模板语言。
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-3">
          <div className="space-y-1">
            <Label htmlFor="template-code">模板码</Label>
            <Input
              id="template-code"
              value={code}
              disabled={isEdit}
              onChange={(event) => setCode(event.target.value)}
              placeholder="task.assigned"
            />
            {isEdit ? (
              // ⚠️ 模板码是**被引用的一端** —— 改了会让工作流指向不存在的模板，
              //    而那个错误**只在发送时**才暴露
              <p className="text-xs text-muted-foreground">
                模板码不可修改 —— 要换码请新建模板并改工作流。
              </p>
            ) : null}
          </div>

          <div className="space-y-1">
            <Label htmlFor="template-title">标题</Label>
            <Input
              id="template-title"
              value={title}
              onChange={(event) => setTitle(event.target.value)}
            />
          </div>

          <div className="space-y-1">
            <Label htmlFor="template-body">正文</Label>
            <NotificationTextarea
              id="template-body"
              value={body}
              onChange={(event) => setBody(event.target.value)}
              placeholder="「${taskName}」已分配给你"
            />
          </div>

          {/* ⚠️ 文案来自 NOTIFICATION_ERROR_MESSAGES（不是内联副本）——
              两侧快照由 error-message-parity.test.ts 钉住 */}
          {save.error ? (
            <Alert variant="destructive">
              <AlertDescription>{describeNotificationError(save.error)}</AlertDescription>
            </Alert>
          ) : null}
        </div>

        <DialogFooter className="gap-2">
          <Button variant="ghost" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button
            onClick={() => save.mutate()}
            disabled={save.isPending}
            data-testid="template-save"
          >
            保存
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
