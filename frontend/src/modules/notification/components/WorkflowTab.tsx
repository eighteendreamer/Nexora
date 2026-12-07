/**
 * 工作流 Tab（`07-ui-pages` §二）。
 *
 * ## ⚠️⚠️ 身份是**事件码**，不是 id
 *
 * 工作流的唯一键是 `(tenant_id, event_code)`，因此端点是 `PUT /{eventCode}`（upsert）——
 * 用 id 会让「同一个事件建两条」在 API 上**看起来合法**。
 * 界面因此用「事件码」当主键列，新建与编辑是**同一个表单**。
 *
 * ## ⚠️⚠️ 渠道<u>不得重复</u>
 *
 * 重复会让**同一条通知发两次**（两条投递行、各自独立重试）。
 * 后端领域层会拒，但界面**先挡住** —— 让用户在提交前就看到，
 * 而不是提交后收到一个 400。
 *
 * ## ⚠️ 新建时**不传 `version`**
 *
 * 传了说明调用方以为在改一条已存在的记录 —— 后端会拒（`NOTIFICATION_CONTENT_INVALID`）。
 * 而编辑时**必须**传（乐观锁）。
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
import {
  channelLabel,
  describeNotificationError,
  formatDateTime,
} from "../lib/notification-format";
import { NOTIFICATION_PERMISSIONS } from "../permissions";
import type { NotificationChannel, NotificationWorkflowView } from "../types";

/** 每页条数。 */
const PAGE_SIZE = 20;

/** 可选的渠道（与后端枚举一致）。 */
const ALL_CHANNELS: NotificationChannel[] = ["IN_APP", "EMAIL", "SMS", "WEBHOOK"];

/**
 * 工作流 Tab。
 *
 * @returns 表格 + upsert 对话框
 */
