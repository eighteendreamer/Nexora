import type { ReactNode } from "react";

import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionContext } from "@/app/permissions/permission-context";
import { LOG_PERMISSIONS } from "../permissions";
import type { LogRule } from "../types";

const mocks = vi.hoisted(() => ({
  useLogRules: vi.fn(),
  useCreateLogRule: vi.fn(),
  useUpdateLogRule: vi.fn(),
  createRule: vi.fn(),
}));

vi.mock("../hooks/use-log", () => ({
  LOG_PAGE_SIZE: 20,
  useLogRules: mocks.useLogRules,
  useCreateLogRule: mocks.useCreateLogRule,
  useUpdateLogRule: mocks.useUpdateLogRule,
}));

/** 源下拉走 `useQuery` —— 给一条源，便于确认「盯的日志源」可选。 */
vi.mock("@tanstack/react-query", () => ({
  useQuery: () => ({
    data: { records: [{ id: 7, name: "app.log", enabled: true }] },
    isLoading: false,
    isError: false,
    error: null,
  }),
}));

vi.mock("@/components/ui/select", async () => {
  const React = await vi.importActual<typeof import("react")>("react");
  const SelectTrigger = () => null;
  const SelectContent = () => null;
  const SelectItem = ({ children, value }: { children: ReactNode; value: string }) => (
    <option value={value}>{children}</option>
  );

  return {
    Select: ({
      children,
      value,
      disabled,
      onValueChange,
    }: {
      children: ReactNode;
      value: string;
      disabled?: boolean;
      onValueChange: (value: string) => void;
    }) => {
      const items = React.Children.toArray(children).filter(React.isValidElement);
      const trigger = items.find((child) => child.type === SelectTrigger);
      const content = items.find((child) => child.type === SelectContent);
      const triggerProps = trigger?.props as { id?: string } | undefined;
      const contentProps = content?.props as { children?: ReactNode } | undefined;

      return (
        <select
          id={triggerProps?.id}
          value={value}
          disabled={disabled}
          onChange={(event) => onValueChange(event.target.value)}
        >
          {contentProps?.children}
        </select>
      );
    },
    SelectContent,
    SelectItem,
    SelectTrigger,
    SelectValue: () => null,
  };
});

import { RulesPage } from "./RulesPage";

