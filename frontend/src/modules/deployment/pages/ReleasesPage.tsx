/**
 * 发布列表（`/deploy`）—— `07-ui-pages.md` §三。
 *
 * ## ⚠️⚠️ 三种「空」要分得开（§3.3）
 *
 * | 状态 | 引导 |
 * |---|---|
 * | 列表空 + **环境也空** | 「还没有环境」+ 去建环境 |
 * | 列表空 + 有环境但**目标也空** | 「还没有部署目标」+ 去建目标 |
 * | 列表空 + 有目标 | 「还没有发布记录」+ 新建发布 |
 *
 * 前两种空**必须**一键到对应页面 —— 否则用户卡在死链上（`00` §三 的缺口演示
 * 就是「第一个目标建不出来」）。
 *
 * ## ⚠️ 自动刷新是**有条件**的
 *
 * 当前页有活跃发布（待审批 / 已批准 / 执行中）→ 5 秒重取；全部终态 → 停止。
 * 用 `refetchInterval` 的**函数形式**（不引入第二套计时器）。
 */
import { Plus, Rocket } from "lucide-react";
import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
import { FormDialog } from "@/components/form/form-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { ReleaseStatusBadge } from "../components/ReleaseStatusBadge";
import {
  DEPLOY_PAGE_SIZE,
  useCreateRelease,
  useEnvironments,
  useReleases,
  useTargets,
} from "../hooks/use-deployment";
import {
  DEPLOY_RELEASE_REFETCH_MS,
  RELEASE_STATUS_OPTIONS,
  formatRelativeTime,
  isActiveStatus,
} from "../lib/deploy-display";
import { describeDeployError } from "../lib/deploy-error-messages";
import { DEPLOY_PERMISSIONS } from "../permissions";
import type { ReleaseStatus } from "../types";

const createSchema = z.object({
  targetId: z.string().min(1, "请选择部署目标"),
  versionLabel: z.string().min(1, "请填写版本号").max(64, "版本号不能超过 64 个字符"),
  artifactRef: z.string().max(512, "制品引用不能超过 512 个字符"),
});

type CreateFormValues = z.infer<typeof createSchema>;

const EMPTY_FORM: CreateFormValues = { targetId: "", versionLabel: "", artifactRef: "" };

