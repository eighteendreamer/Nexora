/**
 * Nexora_Resource 接口调用。
 *
 * 与后端 5 个 Controller（`DiscoveryController` / `ResourceController` /
 * `ResourceApplicationController` / `ResourceContainerController` /
 * `ServerResourceOperationController`）及
 * `docs/modules/Nexora_Resource/04-api-contract.md` §2 的 **17 个端点**对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，不含业务判断。
 *
 * ## ⚠️ 租户一律取自服务端上下文
 *
 * 本文件所有调用都**不传 `tenantId`**。做成可传入的参数会让任何持有
 * `resource:view` 的用户读到别的租户的资源，而这类越权**不会报错**，
 * 只会静默串数据。
 *
 * ## ⚠️ 必须走共享客户端（M08 的 O-24 教训）
 *
 * M08 曾为读响应体里的一个字段而自建一条 `fetch` 路径，
 * 结果那条路径**没有带 `X-Tenant-Id`**，整个模块的读接口在前端 400。
 * 根因不是「少写一个头」，而是**同一个规则有了两个实现**。
 * 因此**本模块不得出现任何原生 `fetch`**。
 *
 * ## ⚠️ 哪几个读接口会带 `degradations`
 *
 * **一个都不带** —— 与 M09/M10 一致，本模块的读接口没有设计该字段。
 * 因此本模块的页面**不渲染降级提示条**。
 * ⚠️ 但「服务器不可达」「发现部分失败」**都不是降级**：
 * 降级是「**我们**的功能少了一块」，而它们是「**被管对象**的状态」。
 * 把后者做成降级提示会让用户以为平台出问题了。
 *
 * ## ⚠️ 二次确认（`confirmed`）的位置：`DELETE` 走 query，`POST` 也走 query
 *
 * 与 M10 的删除同源：**部分客户端与代理会丢弃 `DELETE` 的 body**。
 * ⚠️ 本模块的 `POST /rebuild` 与 `POST /clean` **也用 query**
 * （后端就是这么实现的）—— 契约原稿写「`POST` 用请求体字段」，
 * 那对本模块**不成立**（已回写修正）。
 */

import { api, type PageResult } from "@/lib/api-client";

import type {
  ApplicationListQuery,
  ApplicationView,
  ContainerListQuery,
  DiscoveryRunView,
  OperationOutcome,
  ProcessListView,
  ResourceContainerRef,
  RunSummaryView,
  ServerResourceView,
  TriggerResponse,
} from "./types";

/**
 * 把列表查询参数转成请求 query。
 *
 * ⚠️ 值为 `undefined` / `null` / `""` 的项会被 `api-client` 忽略 ——
 * 这正是不筛选时该有的行为（**不能发空串**，那会变成「按空关键词筛」）。
 *
 * @param params 查询参数
 * @returns 请求 query
 */
function toQuery(
  params: ContainerListQuery | ApplicationListQuery,
): Record<string, string | number | undefined> {
  return {
    serverId: params.serverId,
    keyword: params.keyword,
    pageNumber: params.pageNumber,
    pageSize: params.pageSize,
    // ⚠️ 这两个只有各自的查询有 —— 用 in 判断而不是给另一边也塞 undefined
    ...("state" in params ? { state: params.state } : {}),
    ...("projectId" in params ? { projectId: params.projectId } : {}),
  };
}

