import type { ReactNode } from "react";

import { fireEvent, render, screen, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionContext } from "@/app/permissions/permission-context";
import { MONITOR_PERMISSIONS } from "../permissions";
import type { Alert } from "../types";

import { AlertsPage } from "./AlertsPage";

const mocks = vi.hoisted(() => ({
  useAlerts: vi.fn(),
  useAlertEvents: vi.fn(),
  useAcknowledgeAlert: vi.fn(),
  useSilenceAlert: vi.fn(),
  acknowledgeMutate: vi.fn(),
  silenceMutate: vi.fn(),
}));

vi.mock("../hooks/use-monitor", () => ({
  MONITOR_PAGE_SIZE: 20,
  useAlerts: mocks.useAlerts,
  useAlertEvents: mocks.useAlertEvents,
  useAcknowledgeAlert: mocks.useAcknowledgeAlert,
  useSilenceAlert: mocks.useSilenceAlert,
}));

vi.mock("@/components/ui/select", async () => {
  const React = await vi.importActual<typeof import("react")>("react");
  type SelectContextValue = {
    value: string;
    onValueChange: (value: string) => void;
  };
  const SelectContext = React.createContext<SelectContextValue | null>(null);

  return {
    Select: ({
      children,
      value,
      onValueChange,
    }: {
      children: ReactNode;
      value: string;
      onValueChange: (value: string) => void;
    }) => (
      <SelectContext.Provider value={{ value, onValueChange }}>{children}</SelectContext.Provider>
    ),
    SelectContent: () => null,
    SelectItem: () => null,
    SelectTrigger: ({ id }: { id?: string }) => {
      const select = React.useContext(SelectContext);
      if (!select) {
        throw new Error("SelectTrigger 必须位于 Select 内");
      }

      const options =
        id === "alert-state"
          ? [
              ["ALL", "全部"],
              ["OK", "正常"],
              ["PENDING", "待确认"],
              ["FIRING", "告警中"],
              ["RESOLVED", "已恢复"],
            ]
          : [
              ["ALL", "全部"],
              ["WARNING", "警告"],
              ["CRITICAL", "严重"],
            ];

      return (
        <select
          id={id}
          value={select.value}
          onChange={(event) => select.onValueChange(event.target.value)}
        >
          {options.map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
      );
    },
    SelectValue: () => null,
  };
});

describe("AlertsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useAlerts.mockReturnValue(alertResult());
    mocks.useAlertEvents.mockReturnValue({
      data: [],
      isLoading: false,
      isError: false,
      error: null,
    });
    mocks.useAcknowledgeAlert.mockReturnValue({
      isPending: false,
      error: null,
      mutate: mocks.acknowledgeMutate,
    });
    mocks.useSilenceAlert.mockReturnValue({
      isPending: false,
      error: null,
      isError: false,
      mutate: mocks.silenceMutate,
    });
  });

  it("按状态和级别过滤，并在过滤变化后回到第一页", () => {
    mocks.useAlerts.mockReturnValue(alertResult([alert()], 41));

    renderAlertsPage();
    expect(mocks.useAlerts).toHaveBeenLastCalledWith({}, 1);

    fireEvent.click(screen.getByRole("button", { name: "下一页" }));
    expect(mocks.useAlerts).toHaveBeenLastCalledWith({}, 2);

    fireEvent.change(screen.getByLabelText("状态"), { target: { value: "FIRING" } });
    expect(mocks.useAlerts).toHaveBeenLastCalledWith({ state: "FIRING" }, 1);

    fireEvent.change(screen.getByLabelText("级别"), { target: { value: "CRITICAL" } });
    expect(mocks.useAlerts).toHaveBeenLastCalledWith({ state: "FIRING", severity: "CRITICAL" }, 1);
  });

  it("把确认和静默作为独立动作，并在确认对话框提交确认", () => {
    renderAlertsPage();

    expect(screen.getByRole("button", { name: "确认" })).toBeDefined();
    expect(screen.getByRole("button", { name: "静默" })).toBeDefined();
    expect(screen.queryByRole("button", { name: "已处理" })).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "确认" }));
    const dialog = screen.getByRole("dialog");
    expect(within(dialog).getByText(/不会停止后续通知/)).toBeDefined();
    expect(mocks.acknowledgeMutate).not.toHaveBeenCalled();
    expect(mocks.silenceMutate).not.toHaveBeenCalled();

    fireEvent.click(within(dialog).getByRole("button", { name: "确认我看到了" }));

    expect(mocks.acknowledgeMutate).toHaveBeenCalledWith(42, {
      onSuccess: expect.any(Function),
    });
    expect(mocks.silenceMutate).not.toHaveBeenCalled();
  });

  it("静默先要求确认与时长输入，再只提交静默 mutation", () => {
    renderAlertsPage();

    fireEvent.click(screen.getByRole("button", { name: "静默" }));
    const dialog = screen.getByRole("dialog");
    expect(within(dialog).getByText(/不再通知/)).toBeDefined();
    expect(within(dialog).getByLabelText(/静默时长/)).toHaveProperty("value", "60");
    expect(mocks.silenceMutate).not.toHaveBeenCalled();

    fireEvent.change(within(dialog).getByLabelText(/静默时长/), {
      target: { value: "30" },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: "静默" }));

    expect(mocks.silenceMutate).toHaveBeenCalledWith(
      { id: 42, minutes: 30 },
      { onSuccess: expect.any(Function) },
    );
    expect(mocks.acknowledgeMutate).not.toHaveBeenCalled();
  });

  it("缺少告警处理权限时仍显示两个禁用按钮并提供原因", () => {
    renderAlertsPage(false);

    for (const name of ["确认", "静默"]) {
      const button = screen.getByRole("button", { name });
      expect(button).toBeDisabled();
      expect(button).toHaveAttribute("title", "需要告警处理权限（monitor:alert:handle）");
    }
  });
});

function renderAlertsPage(canHandle = true) {
  const permissions: ReadonlySet<string> = new Set(
    canHandle ? [MONITOR_PERMISSIONS.ALERT_HANDLE] : [],
  );

  return render(
    <PermissionContext.Provider
      value={{
        permissions,
        mode: "strict",
        can: (permission) => permissions.has(permission),
      }}
    >
      <AlertsPage />
    </PermissionContext.Provider>,
  );
}

function alert(): Alert {
  return {
    id: 42,
    ruleId: 8,
    ruleName: "CPU usage",
    severity: "CRITICAL",
    subjectKey: "server:12:CPU_USAGE",
    state: "FIRING",
    consecutiveBreaches: 3,
    firstBreachAt: "2026-10-29T08:00:00Z",
    startedAt: "2026-10-29T08:00:00Z",
    resolvedAt: null,
    silencedUntil: null,
    notifiedAt: null,
    acknowledgedAt: null,
    acknowledgedBy: null,
    version: 1,
  };
}

function alertResult(records = [alert()], total = records.length) {
  return {
    data: { records, page: 1, pageSize: 20, total },
    isLoading: false,
    isError: false,
    error: null,
    refetch: vi.fn(),
  };
}
