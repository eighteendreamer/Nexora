import { beforeEach, describe, expect, it, vi } from "vitest";

import { billingApi } from "./api";

/**
 * 当前订阅的**空值归一**守卫。
 *
 * <h2>⚠️ 守的是什么</h2>
 * 「没有订阅」是新租户的正常状态，后端按契约返回 `200 + data: null`；
 * 而 `Result` 对 `data` 用了 `@JsonInclude(NON_NULL)`，null 时字段**直接缺席**，
 * 于是 `api.get` 拿到的是 `undefined`。
 *
 * TanStack Query **不接受 `undefined` 作为查询数据**，会直接抛
 * `["billing","subscription","current"] data is undefined` —— 页面顶出一条红色报错，
 * 而接口本身是 200、状态完全正常。M02 的 `myEmployee` 也栽过同一处。
 *
 * 所以这里钉住：**API 层必须把「缺席」归一成 `null`**，页面才拿得到可判定的空态。
 */
const spies = vi.hoisted(() => ({ get: vi.fn() }));

vi.mock("@/lib/api-client", () => ({
  api: { get: spies.get, post: vi.fn(), patch: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

beforeEach(() => spies.get.mockReset());

describe("计费：当前订阅的空值归一", () => {
  it("后端省略 data 时返回 null（不是 undefined）", async () => {
    spies.get.mockResolvedValue(undefined);
    await expect(billingApi.currentSubscription()).resolves.toBeNull();
  });

  it("有订阅时原样返回", async () => {
    const subscription = { id: 12, planId: 3, status: "ACTIVE" };
    spies.get.mockResolvedValue(subscription);
    await expect(billingApi.currentSubscription()).resolves.toBe(subscription);
  });

  it("请求路径只写裸路径（前缀由共享客户端唯一提供）", async () => {
    spies.get.mockResolvedValue(null);
    await billingApi.currentSubscription();
    expect(spies.get).toHaveBeenCalledWith("/billing/subscription");
  });
});
