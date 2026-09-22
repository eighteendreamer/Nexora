/**
 * 需求附件的 TanStack Query 封装（列表 / 登记 / 状态更新 / 删除）。
 *
 * ## ⚠️ M19（对象存储）未交付
 *
 * 契约里的附件是「登记元数据 + 状态流转」两段式：`POST` 登记
 * `fileName` / `fileSize` / `contentType` / `storageKey`，得到 `PENDING`；
 * 对象存储把文件传完后由 `PATCH` 置为 `READY`。
 *
 * 但**当前没有对象存储**（M19 未交付），因此：
 *
 * - `storageKey` 只能由**前端生成**（`buildStorageKey`）；
 * - **文件本体没有地方可传**——`PENDING → READY` 只能靠人工点「标记为可用」。
 *
 * 界面必须明确写出这一点，而不是假装上传成功了：让用户以为文件已经存好，
 * 是这类「半交付」功能最容易造成的实际损失。
 *
 * 附件列表**返回数组而不是分页**（契约 §7.1）：一条需求的附件数上限是几十，
 * 分页只会引入「第 2 页的附件看不见」这类问题。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { requirementApi } from "../api";
import type { RegisterAttachmentPayload, UpdateAttachmentStatusPayload } from "../types";

import { requirementKeys } from "./use-requirements";

/** 附件列表。`enabled` 由调用方控制（只在「附件」标签激活时请求）。 */
export function useRequirementAttachments(requirementId: number, enabled = true) {
  return useQuery({
    queryKey: requirementKeys.attachments(requirementId),
    queryFn: () => requirementApi.attachments(requirementId),
    enabled: enabled && Number.isFinite(requirementId) && requirementId > 0,
  });
}

/** 登记附件元数据（**不传文件本体**：见文件头注释）。 */
export function useRegisterRequirementAttachment(requirementId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: RegisterAttachmentPayload) =>
      requirementApi.registerAttachment(requirementId, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({
        queryKey: requirementKeys.attachments(requirementId),
      });
    },
  });
}

/**
 * 更新附件上传状态。
 *
 * 只允许三条边（`PENDING → READY` / `PENDING → FAILED` / `FAILED → PENDING`），
 * 界面按 `ATTACHMENT_STATUS_TRANSITIONS` 只显示合法的目标状态按钮——
 * 不让用户点了才收到 409。
 */
export function useUpdateAttachmentStatus(requirementId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { attachmentId: number; payload: UpdateAttachmentStatusPayload }) =>
      requirementApi.updateAttachmentStatus(requirementId, vars.attachmentId, vars.payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({
        queryKey: requirementKeys.attachments(requirementId),
      });
    },
  });
}

/** 删除附件（**破坏性操作**，调用方必须做二次确认）。 */
export function useDeleteRequirementAttachment(requirementId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (attachmentId: number) =>
      requirementApi.deleteAttachment(requirementId, attachmentId),
    onSuccess: () => {
      void queryClient.invalidateQueries({
        queryKey: requirementKeys.attachments(requirementId),
      });
    },
  });
}
