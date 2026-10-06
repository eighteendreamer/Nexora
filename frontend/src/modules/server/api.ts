/**
 * Nexora_Server 接口调用。
 *
 * 与后端 6 个 Controller（`ServerController` / `ServerOperationController` /
 * `ServerObservationController` / `ServerCredentialController` /
 * `ServerGroupController` / `ServerTagController`）及
 * `docs/modules/Nexora_Server/04-api-contract.md` §1 的 **32 个端点**对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，不含业务判断。
 *
 * ## ⚠️ 租户一律取自服务端上下文
 *
 * 本文件所有调用都**不传 `tenantId`**。做成可传入的参数会让任何持有
 * `server:view` 的用户读到别的租户的服务器，而这类越权**不会报错**，
 * 只会静默串数据。
 *
 * ## ⚠️ 必须走共享客户端（M08 的 O-24 教训）
 *
 * M08 曾为读响应体里的 `degradations` 而自建一条 `fetch` 路径，
 * 结果那条路径**没有带 `X-Tenant-Id`**，整个模块的读接口在前端 400。
 * 根因不是「少写一个头」，而是**同一个规则有了两个实现**。
 * 因此**本模块不得出现任何原生 `fetch`**（终端那条 WebSocket 除外 ——
 * 它本来就不是 HTTP，见 `hooks/use-terminal.ts`）。
 *
 * ## ⚠️ 哪几个读接口会带 `degradations`
 *
 * **一个都不带** —— 与 M09 一致，M10 的读接口没有设计该字段
 * （`04-api-contract.md` 未定义）。因此本模块的页面**不渲染降级提示条**。
 * ⚠️ 但「服务器不可达」**不是降级**：降级是「**我们**的功能少了一块」，
 * 而「服务器不可达」是「**被管对象**的状态」。
 * 把后者做成降级提示会让用户以为平台出问题了。
 *
 * ## ⚠️ `tagIds` 是**逗号分隔的字符串**，其它筛选是单值
 *
 * 契约 §2.1：`environment` / `onlineStatus` **多值会被判非法并返回 400**，
 * 而 `tagIds` 恰好相反（多值，逗号分隔）。这是本模块唯一一处
 * 「同名参数形状不同」的地方，因此 {@link toTagIdsParam} 单独抽出来。
 */

import { api, type PageResult } from "@/lib/api-client";

import type {
  CommandExecutionResult,
  ConnectionTestResult,
  CreateServerCredentialPayload,
  CreateServerPayload,
  FileUploadResult,
  RotateServerCredentialPayload,
  ServerCommandLog,
  ServerCredential,
  ServerDetail,
  ServerEnvironment,
  ServerFileContent,
  ServerFileEntry,
  ServerGroup,
  ServerMetricSample,
  ServerPort,
  ServerSummary,
  ServerTag,
  TerminalTicket,
  UpdateServerPayload,
} from "./types";

/** 列表接口的通用参数（**与后端 `ServerQuery` 逐字对应**）。 */
interface ListParams {
  pageNumber?: number;
  pageSize?: number;
  keyword?: string;
  groupId?: number;
  environment?: ServerEnvironment;
  onlineStatus?: string;
  tagIds?: number[];
}

/**
 * 把标签数组转成后端要的逗号分隔串。
 *
 * @param tagIds 标签标识
 * @returns 逗号分隔串；空数组返回 `undefined`（**不发该参数**，而不是发空串）
 */
export function toTagIdsParam(tagIds?: number[]): string | undefined {
  if (!tagIds || tagIds.length === 0) {
    return undefined;
  }
  return tagIds.join(",");
}

/**
 * 把列表查询参数转成请求 query。
 *
 * ⚠️ 值为 `undefined` / `null` / `""` 的项会被 `api-client` 忽略 ——
 * 这正是不筛选时该有的行为（**不能发空串**，那会变成「按空关键词筛」）。
 *
 * @param params 查询参数
 * @returns 请求 query
 */