export function ReleasesPage() {
  const navigate = useNavigate();
  const [environmentId, setEnvironmentId] = useState<number | null>(null);
  const [targetId, setTargetId] = useState<number | null>(null);
  const [status, setStatus] = useState<ReleaseStatus | null>(null);
  const [page, setPage] = useState(1);
  const [createOpen, setCreateOpen] = useState(false);

  const environments = useEnvironments();
  // 目标下拉：取大页（数量级小）—— 与环境筛选无关（用户可能按目标筛而环境留空）
  const targets = useTargets(null, 1);
  const releases = useReleases({ environmentId, targetId, status }, page, (rows) =>
    rows.some((release) => isActiveStatus(release.status)) ? DEPLOY_RELEASE_REFETCH_MS : false,
  );
  const createRelease = useCreateRelease();

  const records = releases.data?.records ?? [];

  const targetOptions = targets.data?.data?.records ?? [];
  const environmentOptions = environments.data ?? [];
  const noEnvironment = environmentOptions.length === 0;
  const noTarget = !noEnvironment && targetOptions.length === 0;

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">发布</h1>
          <p className="text-muted-foreground text-sm">
            一次发布 = 一次受控变更。受保护环境的发布要<strong>别人批</strong>，且执行前可以取消。
          </p>
        </div>
        <Can permission={DEPLOY_PERMISSIONS.RELEASE_CREATE}>
          <Button onClick={() => setCreateOpen(true)}>
            <Plus />
            新建发布
          </Button>
        </Can>
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <Select
          value={environmentId === null ? "all" : String(environmentId)}
          onValueChange={(value) => {
            setEnvironmentId(value === "all" ? null : Number(value));
            setPage(1);
          }}
        >
          <SelectTrigger className="w-44">
            <SelectValue placeholder="环境" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="all">全部环境</SelectItem>
            {environmentOptions.map((environment) => (
              <SelectItem key={environment.id} value={String(environment.id)}>
                {environment.name}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>

        <Select
          value={targetId === null ? "all" : String(targetId)}
          onValueChange={(value) => {
            setTargetId(value === "all" ? null : Number(value));
            setPage(1);
          }}
        >
          <SelectTrigger className="w-44">
            <SelectValue placeholder="目标" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="all">全部目标</SelectItem>
            {targetOptions.map((target) => (
              <SelectItem key={target.id} value={String(target.id)}>
                {target.environmentName} / {target.name}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>

        <Select
          value={status ?? "all"}
          onValueChange={(value) => {
            setStatus(value === "all" ? null : (value as ReleaseStatus));
            setPage(1);
          }}
        >
          <SelectTrigger className="w-36">
            <SelectValue placeholder="状态" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="all">全部状态</SelectItem>
            {RELEASE_STATUS_OPTIONS.map((option) => (
              <SelectItem key={option.value} value={option.value}>
                {option.label}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>

      <DataTable
        columns={[
          {
            key: "version",
            header: "版本",
            cell: (release) => (
              <div className="flex items-center gap-2">
                <Link
                  to={`/deploy/releases/${release.id}`}
                  className="font-medium underline-offset-4 hover:underline"
                >
                  {release.versionLabel}
                </Link>
                {release.kind === "ROLLBACK" ? (
                  <Badge variant="outline">
                    <span className="text-amber-600">回滚</span>
                  </Badge>
                ) : null}
              </div>
            ),
          },
          {
            key: "environment",
            header: "环境",
            cell: (release) => <span className="text-sm">{release.environmentNameSnapshot}</span>,
          },
          {
            key: "target",
            header: "目标",
            cell: (release) => <span className="text-sm">{release.targetNameSnapshot}</span>,
          },
          {
            key: "status",
            header: "状态",
            cell: (release) => <ReleaseStatusBadge status={release.status} />,
          },
          {
            key: "requestedBy",
            header: "发起人",
            cell: (release) => (
              <span className="text-muted-foreground text-xs">{release.requestedBy}</span>
            ),
          },
          {
            key: "requestedAt",
            header: "发起时间",
            cell: (release) => (
              <span className="text-muted-foreground text-xs" title={release.requestedAt}>
                {formatRelativeTime(release.requestedAt)}
              </span>
            ),
          },
          {
            key: "actions",
            header: "操作",
            cell: (release) => (
              <Button size="sm" variant="ghost" asChild>
                <Link to={`/deploy/releases/${release.id}`}>查看</Link>
              </Button>
            ),
          },
        ]}
        rows={records}
        rowKey={(release) => release.id}
        loading={releases.isLoading}
        error={releases.error}
        emptyText={
          noEnvironment
            ? "还没有环境 —— 部署要先有环境（生产环境建议设为受保护）。"
            : noTarget
              ? "还没有部署目标 —— 发布要知道往哪台机器、哪个目录发。"
              : "还没有发布记录。"
        }
        emptyAction={
          noEnvironment ? (
            <Button variant="outline" asChild>
              <Link to="/deploy/environments">去建环境</Link>
            </Button>
          ) : noTarget ? (
            <Button variant="outline" asChild>
              <Link to="/deploy/targets">去建目标</Link>
            </Button>
          ) : (
            <Can permission={DEPLOY_PERMISSIONS.RELEASE_CREATE}>
              <Button variant="outline" onClick={() => setCreateOpen(true)}>
                <Rocket />
                新建发布
              </Button>
            </Can>
          )
        }
        onRetry={() => void releases.refetch()}
        pagination={{
          page,
          pageSize: DEPLOY_PAGE_SIZE,
          total: releases.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      <FormDialog<CreateFormValues>
        open={createOpen}
        onOpenChange={(open) => {
          if (!open) {
            createRelease.reset();
            setCreateOpen(false);
          }
        }}
        title="新建发布"
        description="发起后：受保护环境落「待审批」（需要别人批）；普通环境直接「已批准」，等你点开始执行。"
        schema={createSchema}
        defaultValues={EMPTY_FORM}
        submitText="发起"
        submitting={createRelease.isPending}
        error={createRelease.error}
        onSubmit={(values) => {
          createRelease.mutate(
            {
              targetId: Number(values.targetId),
              versionLabel: values.versionLabel,
              artifactRef: values.artifactRef === "" ? null : values.artifactRef,
              confirmed: true,
            },
            {
              onSuccess: (release) => {
                setCreateOpen(false);
                // ⚠️ 发起完一定要看结果 —— 尤其是「等谁批」
                navigate(`/deploy/releases/${release.id}`);
              },
            },
          );
        }}
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="release-target">部署目标</Label>
              <Select
                value={form.watch("targetId")}
                onValueChange={(value) => form.setValue("targetId", value)}
              >
                <SelectTrigger id="release-target">
                  <SelectValue placeholder="选择目标" />
                </SelectTrigger>
                <SelectContent>
                  {targetOptions.map((target) => (
                    <SelectItem
                      key={target.id}
                      value={String(target.id)}
                      disabled={!target.enabled}
                    >
                      {target.environmentName} / {target.name}
                      {target.enabled ? "" : "（已停用）"}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {form.formState.errors.targetId ? (
                <p className="text-destructive text-xs">{form.formState.errors.targetId.message}</p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="release-version">版本号</Label>
              <Input id="release-version" placeholder="1.2.3" {...form.register("versionLabel")} />
              {form.formState.errors.versionLabel ? (
                <p className="text-destructive text-xs">
                  {form.formState.errors.versionLabel.message}
                </p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="release-artifact">制品引用（可空）</Label>
              <Input
                id="release-artifact"
                placeholder="harbor.example.com/app:1.2.3"
                {...form.register("artifactRef")}
              />
              <p className="text-muted-foreground text-xs">
                制品引用只是<strong>记录</strong>（平台当前不下载它）—— 它会被作为{" "}
                <code>NX_RELEASE_ARTIFACT</code> 传给部署脚本。
              </p>
            </div>
          </>
        )}
      </FormDialog>

      {releases.error ? (
        <Alert variant="destructive">
          <AlertDescription>{describeDeployError(releases.error)}</AlertDescription>
        </Alert>
      ) : null}

      {/* ⚠️ 自动刷新：有活跃发布时 5 秒一次（`DEPLOY_RELEASE_REFETCH_MS` 的唯一消费点在这里） */}
      <p className="text-muted-foreground text-xs">
        有进行中的发布时本页每 {Math.round(DEPLOY_RELEASE_REFETCH_MS / 1000)} 秒自动刷新一次；
        全部结束时停止。
      </p>
    </div>
  );
}
