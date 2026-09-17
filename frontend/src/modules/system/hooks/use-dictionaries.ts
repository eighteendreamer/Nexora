/**
 * 字典相关 TanStack Query 封装。
 *
 * 字典项按类型分开缓存（`items(typeId)`）：删掉一个字典类型后只需失效类型列表，
 * 其余类型的字典项缓存仍然有效，不会因为一次改动把所有下拉项重取一遍。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { systemApi } from "../api";
import type {
  CreateDictionaryItemPayload,
  CreateDictionaryTypePayload,
  UpdateDictionaryItemPayload,
  UpdateDictionaryTypePayload,
} from "../types";

export const dictionaryKeys = {
  all: ["system", "dictionary"] as const,
  types: () => [...dictionaryKeys.all, "type"] as const,
  items: (typeId: number) => [...dictionaryKeys.all, "item", typeId] as const,
};

/** 字典类型列表。 */
export function useDictionaryTypes() {
  return useQuery({ queryKey: dictionaryKeys.types(), queryFn: () => systemApi.dictionaries() });
}

/** 某类型下的字典项；typeId 不合法时不发请求。 */
export function useDictionaryItems(typeId: number | null) {
  return useQuery({
    queryKey: dictionaryKeys.items(typeId ?? 0),
    queryFn: () => systemApi.dictionaryItems(typeId as number),
    enabled: typeId !== null && Number.isFinite(typeId) && typeId > 0,
  });
}

/** 创建字典类型。 */
export function useCreateDictionaryType() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateDictionaryTypePayload) => systemApi.createDictionaryType(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: dictionaryKeys.types() });
    },
  });
}

/** 修改字典类型。 */
export function useUpdateDictionaryType() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { typeId: number; payload: UpdateDictionaryTypePayload }) =>
      systemApi.updateDictionaryType(vars.typeId, vars.payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: dictionaryKeys.types() });
    },
  });
}

/** 删除字典类型（高危，会连带删除其所有字典项）。 */
export function useDeleteDictionaryType() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (typeId: number) => systemApi.deleteDictionaryType(typeId, true),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: dictionaryKeys.all });
    },
  });
}

/** 创建字典项。 */
export function useCreateDictionaryItem() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { typeId: number; payload: CreateDictionaryItemPayload }) =>
      systemApi.createDictionaryItem(vars.typeId, vars.payload),
    onSuccess: (_data, vars) => {
      void queryClient.invalidateQueries({ queryKey: dictionaryKeys.items(vars.typeId) });
    },
  });
}

/** 修改字典项（含启用 / 停用）。 */
export function useUpdateDictionaryItem() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { typeId: number; itemId: number; payload: UpdateDictionaryItemPayload }) =>
      systemApi.updateDictionaryItem(vars.typeId, vars.itemId, vars.payload),
    onSuccess: (_data, vars) => {
      void queryClient.invalidateQueries({ queryKey: dictionaryKeys.items(vars.typeId) });
    },
  });
}

/** 删除字典项。 */
export function useDeleteDictionaryItem() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { typeId: number; itemId: number }) =>
      systemApi.deleteDictionaryItem(vars.typeId, vars.itemId),
    onSuccess: (_data, vars) => {
      void queryClient.invalidateQueries({ queryKey: dictionaryKeys.items(vars.typeId) });
    },
  });
}
