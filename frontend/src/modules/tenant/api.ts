/**
 * Nexora_Tenant 接口调用。
 *
 * 与后端 docs/modules/Nexora_Tenant/04-api-contract.md 一一对应。
 * 本文件只做「路径 + 入参 + 返回类型」的映射，不含任何业务判断。
 */
import { api, type PageResult } from "@/lib/api-client";

import type {
  CreateTenantPayload,
  MemberType,
  Tenant,
  TenantDetail,
  TenantFeature,
  TenantListParams,
  TenantMember,
  TenantSetting,
  TenantStatusAction,
  UpdateTenantPayload,
} from "./types";

const BASE = "/tenants";

export const tenantApi = {
  // ---------------------------------------------------------------- 生命周期

  /** 分页查询租户（平台管理员视角）。 */
  list: (params: TenantListParams = {}) =>
    api.get<PageResult<Tenant>>(BASE, { query: { ...params } }),

  /** 查询租户详情，含统计。 */
  detail: (id: number) => api.get<TenantDetail>(`${BASE}/${id}`),

  /** 创建租户。编码已存在且未归档时返回既有租户（后端保证幂等）。 */
  create: (payload: CreateTenantPayload) =>
    api.post<Tenant>(BASE, { body: payload }),

  /** 修改租户名称与到期时间。 */
  update: (id: number, payload: UpdateTenantPayload) =>
    api.patch<Tenant>(`${BASE}/${id}`, { body: payload }),

  /**
   * 变更租户状态。
   *
   * `confirmed` 必须显式传值——后端把它定义为必填，
   * 漏传会返回 VALIDATION_ERROR 而不是被当作未确认（实施文档 §58）。
   */
  changeStatus: (
    id: number,
    action: TenantStatusAction,
    reason: string,
    confirmed: boolean,
  ) =>
    api.post<Tenant>(`${BASE}/${id}/${action}`, {
      body: { reason, confirmed },
    }),

  // ---------------------------------------------------------------- 配置

  /** 查询配置的完整生效视图（默认值 与 覆盖值的并集，含来源）。 */
  listSettings: (id: number) => api.get<TenantSetting[]>(`${BASE}/${id}/settings`),

  /** 写入配置覆盖。 */
  putSetting: (id: number, key: string, value: string, valueType: string) =>
    api.put<TenantSetting>(`${BASE}/${id}/settings/${key}`, {
      body: { value, valueType },
    }),

  /** 删除配置覆盖，删除后回退到默认值。 */
  deleteSetting: (id: number, key: string) =>
    api.delete<boolean>(`${BASE}/${id}/settings/${key}`),

  // ---------------------------------------------------------------- 开关

  /** 查询开关的完整生效视图（含来源）。 */
  listFeatures: (id: number) => api.get<TenantFeature[]>(`${BASE}/${id}/features`),

  /** 写入开关覆盖。 */
  putFeature: (id: number, featureKey: string, enabled: boolean, config?: string | null) =>
    api.put<TenantFeature>(`${BASE}/${id}/features/${featureKey}`, {
      body: { enabled, config: config ?? null },
    }),

  // ---------------------------------------------------------------- 成员

  /** 查询生效中的成员。 */
  listMembers: (id: number) => api.get<TenantMember[]>(`${BASE}/${id}/members`),

  /** 添加成员。 */
  addMember: (id: number, userId: string, memberType: MemberType) =>
    api.post<TenantMember>(`${BASE}/${id}/members`, { body: { userId, memberType } }),

  /** 修改成员类型。 */
  updateMember: (id: number, userId: string, memberType: MemberType) =>
    api.patch<TenantMember>(`${BASE}/${id}/members/${userId}`, { body: { memberType } }),

  /** 移除成员。 */
  removeMember: (id: number, userId: string, reason: string) =>
    api.delete<void>(`${BASE}/${id}/members/${userId}`, { query: { reason } }),

  // ---------------------------------------------------------------- 租户上下文

  /** 查询当前会话绑定的租户。 */
  current: () => api.get<Tenant>(`${BASE}/current`),

  /** 查询当前用户可访问的租户（租户切换器数据源）。 */
  mine: () => api.get<Tenant[]>(`${BASE}/mine`),

  /** 切换租户。 */
  switchTo: (tenantId: number) =>
    api.post<Tenant>(`${BASE}/switch`, { body: { tenantId } }),
};
