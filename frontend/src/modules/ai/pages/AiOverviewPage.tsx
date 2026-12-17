/**
 * AI 概览（`/ai`）—— `07` §二。
 *
 * ## ⚠️ 密钥列只有「已配置 / 未配置」两种文案
 * 后端连掩码都不返回（`01` D2205）；页面也不该「猜」一个出来。
 *
 * ## ⚠️ `baseUrl` 要显示全
 * 它是「数据发给谁」的答案，截断它等于藏起最该看的信息。
 */
import { AlertCircle, KeyRound, Plus } from "lucide-react";
import { useState } from "react";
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
import { formatAbsoluteTime } from "@/lib/time-format";

import {
  AI_PAGE_SIZE,
  useAiLimits,
  useAiUsage,
  useCreateProvider,
  useInvocations,
  useProviders,
  useUpdateProvider,
} from "../hooks/use-ai";
import {
  describeInvocationStatus,
  describePurpose,
  formatLatency,
  formatTokens,
} from "../lib/ai-display";
import { describeAiError } from "../lib/ai-error-messages";
import { AI_PERMISSIONS } from "../permissions";
import type { AiProvider, InvocationPurpose } from "../types";

const TONE_CLASS: Record<string, string> = {
  info: "bg-sky-100 text-sky-800",
  success: "bg-emerald-100 text-emerald-800",
  danger: "bg-red-100 text-red-800",
  warning: "bg-amber-100 text-amber-800",
  muted: "bg-muted text-muted-foreground",
};

const providerSchema = z.object({
  code: z.string().regex(/^[a-z][a-z0-9-]{1,31}$/, "小写字母开头，2–32 位，可含数字与连字符"),
  baseUrl: z
    .string()
    .regex(/^https?:\/\/.+[^/]$/, "必须是 http(s):// 开头且不以 / 结尾（拼接时会出 //）"),
  model: z
    .string()
    .trim()
    .min(1, "模型名必填")
    .max(100, "模型名最多 100 字符")
    .refine((v) => !/\s/.test(v), "模型名不能包含空白字符"),
  apiKey: z.string(),
  supportsJsonSchema: z.enum(["true", "false"]),
});

const editProviderSchema = z.object({
  baseUrl: z
    .string()
    .regex(/^https?:\/\/.+[^/]$/, "必须是 http(s):// 开头且不以 / 结尾（拼接时会出 //）"),
  model: z
    .string()
    .trim()
    .min(1, "模型名必填")
    .max(100, "模型名最多 100 字符")
    .refine((v) => !/\s/.test(v), "模型名不能包含空白字符"),
  apiKey: z.string(),
  clearApiKey: z.boolean(),
  timeoutSeconds: z.string().refine((v) => {
    const n = Number(v);
    return Number.isInteger(n) && n >= 1 && n <= 120;
  }, "超时需为 1–120 之间的整数"),
  maxOutputTokens: z.string().refine((v) => {
    const n = Number(v);
    return Number.isInteger(n) && n >= 1 && n <= 32768;
  }, "输出上限需为 1–32768 之间的整数"),
  supportsJsonSchema: z.enum(["true", "false"]),
  enabled: z.enum(["true", "false"]),
});

type EditProviderFormValues = z.infer<typeof editProviderSchema>;

