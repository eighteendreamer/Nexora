/**
 * 工作台（`/` 与 `/dashboard`）。
 *
 * 按用户真实权限聚合展示：
 * - 顶部核心态势卡：活跃项目、我的待办任务、触发中告警、受管服务器；
 * - 业务主区块：我的待办（Todo）、最近项目、最近需求、最近动态（Recent Activity）。
 */
import { useQuery } from "@tanstack/react-query";
import { ArrowRight } from "lucide-react";
import { useMemo } from "react";
import { Link } from "react-router-dom";

import { usePermission } from "@/app/permissions/permission-context";
import { PageHeader } from "@/components/page-header";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { auditApi } from "@/modules/audit/api";
import { AUDIT_PERMISSIONS } from "@/modules/audit/permissions";
import { AUDIT_RESULT_LABELS } from "@/modules/audit/types";
import { monitorApi } from "@/modules/monitor/api";
import { MONITOR_PERMISSIONS } from "@/modules/monitor/permissions";
import { organizationApi } from "@/modules/organization/api";
import { projectApi } from "@/modules/project/api";
import { PROJECT_PERMISSIONS } from "@/modules/project/permissions";
import { requirementApi } from "@/modules/requirement/api";
import { REQUIREMENT_PERMISSIONS } from "@/modules/requirement/permissions";
import { serverApi } from "@/modules/server/api";
import { SERVER_PERMISSIONS } from "@/modules/server/permissions";
import { taskApi } from "@/modules/task/api";
import { TASK_PERMISSIONS } from "@/modules/task/permissions";
import { TASK_STATUS_LABELS } from "@/modules/task/types";

const QUICK_LINKS = [
  { to: "/projects", label: "项目", perm: PROJECT_PERMISSIONS.VIEW },
  { to: "/requirements", label: "需求池", perm: REQUIREMENT_PERMISSIONS.VIEW },
  { to: "/tasks", label: "任务池", perm: TASK_PERMISSIONS.VIEW },
  { to: "/testcases", label: "测试用例", perm: "testcase:view" },
  { to: "/servers", label: "服务器", perm: SERVER_PERMISSIONS.VIEW },
  { to: "/monitor", label: "监控", perm: MONITOR_PERMISSIONS.VIEW },
  { to: "/ci", label: "流水线", perm: "ci:view" },
  { to: "/deploy", label: "发布", perm: "deploy:view" },
];

const SEVEN_DAYS_MS = 7 * 24 * 60 * 60 * 1000;