export const resourceApi = {
  // ────────────────────────────────────────────────────────────
  // 发现（3 个端点）
  // ────────────────────────────────────────────────────────────

  /**
   * 触发一次发现（**异步**，返回 **202**）。
   *
   * ⚠️⚠️ **不要把它当成同步请求**：一次发现最多 120 秒，
   * 而反向代理的默认读超时是 60 秒 —— 同步等待会看到 **504**，
   * 而发现**其实还在跑**。
   *
   * ⚠️ 已有一次发现在跑时后端返回 **409** `RESOURCE_DISCOVERY_IN_PROGRESS`，
   * 且 `data` 里带 `runId` —— 前端应**直接开始轮询那一次**，
   * 而不是弹「请稍后再试」让用户干等（见 `lib/resource-format.ts`）。
   *
   * @param serverId 服务器标识
   * @returns 轮次（前端据此轮询）
   */
  triggerDiscovery: (serverId: number) =>
    api.post<TriggerResponse>(`/servers/${serverId}/discovery-runs`),

  /**
   * 发现轮次历史。
   *
   * @param serverId   服务器标识
   * @param pageNumber 页码
   * @param pageSize   每页条数
   * @returns 分页结果
   */
  listRuns: (serverId: number, pageNumber = 1, pageSize = 20) =>
    api.get<PageResult<RunSummaryView>>(`/servers/${serverId}/discovery-runs`, {
      query: { pageNumber, pageSize },
    }),

  /**
   * 轮次详情（含**逐条命令**与差异）。
   *
   * ⚠️ `commands` 逐条给 `status` 与 `failureKind` ——
   * 界面不该只显示「部分成功」，而要说明**哪一条失败、为什么**。
   *
   * @param runId 轮次标识
   * @returns 轮次详情
   */
  runDetail: (runId: number) => api.get<DiscoveryRunView>(`/discovery-runs/${runId}`),

  // ────────────────────────────────────────────────────────────
  // 资源读（3 个端点）
  // ────────────────────────────────────────────────────────────

  /**
   * 一台服务器的完整资源（**6 类一次给**）。
   *
   * ⚠️ 不要拆成 6 次请求：那会让页面**逐块闪烁**，
   * 且 6 次之间数据可能不一致（第 3 次请求时刚好又跑了一轮发现）。
   *
   * @param serverId 服务器标识
   * @returns 资源视图
   */
  serverResources: (serverId: number) =>
    api.get<ServerResourceView>(`/servers/${serverId}/resources`),

  /**
   * 跨服务器列容器（**「资源」/「Docker」页用**）。
   *
   * ⚠️ 这是**唯一**能拿到 `rowId` 的读接口 ——
   * 容器操作端点要的是行 id，而 `ServerResourceView.containers` 里的元素没有它。
   *
   * @param params 查询参数
   * @returns 分页结果
   */
  listContainers: (params: ContainerListQuery = {}) =>
    api.get<PageResult<ResourceContainerRef>>(`/resources/containers`, {
      query: toQuery(params),
    }),

  /**
   * 跨服务器列应用（含**读时现算**的「应用 → 项目」建议）。
   *
   * ⚠️ 传 `serverId` 即退化成「某台服务器的应用」。
   *
   * @param params 查询参数
   * @returns 分页结果
   */
  listApplications: (params: ApplicationListQuery = {}) =>
    api.get<PageResult<ApplicationView>>(`/resources/applications`, {
      query: toQuery(params),
    }),

  // ────────────────────────────────────────────────────────────
  // 应用与项目的关联（2 个端点）
  // ────────────────────────────────────────────────────────────

  /**
   * 确认「应用 → 项目」的关联（**用户的决定**）。
   *
   * ⚠️ `version` 必填（乐观锁）：两个用户同时确认不同项目时，
   * 后一个应收到 **409** 而不是**静默覆盖**。
   *
   * @param applicationId 应用标识
   * @param projectId     目标项目
   * @param version       乐观锁版本
   * @returns 更新后的应用视图
   */
  confirmLink: (applicationId: number, projectId: number, version: number) =>
    api.put<ApplicationView>(`/resource-applications/${applicationId}/project`, {
      body: { projectId, version },
    }),

  /**
   * 取消关联（**回到「未关联」**）。
   *
   * ⚠️ 它会把 `projectId` 与 `confirmedAt` **一起清空** ——
   * 「我确认它不属于任何项目」这个语义在 v1 不表达。
   *
   * @param applicationId 应用标识
   * @param version       乐观锁版本
   * @returns 更新后的应用视图（**含重新出现的建议**）
   */
  unlink: (applicationId: number, version: number) =>
    api.delete<ApplicationView>(`/resource-applications/${applicationId}/project`, {
      query: { version },
    }),

  // ────────────────────────────────────────────────────────────
  // 容器操作（7 个端点，**全部同步**）
  // ────────────────────────────────────────────────────────────

  /**
   * 启动容器。
   *
   * @param containerRowId 容器**行**标识（不是 Docker 的 64 位 id）
   * @returns 执行结果
   */
  startContainer: (containerRowId: number) =>
    api.post<OperationOutcome>(`/resource-containers/${containerRowId}/start`),

  /**
   * 停止容器（**会中断服务**）。
   *
   * @param containerRowId 容器行标识
   * @returns 执行结果
   */
  stopContainer: (containerRowId: number) =>
    api.post<OperationOutcome>(`/resource-containers/${containerRowId}/stop`),

  /**
   * 重启容器（**会中断服务**）。
   *
   * @param containerRowId 容器行标识
   * @returns 执行结果
   */
  restartContainer: (containerRowId: number) =>
    api.post<OperationOutcome>(`/resource-containers/${containerRowId}/restart`),

  /**
   * 删除容器（**不可逆**，需二次确认）。
   *
   * ⚠️ `confirmed` 走 **query**（部分客户端与代理会丢弃 `DELETE` 的 body）。
   *
   * @param containerRowId 容器行标识
   * @param confirmed      必须为 `true`，否则 428
   * @returns 执行结果
   */
  removeContainer: (containerRowId: number, confirmed: boolean) =>
    api.delete<OperationOutcome>(`/resource-containers/${containerRowId}`, {
      query: { confirmed },
    }),

  /**
   * 重建容器（**仅 Compose 容器**，需二次确认）。
   *
   * ⚠️ 非 Compose 容器返回 **400** `RESOURCE_NOT_COMPOSE_MANAGED` ——
   * 界面应当**在按钮上就禁用**（资源的属性决定能不能点），
   * 而这里的分支只是兜底。
   *
   * @param containerRowId 容器行标识
   * @param confirmed      必须为 `true`，否则 428
   * @returns 执行结果
   */
  rebuildContainer: (containerRowId: number, confirmed: boolean) =>
    api.post<OperationOutcome>(`/resource-containers/${containerRowId}/rebuild`, {
      query: { confirmed },
    }),

  /**
   * 查看容器日志（**原样返回，不脱敏**）。
   *
   * ⚠️ 日志可能含密码 / token（那是**用户自己服务**的日志）——
   * 因此它是**独立的权限点** `resource:container:logs`。
   *
   * @param containerRowId 容器行标识
   * @param tail           取最后多少行（默认 200，上限 2000）
   * @returns 执行结果（`stdout` 是日志）
   */
  containerLogs: (containerRowId: number, tail?: number) =>
    api.get<OperationOutcome>(`/resource-containers/${containerRowId}/logs`, {
      query: { tail },
    }),

  /**
   * 查看容器详情（`docker inspect`，**原样透传**）。
   *
   * ⚠️ 它可能含环境变量（`Config.Env`），而那里**经常有密码** ——
   * 因此它是**独立的权限点** `resource:container:inspect`。
   *
   * @param containerRowId 容器行标识
   * @returns 执行结果（`stdout` 是原始 JSON）
   */
  containerInspect: (containerRowId: number) =>
    api.get<OperationOutcome>(`/resource-containers/${containerRowId}/inspect`),

  // ────────────────────────────────────────────────────────────
  // 服务器级（2 个端点）
  // ────────────────────────────────────────────────────────────

  /**
   * 清理未使用的镜像 / 容器 / 网络（**不可逆且影响面大**，需二次确认）。
   *
   * ⚠️ 它可能删掉**别的项目**的镜像 —— 因此确认文案必须写清这一点。
   *
   * @param serverId  服务器标识
   * @param confirmed 必须为 `true`，否则 428
   * @returns 执行结果
   */
  clean: (serverId: number, confirmed: boolean) =>
    api.post<OperationOutcome>(`/servers/${serverId}/clean`, {
      query: { confirmed },
    }),

  /**
   * 进程列表（**实时拉取，不保存历史**）。
   *
   * ⚠️ 它不是分页结果 —— 每拉一次都是一份新的即时快照。
   *
   * @param serverId 服务器标识
   * @param limit    最多多少条（默认 100，上限 500）
   * @returns 进程快照
   */
  processes: (serverId: number, limit?: number) =>
    api.get<ProcessListView>(`/servers/${serverId}/processes`, {
      query: { limit },
    }),
};