export function AiOverviewPage() {
  const [purpose, setPurpose] = useState<InvocationPurpose | null>(null);
  const [page, setPage] = useState(1);
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<AiProvider | null>(null);

  const providers = useProviders();
  const usage = useAiUsage();
  const limits = useAiLimits();
  const invocations = useInvocations(purpose, page);

  const atLimit = usage.data !== undefined && usage.data.todayCalls >= usage.data.dailyCallLimit;

  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-xl font-semibold tracking-tight">人工智能</h1>
        <Can
          permission={AI_PERMISSIONS.MANAGE}
          // ⚠️ 租户角色没有 ai:platform:manage（O-58）⇒ 这里从「隐藏按钮」变成「说清为什么」。
          //    只隐藏会让人以为「这个功能不存在」；说「由平台管理员维护」是事实，
          //    而且它不承诺任何动作（MEMORY：对用户说一件没发生的事，比没有提示更糟）。
          fallback={
            <span className="text-xs text-muted-foreground">
              模型配置由平台管理员维护，此处只读
            </span>
          }
        >
          <Button variant="outline" onClick={() => setCreating(true)}>
            <Plus className="mr-1 h-4 w-4" />
            建模型配置
          </Button>
        </Can>
      </header>

      <section className="grid gap-3 sm:grid-cols-3">
        <SummaryCard
          title="已配置模型"
          value={String(providers.data?.length ?? 0)}
          hint={`其中启用 ${providers.data?.filter((item) => item.enabled).length ?? 0} 个`}
        />
        <SummaryCard
          title="今日调用"
          value={
            usage.isError
              ? "读取失败"
              : usage.data === undefined
                ? "—"
                : `${usage.data.todayCalls} / ${usage.data.dailyCallLimit}`
          }
          hint={
            usage.isError ? describeAiError(usage.error) : `失败 ${usage.data?.todayFailed ?? 0} 次`
          }
        />
        <SummaryCard
          title="上下文上限"
          value={
            limits.isError
              ? "读取失败"
              : limits.data === undefined
                ? "—"
                : `${limits.data.maxContextChars} 字符`
          }
          hint={limits.isError ? describeAiError(limits.error) : undefined}
        />
      </section>

      {atLimit ? (
        <Alert variant="destructive">
          <AlertCircle className="h-4 w-4" />
          <AlertDescription>
            ⚠️ 今日调用已达上限 —— 继续调用会返回 429。⚠️
            重试不会成功，请明天再来或请管理员调整上限。
          </AlertDescription>
        </Alert>
      ) : null}

      {providers.isError ? (
        <Alert variant="destructive">
          <AlertDescription>{describeAiError(providers.error)}</AlertDescription>
        </Alert>
      ) : null}

      <section className="space-y-2">
        <h2 className="text-sm font-medium">模型配置（平台级）</h2>
        <DataTable
          rows={providers.data ?? []}
          rowKey={(row) => row.id}
          loading={providers.isLoading}
          error={providers.error}
          emptyText="暂无模型配置"
          columns={[
            {
              key: "code",
              header: "编码",
              cell: (row: AiProvider) => (
                <div>
                  <div className="font-medium">{row.code}</div>
                  <div className="text-xs text-muted-foreground">{row.model}</div>
                </div>
              ),
            },
            {
              key: "baseUrl",
              header: "数据发往",
              cell: (row: AiProvider) => (
                // ⚠️ 不截断：这是「数据发给谁」的答案
                <span className="font-mono text-xs">{row.baseUrl}</span>
              ),
            },
            {
              key: "key",
              header: "密钥",
              cell: (row: AiProvider) =>
                row.hasApiKey ? (
                  <Badge className={TONE_CLASS.success}>
                    <KeyRound className="mr-1 h-3 w-3" />
                    已配置
                  </Badge>
                ) : (
                  <Badge className={TONE_CLASS.muted}>未配置</Badge>
                ),
            },
            {
              key: "enabled",
              header: "状态",
              cell: (row: AiProvider) =>
                row.enabled ? <Badge>启用</Badge> : <Badge variant="secondary">已停用</Badge>,
            },
            {
              key: "timeout",
              header: "超时 / 输出",
              cell: (row: AiProvider) => `${row.timeoutSeconds}s / ${row.maxOutputTokens}`,
            },
            {
              key: "actions",
              header: "操作",
              headClassName: "w-24 text-right",
              className: "text-right",
              cell: (row: AiProvider) => (
                <Can permission={AI_PERMISSIONS.MANAGE}>
                  <Button variant="ghost" size="sm" onClick={() => setEditing(row)}>
                    编辑
                  </Button>
                </Can>
              ),
            },
          ]}
        />
      </section>

      <section className="space-y-2">
        <div className="flex items-center justify-between">
          <h2 className="text-sm font-medium">调用记录</h2>
          <Select
            value={purpose ?? "ALL"}
            onValueChange={(value) => {
              setPurpose(value === "ALL" ? null : (value as InvocationPurpose));
              setPage(1);
            }}
          >
            <SelectTrigger className="w-40">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">全部用途</SelectItem>
              <SelectItem value="OPS_ANALYSIS">运维分析</SelectItem>
              <SelectItem value="SQL_GENERATION">生成 SQL</SelectItem>
              <SelectItem value="REPORT_DRAFT">起草报表</SelectItem>
            </SelectContent>
          </Select>
        </div>
        <DataTable
          rows={invocations.data?.records ?? []}
          rowKey={(row) => row.id}
          loading={invocations.isLoading}
          error={invocations.error}
          emptyText="暂无调用记录"
          pagination={{
            page,
            pageSize: AI_PAGE_SIZE,
            total: invocations.data?.total ?? 0,
            onPageChange: setPage,
          }}
          columns={[
            {
              key: "time",
              header: "时间",
              cell: (row) => formatAbsoluteTime(row.createdAt),
            },
            { key: "purpose", header: "用途", cell: (row) => describePurpose(row.purpose) },
            {
              key: "model",
              header: "模型",
              cell: (row) => <span className="font-mono text-xs">{row.model}</span>,
            },
            {
              key: "tokens",
              header: "token",
              cell: (row) =>
                // ⚠️ 估算值带 ~ 前缀：它不能用来对账
                formatTokens(row.promptTokens + row.completionTokens, row.tokensEstimated),
            },
            { key: "latency", header: "延迟", cell: (row) => formatLatency(row.latencyMs) },
            {
              key: "status",
              header: "状态",
              cell: (row) => {
                const described = describeInvocationStatus(row.status);
                return (
                  <Badge className={TONE_CLASS[described.tone]}>
                    {row.errorCode === null
                      ? described.label
                      : `${described.label}：${row.errorCode}`}
                  </Badge>
                );
              },
            },
          ]}
        />
      </section>

      <CreateProviderDialog open={creating} onOpenChange={setCreating} />

      {editing !== null ? (
        <EditProviderDialog
          key={`edit-provider-${editing.id}-${editing.version}`}
          provider={editing}
          onClose={() => setEditing(null)}
        />
      ) : null}
    </div>
  );
}

