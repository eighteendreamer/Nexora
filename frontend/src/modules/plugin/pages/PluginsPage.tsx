/**
 * 插件登记（`/plugins`）—— `07` §三。
 *
 * ## ⚠️⚠️ 本页最容易误导人的两处
 * 1. 「登记为可用」≠「插件跑起来了」：v1 **不装载**代码（`01` D2301）；
 * 2. 「声明的权限」不是运行时边界（`01` D2304）。
 * 两者都在页面上**主动说明** —— 不写的话，用户会得到一个错误的心智模型。
 */
import { AlertTriangle, CheckCircle2, Plus, ShieldAlert } from "lucide-react";
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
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
  PLUGIN_PAGE_SIZE,
  useCreatePlugin,
  useDeletePlugin,
  useDisablePlugin,
  useEnablePlugin,
  useExtensionPoints,
  usePlugins,
  useUpdatePlugin,
  useValidatePlugin,
} from "../hooks/use-plugin";
import {
  describeApiVersion,
  describeDeclaredPermissions,
  describeDependencies,
  describeRegistrationState,
  describeValidation,
  validationStateOf,
} from "../lib/plugin-display";
import { describePluginError } from "../lib/plugin-error-messages";
import { PLUGIN_PERMISSIONS } from "../permissions";
import type { PluginRegistration } from "../types";

const TONE_CLASS: Record<string, string> = {
  info: "bg-sky-100 text-sky-800",
  success: "bg-emerald-100 text-emerald-800",
  danger: "bg-red-100 text-red-800",
  warning: "bg-amber-100 text-amber-800",
  muted: "bg-muted text-muted-foreground",
};

const saveSchema = z.object({
  pluginId: z.string().regex(/^[a-z][a-z0-9-]{1,63}$/, "小写字母开头，2–64 位，可含数字与连字符"),
  name: z.string().min(1, "名称必填").max(100, "最多 100 字符"),
  version: z
    .string()
    .regex(/^\d+(\.\d+){0,3}([-+][A-Za-z0-9.]+)?$/, "以数字开头，如 1.0.0 或 2.0.0-rc.1"),
  author: z.string().min(1, "作者必填").max(100, "最多 100 字符"),
  extensionPoint: z.string().min(1, "选一个扩展点"),
  implementationClass: z
    .string()
    .regex(/^[a-zA-Z_][a-zA-Z0-9_]*(\.[a-zA-Z_][a-zA-Z0-9_]*)+$/, "全限定名（含包名），如 com.a.B"),
  dependencies: z.string(),
  permissions: z.string(),
});

