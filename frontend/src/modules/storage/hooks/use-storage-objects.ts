import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { storageApi } from "../api";
import { storageKeys } from "../lib/storage-keys";
import type { StorageStatus } from "../types";

export const STORAGE_PAGE_SIZE = 20;

export function useStorageObjects(
  status?: StorageStatus,
  page = 1,
  pageSize = STORAGE_PAGE_SIZE,
) {
  return useQuery({
    queryKey: storageKeys.objects({ status: status ?? "ALL", page, pageSize }),
    queryFn: () => storageApi.list({ status, page, pageSize }),
  });
}

export function useVerifyStorageObject() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => storageApi.verify(id),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: storageKeys.all });
    },
  });
}

export function useDeleteStorageObject() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version }: { id: number; version: number }) =>
      storageApi.remove(id, version, true),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: storageKeys.all });
    },
  });
}
