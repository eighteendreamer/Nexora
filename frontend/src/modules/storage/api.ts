/**
 * Nexora_Storage 接口调用（`04-api-contract.md` §二的 6 个已实现端点）。
 *
 * 本文件只做「路径 + 入参 + 返回类型」映射，不含业务判断。
 *
 * ## ⚠️ 租户一律取自服务端上下文
 *
 * 本文件所有调用都**不传 `tenantId`** —— 做成可传入的参数会让任何持有
 * `storage:view` 的用户读到别的租户的对象，而这类越权**不会报错**，只会静默串数据。
 *
 * ## ⚠️ 必须走共享客户端（M08 的 O-24 教训）
 *
 * 本文件**不出现任何原生 `fetch`** —— 路径前缀、令牌头、租户头与错误语义
 * 只有 `@/lib/api-client` 一处实现。
 *
 * ⚠️ **唯一的例外在 `hooks/use-presigned-upload.ts`**：向**对象存储**直传字节的那次
 * `PUT` 必须用原生 `fetch` —— 它打的是**第三方域名**，走 `api` 会把
 * **本平台的令牌头发给对象存储**。那里有单独的说明。
 *
 * ## ⚠️ 路径里用 `id`，不是 `key`
 *
 * 见 `types.ts` 的说明：`key` 含 3 个 `/`，不能做路径变量。
 */

import { api, type PageResult } from "@/lib/api-client";
import type {
  CompletedPartInput,
  DownloadUrlView,
  PresignUploadResponse,
  PresignedPartInfo,
  StorageObjectView,
  StorageStatus,
  UploadedPartView,
} from "./types";

/** 本模块的接口前缀（**裸路径** —— `BASE = /api/v1` 已在 `api-client` 里加过）。 */
const BASE = "/storage/objects";

export const storageApi = {
  /**
   * 预分配：申请对象键与上传地址。
   *
   * ⚠️ `declaredSize` **必填** —— 它决定走单次还是分片。
   */
  presign: (body: { declaredSize: number; contentType?: string | null }) =>
    api.post<PresignUploadResponse>(BASE, { body }),

  /** 列表（本租户、未删除）。 */
  list: (query: { status?: StorageStatus; page?: number; pageSize?: number }) =>
    api.get<PageResult<StorageObjectView>>(BASE, { query }),

  /** 详情。 */
  detail: (id: number) => api.get<StorageObjectView>(`${BASE}/${id}`),

  /**
   * 核实：让**服务端**去对象存储确认字节真的在。
   *
   * ⚠️ **这一步不能省** —— 跳过它直接去业务模块登记元数据，
   * 附件会在「存储里没有字节」的情况下被登记为 `READY`。
   */
  verify: (id: number) => api.post<StorageObjectView>(`${BASE}/${id}/verify`),

  /**
   * 分片续签（端点 4）：只重签客户端指定的那几个分片。
   *
   * ⚠️ **已上传的分片不需要重签** —— 先用 {@link storageApi.listParts} 查哪些已上传。
   * 全量重签会让「续传」变成「重传」。
   */
  presignParts: (id: number, partNumbers: number[]) =>
    api.post<PresignedPartInfo[]>(`${BASE}/${id}/parts`, { body: { partNumbers } }),

  /** 已上传的分片（端点 5）—— **断点续传用**。 */
  listParts: (id: number) => api.get<UploadedPartView[]>(`${BASE}/${id}/parts`),

  /**
   * 完成分片上传（端点 6）：把各分片的 ETag 交给服务端合并。
   *
   * ⚠️ 完成后对象**仍是 `PENDING`** —— 还要调 {@link storageApi.verify}。
   */
  completeMultipart: (id: number, parts: CompletedPartInput[]) =>
    api.post<StorageObjectView>(`${BASE}/${id}/complete`, { body: { parts } }),

  /** 签发下载地址（按**对象 id**）。 */
  downloadUrl: (id: number, fileName?: string) =>
    api.get<DownloadUrlView>(`${BASE}/${id}/download-url`, {
      query: fileName ? { fileName } : undefined,
    }),

  /**
   * 签发下载地址（按**对象键**）—— 消费方（M07/M08/M09）用这个。
   *
   * ⚠️ **为什么消费方要按 key 而不是按 id**：它们只存了 `storageKey`，
   * **不持有 M19 的对象 id**（`Nexora_Storage/04-api-contract` §1.2.1，`OPEN-DECISIONS` O-46）。
   *
   * ⚠️ `key` 走 **query 而不是路径** —— 含 `/` 的 key 做不了路径变量（同 §1.1）。
   */
  downloadUrlByKey: (key: string, fileName?: string) =>
    api.get<DownloadUrlView>(`${BASE}/download-url`, {
      query: fileName ? { key, fileName } : { key },
    }),

  /**
   * 删除对象（**不可逆**）。
   *
   * ⚠️ `version` 与 `confirmed` **都走 query** —— 与 M10 的删除同源：
   * 部分客户端与代理会**丢弃 `DELETE` 的 body**。
   */
  remove: (id: number, version: number, confirmed: boolean) =>
    api.delete<StorageObjectView>(`${BASE}/${id}`, { query: { version, confirmed } }),
};