export function WorkflowTab() {
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState<NotificationWorkflowView | null>(null);
  const [creating, setCreating] = useState(false);

  const query = useQuery({
    queryKey: notificationKeys.workflows(1, PAGE_SIZE),
    queryFn: () => notificationApi.listWorkflows(1, PAGE_SIZE),
  });

  const invalidate = () =>
    queryClient.invalidateQueries({ queryKey: notificationKeys.workflows(1, PAGE_SIZE) });

  /** 停用 / 启用（⚠️ `PUT` 是 upsert，因此必须带上模板码与渠道）。 */
  const toggleEnabled = useMutation({
    mutationFn: (workflow: NotificationWorkflowView) =>
      notificationApi.upsertWorkflow(workflow.eventCode, {
        templateCode: workflow.templateCode,
        channels: workflow.channels,
        enabled: !workflow.enabled,
        version: workflow.version,
      }),
    onSuccess: invalidate,
  });

  const rows = query.data?.records ?? [];

  return (
    <div className="space-y-3">
      <Can permission={NOTIFICATION_PERMISSIONS.TEMPLATE_MANAGE}>
        <div className="flex justify-end">
          <Button size="sm" onClick={() => setCreating(true)} data-testid="workflow-create">
            <Plus className="size-4" />
            新建工作流
          </Button>
        </div>
      </Can>

      {query.isLoading ? (
        <div className="py-6 text-center text-sm text-muted-foreground">加载中…</div>
      ) : rows.length === 0 ? (
        <div className="py-6 text-center text-sm text-muted-foreground">还没有工作流。</div>
      ) : (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>事件码</TableHead>
              <TableHead>模板码</TableHead>
              <TableHead>渠道</TableHead>
              <TableHead>收件人 ID</TableHead>
              <TableHead>更新于</TableHead>
              <TableHead className="w-16" />
            </TableRow>
          </TableHeader>
          <TableBody>
            {rows.map((workflow) => (
              <TableRow key={workflow.id}>
                <TableCell className="font-mono text-xs">{workflow.eventCode}</TableCell>
                <TableCell className="font-mono text-xs">{workflow.templateCode}</TableCell>
                <TableCell className="text-xs">
                  {workflow.channels.map((channel) => channelLabel(channel)).join(" / ")}
                </TableCell>
                <TableCell className="font-mono text-xs text-muted-foreground">
                  {workflow.recipientUserIds && workflow.recipientUserIds.length > 0
                    ? workflow.recipientUserIds.join(", ")
                    : "未配置"}
                </TableCell>
                <TableCell className="text-xs text-muted-foreground">
                  {formatDateTime(workflow.updatedAt)}
                </TableCell>
                <TableCell>
                  <Can permission={NOTIFICATION_PERMISSIONS.TEMPLATE_MANAGE}>
                    <Button
                      variant="ghost"
                      size="icon"
                      aria-label={`编辑 ${workflow.eventCode}`}
                      onClick={() => setEditing(workflow)}
                    >
                      <Pencil className="size-4" />
                    </Button>
                    <Button
                      variant="ghost"
                      size="sm"
                      className="h-7 px-2 text-xs"
                      disabled={toggleEnabled.isPending}
                      onClick={() => toggleEnabled.mutate(workflow)}
                    >
                      {workflow.enabled ? "停用" : "启用"}
                    </Button>
                  </Can>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}

      <WorkflowFormDialog
        open={creating}
        onOpenChange={setCreating}
        onSaved={invalidate}
        workflow={null}
      />
      <WorkflowFormDialog
        open={editing !== null}
        onOpenChange={(next) => {
          if (!next) {
            setEditing(null);
          }
        }}
        onSaved={invalidate}
        workflow={editing}
      />
    </div>
  );
}

/**
 * 工作流的新建 / 编辑对话框。
 *
 * @param props.open         是否打开
 * @param props.onOpenChange 打开状态变化
 * @param props.onSaved      保存成功后的回调
 * @param props.workflow     `null` 表示新建
 * @returns 对话框
 */
function WorkflowFormDialog({
  open,
  onOpenChange,
  onSaved,
  workflow,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onSaved: () => void;
  workflow: NotificationWorkflowView | null;
}) {
  const isEdit = workflow !== null;
  const [eventCode, setEventCode] = useState("");
  const [templateCode, setTemplateCode] = useState("");
  const [channels, setChannels] = useState<NotificationChannel[]>([]);
  const [recipientsText, setRecipientsText] = useState("");

  const [lastKey, setLastKey] = useState<string | null>(null);
  const currentKey = `${open}|${workflow?.id ?? "new"}|${workflow?.version ?? 0}`;
  if (!open && lastKey !== null) {
    setLastKey(null);
  } else if (open && lastKey !== currentKey) {
    setLastKey(currentKey);
    setEventCode(workflow?.eventCode ?? "");
    setTemplateCode(workflow?.templateCode ?? "");
    setChannels(workflow?.channels ?? []);
    setRecipientsText((workflow?.recipientUserIds ?? []).join(", "));
  }

  const parsedRecipientIds = recipientsText
    .split(/[,，\s]+/)
    .map((item) => item.trim())
    .filter((item) => item.length > 0)
    .map((item) => Number(item))
    .filter((id) => Number.isInteger(id) && id > 0);

  const save = useMutation({
    mutationFn: () =>
      notificationApi.upsertWorkflow(eventCode, {
        templateCode,
        channels,
        recipientUserIds: parsedRecipientIds,
        // ⚠️ 新建时**不传** version（传了说明以为在改一条已存在的记录）
        ...(isEdit ? { version: workflow.version } : {}),
      }),
    onSuccess: () => {
      onSaved();
      onOpenChange(false);
    },
  });

  const toggleChannel = (channel: NotificationChannel, checked: boolean) => {
    setChannels((previous) =>
      checked ? [...previous, channel] : previous.filter((item) => item !== channel),
    );
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-lg">
        <DialogHeader>
          <DialogTitle>{isEdit ? `编辑工作流：${workflow.eventCode}` : "新建工作流"}</DialogTitle>
        </DialogHeader>

        <div className="space-y-3">
          <div className="space-y-1">
            <Label htmlFor="workflow-event">事件码</Label>
            <Input
              id="workflow-event"
              value={eventCode}
              disabled={isEdit}
              onChange={(event) => setEventCode(event.target.value)}
              placeholder="task.assigned"
            />
          </div>

          <div className="space-y-1">
            <Label htmlFor="workflow-template">模板码</Label>
            <Input
              id="workflow-template"
              value={templateCode}
              onChange={(event) => setTemplateCode(event.target.value)}
              placeholder="task.assigned"
            />
          </div>

          <div className="space-y-1">
            <Label>渠道</Label>
            <div className="flex flex-wrap gap-3">
              {ALL_CHANNELS.map((channel) => (
                <label key={channel} className="flex items-center gap-2 text-sm">
                  <input
                    type="checkbox"
                    aria-label={channelLabel(channel)}
                    checked={channels.includes(channel)}
                    onChange={(event) => toggleChannel(channel, event.target.checked)}
                  />
                  {channelLabel(channel)}
                </label>
              ))}
            </div>
            {/* ⚠️ 重复的渠道会让同一条通知发两次 —— 界面先挡住 */}
            {new Set(channels).size !== channels.length ? (
              <Alert variant="destructive">
                <AlertDescription>渠道重复了 —— 同一条通知会被发两次。</AlertDescription>
              </Alert>
            ) : null}
          </div>

          <div className="space-y-1">
            <Label htmlFor="workflow-recipients">收件人账号 ID（逗号分隔）</Label>
            <Input
              id="workflow-recipients"
              value={recipientsText}
              onChange={(event) => setRecipientsText(event.target.value)}
              placeholder="例如 1, 2"
            />
          </div>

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
            disabled={
              save.isPending ||
              eventCode.trim() === "" ||
              templateCode.trim() === "" ||
              channels.length === 0
            }
            data-testid="workflow-save"
          >
            保存
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
