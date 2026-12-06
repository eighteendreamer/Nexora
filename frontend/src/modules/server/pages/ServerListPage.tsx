/**
 * 服务器列表页（`/servers`）—— 本模块的入口页。
 *
 * ## ⚠️ 三处交互约束（`07-ui-pages.md` §2.1）
 *
 * | # | 约束 | 理由 |
 * |---|---|---|
 * | 1 | `environment` / `onlineStatus` 是**单值下拉**，不是多选 | 后端按单值解析，**多值 400** |
 * | 2 | 在线状态徽章的「未知」是**灰色**，且不是「离线」 | 「未知」= 还没探测过 |
 * | 3 | 凭据列只显示**名称** | 后端不下发任何密钥信息 |
 *
 * ## ⚠️ 错误态**不自动重试**
 *
 * 服务器列表失败通常是**权限或网络问题**，自动重试会刷屏
 * （`07-ui-pages.md` §2.1 的三态表）。`DataState` 只给「重试」按钮。
 */
import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { DataState } from "@/components/data-state";
import { Button } from "@/components/ui/button";
import { ListPagination } from "@/components/list-pagination";
import { Input } from "@/components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { ServerCredentialDialog } from "../components/ServerCredentialDialog";
import { ServerEnvironmentBadge } from "../components/ServerEnvironmentBadge";
import { ServerFormDialog } from "../components/ServerFormDialog";
import { ServerGroupSelect } from "../components/ServerGroupSelect";
import { ServerGroupTagDialog } from "../components/ServerGroupTagDialog";
import { ServerStatusBadge } from "../components/ServerStatusBadge";
import { useServers } from "../hooks/use-servers";
import { SERVER_PATHS } from "../lib/server-paths";
import { formatDateTime } from "../lib/server-format";
import { SERVER_PERMISSIONS } from "../permissions";
import type { OnlineStatus, ServerEnvironment, ServerListQuery } from "../types";
import { FilterBar, FilterField } from "@/components/filter-bar";

/** 「全部」的哨兵值（Radix 不接受空串）。 */
const ANY = "__any__";

/** 环境筛选项（**单值**）。 */
const ENVIRONMENT_OPTIONS: Array<{ value: ServerEnvironment; label: string }> = [
  { value: "DEV", label: "开发" },
  { value: "STAGING", label: "预发" },
  { value: "PROD", label: "生产" },
];

/** 在线状态筛选项（**单值**）。 */
const STATUS_OPTIONS: Array<{ value: OnlineStatus; label: string }> = [
  { value: "ONLINE", label: "在线" },
  { value: "OFFLINE", label: "离线" },
  { value: "UNKNOWN", label: "未知" },
];

/**
 * 服务器列表页。
 */