export function PluginsPage() {
  const [extensionPoint, setExtensionPoint] = useState<string | null>(null);
  const [stateFilter, setStateFilter] = useState<"ALL" | "ON" | "OFF">("ALL");
  const [page, setPage] = useState(1);
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<PluginRegistration | null>(null);
  const [pendingDelete, setPendingDelete] = useState<PluginRegistration | null>(null);

  const points = useExtensionPoints();
  const plugins = usePlugins(
    extensionPoint,
    stateFilter === "ALL" ? null : stateFilter === "ON",
    page,
  );
  const validate = useValidatePlugin();
  const enable = useEnablePlugin();
  const disable = useDisablePlugin();
  const remove = useDeletePlugin();

  const mutationError = validate.error ?? enable.error ?? disable.error ?? remove.error;

  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-end justify-between gap-3">
        <div className="space-y-1">
          <h1 className="text-xl font-semibold tracking-tight">插件</h1>
          <p className="text-sm text-muted-foreground">
            ⚠️ 本平台当前版本不会装载插件代码 —— 「登记为可用」只表示平台认可这条登记，
            不影响任何运行时行为。
          </p>
        </div>
        <Can permission={PLUGIN_PERMISSIONS.MANAGE}>
          <Button variant="outline" onClick={() => setCreating(true)}>
            <Plus className="mr-1 h-4 w-4" />
            登记插件
          </Button>
        </Can>
      </header>

      <Alert>
        <ShieldAlert className="h-4 w-4" />
        <AlertDescription>
          不提供「上传插件包」：本平台的 JVM 无法沙箱化第三方代码（JDK 21 已移除 SecurityManager），
          装载上传的 jar 等于把服务器交给它。插件以「登记 + 审核」的方式管理。
        </AlertDescription>
      </Alert>

      {mutationError ? (
        <Alert variant="destructive">
          <AlertDescription>{describePluginError(mutationError)}</AlertDescription>
        </Alert>
      ) : null}

      <div className="flex flex-wrap items-end gap-2">
        <div className="space-y-1">
          <Label className="text-xs">扩展点</Label>
          <Select
            value={extensionPoint ?? "ALL"}
            onValueChange={(value) => {
              setExtensionPoint(value === "ALL" ? null : value);
              setPage(1);
            }}
          >
            <SelectTrigger className="w-56">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">全部扩展点</SelectItem>
              {(points.data ?? []).map((point) => (
                <SelectItem key={point.code} value={point.code}>
                  {point.name}（{point.pluginCount}）
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1">
          <Label className="text-xs">状态</Label>
          <Select
            value={stateFilter}
            onValueChange={(value) => {
              setStateFilter(value as "ALL" | "ON" | "OFF");
              setPage(1);
            }}
          >
            <SelectTrigger className="w-40">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">全部</SelectItem>
              <SelectItem value="ON">已登记为可用</SelectItem>
              <SelectItem value="OFF">未登记为可用</SelectItem>
            </SelectContent>
          </Select>
        </div>
      </div>

      <DataTable
        rows={plugins.data?.records ?? []}
        rowKey={(row) => row.id}
        loading={plugins.isLoading}
        error={plugins.error}
        onRetry={() => void plugins.refetch()}
        emptyText="还没有插件登记 —— 点「登记插件」声明一个实现。"
        pagination={{
          page,
          pageSize: PLUGIN_PAGE_SIZE,
          total: plugins.data?.total ?? 0,
          onPageChange: setPage,
        }}
        columns={[
          {
            key: "pluginId",
            header: "插件",
            cell: (row: PluginRegistration) => (
              <div>
                <div className="font-medium">{row.name}</div>
                <div className="font-mono text-xs text-muted-foreground">{row.pluginId}</div>
              </div>
            ),
          },
          {
            key: "version",
            header: "版本",
            cell: (row: PluginRegistration) => (
              <div className="text-sm">
                {row.version}
                <span className="ml-1 text-xs text-muted-foreground">
                  {describeApiVersion(row.apiVersion)}
                </span>
              </div>
            ),
          },
          {
            key: "extensionPoint",
            header: "扩展点",
            cell: (row: PluginRegistration) => (
              <span className="font-mono text-xs">{row.extensionPoint}</span>
            ),
          },
          {
            key: "implementation",
            header: "实现类",
            cell: (row: PluginRegistration) => (
              <span className="font-mono text-xs">{row.implementationClass}</span>
            ),
          },
          {
            key: "validation",
            header: "校验",
            cell: (row: PluginRegistration) => {
              const state = validationStateOf(row);
              const described = describeValidation(state);
              return (
                <div className="space-y-1">
                  <Badge className={TONE_CLASS[described.tone]}>
                    {state === "PASSED" ? (
                      <CheckCircle2 className="mr-1 h-3 w-3" />
                    ) : state === "FAILED" ? (
                      <AlertTriangle className="mr-1 h-3 w-3" />
                    ) : null}
                    {described.label}
                  </Badge>
                  {state === "PASSED" ? (
                    <div className="text-xs text-muted-foreground">
                      {formatAbsoluteTime(row.validatedAt)}
                    </div>
                  ) : null}
                  {state === "FAILED" ? (
                    <div className="max-w-xs text-xs text-destructive">{row.validationMessage}</div>
                  ) : null}
                </div>
              );
            },
          },
          {
            key: "state",
            header: "状态",
            cell: (row: PluginRegistration) => {
              const described = describeRegistrationState(row.enabled);
              return <Badge className={TONE_CLASS[described.tone]}>{described.label}</Badge>;
            },
          },
          {
            key: "detail",
            header: "依赖 / 声明的权限",
            cell: (row: PluginRegistration) => (
              <div className="space-y-0.5 text-xs text-muted-foreground">
                <div>依赖：{describeDependencies(row.dependencies)}</div>
                {/* ⚠️ 「声明」两个字不能省 —— 它不是运行时边界 */}
                <div>
                  声明的权限（⚠️ 仅声明，不强制）：
                  {describeDeclaredPermissions(row.declaredPermissions)}
                </div>
              </div>
            ),
          },
          {
            key: "actions",
            header: "操作",
            cell: (row: PluginRegistration) => (
              <div className="flex flex-wrap gap-1">
                <Can permission={PLUGIN_PERMISSIONS.MANAGE}>
                  <Button
                    size="sm"
                    variant="ghost"
                    disabled={validate.isPending}
                    onClick={() => validate.mutate(row.id)}
                  >
                    校验
                  </Button>
                  {/* ⚠️ 未校验 → **禁用**（不是隐藏）：要让用户看见「得先校验」 */}
                  {row.enabled ? (
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={disable.isPending}
                      onClick={() => disable.mutate({ id: row.id, lockVersion: row.lockVersion })}
                    >
                      取消可用
                    </Button>
                  ) : (
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={row.validatedAt === null || enable.isPending}
                      onClick={() => enable.mutate({ id: row.id, lockVersion: row.lockVersion })}
                    >
                      登记为可用
                    </Button>
                  )}
                  <Button size="sm" variant="ghost" onClick={() => setEditing(row)}>
                    编辑
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => setPendingDelete(row)}>
                    删除
                  </Button>
                </Can>
              </div>
            ),
          },
        ]}
      />

      {/*
        ⚠️⚠️ 这两个对话框**必须条件挂载**（而不是一直挂着、只切 open）。
        原因：`FormDialog` 的 `defaultValues` 只在**挂载时**读一次 ——
        而扩展点列表是**异步**来的。若组件在页面首次渲染时就挂上，
        `points[0]?.code` 那时还是 undefined → 扩展点下拉**永远是空**，用户必须手选。
        （2026-10-20 由视觉 e2e 抓到的真实缺陷）
        → 条件挂载让「打开对话框」=「重新算一次 defaultValues」。
      */}
      {creating ? (
        <SavePluginDialog
          open
          onOpenChange={(next) => {
            if (!next) {
              setCreating(false);
            }
          }}
          points={points.data ?? []}
        />
      ) : null}
      {editing !== null ? (
        <SavePluginDialog
          open
          onOpenChange={(next) => {
            if (!next) {
              setEditing(null);
            }
          }}
          points={points.data ?? []}
          existing={editing}
        />
      ) : null}

      <ConfirmDialog
        open={pendingDelete !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingDelete(null);
            remove.reset();
          }
        }}
        title="删除插件登记？"
        destructive
        confirmText="确认删除"
        description={
          pendingDelete
            ? `删除「${pendingDelete.pluginId}」的登记。⚠️ 有启用的插件依赖它时会被拒绝（先停用那些依赖方）。`
            : ""
        }
        submitting={remove.isPending}
        error={remove.error}
        onConfirm={() => {
          if (pendingDelete === null) {
            return;
          }
          remove.mutate(
            { id: pendingDelete.id, lockVersion: pendingDelete.lockVersion },
            { onSuccess: () => setPendingDelete(null) },
          );
        }}
      />
    </div>
  );
}

