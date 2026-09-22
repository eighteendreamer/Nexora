/**
 * 需求模板的 TanStack Query 封装（列表 / 创建 / 更新 / 删除）。
 *
 * ## 列表的语义容易搞错
 *
 * `GET /requirement-templates` **不传 `projectId` 时只返回租户级模板**，
 * 传了返回「该项目级模板 + 租户级模板」。后端**没有**「列出所有项目级模板」
 * 的能力（仓储 `listAvailable(tenantId, projectId)` 的语义就是这样）。
 *
 * 因此模板管理页的「作用域」筛选是「租户级」/「某个项目」**二选一**，
 * 而不是「全部 / 租户级 / 项目级」三选一。界面必须把这一点写出来，
 * 否则用户会以为「项目级模板都不见了」。
 *
 * ## 没有 `enabled` 参数
 *
 * 传 `enabled=false` 后端直接 400（仓储恒定过滤 `enabled = TRUE`），
 * 因此界面不提供「包含已停用」开关。模板的「停用」只能通过 `PATCH` 的
 * `enabled` 字段设置，然后它会从列表里消失——这是一个**不可逆的可见性操作**
 * （列表里再也看不到它），因此编辑表单里对「停用」必须给出明确说明。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { requirementApi } from "../api";
import type { RequirementTemplateListParams, SaveTemplatePayload } from "../types";

import { requirementKeys } from "./use-requirements";

/**
 * 模板列表（**不是分页**）。
 *
 * @param params `projectId` 不传表示只看租户级模板
 * @param enabled 是否发请求（默认 `true`）
 */
export function useRequirementTemplates(
  params: RequirementTemplateListParams = {},
  enabled = true,
) {
  return useQuery({
    queryKey: requirementKeys.templateList(params.projectId),
    queryFn: () => requirementApi.templates(params),
    enabled,
  });
}

/** 创建模板。`projectId = null` + `projectProvided = true` 表示租户级模板。 */
export function useCreateRequirementTemplate() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SaveTemplatePayload) => requirementApi.createTemplate(payload),
    onSuccess: () => {
      // 模板是共享配置：新建的模板会出现在所有项目的「从模板创建」下拉里，
      // 因此失效根 key 而不是单条详情。
      void queryClient.invalidateQueries({ queryKey: requirementKeys.templates() });
    },
  });
}

/**
 * 更新模板。
 *
 * **归属项目不可变更**：后端领域模型不接受 `projectId`，传不同值返回 400。
 * 因此 `projectProvided` 恒为 `false`，界面里项目归属是只读展示。
 */
export function useUpdateRequirementTemplate() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { templateId: number; payload: SaveTemplatePayload }) =>
      requirementApi.updateTemplate(vars.templateId, vars.payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: requirementKeys.templates() });
    },
  });
}

/**
 * 删除模板（**不可逆 + 共享配置**，需二次确认）。
 *
 * 已用该模板创建的需求**不受影响**（模板只在创建时提供默认值），
 * 因此确认文案里要说清这一点——否则用户会担心「删了模板会不会把需求也删了」。
 */
export function useDeleteRequirementTemplate() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (templateId: number) => requirementApi.deleteTemplate(templateId, true),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: requirementKeys.templates() });
    },
  });
}