export function ServerListPage() {
  const navigate = useNavigate();
  const { can } = usePermission();
  const [keyword, setKeyword] = useState("");
  const [environment, setEnvironment] = useState<ServerEnvironment | null>(null);
  const [onlineStatus, setOnlineStatus] = useState<OnlineStatus | null>(null);
  const [groupId, setGroupId] = useState<number | null>(null);
  const [pageNumber, setPageNumber] = useState(1);
  const [formOpen, setFormOpen] = useState(false);
  const [credentialOpen, setCredentialOpen] = useState(false);
  const [groupTagOpen, setGroupTagOpen] = useState(false);

  const canManageGroupOrTag =
    can(SERVER_PERMISSIONS.GROUP_CREATE) ||
    can(SERVER_PERMISSIONS.GROUP_UPDATE) ||
    can(SERVER_PERMISSIONS.GROUP_DELETE) ||
    can(SERVER_PERMISSIONS.TAG_CREATE) ||
    can(SERVER_PERMISSIONS.TAG_UPDATE) ||
    can(SERVER_PERMISSIONS.TAG_DELETE);

  const query: ServerListQuery = {
    pageNumber,
    pageSize: 20,
    ...(keyword.trim() === "" ? {} : { keyword: keyword.trim() }),
    // ⚠️ 单值 —— 传数组会被后端判非法并 400
    ...(environment === null ? {} : { environment }),
    ...(onlineStatus === null ? {} : { onlineStatus }),
    ...(groupId === null ? {} : { groupId }),
  };

  const { data, isPending, isError, error, refetch } = useServers(query);
  const records = data?.records ?? [];

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-xl font-semibold tracking-tight">服务器</h1>
        <div className="flex gap-2">
          {canManageGroupOrTag ? (
            <Button variant="outline" onClick={() => setGroupTagOpen(true)}>
              分组与标签
            </Button>
          ) : null}
          <Can permission={SERVER_PERMISSIONS.CREDENTIAL_VIEW}>
            <Button variant="outline" onClick={() => setCredentialOpen(true)}>
              凭据管理
            </Button>
          </Can>
          <Can permission={SERVER_PERMISSIONS.CREATE}>
            <Button onClick={() => setFormOpen(true)}>新建服务器</Button>
          </Can>
        </div>
      </header>

      <FilterBar>
        <FilterField label="关键字" htmlFor="server-filter-keyword">
          <Input
            id="server-filter-keyword"
            className="h-8 w-48"
            placeholder="名称"
            value={keyword}
            onChange={(event) => {
              setKeyword(event.target.value);
              setPageNumber(1);
            }}
          />
        </FilterField>
        <FilterField label="环境" htmlFor="server-filter-environment">
          <Select
            value={environment ?? ANY}
            onValueChange={(value) => {
              setEnvironment(value === ANY ? null : (value as ServerEnvironment));
              setPageNumber(1);
            }}
          >
            <SelectTrigger id="server-filter-environment" className="h-8 w-28">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ANY}>全部环境</SelectItem>
              {ENVIRONMENT_OPTIONS.map((option) => (
                <SelectItem key={option.value} value={option.value}>
                  {option.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </FilterField>
        <FilterField label="在线状态" htmlFor="server-filter-status">
          <Select
            value={onlineStatus ?? ANY}
            onValueChange={(value) => {
              setOnlineStatus(value === ANY ? null : (value as OnlineStatus));
              setPageNumber(1);
            }}
          >
            <SelectTrigger id="server-filter-status" className="h-8 w-28">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ANY}>全部状态</SelectItem>
              {STATUS_OPTIONS.map((option) => (
                <SelectItem key={option.value} value={option.value}>
                  {option.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </FilterField>
        <FilterField label="分组" htmlFor="server-filter-group">
          <ServerGroupSelect
            id="server-filter-group"
            value={groupId}
            onChange={(next) => {
              setGroupId(next);
              setPageNumber(1);
            }}
          />
        </FilterField>
      </FilterBar>

      <DataState
        loading={isPending}
        error={isError ? error : null}
        empty={records.length === 0}
        emptyText="还没有服务器"
        onRetry={() => void refetch()}
        emptyAction={
          <Can permission={SERVER_PERMISSIONS.CREATE}>
            <Button onClick={() => setFormOpen(true)}>新建服务器</Button>
          </Can>
        }
      >
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>名称</TableHead>
              <TableHead>地址</TableHead>
              <TableHead>用户</TableHead>
              <TableHead>环境</TableHead>
              <TableHead>状态</TableHead>
              <TableHead>分组</TableHead>
              <TableHead>凭据</TableHead>
              <TableHead>更新时间</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {records.map((server) => (
              <TableRow key={server.id}>
                <TableCell>
                  <Link
                    className="text-primary hover:underline"
                    to={SERVER_PATHS.detail(server.id)}
                  >
                    {server.name}
                  </Link>
                </TableCell>
                <TableCell className="font-mono text-xs">
                  {server.host}:{server.port}
                </TableCell>
                <TableCell className="font-mono text-xs">{server.sshUser}</TableCell>
                <TableCell>
                  <ServerEnvironmentBadge environment={server.environment} />
                </TableCell>
                <TableCell>
                  <ServerStatusBadge status={server.onlineStatus} />
                </TableCell>
                <TableCell>{server.groupName ?? "—"}</TableCell>
                {/* ⚠️ 只显示名称 —— 后端不下发任何密钥信息 */}
                <TableCell>{server.credentialName ?? "未绑定"}</TableCell>
                <TableCell className="text-xs text-muted-foreground">
                  {formatDateTime(server.updatedAt)}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </DataState>

      {/* ⚠️ 统一翻页控件（`AGENTS.md`「同一规则只能有一个可信实现」的落地）。
          本处是全仓**唯一**能「逐字保真」迁移的一处：文案「共 N 台」= unit="台" + showPage=false，
          且 disabled 语义与老实现一致（下一页以「本页末尾是否覆盖 total」为判据）。 */}
      <ListPagination
        page={pageNumber}
        pageSize={data?.pageSize ?? 20}
        total={data?.total ?? 0}
        onChange={setPageNumber}
        loading={!data}
        unit="台"
        showPage={false}
        className="flex items-center justify-between text-sm text-muted-foreground"
      />

      <ServerFormDialog
        open={formOpen}
        onOpenChange={setFormOpen}
        onCreated={(serverId) => navigate(SERVER_PATHS.detail(serverId))}
      />

      <Can permission={SERVER_PERMISSIONS.CREDENTIAL_VIEW}>
        <ServerCredentialDialog
          open={credentialOpen}
          onOpenChange={setCredentialOpen}
          canCreate={can(SERVER_PERMISSIONS.CREDENTIAL_CREATE)}
          canRotate={can(SERVER_PERMISSIONS.CREDENTIAL_ROTATE)}
          canRetire={can(SERVER_PERMISSIONS.CREDENTIAL_RETIRE)}
        />
      </Can>

      {canManageGroupOrTag ? (
        <ServerGroupTagDialog
          open={groupTagOpen}
          onOpenChange={setGroupTagOpen}
          canCreateGroup={can(SERVER_PERMISSIONS.GROUP_CREATE)}
          canUpdateGroup={can(SERVER_PERMISSIONS.GROUP_UPDATE)}
          canDeleteGroup={can(SERVER_PERMISSIONS.GROUP_DELETE)}
          canCreateTag={can(SERVER_PERMISSIONS.TAG_CREATE)}
          canUpdateTag={can(SERVER_PERMISSIONS.TAG_UPDATE)}
          canDeleteTag={can(SERVER_PERMISSIONS.TAG_DELETE)}
        />
      ) : null}
    </div>
  );
}
