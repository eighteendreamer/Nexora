/**
 * Nexora_System 接口调用。
 *
 * 与后端 8 个 Controller 及 `docs/modules/Nexora_System/04-api-contract.md` 对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，不含业务判断。
 *
 * 与契约文档的偏差（以后端实现为准，均已在后端注释中标注为待评审项）：
 *
 * 1. `GET /configs` 只接受 `prefix`，**没有 `tenantId` 参数**；
 *    `DELETE /configs/{key}` 同样不接受 `tenantId`。契约 §4.1/§4.3 的示例带了
 *    `tenantId`，但后端刻意把它去掉了——做成可自由传入的参数，等于任何持有
 *    `system:config:view` 的租户管理员都能读别的租户的配置（跨租户越权）。
 *    租户一律取自 `TenantContext`。这里如实跟随后端，不传该参数。
 * 2. `PUT /feature-flags/{code}` 的请求体是 `{ enabled, description }`，
 *    不含契约示例里的 `tenantId`，理由同上。
 *
 * 另：`GET/PUT /system/themes` 目前后端**没有对应 Controller**（只有
 * `ThemeEntity` 与启动时的默认主题写入），本文件按契约 §9 的路径实现，
 * 接口落地前主题页会进入错误态。
 */
import { api } from "@/lib/api-client";

import type {
  CreateCustomFieldPayload,
  CreateDictionaryItemPayload,
  CreateDictionaryTypePayload,
  CreateMenuPayload,
  CustomFieldDefinition,
  CustomFieldImpact,
  DictionaryItem,
  DictionaryType,
  DisableModulePayload,
  FeatureFlag,
  Menu,
  MenuTreeNode,
  SetFeatureFlagPayload,
  SetSystemConfigPayload,
  SystemConfig,
  SystemModule,
  Theme,
  UpdateCustomFieldPayload,
  UpdateDictionaryItemPayload,
  UpdateDictionaryTypePayload,
  UpdateMenuPayload,
  UpdateThemePayload,
} from "./types";

const BASE = "/system";