/**
 * 登记 / 编辑对话框。
 *
 * ⚠️ 编辑时保存会**作废校验并自动停用** —— 确认文案必须写明（`04` §3.2）。
 */
function SavePluginDialog({
  open,
  onOpenChange,
  points,
  existing = null,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  points: { code: string; name: string }[];
  existing?: PluginRegistration | null;
}) {
  const create = useCreatePlugin();
  const update = useUpdatePlugin();
  const isEdit = existing !== null;
  const mutation = isEdit ? update : create;

  return (
    <FormDialog
      open={open}
      onOpenChange={(next) => {
        if (!next) {
          mutation.reset();
        }
        onOpenChange(next);
      }}
      title={isEdit ? `编辑登记：${existing?.pluginId}` : "登记插件"}
      description={
        isEdit
          ? "⚠️ 保存后之前的校验结果会作废，并且会自动取消可用 —— 请保存后重新校验一次。"
          : "登记只是声明「平台有一个实现」。⚠️ 不会装载代码；登记后还要校验才能登记为可用。"
      }
      submitText={isEdit ? "保存" : "确认登记"}
      schema={saveSchema}
      defaultValues={{
        pluginId: existing?.pluginId ?? "",
        name: existing?.name ?? "",
        version: existing?.version ?? "1.0.0",
        author: existing?.author ?? "",
        extensionPoint: existing?.extensionPoint ?? points[0]?.code ?? "",
        implementationClass: existing?.implementationClass ?? "",
        dependencies: (existing?.dependencies ?? []).join(","),
        permissions: (existing?.declaredPermissions ?? []).join(","),
      }}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        const dependencies = splitList(values.dependencies);
        const permissions = splitList(values.permissions);
        if (isEdit && existing !== null) {
          update.mutate(
            {
              id: existing.id,
              body: {
                name: values.name,
                pluginVersion: values.version,
                author: values.author,
                extensionPoint: values.extensionPoint,
                implementationClass: values.implementationClass,
                dependencies,
                permissions,
                lockVersion: existing.lockVersion,
                confirmed: true,
              },
            },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        create.mutate(
          {
            pluginId: values.pluginId,
            name: values.name,
            version: values.version,
            author: values.author,
            apiVersion: "1",
            extensionPoint: values.extensionPoint,
            implementationClass: values.implementationClass,
            dependencies,
            permissions,
            confirmed: true,
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-2">
              <Label htmlFor="plugin-id">pluginId</Label>
              <Input
                id="plugin-id"
                placeholder="stripe-adapter"
                disabled={isEdit}
                {...form.register("pluginId")}
              />
              {form.formState.errors.pluginId ? (
                <p className="text-xs text-destructive">{form.formState.errors.pluginId.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="plugin-version">版本</Label>
              <Input id="plugin-version" {...form.register("version")} />
              {form.formState.errors.version ? (
                <p className="text-xs text-destructive">{form.formState.errors.version.message}</p>
              ) : null}
            </div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-2">
              <Label htmlFor="plugin-name">名称</Label>
              <Input id="plugin-name" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="plugin-author">作者</Label>
              <Input id="plugin-author" {...form.register("author")} />
              {form.formState.errors.author ? (
                <p className="text-xs text-destructive">{form.formState.errors.author.message}</p>
              ) : null}
            </div>
          </div>
          <div className="space-y-2">
            <Label>扩展点</Label>
            <Select
              value={form.watch("extensionPoint")}
              onValueChange={(value) =>
                form.setValue("extensionPoint", value, { shouldValidate: true })
              }
            >
              <SelectTrigger>
                <SelectValue placeholder="选一个扩展点" />
              </SelectTrigger>
              <SelectContent>
                {points.map((point) => (
                  <SelectItem key={point.code} value={point.code}>
                    {point.name}（{point.code}）
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            {form.formState.errors.extensionPoint ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.extensionPoint.message}
              </p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="plugin-impl">实现类（全限定名）</Label>
            <Input
              id="plugin-impl"
              placeholder="com.nexora.plugin.stripe.StripeAdapter"
              {...form.register("implementationClass")}
            />
            {form.formState.errors.implementationClass ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.implementationClass.message}
              </p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="plugin-deps">依赖的 pluginId（逗号分隔，可空）</Label>
            <Input id="plugin-deps" placeholder="base-adapter" {...form.register("dependencies")} />
          </div>
          <div className="space-y-2">
            <Label htmlFor="plugin-perms">声明的权限（逗号分隔，可空）</Label>
            <Input
              id="plugin-perms"
              placeholder="billing:payment"
              {...form.register("permissions")}
            />
            <p className="text-xs text-muted-foreground">
              ⚠️ 仅作声明，平台不会据此强制（JDK 21 无法沙箱化第三方代码）。
            </p>
          </div>
        </>
      )}
    </FormDialog>
  );
}

/**
 * 逗号分隔字符串 → 列表（去空白、丢空项）。
 *
 * @param raw 原始输入
 * @returns 列表
 */
function splitList(raw: string): string[] {
  return raw
    .split(",")
    .map((item) => item.trim())
    .filter((item) => item.length > 0);
}
