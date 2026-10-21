/**
 * M23 接口调用（9 端点）。
 *
 * ⚠️ 走共享客户端（本模块**没有**原生 fetch）；路径只写**裸路径**，
 * 前缀 `/api/v1` 由 `@/lib/api-client` 的 `BASE` 唯一提供（`MEMORY.md` 5.3）。
 *
 * ⚠️ **没有** `uploadPlugin` —— v1 不做运行时装载（`01` D2301）。
 */
import { api, type PageResult } from "@/lib/api-client";

import type { ExtensionPoint, PluginRegistration, ValidationResult } from "./types";

export const pluginApi = {
  extensionPoints: () => api.get<ExtensionPoint[]>("/plugins/extension-points"),

  plugins: (
    extensionPoint: string | null,
    enabled: boolean | null,
    page: number,
    pageSize: number,
  ) =>
    api.get<PageResult<PluginRegistration>>("/plugins", {
      query: {
        page,
        pageSize,
        ...(extensionPoint === null ? {} : { extensionPoint }),
        ...(enabled === null ? {} : { enabled }),
      },
    }),
  plugin: (id: number) => api.get<PluginRegistration>(`/plugins/${id}`),

  create: (body: {
    pluginId: string;
    name: string;
    version: string;
    author: string;
    apiVersion: string;
    extensionPoint: string;
    implementationClass: string;
    dependencies: string[];
    permissions: string[];
    confirmed: boolean;
  }) => api.post<PluginRegistration>("/plugins", { body }),

  update: (
    id: number,
    body: {
      name?: string;
      pluginVersion?: string;
      author?: string;
      apiVersion?: string;
      extensionPoint?: string;
      implementationClass?: string;
      dependencies?: string[];
      permissions?: string[];
      lockVersion: number;
      confirmed: boolean;
    },
  ) => api.patch<PluginRegistration>(`/plugins/${id}`, { body }),

  validate: (id: number) => api.post<ValidationResult>(`/plugins/${id}/validate`),

  enable: (id: number, lockVersion: number) =>
    api.post<PluginRegistration>(`/plugins/${id}/enable`, {
      body: { lockVersion, confirmed: true },
    }),

  disable: (id: number, lockVersion: number) =>
    api.post<PluginRegistration>(`/plugins/${id}/disable`, {
      body: { lockVersion, confirmed: true },
    }),

  remove: (id: number, lockVersion: number) =>
    api.delete<void>(`/plugins/${id}`, {
      body: { lockVersion, confirmed: true },
    }),
};