function toQuery(params: ListParams): Record<string, string | number | undefined> {
  return {
    pageNumber: params.pageNumber,
    pageSize: params.pageSize,
    keyword: params.keyword,
    groupId: params.groupId,
    environment: params.environment,
    onlineStatus: params.onlineStatus,
    tagIds: toTagIdsParam(params.tagIds),
  };
}

export const serverApi = {
  // ────────────────────────────────────────────────────────────
  // 服务器（14 个端点）
  // ────────────────────────────────────────────────────────────

  /**
   * 服务器列表。
   *
   * @param params 查询参数
   * @returns 分页结果
   */
  list: (params: ListParams = {}) =>
    api.get<PageResult<ServerSummary>>(`/servers`, {
      query: toQuery(params),
    }),

  /**
   * 登记服务器。
   *
   * @param payload 请求体
   * @returns 新服务器
   */
  create: (payload: CreateServerPayload) =>
    api.post<ServerSummary>(`/servers`, { body: payload }),

  /**
   * 服务器详情（含端口与最近指标）。
   *
   * @param serverId 服务器标识
   * @returns 详情
   */
  detail: (serverId: number) =>
    api.get<ServerDetail>(`/servers/${serverId}`),

  /**
   * 更新服务器（`PATCH` 语义）。
   *
   * @param serverId 服务器标识
   * @param payload  请求体（含 `version`）
   * @returns 更新后的服务器
   */
  update: (serverId: number, payload: UpdateServerPayload) =>
    api.patch<ServerSummary>(`/servers/${serverId}`, { body: payload }),

  /**
   * 删除服务器（软删除）。
   *
   * ⚠️ `version` 走 **query**：部分客户端与代理会丢弃 `DELETE` 的 body。
   *
   * @param serverId  服务器标识
   * @param version   乐观锁版本
   * @param confirmed 二次确认（`PROD` 环境必需）
   * @returns 无内容
   */
  remove: (serverId: number, version: number, confirmed: boolean) =>
    api.delete<void>(`/servers/${serverId}`, {
      query: { version, confirmed },
    }),

  /**
   * 绑定 / 解绑凭据。
   *
   * @param serverId     服务器标识
   * @param credentialId 凭据标识（`null` 表示解绑）
   * @param version      乐观锁版本
   * @returns 更新后的服务器
   */
  assignCredential: (serverId: number, credentialId: number | null, version: number) =>
    api.put<ServerSummary>(`/servers/${serverId}/credential`, {
      body: { credentialId, version },
    }),

  /**
   * 改分组。
   *
   * @param serverId 服务器标识
   * @param groupId  分组标识（`null` 表示未分组）
   * @param version  乐观锁版本
   * @returns 更新后的服务器
   */
  assignGroup: (serverId: number, groupId: number | null, version: number) =>
    api.put<ServerSummary>(`/servers/${serverId}/group`, {
      body: { groupId, version },
    }),

  /**
   * 取某服务器的标签（**完整的标签对象**）。
   *
   * @param serverId 服务器标识
   * @returns 标签列表
   */
  listServerTags: (serverId: number) =>
    api.get<ServerTag[]>(`/servers/${serverId}/tags`),

  /**
   * 整体替换某服务器的标签（**空数组 = 清空**）。
   *
   * @param serverId 服务器标识
   * @param tagIds   标签标识
   * @returns 更新后的标签列表
   */
  replaceTags: (serverId: number, tagIds: number[]) =>
    api.put<ServerTag[]>(`/servers/${serverId}/tags`, {
      body: { tagIds },
    }),

  /**
   * 监听端口列表。
   *
   * @param serverId 服务器标识
   * @returns 端口列表
   */
  ports: (serverId: number) =>
    api.get<ServerPort[]>(`/servers/${serverId}/ports`),

  /**
   * 指标样本（曲线用）。
   *
   * @param serverId 服务器标识
   * @param from     起始时间（ISO-8601），可选
   * @param to       结束时间（ISO-8601），可选
   * @returns 样本列表（按时间升序）
   */
  metrics: (serverId: number, from?: string, to?: string) =>
    api.get<ServerMetricSample[]>(`/servers/${serverId}/metrics`, {
      query: { from, to },
    }),

  /**
   * 确认主机密钥变更（**安全决策**）。
   *
   * ⚠️ 必须带**用户核对过的指纹** —— 这是防「无脑点确认」的唯一机制。
   *
   * @param serverId    服务器标识
   * @param fingerprint 用户粘贴的指纹
   * @param reason      变更原因
   * @returns 无内容
   */
  confirmHostKey: (serverId: number, fingerprint: string, reason: string) =>
    api.post<void>(`/servers/${serverId}/host-key/confirm`, {
      body: { fingerprint, reason, confirmed: true },
    }),

  /**
   * 连接测试（**只读探测，不执行命令**）。
   *
   * @param serverId 服务器标识
   * @returns 测试结果
   */
  testConnection: (serverId: number) =>
    api.post<ConnectionTestResult>(`/servers/${serverId}/connection-test`),

  /**
   * 重启服务器（**一等端点**，返回 202）。
   *
   * @param serverId 服务器标识
   * @param graceful `true` = `systemctl reboot`；`false` = `reboot -f`
   * @returns 受理结果
   */
  restart: (serverId: number, graceful: boolean) =>
    api.post<{ accepted: boolean; serverId: number }>(
      `/servers/${serverId}/restart`,
      { body: { confirmed: true, graceful } },
    ),

  // ────────────────────────────────────────────────────────────
  // 命令与终端（6 个端点）
  // ────────────────────────────────────────────────────────────

  /**
   * 执行命令。
   *
   * ⚠️ 命中危险规则时后端返回 **428**（需确认）或 **403**（被拒），
   * 两者的 `data` 里都带 `ruleId` / `mode` / `digest` —— 见
   * `commandDeniedData()`。
   *
   * @param serverId       服务器标识
   * @param command        命令
   * @param options        超时 / 输出上限 / 二次确认
   * @returns 执行结果
   */
  executeCommand: (
    serverId: number,
    command: string,
    options: { timeoutSeconds?: number; maxOutputBytes?: number; confirmed?: boolean } = {},
  ) =>
    api.post<CommandExecutionResult>(`/servers/${serverId}/commands`, {
      body: {
        command,
        timeoutSeconds: options.timeoutSeconds,
        maxOutputBytes: options.maxOutputBytes,
        confirmed: options.confirmed ?? false,
      },
    }),

  /**
   * 命令历史（**不含命令全文**）。
   *
   * @param serverId   服务器标识
   * @param pageNumber 页码
   * @param pageSize   每页条数
   * @returns 分页结果
   */
  commandHistory: (serverId: number, pageNumber = 1, pageSize = 20) =>
    api.get<PageResult<ServerCommandLog>>(`/servers/${serverId}/commands`, {
      query: { pageNumber, pageSize },
    }),

  /**
   * 签发终端一次性票据（**60 秒、一次性**）。
   *
   * @param serverId 服务器标识
   * @returns 票据与过期时间
   */
  issueTerminalTicket: (serverId: number) =>
    api.post<TerminalTicket>(`/servers/${serverId}/terminal-ticket`),

  // ────────────────────────────────────────────────────────────
  // 文件（3 个端点）
  // ────────────────────────────────────────────────────────────

  /**
   * 列目录。
   *
   * @param serverId 服务器标识
   * @param path     目录路径
   * @returns 条目列表
   */
  listFiles: (serverId: number, path: string) =>
    api.get<ServerFileEntry[]>(`/servers/${serverId}/files`, {
      query: { path },
    }),

  /**
   * 预览文件（**限文本**）。
   *
   * @param serverId 服务器标识
   * @param path     文件路径
   * @returns 预览内容
   */
  readFile: (serverId: number, path: string) =>
    api.get<ServerFileContent>(`/servers/${serverId}/files/content`, {
      query: { path },
    }),

  /**
   * 上传文件（**限白名单目录**）。
   *
   * ⚠️ **不走 `api` 的 JSON 通道** —— multipart 必须用 `FormData`。
   * 但它**仍然复用共享客户端的令牌与错误语义**（见下方实现）：
   * 只是不能用 `api.post`（它会 `JSON.stringify` body）。
   *
   * @param serverId 服务器标识
   * @param path     目标路径
   * @param file     文件
   * @returns 上传结果
   */
  uploadFile: (serverId: number, path: string, file: File) => {
    const form = new FormData();
    form.append("path", path);
    form.append("file", file);
    return api.upload<FileUploadResult>(`/servers/${serverId}/files/upload`, form);
  },

  // ────────────────────────────────────────────────────────────
  // 凭据（4 个端点）
  // ────────────────────────────────────────────────────────────

  /**
   * 凭据列表（**只含元数据，不含密钥**）。
   *
   * @returns 凭据列表
   */
  listCredentials: () => api.get<ServerCredential[]>(`/server-credentials`),

  /**
   * 新建凭据。
   *
   * @param payload 请求体（`plaintext` **只进不出**）
   * @returns 新凭据的元数据
   */
  createCredential: (payload: CreateServerCredentialPayload) =>
    api.post<ServerCredential>(`/server-credentials`, { body: payload }),

  /**
   * 轮换凭据（**高危**）。
   *
   * @param credentialId 凭据标识
   * @param payload      请求体
   * @returns 轮换后的元数据
   */
  rotateCredential: (credentialId: number, payload: RotateServerCredentialPayload) =>
    api.post<ServerCredential>(
      `/server-credentials/${credentialId}/rotate`,
      { body: payload },
    ),

  /**
   * 退役凭据（**高危 + 不可逆 + 二次确认**）。
   *
   * @param credentialId 凭据标识
   * @param version      乐观锁版本
   * @returns 退役后的元数据
   */
  retireCredential: (credentialId: number, version: number) =>
    api.post<ServerCredential>(`/server-credentials/${credentialId}/retire`, {
      query: { version, confirmed: true },
    }),

  // ────────────────────────────────────────────────────────────
  // 分组与标签（8 个端点）
  // ────────────────────────────────────────────────────────────

  /**
   * 分组列表。
   *
   * @returns 分组列表
   */
  listGroups: () => api.get<ServerGroup[]>(`/server-groups`),

  /**
   * 新建分组。
   *
   * @param payload 请求体
   * @returns 新分组
   */
  createGroup: (payload: { name: string; description?: string; sortOrder?: number }) =>
    api.post<ServerGroup>(`/server-groups`, { body: payload }),

  /**
   * 更新分组。
   *
   * @param groupId 分组标识
   * @param payload 请求体
   * @returns 更新后的分组
   */
  updateGroup: (
    groupId: number,
    payload: {
      version: number;
      name?: string;
      description?: string;
      clearDescription?: boolean;
      sortOrder?: number;
    },
  ) => api.patch<ServerGroup>(`/server-groups/${groupId}`, { body: payload }),

  /**
   * 删除分组（**组内有服务器时被拒**）。
   *
   * @param groupId 分组标识
   * @param version 乐观锁版本
   * @returns 无内容
   */
  removeGroup: (groupId: number, version: number) =>
    api.delete<void>(`/server-groups/${groupId}`, {
      query: { version, confirmed: true },
    }),

  /**
   * 标签列表。
   *
   * @returns 标签列表
   */
  listTags: () => api.get<ServerTag[]>(`/server-tags`),

  /**
   * 新建标签。
   *
   * @param payload 请求体
   * @returns 新标签
   */
  createTag: (payload: { name: string; color?: string | null; sortOrder?: number }) =>
    api.post<ServerTag>(`/server-tags`, { body: payload }),

  /**
   * 更新标签（⚠️ **无 `version`** —— 标签表没有该列）。
   *
   * @param tagId   标签标识
   * @param payload 请求体（`color` 缺失=不改，空串=清空）
   * @returns 更新后的标签
   */
  updateTag: (
    tagId: number,
    payload: { name?: string; color?: string; sortOrder?: number },
  ) => api.patch<ServerTag>(`/server-tags/${tagId}`, { body: payload }),

  /**
   * 删除标签（**需要二次确认**）。
   *
   * @param tagId 标签标识
   * @returns 无内容
   */
  removeTag: (tagId: number) =>
    api.delete<void>(`/server-tags/${tagId}`, {
      query: { confirmed: true },
    }),
};
