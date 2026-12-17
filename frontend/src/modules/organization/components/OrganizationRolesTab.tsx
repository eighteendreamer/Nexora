import type { UseQueryResult } from "@tanstack/react-query";
import { Link } from "react-router-dom";

import { DataState } from "@/components/data-state";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";

import type { OrganizationRoleAssignment } from "../types";

export function OrganizationRolesTab({
  organizationId,
  query,
}: {
  organizationId: number;
  query: UseQueryResult<OrganizationRoleAssignment[], Error>;
}) {
  return (
    <DataState
      loading={query.isLoading}
      error={query.error}
      empty={!query.data?.length}
      emptyText="该企业暂无角色分配"
      onRetry={() => void query.refetch()}
    >
      <div className="space-y-4">
        <div className="flex justify-end">
          <Button variant="outline" asChild>
            <Link to={`/system/iam/roles?scope=ORGANIZATION&organizationId=${organizationId}`}>
              去角色页管理企业角色
            </Link>
          </Button>
        </div>
        <Card>
          <CardContent className="p-0">
            <div className="grid grid-cols-5 gap-4 border-b px-4 py-3 text-xs font-medium text-muted-foreground">
              <span>成员</span>
              <span>角色</span>
              <span>角色码</span>
              <span>数据范围</span>
              <span>授权时间</span>
            </div>
            {query.data?.map((item) => (
              <div
                key={item.id}
                className="grid grid-cols-5 gap-4 border-b px-4 py-3 text-sm last:border-0"
              >
                <span>{item.username}</span>
                <span>{item.roleName}</span>
                <span className="font-mono text-xs">{item.roleCode}</span>
                <span>
                  {item.dataScopeType}
                  {item.dataScopeValue ? ` · ${item.dataScopeValue}` : ""}
                </span>
                <span>{new Date(item.grantedAt).toLocaleString("zh-CN")}</span>
              </div>
            ))}
          </CardContent>
        </Card>
      </div>
    </DataState>
  );
}
