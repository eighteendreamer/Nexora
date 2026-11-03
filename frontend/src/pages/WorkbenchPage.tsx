/**
 * 工作台（`/`）。
 *
 * <h2>⚠️ 为什么需要这个页面</h2>
 *
 * 改造前 `/` 直接 `<Navigate to="/system/tenants" />` —— 登录后落地在
 * **平台级管理页**，而普通租户用户在那里既没有权限、也看不到任何「我要做什么」。
 * 这是「第一眼很空/很怪」最主要的原因。
 *
 * <h2>⚠️ 这里只放「一定存在」的数据</h2>
 *
 * 指标卡只查项目 / 需求 / 服务器三个**所有租户都有**的列表接口，各自只要
 * `pageSize=1` 取 `total`。不做「告警数」「审计数」—— 它们依赖时间窗口与
 * 模块启停，在租户没开通对应模块时会变成一片 0，反而制造噪音。
 */
import { useQuery } from "@tanstack/react-query";
import { ArrowRight } from "lucide-react";
import { Link } from "react-router-dom";

import { PageHeader } from "@/components/page-header";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { api } from "@/lib/api-client";

interface PageEnvelope<T> {
  records: T[];
  total: number;
}

interface ProjectRow {
  id: number;
  code: string;
  name: string;
  status: string;
  updatedAt?: string;
}

interface RequirementRow {
  id: number;
  code: string;
  title: string;
  status: string;
}

interface ServerRow {
  id: number;
  name: string;
  status?: string;
}

const QUICK_LINKS = [
  { to: "/projects", label: "项目" },
  { to: "/requirements", label: "需求池" },
  { to: "/tasks", label: "任务池" },
  { to: "/servers", label: "服务器" },
  { to: "/monitor", label: "监控" },
  { to: "/ci", label: "流水线" },
];

export function WorkbenchPage() {
  // 三个 total 各自独立查询：任一失败只影响自己那张卡，不会让整页空白。
  const projects = useQuery({
    queryKey: ["workbench", "projects"],
    queryFn: () => api.get<PageEnvelope<ProjectRow>>("/projects?page=1&pageSize=5"),
    staleTime: 60_000,
  });
  const requirements = useQuery({
    queryKey: ["workbench", "requirements"],
    queryFn: () => api.get<PageEnvelope<RequirementRow>>("/requirements?page=1&pageSize=5"),
    staleTime: 60_000,
  });
  const servers = useQuery({
    queryKey: ["workbench", "servers"],
    queryFn: () => api.get<PageEnvelope<ServerRow>>("/servers?page=1&pageSize=5"),
    staleTime: 60_000,
  });

  const stats = [
    { label: "项目", total: projects.data?.total, loading: projects.isLoading },
    { label: "需求", total: requirements.data?.total, loading: requirements.isLoading },
    { label: "服务器", total: servers.data?.total, loading: servers.isLoading },
  ];

  return (
    <>
      <PageHeader
        title="工作台"
        description="这里汇总了你当前租户的关键入口与最近更新。"
        actions={
          <Button asChild size="sm">
            <Link to="/projects">进入项目</Link>
          </Button>
        }
      />

      <div className="mb-4 grid grid-cols-2 gap-3 lg:grid-cols-4">
        {stats.map((item) => (
          <Card key={item.label} className="py-3">
            <CardContent className="px-4">
              <div className="text-xs text-muted-foreground">{item.label}</div>
              <div className="mt-1 text-2xl font-semibold tabular-nums">
                {item.loading ? "…" : (item.total ?? "—")}
              </div>
            </CardContent>
          </Card>
        ))}
        <Card className="py-3">
          <CardContent className="px-4">
            <div className="text-xs text-muted-foreground">快捷入口</div>
            <div className="mt-1.5 flex flex-wrap gap-1.5">
              {QUICK_LINKS.slice(0, 4).map((link) => (
                <Link
                  key={link.to}
                  to={link.to}
                  className="rounded border px-1.5 py-0.5 text-[11px] text-muted-foreground hover:bg-accent hover:text-foreground"
                >
                  {link.label}
                </Link>
              ))}
            </div>
          </CardContent>
        </Card>
      </div>

      <div className="grid gap-3 lg:grid-cols-2">
        <Card>
          <CardHeader className="flex-row items-center justify-between py-3">
            <CardTitle className="text-sm">最近项目</CardTitle>
            <Link
              to="/projects"
              className="flex items-center gap-1 text-xs text-muted-foreground hover:text-foreground"
            >
              全部 <ArrowRight className="size-3" />
            </Link>
          </CardHeader>
          <CardContent className="px-0 pb-1">
            <ul className="divide-y">
              {(projects.data?.records ?? []).map((row) => (
                <li key={row.id}>
                  <Link
                    to={`/projects/${row.id}`}
                    className="flex items-center gap-2 px-4 py-2 text-[13px] hover:bg-accent/60"
                  >
                    <span className="font-mono text-[11px] text-muted-foreground">
                      {row.code}
                    </span>
                    <span className="truncate">{row.name}</span>
                  </Link>
                </li>
              ))}
              {projects.data && projects.data.records.length === 0 ? (
                <li className="px-4 py-3 text-xs text-muted-foreground">还没有项目</li>
              ) : null}
            </ul>
          </CardContent>
        </Card>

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
              {(requirements.data?.records ?? []).map((row) => (
                <li key={row.id}>
                  <Link
                    to={`/requirements/${row.id}`}
                    className="flex items-center gap-2 px-4 py-2 text-[13px] hover:bg-accent/60"
                  >
                    <span className="font-mono text-[11px] text-muted-foreground">
                      {row.code}
                    </span>
                    <span className="truncate">{row.title}</span>
                  </Link>
                </li>
              ))}
              {requirements.data && requirements.data.records.length === 0 ? (
                <li className="px-4 py-3 text-xs text-muted-foreground">还没有需求</li>
              ) : null}
            </ul>
          </CardContent>
        </Card>
      </div>
    </>
  );
}
