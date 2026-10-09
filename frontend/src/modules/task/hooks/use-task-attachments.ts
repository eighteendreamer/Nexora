/**
 * 任务附件的 TanStack Query 封装（列表 / 登记 / 删除）。
 *
 * ## ⚠️ 上传走 M19（对象存储），本 hook 只做「登记元数据」
 *
 * M19 已交付，流程是三步（`Nexora_Storage/01-module-design` D10）：
 * 预分配键 → 浏览器直传 → 服务端核实；核实成功后调用方再登记元数据。
 *
 * - `storageKey` **由 M19 服务端预分配**（不再是前端生成）——
 *   登记时后端会调 `requireIssued` 复核「这个键是不是本租户签发的」；
 * - `uploadStatus` **不再接受 `READY`**：是否可用由 M19 的核实结果驱动。
 *
 * ## 列表**返回数组而不是分页**
 *
 * `GET /tasks/{taskId}/attachments` 返回 `List<TaskAttachmentResponse>`
 * （不是 `{items, total}`，也不是 `PageResult`）。一条任务的附件数上限是几十，
 * 分页只会引入「第 2 页的附件看不见」这类问题。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { taskApi } from "../api";
import type { RegisterTaskAttachmentPayload } from "../types";

import { taskKeys } from "./use-tasks";

/** 附件列表。`enabled` 由调用方控制（只在「附件」标签激活时请求）。 */
export function useTaskAttachments(taskId: number, enabled = true) {
  return useQuery({
    queryKey: taskKeys.attachments(taskId),
    queryFn: () => taskApi.attachments(taskId),
    enabled: enabled && Number.isFinite(taskId) && taskId > 0,
  });
}

/** 登记附件元数据（**不传文件本体**：见文件头注释）。 */
export function useRegisterTaskAttachment(taskId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: RegisterTaskAttachmentPayload) =>
      taskApi.registerAttachment(taskId, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: taskKeys.attachments(taskId) });
      // 详情里的 `attachmentCount` 也变了。
      void queryClient.invalidateQueries({ queryKey: taskKeys.detail(taskId) });
    },
  });
}

/**
 * 删除附件（**高危**：物理删除元数据，外部对象键随之失效）。
 *
 * `confirmed: true` 由本 hook 带上——界面必须已经弹过确认框。
 * 注意它是 `DELETE` **带请求体**（`DeleteTaskAttachmentRequest`），
 * 与 M06 的 `removeMember`（`confirmed` 走查询参数）不同。
 */
export function useDeleteTaskAttachment(taskId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (attachmentId: number) =>
      taskApi.deleteAttachment(taskId, attachmentId, { confirmed: true }),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: taskKeys.attachments(taskId) });
      void queryClient.invalidateQueries({ queryKey: taskKeys.detail(taskId) });
    },
  });
}
