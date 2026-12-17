import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";

import type { TaskAttachment } from "../types";

/**
 * 任务附件列表的**下载链路**（`OPEN-DECISIONS` **O-47** 的落点）。
 *
 * ## ⚠️⚠️ 本组守的是「跨层接线」，不是渲染
 *
 * 后端把 `storageKey` 送进响应，前端必须**真的拿它去换地址**。
 * 两层各自都绿、合起来是断的（`MEMORY.md` 降级通道一节）：
 * 后端加字段有测试、组件渲染有测试，但**没人断言那个字段被用上** ⇒
 * 删掉 `handleDownload` 里那一行，两边都不会红。
 *
 * 另一条判据：**只有「已核实 + 有对象键」才给按钮**（决策 D85）——
 * 未核实时点它必然失败，而失败发生在存储层，排查方向完全错。
 */
const hookSpies = vi.hoisted(() => ({
  useTaskAttachments: vi.fn(),
  useRegisterTaskAttachment: vi.fn(),
  useDeleteTaskAttachment: vi.fn(),
}));

vi.mock("../hooks/use-task-attachments", () => hookSpies);

const storageSpies = vi.hoisted(() => ({ downloadUrlByKey: vi.fn() }));

vi.mock("@/modules/storage", () => ({
  storageApi: storageSpies,
  FileDropzone: () => null,
}));

// 失败提示走全局消息组件（2026-12-17 口径），因此断言点从 DOM 挪到 toast。
const toastSpies = vi.hoisted(() => ({ error: vi.fn(), success: vi.fn(), dismiss: vi.fn() }));

vi.mock("sonner", () => ({ toast: toastSpies }));

const { TaskAttachmentList } = await import("./TaskAttachmentList");

const READY: TaskAttachment = {
  id: 1,
  fileName: "设计稿.pdf",
  fileSize: 2048,
  contentType: "application/pdf",
  storageKey: "t9/2026/10/01ABC",
  uploadStatus: "READY",
  downloadable: true,
  createdAt: "2026-10-10T04:00:00Z",
  createdBy: "u1",
};

const PENDING: TaskAttachment = {
  ...READY,
  id: 2,
  fileName: "未上传.txt",
  storageKey: null,
  uploadStatus: "PENDING",
  downloadable: false,
};

/**
 * 渲染附件列表。
 *
 * @param records 附件
 * @returns 渲染结果
 */
function renderList(records: TaskAttachment[]) {
  hookSpies.useTaskAttachments.mockReturnValue({
    data: records,
    isLoading: false,
    error: null,
    refetch: vi.fn(),
  });
  hookSpies.useRegisterTaskAttachment.mockReturnValue({
    mutate: vi.fn(),
    mutateAsync: vi.fn(),
    isPending: false,
    error: null,
  });
  hookSpies.useDeleteTaskAttachment.mockReturnValue({
    mutate: vi.fn(),
    isPending: false,
    error: null,
  });

  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <PermissionProvider permissions={[]}>
        <TaskAttachmentList taskId={7} enabled />
      </PermissionProvider>
    </QueryClientProvider>,
  );
}

describe("TaskAttachmentList（O-47 的下载链路）", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    storageSpies.downloadUrlByKey.mockResolvedValue({ url: "https://oss.example.com/signed" });
  });

  it("⚠️⚠️ 点下载 → 用 storageKey 换地址（后端发的字段真的被用上了）", async () => {
    const open = vi.spyOn(window, "open").mockImplementation(() => null);
    renderList([READY]);

    fireEvent.click(await screen.findByRole("button", { name: /下载/ }));

    await waitFor(() =>
      expect(storageSpies.downloadUrlByKey).toHaveBeenCalledWith("t9/2026/10/01ABC", "设计稿.pdf"),
    );
    // ⚠️ 让浏览器直接去取：预签名 URL 指向对象存储的域名
    expect(open).toHaveBeenCalledWith(
      "https://oss.example.com/signed",
      "_blank",
      "noopener,noreferrer",
    );
    open.mockRestore();
  });

  it("⚠️ 未核实 / 没有对象键 → <u>不</u>给下载按钮（不做假按钮）", async () => {
    renderList([PENDING]);

    expect(await screen.findByText("未上传.txt")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /下载/ })).not.toBeInTheDocument();
    expect(storageSpies.downloadUrlByKey).not.toHaveBeenCalled();
  });

  it("换地址失败 → 发一条「下载失败」提示，而不是静默什么都不发生", async () => {
    storageSpies.downloadUrlByKey.mockRejectedValue(new Error("对象不存在"));
    renderList([READY]);

    fireEvent.click(await screen.findByRole("button", { name: /下载/ }));

    await waitFor(() =>
      expect(toastSpies.error).toHaveBeenCalledWith(expect.stringContaining("下载失败")),
    );
    expect(screen.queryByText(/下载失败/)).not.toBeInTheDocument();
  });
});