export const systemApi = {
  // ---------------------------------------------------------------- 菜单

  /** 菜单扁平列表。 */
  menus: () => api.get<Menu[]>(`${BASE}/menus`),

  /** 菜单树（后端已组装嵌套结构）。 */
  menuTree: () => api.get<MenuTreeNode[]>(`${BASE}/menus/tree`),

  /** 创建菜单。 */
  createMenu: (payload: CreateMenuPayload) => api.post<Menu>(`${BASE}/menus`, { body: payload }),

  /** 修改菜单（部分更新）；编码与类型不可修改。 */
  updateMenu: (menuId: number, payload: UpdateMenuPayload) =>
    api.patch<Menu>(`${BASE}/menus/${menuId}`, { body: payload }),

  /** 删除菜单（高危，需二次确认）；有子菜单或被角色引用时后端拒绝。 */
  deleteMenu: (menuId: number, confirmed: boolean) =>
    api.delete<void>(`${BASE}/menus/${menuId}`, { query: { confirmed } }),

  // ---------------------------------------------------------------- 模块启停

  /** 模块注册列表。 */
  modules: () => api.get<SystemModule[]>(`${BASE}/modules`),

  /** 启用模块（恢复性操作，不需二次确认）。 */
  enableModule: (moduleName: string) =>
    api.post<SystemModule>(`${BASE}/modules/${moduleName}/enable`),

  /** 停用模块（高危，需二次确认 + 原因）。 */
  disableModule: (moduleName: string, payload: DisableModulePayload) =>
    api.post<SystemModule>(`${BASE}/modules/${moduleName}/disable`, { body: payload }),

  // ---------------------------------------------------------------- 系统参数

  /** 查询当前租户可见的配置列表（含继承而来的平台默认项）。 */
  configs: (prefix?: string) => api.get<SystemConfig[]>(`${BASE}/configs`, { query: { prefix } }),

  /** 设置系统参数（含租户覆盖）。返回设置后的完整读模型，含来源标记。 */
  setConfig: (key: string, payload: SetSystemConfigPayload) =>
    api.put<SystemConfig>(`${BASE}/configs/${key}`, { body: payload }),

  /**
   * 删除租户覆盖 → 回落平台默认。
   *
   * 「恢复默认」是删除租户级记录，而不是把平台值写回租户级：写回会把「继承」
   * 变成「覆盖」，之后就再也回不到继承态。
   */
  deleteConfig: (key: string) => api.delete<void>(`${BASE}/configs/${key}`),

  // ---------------------------------------------------------------- 功能开关

  /** 查询当前租户的全部开关判定结果（含 effective）。 */
  featureFlags: () => api.get<FeatureFlag[]>(`${BASE}/feature-flags`),

  /** 设置功能开关（平台关闭时允许写入，意图需要被记录）。 */
  setFeatureFlag: (code: string, payload: SetFeatureFlagPayload) =>
    api.put<FeatureFlag>(`${BASE}/feature-flags/${code}`, { body: payload }),

  // ---------------------------------------------------------------- 字典

  /** 字典类型列表。 */
  dictionaries: () => api.get<DictionaryType[]>(`${BASE}/dictionaries`),

  /** 创建字典类型。 */
  createDictionaryType: (payload: CreateDictionaryTypePayload) =>
    api.post<DictionaryType>(`${BASE}/dictionaries`, { body: payload }),

  /** 修改字典类型；编码与内置标记不可修改。 */
  updateDictionaryType: (typeId: number, payload: UpdateDictionaryTypePayload) =>
    api.patch<DictionaryType>(`${BASE}/dictionaries/${typeId}`, { body: payload }),

  /** 删除字典类型（高危，需二次确认）；会连带删除其所有字典项。 */
  deleteDictionaryType: (typeId: number, confirmed: boolean) =>
    api.delete<void>(`${BASE}/dictionaries/${typeId}`, { query: { confirmed } }),

  /** 某字典类型下的字典项。 */
  dictionaryItems: (typeId: number) =>
    api.get<DictionaryItem[]>(`${BASE}/dictionaries/${typeId}/items`),

  /** 创建字典项；所属类型由请求路径给出。 */
  createDictionaryItem: (typeId: number, payload: CreateDictionaryItemPayload) =>
    api.post<DictionaryItem>(`${BASE}/dictionaries/${typeId}/items`, { body: payload }),

  /** 修改字典项；所属类型走查询参数（后端要求同时给出）。 */
  updateDictionaryItem: (typeId: number, itemId: number, payload: UpdateDictionaryItemPayload) =>
    api.patch<DictionaryItem>(`${BASE}/dictionary-items/${itemId}`, {
      body: payload,
      query: { typeId },
    }),

  /** 删除字典项。 */
  deleteDictionaryItem: (typeId: number, itemId: number) =>
    api.delete<void>(`${BASE}/dictionary-items/${itemId}`, { query: { typeId } }),

  // ---------------------------------------------------------------- 自定义字段

  /** 某业务对象类型下的字段定义（entityType 是必填查询参数）。 */
  customFields: (entityType: string) =>
    api.get<CustomFieldDefinition[]>(`${BASE}/custom-fields`, { query: { entityType } }),

  /** 创建字段定义。 */
  createCustomField: (payload: CreateCustomFieldPayload) =>
    api.post<CustomFieldDefinition>(`${BASE}/custom-fields`, { body: payload }),

  /** 修改字段定义（部分更新）；编码与字段类型不可修改。 */
  updateCustomField: (fieldId: number, payload: UpdateCustomFieldPayload) =>
    api.patch<CustomFieldDefinition>(`${BASE}/custom-fields/${fieldId}`, { body: payload }),

  /** 删除字段定义（高危，需二次确认）；会连带删除该字段的所有取值。 */
  deleteCustomField: (fieldId: number, confirmed: boolean) =>
    api.delete<void>(`${BASE}/custom-fields/${fieldId}`, { query: { confirmed } }),

  /**
   * 删除字段定义的影响行数。
   *
   * 界面据此提示「将删除 N 条取值」——没有它，管理员就是在不知情的情况下丢数据。
   */
  customFieldImpact: (fieldId: number) =>
    api.get<CustomFieldImpact>(`${BASE}/custom-fields/${fieldId}/impact`),

  // ---------------------------------------------------------------- 主题

  /**
   * 主题列表。
   *
   * 权限归 `system:config:view`（契约 §11），因此对应 hooks 与系统参数同组。
   */
  themes: () => api.get<Theme[]>(`${BASE}/themes`),

  /** 保存主题变量（仅白名单键，越界返回 `SYS_THEME_VARIABLE_NOT_ALLOWED`）。 */
  updateTheme: (themeCode: string, payload: UpdateThemePayload) =>
    api.put<Theme>(`${BASE}/themes/${themeCode}`, { body: payload }),
};