function SummaryCard({ title, value, hint }: { title: string; value: string; hint?: string }) {
  return (
    <div className="rounded-lg border p-4">
      <div className="text-xs text-muted-foreground">{title}</div>
      <div className="mt-1 text-lg font-semibold">{value}</div>
      {hint ? <div className="mt-1 text-xs text-muted-foreground">{hint}</div> : null}
    </div>
  );
}

function CreateProviderDialog({
  open,
  onOpenChange,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const create = useCreateProvider();
  return (
    <FormDialog
      open={open}
      onOpenChange={(next) => {
        if (!next) {
          create.reset();
        }
        onOpenChange(next);
      }}
      title="建模型配置"
      description="密钥加密存储，保存后不再显示。"
      submitText="确认新建"
      schema={providerSchema}
      defaultValues={{
        code: "",
        baseUrl: "https://api.openai.com/v1",
        model: "gpt-4o-mini",
        apiKey: "",
        supportsJsonSchema: "true",
      }}
      submitting={create.isPending}
      error={create.error}
      onSubmit={(values) => {
        create.mutate(
          {
            code: values.code,
            baseUrl: values.baseUrl,
            model: values.model,
            apiKey: values.apiKey === "" ? null : values.apiKey,
            supportsJsonSchema: values.supportsJsonSchema === "true",
            confirmed: true,
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="ai-code">编码</Label>
            <Input id="ai-code" placeholder="openai-main" {...form.register("code")} />
            {form.formState.errors.code ? (
              <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="ai-base-url">Base URL（⚠️ 不要以 / 结尾）</Label>
            <Input id="ai-base-url" {...form.register("baseUrl")} />
            {form.formState.errors.baseUrl ? (
              <p className="text-xs text-destructive">{form.formState.errors.baseUrl.message}</p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="ai-model">模型名</Label>
            <Input id="ai-model" {...form.register("model")} />
            {form.formState.errors.model ? (
              <p className="text-xs text-destructive">{form.formState.errors.model.message}</p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="ai-api-key">API 密钥（本地模型可留空）</Label>
            <Input id="ai-api-key" type="password" {...form.register("apiKey")} />
          </div>
          <div className="space-y-2">
            <Label>是否支持 json_schema（强约束）</Label>
            <Select
              value={form.watch("supportsJsonSchema")}
              onValueChange={(value) =>
                form.setValue("supportsJsonSchema", value as "true" | "false", {
                  shouldValidate: true,
                })
              }
            >
              <SelectTrigger>
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="true">支持（用 json_schema + strict）</SelectItem>
                <SelectItem value="false">不支持（退回 json_object + 本地校验）</SelectItem>
              </SelectContent>
            </Select>
          </div>
        </>
      )}
    </FormDialog>
  );
}

function EditProviderDialog({ provider, onClose }: { provider: AiProvider; onClose: () => void }) {
  const update = useUpdateProvider();
  return (
    <FormDialog<EditProviderFormValues>
      open
      onOpenChange={(next) => {
        if (!next) {
          update.reset();
          onClose();
        }
      }}
      title={`编辑模型配置：${provider.code}`}
      description="密钥留空表示保持不变；勾选清空密钥可用于本地免鉴权模型。"
      submitText="保存修改"
      schema={editProviderSchema}
      defaultValues={{
        baseUrl: provider.baseUrl,
        model: provider.model,
        apiKey: "",
        clearApiKey: false,
        timeoutSeconds: String(provider.timeoutSeconds),
        maxOutputTokens: String(provider.maxOutputTokens),
        supportsJsonSchema: provider.supportsJsonSchema ? "true" : "false",
        enabled: provider.enabled ? "true" : "false",
      }}
      submitting={update.isPending}
      error={update.error}
      onSubmit={(values) => {
        const apiKeyPayload = values.clearApiKey
          ? ""
          : values.apiKey.trim() !== ""
            ? values.apiKey.trim()
            : undefined;
        update.mutate(
          {
            id: provider.id,
            body: {
              baseUrl: values.baseUrl,
              model: values.model,
              ...(apiKeyPayload !== undefined ? { apiKey: apiKeyPayload } : {}),
              timeoutSeconds: Number(values.timeoutSeconds),
              maxOutputTokens: Number(values.maxOutputTokens),
              supportsJsonSchema: values.supportsJsonSchema === "true",
              enabled: values.enabled === "true",
              version: provider.version,
              confirmed: true,
            },
          },
          { onSuccess: () => onClose() },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="edit-ai-base-url">Base URL（不要以 / 结尾）</Label>
            <Input id="edit-ai-base-url" {...form.register("baseUrl")} />
            {form.formState.errors.baseUrl ? (
              <p className="text-xs text-destructive">{form.formState.errors.baseUrl.message}</p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="edit-ai-model">模型名</Label>
            <Input id="edit-ai-model" {...form.register("model")} />
            {form.formState.errors.model ? (
              <p className="text-xs text-destructive">{form.formState.errors.model.message}</p>
            ) : null}
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-2">
              <Label htmlFor="edit-ai-timeout">超时（秒，1–120）</Label>
              <Input id="edit-ai-timeout" type="number" {...form.register("timeoutSeconds")} />
              {form.formState.errors.timeoutSeconds ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.timeoutSeconds.message}
                </p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="edit-ai-tokens">最大输出 Token（1–32768）</Label>
              <Input id="edit-ai-tokens" type="number" {...form.register("maxOutputTokens")} />
              {form.formState.errors.maxOutputTokens ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.maxOutputTokens.message}
                </p>
              ) : null}
            </div>
          </div>
          <div className="space-y-2">
            <Label htmlFor="edit-ai-api-key">新 API 密钥（留空不修改）</Label>
            <Input
              id="edit-ai-api-key"
              type="password"
              disabled={form.watch("clearApiKey")}
              {...form.register("apiKey")}
            />
            <label className="flex items-center gap-2 text-xs text-muted-foreground">
              <input type="checkbox" {...form.register("clearApiKey")} />
              清空当前密钥
            </label>
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-2">
              <Label>支持 json_schema</Label>
              <Select
                value={form.watch("supportsJsonSchema")}
                onValueChange={(value) =>
                  form.setValue("supportsJsonSchema", value as "true" | "false", {
                    shouldValidate: true,
                  })
                }
              >
                <SelectTrigger className="w-full">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="true">支持</SelectItem>
                  <SelectItem value="false">不支持</SelectItem>
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-2">
              <Label>启用状态</Label>
              <Select
                value={form.watch("enabled")}
                onValueChange={(value) =>
                  form.setValue("enabled", value as "true" | "false", { shouldValidate: true })
                }
              >
                <SelectTrigger className="w-full">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="true">启用</SelectItem>
                  <SelectItem value="false">停用</SelectItem>
                </SelectContent>
              </Select>
            </div>
          </div>
        </>
      )}
    </FormDialog>
  );
}
