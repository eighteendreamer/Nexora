/**
 * Nexora_Storage 的**上传编排**（`07-ui-pages.md` §3.2）。
 *
 * ## ⚠️⚠️ 这是本模块前端的**全部价值**
 *
 * 一次上传是**四步**（`04-api-contract` §3.4）：
 *
 * ```
 * ① POST /storage/objects          预分配      → 拿 id / key / url
 * ② PUT  {url}                     **直传对象存储**（不经应用服务器）
 * ③ POST /storage/objects/{id}/verify  核实    → 服务端确认字节真的在
 * ```
 *
 * ⚠️ **为什么必须收在一个函数里**：这三步有**顺序依赖**，
 * 而**第 ③ 步最容易被漏**。若让三个消费方各写一遍，
 * 必然有一家漏掉它 —— 而漏掉的后果是**附件永远停在 `PENDING`**。
 *
 * ## ⚠️⚠️ 第 ② 步是**唯一**允许出现原生 `fetch` 的地方
 *
 * 它打的是**对象存储的域名**（预签名 URL 里的 host），**不是本平台**。
 * 走 `api` 会把**本平台的令牌头发给对象存储** —— 那是**凭据外泄**。
 * 因此这里用原生 `fetch`，且**只带预签名 URL 自带的那些头**
 * （`upload.headers`，它们是**签名的一部分**，漏带会得到 `SignatureDoesNotMatch`）。
 *
 * ## ⚠️ 分片上传**尚未接通**
 *
 * 后端只实现了 6 个端点，**分片续签 / 列出已上传分片 / 完成分片**（端点 4/5/6）
 * 随 provider 适配器交付。因此 `declaredSize > 8 MiB` 时本函数
 * **明确抛错**，而不是「假装传成功了」。
 */
import { useMutation, useQueryClient } from "@tanstack/react-query";

import { storageApi } from "../api";
import { storageKeys } from "../lib/storage-keys";
import type { StorageObjectView, UploadProgress } from "../types";

/** 单次 PUT 的上限（与后端 `ObjectSize.MULTIPART_THRESHOLD` 一致）。 */
export const MULTIPART_THRESHOLD = 8 * 1024 * 1024;

/** 一次上传请求。 */
export interface UploadRequest {
  file: File;
  /** 进度回调（**分片进度**，不是只有一根总进度条）。 */
  onProgress?: (progress: UploadProgress) => void;
}

/**
 * ⚠️ 分片上传尚未接通时抛出的错误。
 *
 * 单独定义一个类型，是为了让调用方能**区分**它与其他失败
 * （例如「网络断了」可以重试，而这个是「功能还没做」）。
 */
export class MultipartNotAvailableError extends Error {
  constructor(size: number) {
    super(
      `分片上传尚未接通：文件 ${size} 字节超过 ${MULTIPART_THRESHOLD} 字节，` +
        "而完成分片的端点（04-api-contract 端点 6）随对象存储适配器交付",
    );
    this.name = "MultipartNotAvailableError";
  }
}

/**
 * 编排一次上传（**导出以便单独测试** —— 不必起 React 组件树）。
 *
 * @param request 上传请求
 * @returns 核实后的对象视图
 * @throws MultipartNotAvailableError 文件超过 8 MiB（分片端点尚未实现）
 * @throws Error 任一步失败
 */
export async function uploadFile(request: UploadRequest): Promise<StorageObjectView> {
  const { file, onProgress } = request;

  // ⚠️ 超阈值时**明确抛错**，而不是「假装传成功」
  if (file.size > MULTIPART_THRESHOLD) {
    throw new MultipartNotAvailableError(file.size);
  }

  // ── ① 预分配 ──────────────────────────────────────────────────
  const presigned = await storageApi.presign({
    declaredSize: file.size,
    contentType: file.type || null,
  });

  onProgress?.({
    uploadedBytes: 0,
    totalBytes: file.size,
    completedParts: 0,
    totalParts: 1,
  });

  // ── ② 直传对象存储（**不经应用服务器**）────────────────────────
  const upload = presigned.upload;
  if (!upload) {
    throw new Error(
      `预分配返回了分片模式（multipart=${presigned.multipart}），但本函数只处理单次上传`,
    );
  }

  // ⚠️ 原生 fetch —— 目标是**对象存储的域名**，不带任何平台令牌头。
  //    带令牌头 = 把本平台凭据交给第三方存储。
  const response = await fetch(upload.url, {
    method: upload.method,
    // ⚠️ 这些头是**签名的一部分**，必须原样带上
    headers: upload.headers,
    body: file,
  });

  if (!response.ok) {
    // ⚠️ 这里**不重试同一个 URL** —— 预签名有 TTL，且失败原因可能是签名不符，
    //    重试只会得到同样的结果。调用方应当**重新预分配**。
    throw new Error(`直传对象存储失败：HTTP ${response.status}`);
  }

  onProgress?.({
    uploadedBytes: file.size,
    totalBytes: file.size,
    completedParts: 1,
    totalParts: 1,
  });

  // ── ③ 核实（**服务端**确认字节真的在）──────────────────────────
  // ⚠️ 这一步不能省：跳过它，附件会在「存储里没有字节」的情况下被登记为 READY。
  return storageApi.verify(presigned.id);
}

/**
 * 上传 hook。
 *
 * @returns mutation 对象（`mutate` 接 {@link UploadRequest}）
 */
export function usePresignedUpload() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (request: UploadRequest) => uploadFile(request),
    onSuccess: () => {
      // 与 M06–M11 同一取舍：失效**整个模块**的缓存
      void queryClient.invalidateQueries({ queryKey: storageKeys.all });
    },
  });
}
