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
import type {
  CompletedPartInput,
  PresignUploadResponse,
  StorageObjectView,
  UploadProgress,
} from "../types";

/** 单次 PUT 的上限（与后端 `ObjectSize.MULTIPART_THRESHOLD` 一致）。 */
export const MULTIPART_THRESHOLD = 8 * 1024 * 1024;

/** 一次上传请求。 */
export interface UploadRequest {
  file: File;
  /** 进度回调（**分片进度**，不是只有一根总进度条）。 */
  onProgress?: (progress: UploadProgress) => void;
}

/**
 * 编排一次上传（**导出以便单独测试** —— 不必起 React 组件树）。
 *
 * <p>三步（{@code Nexora_Storage/01-module-design} D10）：
 * 预分配 → 直传对象存储 → **服务端核实**。
 * 文件超过 8 MiB 时由服务端返回分片模式，改走 {@link 上传分片}。
 *
 * @param request 上传请求
 * @returns 核实后的对象视图
 * @throws Error 任一步失败
 */
export async function uploadFile(request: UploadRequest): Promise<StorageObjectView> {
  const { file, onProgress } = request;

  // ── ① 预分配 ──────────────────────────────────────────────────
  // ⚠️ **由服务端决定单次还是分片**（依据 declaredSize）——
  //    前端不再自己判断阈值：那会让「阈值改了」需要同时改两处。
  const presigned = await storageApi.presign({
    declaredSize: file.size,
    contentType: file.type || null,
  });

  if (presigned.multipart) {
    return 上传分片(presigned, file, onProgress);
  }

  onProgress?.({
    uploadedBytes: 0,
    totalBytes: file.size,
    completedParts: 0,
    totalParts: 1,
  });

  // ── ② 直传对象存储（**不经应用服务器**）────────────────────────
  const upload = presigned.upload;
  if (!upload) {
    throw new Error(`预分配返回了单次模式（multipart=${presigned.multipart}），但没有上传地址`);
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
 * 分片上传（服务端判定需要分片时）。
 *
 * <p>⚠️ **串行**逐片 PUT：并发会让进度乱序，且失败时「哪些片成功」难以确定 ——
 * 而串行的代价只是慢一些，换来的是**每一片成功即可记下 ETag**（断点续传的基础）。
 *
 * <p>⚠️ **不重试同一片**：预签名有 TTL，且失败原因可能是签名不符，
 * 重试只会得到同样的结果。续传的正确做法是重新预分配 + 用
 * {@code storageApi.listParts} 查已上传的分片、只重签缺的那些。
 *
 * @param presigned  预分配响应（分片模式）
 * @param file       文件
 * @param onProgress 进度回调（**分片级**）
 * @returns 核实后的对象视图
 */
async function 上传分片(
  presigned: PresignUploadResponse,
  file: File,
  onProgress: ((progress: UploadProgress) => void) | undefined,
): Promise<StorageObjectView> {
  const parts = presigned.parts;
  if (parts.length === 0) {
    throw new Error("预分配返回了分片模式，但没有分片地址");
  }
  const totalParts = parts.length;
  // 服务端在分片模式下必定给出 partSize；兜底用阈值，避免 undefined 算出 NaN
  const partSize = presigned.partSize ?? MULTIPART_THRESHOLD;

  onProgress?.({ uploadedBytes: 0, totalBytes: file.size, completedParts: 0, totalParts });

  const completed: CompletedPartInput[] = [];
  let uploadedBytes = 0;

  for (const part of parts) {
    // ⚠️ 最后一片可能更小 —— 用 min 夹住，否则 slice 会越界（或补出多余字节）
    const start = (part.partNumber - 1) * partSize;
    const end = Math.min(start + partSize, file.size);
    const body = file.slice(start, end);

    const response = await fetch(part.url, { method: "PUT", body });

    if (!response.ok) {
      throw new Error(`分片 ${part.partNumber} 上传失败：HTTP ${response.status}`);
    }
    const etag = response.headers.get("ETag");
    if (etag === null) {
      // ⚠️ 没有 ETag 就完成不了（InvalidPart），而那个报错不会告诉你缺哪一片
      throw new Error(`分片 ${part.partNumber} 的响应里没有 ETag（完成分片时必须回传它）`);
    }

    completed.push({ partNumber: part.partNumber, etag, size: end - start });
    uploadedBytes += end - start;
    onProgress?.({
      uploadedBytes,
      totalBytes: file.size,
      completedParts: completed.length,
      totalParts,
    });
  }

  // ── ③ 合并（服务端把各片合成一个对象）────────────────────────
  // ⚠️ 合并后对象**仍是 PENDING** —— 还要核实。
  await storageApi.completeMultipart(presigned.id, completed);

  // ── ④ 核实（**服务端**确认字节真的在）──────────────────────────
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
