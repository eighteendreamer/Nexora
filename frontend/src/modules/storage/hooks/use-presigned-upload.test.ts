/**
 * 上传编排的单元测试（`09-test-plan.md` §七 用例 151–158）。
 *
 * ⚠️ 本测试直接测 {@code uploadFile} 这个**纯函数**，不起 React 组件树 ——
 * 编排逻辑与 React 无关，而挂上组件会让「哪一步错了」变得难定位。
 */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { storageApi } from "../api";
import { uploadFile } from "./use-presigned-upload";
import type { PresignUploadResponse, StorageObjectView } from "../types";

vi.mock("../api", () => ({
  storageApi: {
    presign: vi.fn(),
    completeMultipart: vi.fn(),
    verify: vi.fn(),
  },
}));

const presigned = (overrides: Partial<PresignUploadResponse> = {}): PresignUploadResponse => ({
  id: 42,
  key: "t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
  status: "PENDING",
  multipart: false,
  upload: {
    url: "http://127.0.0.1:9000/nexora/x?sig=abc",
    method: "PUT",
    headers: { "Content-Type": "application/pdf" },
  },
  uploadId: null,
  partSize: null,
  parts: [],
  expiresAt: "2026-10-08T06:15:00Z",
  ...overrides,
});

const verified: StorageObjectView = {
  id: 42,
  key: "t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A",
  status: "READY",
  size: 1024,
  etag: '"abc123"',
  contentType: "application/pdf",
  createdAt: "2026-10-08T06:00:00Z",
  verifiedAt: "2026-10-08T06:00:05Z",
  expiresAt: null,
  version: 1,
};

describe("uploadFile（四步编排）", () => {
  beforeEach(() => {
    vi.mocked(storageApi.presign).mockResolvedValue(presigned());
    vi.mocked(storageApi.verify).mockResolvedValue(verified);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("单次上传：预分配 → PUT → 核实，且返回核实后的对象", async () => {
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, status: 200 });
    vi.stubGlobal("fetch", fetchMock);

    const file = new File(["x".repeat(10)], "a.pdf", { type: "application/pdf" });
    const result = await uploadFile({ file });

    expect(storageApi.presign).toHaveBeenCalledWith({
      declaredSize: file.size,
      contentType: "application/pdf",
    });
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(storageApi.verify).toHaveBeenCalledWith(42);
    expect(result.status).toBe("READY");
  });

  it("⚠️⚠️ 直传对象存储时**不带任何平台令牌头**（只带签名要求的头）", async () => {
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, status: 200 });
    vi.stubGlobal("fetch", fetchMock);

    const file = new File(["x"], "a.pdf", { type: "application/pdf" });
    await uploadFile({ file });

    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    // ⚠️ headers **恰好**是预签名返回的那些 —— 多一个就是「把凭据发给第三方」
    expect(init.headers).toEqual({ "Content-Type": "application/pdf" });
  });

  it("⚠️ PUT 失败时**不调核实**（否则会登记一个存储里没有字节的附件）", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue({ ok: false, status: 403 }));

    const file = new File(["x"], "a.pdf", { type: "application/pdf" });

    await expect(uploadFile({ file })).rejects.toThrow("直传对象存储失败");
    expect(storageApi.verify).not.toHaveBeenCalled();
  });

  it("⚠️ 预分配失败时不发起 PUT", async () => {
    vi.mocked(storageApi.presign).mockRejectedValue(new Error("503"));
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);

    const file = new File(["x"], "a.pdf", { type: "application/pdf" });

    await expect(uploadFile({ file })).rejects.toThrow("503");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("⚠️ 服务端返回分片模式 → 逐片 PUT + complete + verify（阈值由**服务端**判）", async () => {
    const partSize = 8;
    const total = partSize * 2 + 3; // 3 片：8 / 8 / 3
    vi.mocked(storageApi.presign).mockResolvedValue(
      presigned({
        multipart: true,
        upload: null,
        uploadId: "2~abc",
        partSize,
        parts: [
          { partNumber: 1, url: "http://127.0.0.1:9000/p1", expiresAt: "2026-10-08T06:15:00Z" },
          { partNumber: 2, url: "http://127.0.0.1:9000/p2", expiresAt: "2026-10-08T06:15:00Z" },
          { partNumber: 3, url: "http://127.0.0.1:9000/p3", expiresAt: "2026-10-08T06:15:00Z" },
        ],
      }),
    );
    vi.mocked(storageApi.completeMultipart).mockResolvedValue(verified);

    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce({ ok: true, status: 200, headers: new Headers({ ETag: '"e1"' }) })
      .mockResolvedValueOnce({ ok: true, status: 200, headers: new Headers({ ETag: '"e2"' }) })
      .mockResolvedValueOnce({ ok: true, status: 200, headers: new Headers({ ETag: '"e3"' }) });
    vi.stubGlobal("fetch", fetchMock);

    const onProgress = vi.fn();
    const file = new File([new Uint8Array(total)], "big.bin");
    const result = await uploadFile({ file, onProgress });

    // ⚠️ 与旧行为的关键差异：**先调了预分配**（由服务端决定分片），而不是前端拦下
    expect(storageApi.presign).toHaveBeenCalled();
    expect(fetchMock).toHaveBeenCalledTimes(3);
    // ⚠️ 每片的 ETag 必须原样回传（缺一个就 InvalidPart）；末片用 min 夹住，大小是 3
    expect(storageApi.completeMultipart).toHaveBeenCalledWith(42, [
      { partNumber: 1, etag: '"e1"', size: partSize },
      { partNumber: 2, etag: '"e2"', size: partSize },
      { partNumber: 3, etag: '"e3"', size: 3 },
    ]);
    // ⚠️ 合并后**还要核实** —— 少了它附件永远不会变 READY
    expect(storageApi.verify).toHaveBeenCalledWith(42);
    expect(onProgress.mock.calls.at(-1)?.[0]).toMatchObject({
      uploadedBytes: total,
      completedParts: 3,
      totalParts: 3,
    });
    expect(result).toBe(verified);
  });

  it("进度回调给出**分片级**信息（不是只有一根总进度条）", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue({ ok: true, status: 200 }));

    const onProgress = vi.fn();
    const file = new File(["x".repeat(100)], "a.pdf", { type: "application/pdf" });
    await uploadFile({ file, onProgress });

    expect(onProgress).toHaveBeenCalledTimes(2);
    expect(onProgress.mock.calls[0][0]).toMatchObject({ uploadedBytes: 0, totalParts: 1 });
    expect(onProgress.mock.calls[1][0]).toMatchObject({
      uploadedBytes: 100,
      completedParts: 1,
      totalParts: 1,
    });
  });

  it("⚠️ 某片响应里没有 ETag → 明确抛错，且**不去调合并**", async () => {
    vi.mocked(storageApi.presign).mockResolvedValue(
      presigned({
        multipart: true,
        upload: null,
        uploadId: "2~abc",
        partSize: 8,
        parts: [
          { partNumber: 1, url: "http://127.0.0.1:9000/p1", expiresAt: "2026-10-08T06:15:00Z" },
        ],
      }),
    );
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({ ok: true, status: 200, headers: new Headers() }),
    );

    const file = new File([new Uint8Array(8)], "big.bin");

    await expect(uploadFile({ file })).rejects.toThrow("ETag");
    // ⚠️ 没有 ETag 就完成不了，不该去调合并
    expect(storageApi.completeMultipart).not.toHaveBeenCalled();
  });
});
