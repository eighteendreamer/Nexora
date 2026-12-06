import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";

import { storageApi } from "../api";
import { STORAGE_PERMISSIONS } from "../permissions";
import type { StorageObjectView } from "../types";
import { StorageObjectsPage } from "./StorageObjectsPage";

const READY_OBJECT: StorageObjectView = {
  id: 101,
  key: "t1/2026/12/01READYKEY0000000000000000",
  status: "READY",
  size: 2048,
  etag: '"abc123"',
  contentType: "application/pdf",
  createdAt: "2026-12-06T08:00:00Z",
  verifiedAt: "2026-12-06T08:00:05Z",
  expiresAt: null,
  version: 2,
};

const PENDING_OBJECT: StorageObjectView = {
  id: 102,
  key: "t1/2026/12/01PENDKEY00000000000000000",
  status: "PENDING",
  size: null,
  etag: null,
  contentType: "image/png",
  createdAt: "2026-12-06T08:10:00Z",
  verifiedAt: null,
  expiresAt: "2026-12-06T09:10:00Z",
  version: 0,
};

function renderPage(permissions: string[] = Object.values(STORAGE_PERMISSIONS)) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <QueryClientProvider client={client}>
      <PermissionProvider permissions={permissions}>
        <MemoryRouter>
          <StorageObjectsPage />
        </MemoryRouter>
      </PermissionProvider>
    </QueryClientProvider>,
  );
}

describe("StorageObjectsPage", () => {
  beforeEach(() => {
    vi.spyOn(storageApi, "list").mockResolvedValue({
      records: [READY_OBJECT, PENDING_OBJECT],
      total: 2,
      page: 1,
      pageSize: 20,
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("renders storage objects and invokes presigned download url for READY objects", async () => {
    const downloadSpy = vi.spyOn(storageApi, "downloadUrl").mockResolvedValue({
      url: "https://s3.example.test/download/101",
      expiresAt: "2026-12-06T10:00:00Z",
      fileName: null,
    });
    const openSpy = vi.spyOn(window, "open").mockImplementation(() => null);

    renderPage();

    expect(await screen.findByText(READY_OBJECT.key)).toBeInTheDocument();
    expect(screen.getByText(PENDING_OBJECT.key)).toBeInTheDocument();
    expect(screen.getByText("2.0 KiB")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "下载" }));

    await waitFor(() => {
      expect(downloadSpy).toHaveBeenCalledWith(101);
      expect(openSpy).toHaveBeenCalledWith(
        "https://s3.example.test/download/101",
        "_blank",
        "noopener,noreferrer",
      );
    });
  });

  it("supports verifying PENDING object and confirming permanent delete", async () => {
    const verifySpy = vi.spyOn(storageApi, "verify").mockResolvedValue({
      ...PENDING_OBJECT,
      status: "READY",
      size: 512,
      version: 1,
    });
    const removeSpy = vi.spyOn(storageApi, "remove").mockResolvedValue({
      ...READY_OBJECT,
      status: "DELETED",
      version: 3,
    });

    renderPage();
    expect(await screen.findByText(PENDING_OBJECT.key)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "核实" }));
    await waitFor(() => {
      expect(verifySpy).toHaveBeenCalledWith(102);
    });

    const deleteButtons = screen.getAllByRole("button", { name: "删除" });
    fireEvent.click(deleteButtons[0]);
    expect(await screen.findByText("永久删除存储对象？")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "确认删除" }));

    await waitFor(() => {
      expect(removeSpy).toHaveBeenCalledWith(101, 2, true);
    });
  });
});
