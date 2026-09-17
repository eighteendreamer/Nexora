/**
 * 自定义字段相关 TanStack Query 封装。
 *
 * 字段定义按 `entityType` 分组展示，而后端把 `entityType` 作为**必填**查询参数
 * 且没有「列出全部 entityType」的接口，因此分组展示只能按已知的对象类型
 * 并行取数（{@link useCustomFieldGroups}），不能一次查全。
 */
import { useMutation, useQueries, useQuery, useQueryClient } from "@tanstack/react-query";

import { systemApi } from "../api";
import type {
  CreateCustomFieldPayload,
  CustomFieldDefinition,
  UpdateCustomFieldPayload,
} from "../types";

export const customFieldKeys = {
  all: ["system", "custom-field"] as const,
  lists: () => [...customFieldKeys.all, "list"] as const,
  list: (entityType: string) => [...customFieldKeys.lists(), entityType] as const,
  impacts: () => [...customFieldKeys.all, "impact"] as const,
  impact: (fieldId: number) => [...customFieldKeys.impacts(), fieldId] as const,
};

/** 某业务对象类型下的字段定义。 */
export function useCustomFieldList(entityType: string) {
  return useQuery({
    queryKey: customFieldKeys.list(entityType),
    queryFn: () => systemApi.customFields(entityType),
    enabled: entityType !== "",
  });
}

/** 一个业务对象类型的字段定义分组。 */
export interface CustomFieldGroup {
  entityType: string;
  definitions: CustomFieldDefinition[];
  isLoading: boolean;
  error: unknown;
}

/** 多个业务对象类型的字段定义分组（按类型并行取数）。 */
export function useCustomFieldGroups(entityTypes: string[]): {
  groups: CustomFieldGroup[];
  isLoading: boolean;
  error: unknown;
  refetch: () => void;
} {
  const results = useQueries({
    queries: entityTypes.map((entityType) => ({
      queryKey: customFieldKeys.list(entityType),
      queryFn: () => systemApi.customFields(entityType),
    })),
  });

  const groups: CustomFieldGroup[] = entityTypes.map((entityType, index) => ({
    entityType,
    definitions: results[index].data ?? [],
    isLoading: results[index].isLoading,
    error: results[index].error,
  }));

  return {
    groups,
    isLoading: results.some((result) => result.isLoading),
    error: results.find((result) => result.error)?.error ?? null,
    refetch: () => {
      for (const result of results) {
        void result.refetch();
      }
    },
  };
}

/**
 * 删除字段定义的影响行数。
 *
 * @param fieldId 字段标识
 * @param enabled 仅在确认框打开时取数，避免列表页对每一行都发一次请求
 */
export function useCustomFieldImpact(fieldId: number | null, enabled: boolean) {
  return useQuery({
    queryKey: customFieldKeys.impact(fieldId ?? 0),
    queryFn: () => systemApi.customFieldImpact(fieldId as number),
    enabled: enabled && fieldId !== null && Number.isFinite(fieldId) && fieldId > 0,
    // 影响行数会随业务数据变化，不能复用上一次的结论：每次打开确认框都重新取。
    staleTime: 0,
    gcTime: 0,
  });
}

function useInvalidateCustomFields() {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: customFieldKeys.lists() });
  };
}

/** 创建字段定义。 */
export function useCreateCustomField() {
  const invalidate = useInvalidateCustomFields();
  return useMutation({
    mutationFn: (payload: CreateCustomFieldPayload) => systemApi.createCustomField(payload),
    onSuccess: invalidate,
  });
}

/** 修改字段定义（部分更新）。 */
export function useUpdateCustomField() {
  const invalidate = useInvalidateCustomFields();
  return useMutation({
    mutationFn: (vars: { fieldId: number; payload: UpdateCustomFieldPayload }) =>
      systemApi.updateCustomField(vars.fieldId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 删除字段定义（高危，会连带删除该字段的所有取值）。 */
export function useDeleteCustomField() {
  const invalidate = useInvalidateCustomFields();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (fieldId: number) => systemApi.deleteCustomField(fieldId, true),
    onSuccess: () => {
      invalidate();
      void queryClient.invalidateQueries({ queryKey: customFieldKeys.impacts() });
    },
  });
}