export function WorkbenchPage() {
  const { can } = usePermission();

  const canProject = can(PROJECT_PERMISSIONS.VIEW);
  const canRequirement = can(REQUIREMENT_PERMISSIONS.VIEW);
  const canTask = can(TASK_PERMISSIONS.VIEW);
  const canServer = can(SERVER_PERMISSIONS.VIEW);
  const canMonitor = can(MONITOR_PERMISSIONS.VIEW);
  const canAudit = can(AUDIT_PERMISSIONS.LOG_VIEW);

  const myEmployee = useQuery({
    queryKey: ["workbench", "my-employee"],
    queryFn: () => organizationApi.myEmployee(),
    enabled: canTask,
    staleTime: 5 * 60_000,
    retry: false,
  });

  const projects = useQuery({
    queryKey: ["workbench", "projects"],
    queryFn: () => projectApi.list({ status: "ACTIVE", page: 1, pageSize: 5 }),
    enabled: canProject,
    staleTime: 60_000,
  });

  const requirements = useQuery({
    queryKey: ["workbench", "requirements"],
    queryFn: () => requirementApi.list({ page: 1, pageSize: 5 }),
    enabled: canRequirement,
    staleTime: 60_000,
  });

  const assigneeId = myEmployee.data?.id;
  const tasks = useQuery({
    queryKey: ["workbench", "tasks", assigneeId ?? "all"],
    queryFn: () =>
      taskApi.list({
        ...(assigneeId !== undefined ? { assigneeEmployeeId: assigneeId } : {}),
        page: 1,
        pageSize: 6,
      }),
    enabled: canTask && !myEmployee.isLoading,
    staleTime: 30_000,
  });

  const servers = useQuery({
    queryKey: ["workbench", "servers"],
    queryFn: () => serverApi.list({ pageNumber: 1, pageSize: 1 }),
    enabled: canServer,
    staleTime: 60_000,
  });

  const monitorOverview = useQuery({
    queryKey: ["workbench", "monitor-overview"],
    queryFn: () => monitorApi.overview(),
    enabled: canMonitor,
    staleTime: 30_000,
  });

  const auditWindow = useMemo(() => {
    const now = Date.now();
    return {
      from: new Date(now - SEVEN_DAYS_MS).toISOString(),
      to: new Date(now).toISOString(),
    };
  }, []);

  const recentAudit = useQuery({
    queryKey: ["workbench", "audit-logs", auditWindow.from],
    queryFn: () =>
      auditApi.logs({
        from: auditWindow.from,
        to: auditWindow.to,
        page: 1,
        pageSize: 6,
      }),
    enabled: canAudit,
    staleTime: 60_000,
  });

  const firingAlerts = monitorOverview.data?.alertCounts.FIRING ?? null;
  const visibleLinks = QUICK_LINKS.filter((item) => can(item.perm));

  const projectRecords = projects.data?.data.records ?? [];
  const requirementRecords = requirements.data?.data.records ?? [];
  const taskRecords = tasks.data?.data.records ?? [];
  const auditRecords = recentAudit.data?.records ?? [];

  return (
    <div className="space-y-4">
      <PageHeader
        title="工作台"
        actions={
          canProject ? (
            <Button asChild size="sm">
              <Link to="/projects">进入项目</Link>
            </Button>
          ) : null
        }
      />

      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatTile
          label="活跃项目"
          value={
            !canProject
              ? "—"
              : projects.isLoading
                ? "…"
                : String(projects.data?.data.total ?? "—")
          }
          to={canProject ? "/projects" : undefined}
        />
        <StatTile
          label={assigneeId ? "我负责的任务" : "任务池"}
          value={
            !canTask ? "—" : tasks.isLoading ? "…" : String(tasks.data?.data.total ?? "—")
          }
          to={canTask ? "/tasks" : undefined}
        />
        <StatTile
          label="触发中告警"
          value={
            !canMonitor
              ? "—"
              : monitorOverview.isLoading
                ? "…"
                : firingAlerts === null
                  ? "—"
                  : String(firingAlerts)
          }
          tone={firingAlerts && firingAlerts > 0 ? "text-destructive" : undefined}
          to={canMonitor ? "/monitor/alerts" : undefined}
        />
        <StatTile
          label="受管服务器"
          value={
            !canServer ? "—" : servers.isLoading ? "…" : String(servers.data?.total ?? "—")
          }
          to={canServer ? "/servers" : undefined}
        />
      </div>

      {visibleLinks.length > 0 ? (
        <div className="flex flex-wrap items-center gap-2 rounded-lg border px-4 py-2.5">
          <span className="text-xs font-medium text-muted-foreground">快捷入口</span>
          {visibleLinks.map((link) => (
            <Link
              key={link.to}
              to={link.to}
              className="rounded border px-2 py-0.5 text-xs text-muted-foreground transition-colors hover:bg-accent hover:text-foreground"
            >
              {link.label}
            </Link>
          ))}
        </div>
      ) : null}

      <div className="grid gap-4 lg:grid-cols-2">
        {canTask ? (
          <Card>
            <CardHeader className="flex-row items-center justify-between py-3">
              <CardTitle className="text-sm">
                {assigneeId ? "我的待办" : "最近任务"}
              </CardTitle>
              <Link
                to="/tasks"
                className="flex items-center gap-1 text-xs text-muted-foreground hover:text-foreground"
              >
                全部 <ArrowRight className="size-3" />
              </Link>
            </CardHeader>
            <CardContent className="px-0 pb-1">
              <ul className="divide-y">
                {taskRecords.map((row) => (
                  <li key={row.id}>
                    <Link
                      to={`/tasks/${row.id}`}
                      className="flex items-center justify-between gap-2 px-4 py-2 text-[13px] hover:bg-accent/60"
                    >
                      <div className="flex min-w-0 items-center gap-2">
                        <span className="shrink-0 font-mono text-[11px] text-muted-foreground">
                          {row.code}
                        </span>
                        <span className="truncate">{row.title}</span>
                      </div>
                      <Badge variant="outline" className="shrink-0 text-[11px]">
                        {(TASK_STATUS_LABELS as Record<string, string>)[row.status] ?? row.status}
                      </Badge>
                    </Link>
                  </li>
                ))}
                {!tasks.isLoading && taskRecords.length === 0 ? (
                  <li className="px-4 py-3 text-xs text-muted-foreground">暂无待办任务</li>
                ) : null}
              </ul>
            </CardContent>
          </Card>
        ) : null}

        {canProject ? (
          <Card>
            <CardHeader className="flex-row items-center justify-between py-3">
              <CardTitle className="text-sm">活跃项目</CardTitle>
              <Link
                to="/projects"
                className="flex items-center gap-1 text-xs text-muted-foreground hover:text-foreground"
              >
                全部 <ArrowRight className="size-3" />
              </Link>
            </CardHeader>
            <CardContent className="px-0 pb-1">
              <ul className="divide-y">
                {projectRecords.map((row) => (
                  <li key={row.id}>
                    <Link
                      to={`/projects/${row.id}/overview`}
                      className="flex items-center justify-between gap-2 px-4 py-2 text-[13px] hover:bg-accent/60"
                    >
                      <div className="flex min-w-0 items-center gap-2">
                        <span className="shrink-0 font-mono text-[11px] text-muted-foreground">
                          {row.code}
                        </span>
                        <span className="truncate">{row.name}</span>
                      </div>
                      {row.organizationName ? (
                        <span className="shrink-0 text-xs text-muted-foreground">
                          {row.organizationName}
                        </span>
                      ) : null}
                    </Link>
                  </li>
                ))}
                {!projects.isLoading && projectRecords.length === 0 ? (
                  <li className="px-4 py-3 text-xs text-muted-foreground">还没有活跃项目</li>
                ) : null}
              </ul>
            </CardContent>
          </Card>
        ) : null}

        {canRequirement ? (
          <Card>
            <CardHeader className="flex-row items-center justify-between py-3">
              <CardTitle className="text-sm">最近需求</CardTitle>
              <Link
                to="/requirements"
                className="flex items-center gap-1 text-xs text-muted-foreground hover:text-foreground"
              >
                全部 <ArrowRight className="size-3" />
              </Link>
            </CardHeader>
            <CardContent className="px-0 pb-1">
              <ul className="divide-y">
                {requirementRecords.map((row) => (
                  <li key={row.id}>
                    <Link
                      to={`/requirements/${row.id}`}
                      className="flex items-center justify-between gap-2 px-4 py-2 text-[13px] hover:bg-accent/60"
                    >
                      <div className="flex min-w-0 items-center gap-2">
                        <span className="shrink-0 font-mono text-[11px] text-muted-foreground">
                          {row.code}
                        </span>
                        <span className="truncate">{row.title}</span>
                      </div>
                      <Badge variant="outline" className="shrink-0 text-[11px]">
                        {row.status}
                      </Badge>
                    </Link>
                  </li>
                ))}
                {!requirements.isLoading && requirementRecords.length === 0 ? (
                  <li className="px-4 py-3 text-xs text-muted-foreground">还没有需求</li>
                ) : null}
              </ul>
            </CardContent>
          </Card>
        ) : null}

        {canAudit ? (
          <Card>
            <CardHeader className="flex-row items-center justify-between py-3">
              <CardTitle className="text-sm">最近动态</CardTitle>
              <Link
                to="/audit/logs"
                className="flex items-center gap-1 text-xs text-muted-foreground hover:text-foreground"
              >
                全部 <ArrowRight className="size-3" />
              </Link>
            </CardHeader>
            <CardContent className="px-0 pb-1">
              <ul className="divide-y">
                {auditRecords.map((row) => (
                  <li
                    key={row.id}
                    className="flex items-center justify-between gap-2 px-4 py-2 text-[13px]"
                  >
                    <div className="min-w-0">
                      <span className="font-mono text-xs">{row.action}</span>
                      {row.resourceType ? (
                        <span className="ml-2 text-xs text-muted-foreground">
                          {row.resourceType}
                          {row.resourceId ? ` #${row.resourceId}` : ""}
                        </span>
                      ) : null}
                    </div>
                    <Badge
                      variant={row.result === "SUCCEEDED" ? "outline" : "destructive"}
                      className="shrink-0 text-[11px]"
                    >
                      {AUDIT_RESULT_LABELS[row.result] ?? row.result}
                    </Badge>
                  </li>
                ))}
                {!recentAudit.isLoading && auditRecords.length === 0 ? (
                  <li className="px-4 py-3 text-xs text-muted-foreground">近 7 天暂无动态</li>
                ) : null}
              </ul>
            </CardContent>
          </Card>
        ) : null}
      </div>
    </div>
  );
}

function StatTile({
  label,
  value,
  tone,
  to,
}: {
  label: string;
  value: string;
  tone?: string;
  to?: string;
}) {
  const inner = (
    <CardContent className="px-4">
      <div className="text-xs text-muted-foreground">{label}</div>
      <div className={`mt-1 text-2xl font-semibold tabular-nums ${tone ?? ""}`}>{value}</div>
    </CardContent>
  );
  return (
    <Card className="py-3">
      {to ? (
        <Link to={to} className="block transition-opacity hover:opacity-80">
          {inner}
        </Link>
      ) : (
        inner
      )}
    </Card>
  );
}
