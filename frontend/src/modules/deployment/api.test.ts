import { afterEach, describe, expect, it, vi } from "vitest";

import { deploymentApi } from "@/modules/deployment/api";

/**
 * 契约层测试：`degradations` 能不能从 M15 的读端点被读出来。
 *
 * ## 为什么需要这个文件（页面用例守不住这一层）
 *
 * `TargetsPage.test.tsx` mock 的是 `useTargets` 这个 **hook**，`api.ts` 根本没参与 ——
 * 实测：把 `deploymentApi.targets` 从 `getEnvelope` 退回 `api.get`，
 * 那个页面的 4 条用例**全部仍然通过**。信封解包的类型断裂由 `typecheck` 兜住
 * （`tsc` 会一次报出 `.data.data` 的全部消费点），**不是测试兜住**。
 *
 * 所以「哪个端点带降级」这件事必须在这里单独钉死，两个方向都断言：
 *
 * | # | 守什么 | 为什么需要它 |
 * |---|---|---|
 * | 1 | 控制器**真的传了** `degradations` 的端点必须用 `api.getEnvelope` | 用 `api.get` 会让降级提示永远为空，而且**不会报错** |
 * | 2 | 控制器**没传**的端点必须继续用 `api.get` | 「顺手统一成 getEnvelope」会让调用方多一层 `.data`，且暗示这里会有降级 —— 同样是缺陷 |
 *
 * 判据来自后端源码，不是文档：M15 全部 `src/main/java` 里只有
 * `DeployTargetController:83` 一处 `Result.success(pageResult, List.of(Degradation.of(...)))`
 * （grep `degradations()|Degradation.of(` 实测 1 处）。其余读端点一个都不带。
 */

function fakeResponse(status = 200, text = ""): Response {
  return {
    status,
    ok: status >= 200 && status < 300,
    headers: { get: () => null },
    text: async () => text,
  } as unknown as Response;
}

function stubFetch(responder: () => Response = () => fakeResponse(204)) {
  const fn = vi.fn(async (_url: string, _init?: RequestInit): Promise<Response> => responder());
  vi.stubGlobal("fetch", fn);
  return fn;
}

function envelope(data: unknown = null, extra: Record<string, unknown> = {}): Response {
  return fakeResponse(
    200,
    JSON.stringify({
      code: "SUCCESS",
      message: "success",
      data,
      traceId: "t-deployment",
      ...extra,
    }),
  );
}

function pageEnvelope(extra: Record<string, unknown> = {}): Response {
  return envelope({ records: [], page: 1, pageSize: 20, total: 0 }, extra);
}

/** 一条降级记录，形状与后端 `Degradation` 一致。 */
const SERVER_NAME_UNAVAILABLE = {
  dependency: "server",
  impact: "DEPLOY_SERVER_NAME_UNAVAILABLE",
  hint: "服务器模块当前不可用——未取得服务器名称（这不代表服务器不存在）",
};

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("部署目标列表（唯一带降级的读端点）", () => {
  it("degradations 能被读到 —— 退回 api.get 时这里会是 undefined", async () => {
    stubFetch(() => pageEnvelope({ degradations: [SERVER_NAME_UNAVAILABLE] }));

    const result = await deploymentApi.targets({ page: 1, pageSize: 20 });

    expect(result.degradations).toEqual([SERVER_NAME_UNAVAILABLE]);
  });

  it("列表数据在信封的 data 里（不是把整个信封当成 PageResult）", async () => {
    stubFetch(() => pageEnvelope());

    const result = await deploymentApi.targets({ page: 1, pageSize: 20 });

    expect(result.data).toEqual({ records: [], page: 1, pageSize: 20, total: 0 });
  });
});

describe("⚠️ 其余读端点不带降级，必须保持 api.get（别顺手统一）", () => {
  it("环境列表返回裸数组", async () => {
    stubFetch(() => envelope([]));

    const result = await deploymentApi.environments();

    expect(Array.isArray(result)).toBe(true);
    // 用 getEnvelope 的话这里会是 `{ data, degradations }` —— 调用方会读到空数组。
    expect(result).not.toHaveProperty("degradations");
  });

  it("目标详情返回裸对象", async () => {
    stubFetch(() => envelope({ id: 7 }));

    const result = await deploymentApi.target(7);

    expect(result).toEqual({ id: 7 });
    expect(result).not.toHaveProperty("degradations");
  });

  it("发布列表返回裸分页对象（records 直接在顶层）", async () => {
    stubFetch(() => pageEnvelope());

    const result = await deploymentApi.releases({}, { page: 1, pageSize: 20 });

    expect(result.records).toEqual([]);
  });

  it("发布详情返回裸对象", async () => {
    stubFetch(() => envelope({ id: 9 }));

    expect(await deploymentApi.release(9)).toEqual({ id: 9 });
  });

  it("部署步骤返回裸 `{ steps }`（用 getEnvelope 时调用方会读到空数组）", async () => {
    stubFetch(() => envelope({ steps: [] }));

    expect(await deploymentApi.steps(9)).toEqual({ steps: [] });
  });

  it("配额返回裸对象", async () => {
    stubFetch(() => envelope({ maxTargetsPerEnvironment: 10 }));

    const limits = await deploymentApi.limits();

    expect(limits).toEqual({ maxTargetsPerEnvironment: 10 });
    expect(limits).not.toHaveProperty("degradations");
  });
});
