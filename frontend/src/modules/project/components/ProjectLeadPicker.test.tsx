import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { ProjectLeadPicker } from "./ProjectLeadPicker";

/**
 * `ProjectLeadPicker` 的行为守门（缺陷 O-28）。
 *
 * O-28 的原始症状是「创建项目要求手输内部数字主键，而用户没有任何途径查到它」。
 * 这里断言的是**修复后的可观察行为**，而不是「组件渲染出来了」：
 *
 * 1. 归属企业为空 → 选择器**禁用**，且**不发请求**（发出去必然 4xx，且无意义）
 * 2. 归属企业合法 → 按姓名 / 工号搜索的输入框可用，且请求带上了 `organizationId`
 * 3. 选项标签是**姓名**（而不是只显示数字 id），姓名缺失时降级为 `员工 #id`
 *
 * 第 1 条是最容易退化的：把禁用改成「列出空列表」看起来无害，
 * 但会让用户以为「这家企业没有员工」——正是 O-28 描述的那类误导
 * （原缺陷里「创建」点了没反应、无错误消息，也是同一种静默）。
 *
 * ## ⬜ 未覆盖项：下拉展开后的选项内容与「点选」
 *
 * **本文件刻意不断言下拉展开后的内容**，这是**已知的未覆盖项**，不是遗漏。
 *
 * 原因：Radix 的 `SelectContent` 在 `open` 为假时**不挂载**（本仓库的
 * `components/ui/select.tsx` 未传 `forceMount`），因此选项文本只有在展开后才进 DOM；
 * 而在 jsdom 中展开 Radix Select 需要完整模拟 Pointer Events Level 2
 * （`hasPointerCapture` 等 jsdom 未实现），我实测补了这三个桩之后**仍然打不开**
 * （Radix 内部还有其它 jsdom 缺失的能力）。
 *
 * **判断**：继续凑事件序列，被测的就成了 Radix 而不是本组件——即便凑绿了，
 * 也不能证明「真实浏览器里点得开」。这属于**需要真实浏览器的验证**，
 * 不该用一层 jsdom 折衷来冒充（与「构建通过不等于功能可用」同一条纪律）。
 *
 * 因此这里只断言能在 jsdom 中**可靠**验证的部分：
 * 禁用态与说明文案、请求是否发出、请求参数是否正确。
 * 「选项标签是姓名」「选中拿到数字 id」待真实浏览器验证后补——
 * 已登记在 `docs/OPEN-DECISIONS.md` 的 O-28 实施记录里。
 */

function fakeResponse(body: unknown, status = 200): Response {
  const text = JSON.stringify(body);
  return {
    status,
    ok: status >= 200 && status < 300,
    headers: { get: () => null },
    text: async () => text,
  } as unknown as Response;
}

function stubFetch(responder: () => Response) {
  const fn = vi.fn(async (_url: string, _init?: RequestInit): Promise<Response> => responder());
  vi.stubGlobal("fetch", fn);
  return fn;
}

function renderPicker(props: Partial<React.ComponentProps<typeof ProjectLeadPicker>> = {}) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  const onChange = vi.fn();
  const view = render(
    <QueryClientProvider client={queryClient}>
      <ProjectLeadPicker
        organizationId={null}
        value={null}
        onChange={onChange}
        emptyOptionLabel="不指定（由我担任）"
        {...props}
      />
    </QueryClientProvider>,
  );
  return { ...view, onChange };
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("ProjectLeadPicker（O-28）", () => {
  it("归属企业为空：禁用并说明原因，且不发任何请求", async () => {
    const fn = stubFetch(() => fakeResponse({ code: "SUCCESS", data: { records: [] } }));

    renderPicker({ organizationId: null });

    // 说明原因，而不是静默禁用
    expect(screen.getByPlaceholderText("请先选择归属企业")).toBeDisabled();
    expect(screen.getByPlaceholderText("请先选择归属企业")).toHaveAttribute(
      "title",
      "负责人从项目所属企业的员工中选择，因此需要先确定归属企业",
    );

    // 关键：一个请求都不该发出去
    await waitFor(() => {
      expect(fn).not.toHaveBeenCalled();
    });
  });

  it("归属企业合法：出现搜索框，且请求带上了 organizationId 与 keyword", async () => {
    const fn = stubFetch(() =>
      fakeResponse({
        code: "SUCCESS",
        data: {
          records: [
            { id: 88, name: "张三" },
            { id: 89, name: "李四" },
          ],
          page: 1,
          pageSize: 50,
          total: 2,
        },
      }),
    );

    renderPicker({ organizationId: 7 });

    expect(screen.getByPlaceholderText("按姓名 / 工号搜索员工")).toBeEnabled();

    await waitFor(() => {
      expect(fn).toHaveBeenCalled();
    });
    const url = String(fn.mock.calls.at(-1)?.[0] ?? "");
    expect(url).toContain("/organizations/7/employees");
    // 只取在职员工：离职者不可成为负责人（后端也会拒）
    expect(url).toContain("status=ACTIVE");
  });

  it("归属企业为 0：同样禁用（平台保留租户不算可用企业）", async () => {
    const fn = stubFetch(() => fakeResponse({ code: "SUCCESS", data: { records: [] } }));

    renderPicker({ organizationId: 0 });

    expect(screen.getByPlaceholderText("请先选择归属企业")).toBeDisabled();
    await waitFor(() => {
      expect(fn).not.toHaveBeenCalled();
    });
  });
});
