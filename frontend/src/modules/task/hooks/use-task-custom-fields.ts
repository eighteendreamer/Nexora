/**
 * 任务自定义字段的 TanStack Query 封装（读 + 写）。
 *
 * ## 读的是独立接口（与 M07 不同）
 *
 * M07 的详情响应**已经含** `customFields` / `customFieldDefinitions`，
 * 因此它默认不调独立接口。M08 的 `TaskDetailResponse` **不含**这两个字段
 * ——自定义字段只能通过 `GET /tasks/{taskId}/custom-fields` 拿。
 *
 * 因此本 hook 的 `enabled` **默认 `true`**（在「详情」标签里就要显示），
 * 与 M07 的「默认 false、只作恢复路径」相反。
 *
 * ## 写是「整体替换」而不是增量
 *
 * `PUT /tasks/{taskId}/custom-fields` 会**清空未出现的字段**。
 * 因此提交前必须把**所有字段**（含未改动的）都带上——只带改动的那个字段
 * 会让其它字段被悄悄清空，而用户以为自己只改了一个。
 *
 * ## 键是 `fieldCode`（不是数字 id）
 *
 * `TaskCustomFieldResponse.fieldCode` 是字段的**稳定字符串标识**，
 * 写请求的 `values` 用它作键。这与 M07 的「字段标识的数字形式」**不同**
 * ——传错键会让后端收到一个无法解析的字段，而错误信息不会告诉你「键的形态不对」。
 *
 * ## 响应不返回新的 `version`
 *
 * `PUT` 的响应是 `TaskCustomFieldListResponse`（字段列表），**不含 `version`**。
 * 因此自定义字段的写入必须**单独一次提交**，不能与核心字段的 `PATCH` 合并
 * ——第二次写入必然用过期版本（409）。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { taskApi } from "../api";
import type { ReplaceTaskCustomFieldValuesPayload } from "../types";

import { invalidateTaskViewsAndDetail, taskKeys } from "./use-tasks";

/**
 * 读取自定义字段（定义 + 取值 + 可选项）。
 *
 * M04 不可用时**列表为空**（不是报错），因此界面在 `items` 为空时整块不渲染
 * ——空表格比不渲染更容易被误解成「这条任务没有自定义字段」。
 *
 * @param taskId  任务标识
 * @param enabled 是否发请求（默认 `true`；在「详情」标签里需要显示）
 */
export function useTaskCustomFields(taskId: number, enabled = true) {
  return useQuery({
    queryKey: taskKeys.customFields(taskId),
    queryFn: () => taskApi.customFields(taskId),
    enabled: enabled && Number.isFinite(taskId) && taskId > 0,
  });
}

/**
 * 整体替换自定义字段取值。
 *
 * `version` 必填（乐观锁）——自定义字段的写入与基本信息共享同一个版本号，
 * 因此并发冲突的提示与处理方式完全一致。
 */
export function useReplaceTaskCustomFieldValues(taskId: number, version: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (values: Record<string, string>) =>
      taskApi.replaceCustomFieldValues(taskId, {
        values,
        version,
      } satisfies ReplaceTaskCustomFieldValuesPayload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: taskKeys.customFields(taskId) });
      invalidateTaskViewsAndDetail(queryClient, taskId);
    },
  });
}