describe("RulesPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useLogRules.mockReturnValue(rulesResult());
    mocks.useCreateLogRule.mockReturnValue({
      isPending: false,
      error: null,
      mutateAsync: mocks.createRule,
    });
    mocks.useUpdateLogRule.mockReturnValue({
      isPending: false,
      error: null,
      mutateAsync: vi.fn(),
    });
  });

  it("条件类型联动：VOLUME 隐藏 pattern，REGEX 换成正则文案", () => {
    renderPage([LOG_PERMISSIONS.VIEW, LOG_PERMISSIONS.RULE_MANAGE]);
    fireEvent.click(screen.getByRole("button", { name: "新建规则" }));

    // 默认 KEYWORD：一个「关键字」输入
    expect(screen.getByLabelText("关键字")).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("条件类型"), { target: { value: "REGEX" } });
    expect(screen.getByLabelText("正则表达式")).toBeInTheDocument();
    expect(screen.queryByLabelText("关键字")).not.toBeInTheDocument();

    // ⚠️ VOLUME 不看内容 —— 显示一个「必须留空」的框只会让人困惑
    fireEvent.change(screen.getByLabelText("条件类型"), { target: { value: "VOLUME" } });
    expect(screen.queryByLabelText("正则表达式")).not.toBeInTheDocument();
    expect(screen.queryByLabelText("关键字")).not.toBeInTheDocument();
  });

  it("REGEX 编译不过时前端先拦住：不发创建请求、不进二次确认", () => {
    renderPage([LOG_PERMISSIONS.VIEW, LOG_PERMISSIONS.RULE_MANAGE]);
    fireEvent.click(screen.getByRole("button", { name: "新建规则" }));

    fireEvent.change(screen.getByLabelText("条件类型"), { target: { value: "REGEX" } });
    fireEvent.change(screen.getByLabelText("正则表达式"), { target: { value: "(" } });
    fireEvent.click(screen.getByRole("button", { name: "创建" }));

    expect(screen.getByText(/正则编译不过/)).toBeInTheDocument();
    expect(screen.queryByText("确认创建日志规则？")).not.toBeInTheDocument();
    expect(mocks.createRule).not.toHaveBeenCalled();
  });

  it("启用规则时 M20 工作流提示常驻（是提示不是阻断）", () => {
    renderPage([LOG_PERMISSIONS.VIEW, LOG_PERMISSIONS.RULE_MANAGE]);
    fireEvent.click(screen.getByRole("button", { name: "新建规则" }));

    expect(screen.getByText(/log\.alert\.fired/)).toBeInTheDocument();
    expect(screen.getByText(/log\.alert\.resolved/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "创建" })).not.toBeDisabled();
  });

  it("只有 log:view 时不渲染新建与编辑，列表仍可查看", () => {
    renderPage([LOG_PERMISSIONS.VIEW]);

    expect(screen.queryByRole("button", { name: "新建规则" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "编辑" })).not.toBeInTheDocument();
    expect(screen.getByText("OOM 告警")).toBeInTheDocument();
  });

  it("有 log:rule:manage 时显示新建与编辑", () => {
    renderPage([LOG_PERMISSIONS.VIEW, LOG_PERMISSIONS.RULE_MANAGE]);

    expect(screen.getByRole("button", { name: "新建规则" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "编辑" })).toBeInTheDocument();
  });

  it("告警状态三联：从未触发 / 正在响 / 已恢复 是三句不同的话", () => {
    mocks.useLogRules.mockReturnValue(
      rulesResult([
        rule({ id: 1, name: "never", alert: null }),
        rule({
          id: 2,
          name: "firing",
          alert: {
            state: "FIRING",
            firedAt: "2026-10-30T02:00:00.000Z",
            resolvedAt: null,
            hitCount: 5,
            lastNotifiedAt: "2026-10-30T02:01:00.000Z",
          },
        }),
        rule({
          id: 3,
          name: "resolved",
          alert: {
            state: "RESOLVED",
            firedAt: "2026-10-30T01:00:00.000Z",
            resolvedAt: "2026-10-30T01:30:00.000Z",
            hitCount: 2,
            lastNotifiedAt: "2026-10-30T01:01:00.000Z",
          },
        }),
      ]),
    );

    renderPage([LOG_PERMISSIONS.VIEW]);

    // ⚠️ 「配置了但没响过」与「响过了已恢复」必须分得开（`04` §3.6）
    expect(screen.getByText("从未触发")).toBeInTheDocument();
    expect(
      screen.getByText(/^正在响（命中 5 次 · 自 \d{4}-\d\d-\d\d \d\d:\d\d）$/),
    ).toBeInTheDocument();
    expect(screen.getByText(/^已恢复（\d{4}-\d\d-\d\d \d\d:\d\d）$/)).toBeInTheDocument();
  });
});

function renderPage(permissionList: string[]) {
  const permissions: ReadonlySet<string> = new Set(permissionList);

  return render(
    <PermissionContext.Provider
      value={{
        permissions,
        mode: "strict",
        can: (permission) => permissions.has(permission),
      }}
    >
      <RulesPage />
    </PermissionContext.Provider>,
  );
}

function rule(overrides: Partial<LogRule> = {}): LogRule {
  return {
    id: 11,
    name: "OOM 告警",
    sourceId: 7,
    sourceName: "app.log",
    conditionKind: "KEYWORD",
    pattern: "OutOfMemory",
    windowSeconds: 300,
    threshold: 1,
    severity: "WARNING",
    silenceMinutes: 0,
    channels: ["email"],
    enabled: true,
    version: 1,
    alert: null,
    ...overrides,
  };
}

function rulesResult(records: LogRule[] = [rule()]) {
  return {
    data: { records, page: 1, pageSize: 20, total: records.length },
    isLoading: false,
    isError: false,
    error: null,
    refetch: vi.fn(),
  };
}
