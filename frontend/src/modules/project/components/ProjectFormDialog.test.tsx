import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { useAuthStore } from "@/modules/iam/auth/auth-store";

import { ProjectFormDialog } from "./ProjectFormDialog";

const spies = vi.hoisted(() => ({ list: vi.fn(), create: vi.fn(), update: vi.fn() }));
vi.mock("@/modules/organization/api", () => ({ organizationApi: { list: spies.list } }));
vi.mock("../hooks/use-projects", () => ({
  useCreateProject: () => ({ mutate: spies.create, isPending: false }),
  useUpdateProject: () => ({ mutate: spies.update, isPending: false }),
}));
vi.mock("./ProjectCodeInput", () => ({
  ProjectCodeInput: ({
    id,
    value,
    onChange,
  }: {
    id: string;
    value: string;
    onChange: (value: string) => void;
  }) => <input id={id} value={value} onChange={(event) => onChange(event.target.value)} />,
}));
// 员工列表行为由 ProjectLeadPicker 的独立用例验证，此处验证企业变更时的接线。
vi.mock("./ProjectLeadPicker", () => ({
  ProjectLeadPicker: ({
    id,
    organizationId,
    value,
    onChange,
  }: {
    id: string;
    organizationId: number | null;
    value: number | null;
    onChange: (id: number | null) => void;
  }) => (
    <select
      id={id}
      disabled={organizationId === null}
      value={value ?? ""}
      onChange={(event) => onChange(Number(event.target.value))}
    >
      <option value="">未指定</option>
      <option value="88">张三</option>
    </select>
  ),
}));

const organizations = [
  { id: 7, name: "万般神阁", code: "wdsg", status: "ACTIVE" },
  { id: 8, name: "研发中心", code: "dev", status: "ACTIVE" },
  { id: 9, name: "停用企业", code: "old", status: "DISABLED" },
];

beforeEach(() => {
  vi.clearAllMocks();
  useAuthStore.setState({ tenantId: 1 });
  spies.list.mockResolvedValue({ records: organizations, total: 3 });
});

function renderDialog() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <ProjectFormDialog open onOpenChange={vi.fn()} />
    </QueryClientProvider>,
  );
}

function fillProject() {
  fireEvent.change(screen.getByLabelText("项目编码"), { target: { value: "D3" } });
  fireEvent.change(screen.getByLabelText("项目名称"), { target: { value: "昆山D3" } });
}

describe("创建项目的企业选择", () => {
  it("按名称和编码选择企业，提交内部 ID 而非编码；不提供停用企业", async () => {
    renderDialog();
    await screen.findByRole("option", { name: "万般神阁（wdsg）" });
    expect(screen.queryByRole("option", { name: "停用企业（old）" })).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("归属企业"), { target: { value: "7" } });
    fillProject();
    fireEvent.click(screen.getByRole("button", { name: /^创建$/ }));
    await waitFor(() =>
      expect(spies.create).toHaveBeenCalledWith(
        expect.objectContaining({
          organizationId: 7,
          code: "D3",
          name: "昆山D3",
          leadEmployeeId: undefined,
        }),
        expect.anything(),
      ),
    );
    expect(spies.list).toHaveBeenCalledWith({
      status: "ACTIVE",
      keyword: undefined,
      page: 1,
      pageSize: 100,
    });
  });

  it("更换企业清空原负责人，避免把另一企业的员工带入提交", async () => {
    renderDialog();
    await screen.findByRole("option", { name: "万般神阁（wdsg）" });
    fireEvent.change(screen.getByLabelText("归属企业"), { target: { value: "7" } });
    fireEvent.change(screen.getByLabelText("负责人（可空）"), { target: { value: "88" } });
    fireEvent.change(screen.getByLabelText("归属企业"), { target: { value: "8" } });
    expect(screen.getByLabelText("负责人（可空）")).toHaveValue("");
    fillProject();
    fireEvent.click(screen.getByRole("button", { name: /^创建$/ }));
    await waitFor(() =>
      expect(spies.create).toHaveBeenCalledWith(
        expect.objectContaining({ organizationId: 8, leadEmployeeId: undefined }),
        expect.anything(),
      ),
    );
  });

  it("未选择企业时阻止提交，不要求用户猜数字 ID", async () => {
    renderDialog();
    fillProject();
    fireEvent.click(screen.getByRole("button", { name: /^创建$/ }));
    await screen.findByText("请选择归属企业", { selector: "p" });
    expect(spies.create).not.toHaveBeenCalled();
  });

  it("企业搜索走名称 / 编码查询，并保留已选企业", async () => {
    renderDialog();
    await screen.findByRole("option", { name: "万般神阁（wdsg）" });
    fireEvent.change(screen.getByLabelText("归属企业"), { target: { value: "7" } });
    spies.list.mockResolvedValue({ records: [], total: 0 });
    fireEvent.change(screen.getByLabelText("搜索企业"), { target: { value: "不存在" } });
    await screen.findByText("没有匹配的正常企业");
    expect(spies.list).toHaveBeenLastCalledWith(expect.objectContaining({ keyword: "不存在" }));
    expect(screen.getByLabelText("归属企业")).toHaveValue("7");
  });

  it("列表加载失败显示可重试错误，不能退回手输 ID", async () => {
    spies.list.mockRejectedValueOnce(new Error("不可用"));
    renderDialog();
    await screen.findByText("企业列表加载失败");
    expect(screen.getByLabelText("归属企业")).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "重试" }));
    await screen.findByRole("option", { name: "万般神阁（wdsg）" });
    expect(screen.getByLabelText("归属企业")).toBeEnabled();
  });

  it("平台账号只显示业务租户提示，不请求企业候选或提交项目", () => {
    useAuthStore.setState({ tenantId: 0 });
    renderDialog();
    expect(screen.getByText("创建项目需要业务租户")).toBeInTheDocument();
    expect(screen.queryByLabelText("归属企业")).not.toBeInTheDocument();
    expect(spies.list).not.toHaveBeenCalled();
    expect(spies.create).not.toHaveBeenCalled();
  });
});
