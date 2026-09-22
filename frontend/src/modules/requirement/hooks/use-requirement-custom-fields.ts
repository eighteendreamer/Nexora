/**
 * 需求自定义字段的 TanStack Query 封装（读 + 写）。
 *
 * ## 读的来源是详情响应，而不是这个独立接口
 *
 * `GET /requirements/{id}` 的响应**已经含** `customFields`（取值）与
 * `customFieldDefinitions`（定义），与 `GET /requirements/{id}/custom-fields`
 * 返回的是同一对字段。因此详情页**默认不调独立接口**——那会为了同样的数据
 * 多发一次请求。
 *
 * 独立接口的唯一用途是**恢复路径**：M04 不可用时详情里的两者都是空，
 * 界面不渲染自定义字段区块。此时用户点「重新加载自定义字段」才发这一次请求，
 * 用来确认「M04 是否恢复了」，而不是让用户刷新整页（那会丢掉当前的标签位置）。
 * 因此 {@link useRequirementCustomFields} 的 `enabled` **默认 `false`**。
 *
 * ## 写是「整体替换」而不是增量
 *
 * `PUT /requirements/{id}/custom-fields` 会**清空未出现的字段**（`null` 表示清空）。
 * 因此提交前必须把**所有字段**（含未改动的）都带上——只带改动的那个字段
 * 会让其它字段被悄悄清空，而用户以为自己只改了一个。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { requirementApi } from "../api";
import type { ReplaceCustomFieldValuesPayload } from "../types";

import { invalidateRequirementViews, requirementKeys } from "./use-requirements";

/**
 * 独立读取自定义字段（**恢复路径专用**，默认不发请求）。
 *
 * @param requirementId 需求标识
 * @param enabled       是否发请求（默认 `false`；由「重新加载自定义字段」按钮打开）
 */
export function useRequirementCustomFields(requirementId: number, enabled = false) {
  return useQuery({
    queryKey: requirementKeys.customFields(requirementId),
    queryFn: () => requirementApi.customFields(requirementId),
    enabled: enabled && Number.isFinite(requirementId) && requirementId > 0,
  });
}

/**
 * 整体替换自定义字段取值。
 *
 * `version` 必填（乐观锁）——自定义字段的写入与基本信息共享同一个版本号，
 * 因此并发冲突的提示与处理方式完全一致（决策 D106）。
 */
export function useReplaceCustomFieldValues(requirementId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: ReplaceCustomFieldValuesPayload) =>
      requirementApi.replaceCustomFieldValues(requirementId, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({
        queryKey: requirementKeys.customFields(requirementId),
      });
      invalidateRequirementViews(queryClient, requirementId);
    },
  });
}
