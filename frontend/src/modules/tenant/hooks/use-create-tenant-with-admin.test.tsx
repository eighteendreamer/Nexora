import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { renderHook } from "@testing-library/react";
import type { PropsWithChildren } from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { useCreateTenantWithAdmin } from "./use-tenants";

/**
 * 「一键开通租户」编排的守卫（O-21 链路）。
 *
 * <h2>⚠️ 它守的是什么</h2>
 * 这条流程有两个**不报错就出错**的点：
 *
 * 1. 建租户必须带**占位所有者**——后端 `ownerUserId` 是 `@NotBlank`，
 *    漏填直接 400；填成真实用户 id 又会在该租户里查不到人、静默跳过分配。
 * 2. 第二步（建号）失败时**不能抛异常**：此时租户已经建好了，
 *    抛出去会让界面只显示一句报错、丢掉租户 ID，用户可能重复点一次建出第二个租户。
 */
const spies = vi.hoisted(() => ({
  create: vi.fn(),
  addMember: vi.fn(),
  provision: vi.fn(),
}));

vi.mock("../api", () => ({
  tenantApi: { create: spies.create, addMember: spies.addMember },
}));
vi.mock("@/modules/iam/api", () => ({
  iamApi: { provisionTenantUser: spies.provision },
}));

beforeEach(() => {
  spies.create.mockReset();
  spies.addMember.mockReset();
  spies.provision.mockReset();
});

function createWrapper() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: PropsWithChildren) {
    return <QueryClientProvider client={client}>{children}</QueryClientProvider>;
  };
}

const TENANT = { id: 9, code: "acme", name: "ACME 科技" };

function renderMutation() {
  return renderHook(() => useCreateTenantWithAdmin(), { wrapper: createWrapper() });
}

describe("一键开通租户", () => {
  it("建租户带占位所有者，并在该租户内建号授 TENANT_OWNER 且登记成员", async () => {
    spies.create.mockResolvedValue(TENANT);
    spies.provision.mockResolvedValue({ id: 77, username: "acme-admin" });
    spies.addMember.mockResolvedValue({});

    const { result } = renderMutation();
    const outcome = await result.current.mutateAsync({
      tenant: { code: "acme", name: "ACME 科技" },
      admin: { username: "acme-admin", password: "p@ssw0rd-long", displayName: "" },
    });

    expect(spies.create).toHaveBeenCalledWith({
      code: "acme",
      name: "ACME 科技",
      ownerUserId: "pending-owner",
    });
    expect(spies.provision).toHaveBeenCalledWith(9, {
      username: "acme-admin",
      // 显示名留空时回落到登录名，避免建出一个没有显示名的账号
      displayName: "acme-admin",
      password: "p@ssw0rd-long",
      roleCodes: ["TENANT_OWNER"],
      confirmed: true,
    });
    expect(spies.addMember).toHaveBeenCalledWith(9, "77", "OWNER");
    expect(outcome).toEqual({
      status: "created",
      tenant: TENANT,
      username: "acme-admin",
      memberSynced: true,
    });
  });

  it("⚠️ 建号失败不抛异常：返回「租户已建、账号未建」的中间态并带上租户 ID", async () => {
    spies.create.mockResolvedValue(TENANT);
    spies.provision.mockRejectedValue(new Error("登录名已存在"));

    const { result } = renderMutation();
    const outcome = await result.current.mutateAsync({
      tenant: { code: "acme", name: "ACME 科技" },
      admin: { username: "acme-admin", password: "p@ssw0rd-long", displayName: "管理员" },
    });

    expect(outcome.status).toBe("tenant-only");
    if (outcome.status === "tenant-only") {
      // 租户 ID 必须交出去，否则界面无法告诉用户「去哪补账号」
      expect(outcome.tenant.id).toBe(9);
      expect((outcome.error as Error).message).toBe("登录名已存在");
    }
    expect(spies.addMember).not.toHaveBeenCalled();
  });

  it("成员表同步失败不影响账号可用，但要如实回报 memberSynced=false", async () => {
    spies.create.mockResolvedValue(TENANT);
    spies.provision.mockResolvedValue({ id: 77, username: "acme-admin" });
    spies.addMember.mockRejectedValue(new Error("成员已存在"));

    const { result } = renderMutation();
    const outcome = await result.current.mutateAsync({
      tenant: { code: "acme", name: "ACME 科技" },
      admin: { username: "acme-admin", password: "p@ssw0rd-long", displayName: "管理员" },
    });

    expect(outcome.status).toBe("created");
    if (outcome.status === "created") {
      expect(outcome.memberSynced).toBe(false);
    }
  });
});
