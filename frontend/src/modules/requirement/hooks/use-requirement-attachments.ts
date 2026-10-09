/**
 * 需求附件的 TanStack Query 封装（列表 / 登记 / 状态更新 / 删除）。
 *
 * ## ⚠️ 上传走 M19（对象存储），本 hook 只做「登记元数据 + 状态回执」
 *
 * M19 已交付，流程是三步（`Nexora_Storage/01-module-design` D10）：
 * 预分配键 → 浏览器直传 → 服务端核实；核实成功后调用方再登记元数据。
 *
 * - `storageKey` **由 M19 服务端预分配**（不再是前端生成）——
 *   登记时后端会调 `requireIssued` 复核「这个键是不是本租户签发的」；
 * - `uploadStatus` **不再接受 `READY`**：是否可用由 M19 的核实结果驱动，
 *   客户端只能报 `FAILED` 与请求重试。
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
