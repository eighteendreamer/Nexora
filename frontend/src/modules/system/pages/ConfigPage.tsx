/**
 * 系统参数 `/system/configs`（**本模块最核心的页面**）。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.3 与 {@code 04-api-contract.md} §4。
 *
 * <p>三个不能省的呈现：
 * 1. **来源**：用 {@link ConfigOriginBadge} 区分「租户覆盖」与「平台默认」，
 *    租户覆盖时在值下方显示继承的平台默认值（响应里的 `platformValue`）；
 * 2. **恢复默认**：调 `DELETE /configs/{key}` 删除租户覆盖、回落平台默认。
 *    没有它，管理员改错之后只能删掉再猜原值——这正是后端返回 `platformValue`
 *    要解决的问题，前端必须把这个能力露出来；
 * 3. **只读与敏感**：`editable = false` 的参数界面不能改（后端会返回
 *    `SYS_CONFIG_NOT_EDITABLE`）；`sensitive = true` 的值只显示掩码，
 *    写入只接受 `vault://` 引用。
 *
 * <p>按点分命名空间分组展示（决策 D44）：平铺几十个配置项时，管理员根本认不出
 * 哪些属于同一块功能。
 */
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { DataState } from "@/components/data-state";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { FormDialog } from "@/components/form/form-dialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { ConfigOriginBadge } from "../components/ConfigOriginBadge";
import { ConfigValueEditor } from "../components/ConfigValueEditor";
import { useConfigList, useResetConfig, useSetConfig } from "../hooks/use-configs";
import { SYSTEM_PERMISSIONS } from "../permissions";
import {
  CONFIG_VALUE_TYPES,
  SENSITIVE_MASK,
  VAULT_REFERENCE_PREFIX,
  type ConfigValueType,
  type SystemConfig,
} from "../types";

const configSchema = z.object({
  value: z.string().min(1, "请填写配置值").max(4096, "配置值不能超过 4096 个字符"),
  description: z.string().max(512, "说明不能超过 512 个字符"),
});

type ConfigFormValues = z.infer<typeof configSchema>;

const createConfigSchema = z.object({
  key: z
    .string()
    .trim()
    .min(3, "配置键至少 3 个字符")
    .max(128, "配置键不能超过 128 个字符")
    .regex(
      /^[a-z][a-z0-9.-]{2,127}$/,
      "配置键须以小写字母开头，长度为 3–128 位，仅含小写字母、数字、点或连字符",
    ),
  valueType: z.enum(CONFIG_VALUE_TYPES),
  value: z.string().min(1, "请填写配置值").max(4096, "配置值不能超过 4096 个字符"),
  description: z.string().max(512, "说明不能超过 512 个字符"),
});

type CreateConfigFormValues = z.infer<typeof createConfigSchema>;

/** 一个命名空间下的配置项。 */
interface ConfigGroup {
  namespace: string;
  configs: SystemConfig[];
}

/** 按第一个点号切出命名空间（`storage.upload.max-size` → `storage`）。 */
function groupByNamespace(configs: SystemConfig[]): ConfigGroup[] {
  const buckets = new Map<string, SystemConfig[]>();
  for (const config of configs) {
    const separator = config.key.indexOf(".");
    const namespace = separator === -1 ? "其他" : config.key.slice(0, separator);
    const bucket = buckets.get(namespace);
    if (bucket) {
      bucket.push(config);
    } else {
      buckets.set(namespace, [config]);
    }
  }
  return [...buckets.entries()]
    .map(([namespace, items]) => ({
      namespace,
      configs: [...items].sort((a, b) => a.key.localeCompare(b.key)),
    }))
    .sort((a, b) => a.namespace.localeCompare(b.namespace, "zh-CN"));
}

/** 生效值展示：敏感项只显示掩码，完全未配置时明确说「未配置」而不是空白。 */
function displayValue(config: SystemConfig): string {
  if (config.sensitive) {
    return SENSITIVE_MASK;
  }
  return config.value ? config.value : "未配置";
}

function ConfigFormDialog({
  config,
  onOpenChange,
  onReset,
}: {
  config: SystemConfig;
  onOpenChange: (open: boolean) => void;
  /** 请求恢复默认：关闭本弹窗并打开确认框。 */
  onReset: () => void;
}) {
  const setConfig = useSetConfig();
  // 敏感项读取拿到的是掩码，不能把掩码原样提交；留空并提示填 vault:// 引用。
  const initialValue = config.sensitive
    ? ""
    : (config.value ?? (config.valueType === "BOOLEAN" ? "true" : ""));

  const schema = config.sensitive
    ? configSchema.refine((values) => values.value.startsWith(VAULT_REFERENCE_PREFIX), {
        message: `敏感配置只接受 ${VAULT_REFERENCE_PREFIX} 引用，明文会被后端拒绝`,
        path: ["value"],
      })
    : configSchema;

  return (
    <FormDialog<ConfigFormValues>
      open
      onOpenChange={onOpenChange}
      title={`配置 ${config.key}`}
      description={config.editable ? undefined : "该参数仅支持配置文件注入，不可编辑。"}
      schema={schema}
      defaultValues={{ value: initialValue, description: config.description ?? "" }}
      submitText={config.editable ? "保存" : "关闭"}
      submitting={setConfig.isPending}
      error={setConfig.error}
      onSubmit={(values) => {
        if (!config.editable) {
          onOpenChange(false);
          return;
        }
        setConfig.mutate(
          {
            key: config.key,
            payload: {
              value: values.value,
              valueType: config.valueType,
              description: values.description.trim() || undefined,
            },
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <dl className="grid grid-cols-2 gap-3 text-sm">
            <div>
              <dt className="text-xs text-muted-foreground">来源</dt>
              <dd className="pt-1">
                <ConfigOriginBadge origin={config.origin} />
              </dd>
            </div>
            <div>
              <dt className="text-xs text-muted-foreground">值类型</dt>
              <dd className="pt-1 font-mono text-xs">{config.valueType}</dd>
            </div>
            <div className="col-span-2">
              <dt className="text-xs text-muted-foreground">当前继承的平台默认值</dt>
              <dd className="pt-1 font-mono text-xs break-all">
                {config.sensitive
                  ? `${SENSITIVE_MASK}（敏感项不回显真实值）`
                  : (config.platformValue ?? "平台未定义该参数")}
              </dd>
            </div>
          </dl>

          <div className="space-y-2">
            <Label htmlFor="system-config-value">
              {config.origin === "TENANT" ? "租户值" : "配置值"}
            </Label>
            <ConfigValueEditor
              id="system-config-value"
              valueType={config.valueType}
              value={form.watch("value")}
              onChange={(value) => form.setValue("value", value, { shouldValidate: false })}
              disabled={!config.editable}
              sensitive={config.sensitive}
            />
            {form.formState.errors.value ? (
              <p className="text-xs text-destructive">{form.formState.errors.value.message}</p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="system-config-description">说明</Label>
            <Input
              id="system-config-description"
              placeholder="可空"
              {...form.register("description")}
            />
            {form.formState.errors.description ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.description.message}
              </p>
            ) : null}
          </div>

          {config.origin === "TENANT" && config.editable ? (
            <div className="flex justify-end">
              <Button type="button" variant="outline" size="sm" onClick={onReset}>
                恢复默认
              </Button>
            </div>
          ) : null}
        </>
      )}
    </FormDialog>
  );
}

function CreateConfigDialog({ onOpenChange }: { onOpenChange: (open: boolean) => void }) {
  const setConfig = useSetConfig();
  return (
    <FormDialog<CreateConfigFormValues>
      open
      onOpenChange={onOpenChange}
      title="新建系统参数"
      schema={createConfigSchema}
      defaultValues={{ key: "", valueType: "STRING", value: "", description: "" }}
      submitText="创建"
      submitting={setConfig.isPending}
      error={setConfig.error}
      onSubmit={(values) => {
        setConfig.mutate(
          {
            key: values.key.trim(),
            payload: {
              value: values.value,
              valueType: values.valueType,
              description: values.description.trim() || undefined,
            },
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="create-config-key">配置键 *</Label>
            <Input
              id="create-config-key"
              placeholder="例如 storage.upload.max-size"
              className="font-mono text-xs"
              {...form.register("key")}
            />
            {form.formState.errors.key ? (
              <p className="text-xs text-destructive">{form.formState.errors.key.message}</p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="create-config-type">值类型</Label>
            <Select
              value={form.watch("valueType")}
              onValueChange={(value) => {
                const nextType = value as ConfigValueType;
                form.setValue("valueType", nextType);
                if (nextType === "BOOLEAN" && form.getValues("value") === "") {
                  form.setValue("value", "true");
                }
              }}
            >
              <SelectTrigger id="create-config-type" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {CONFIG_VALUE_TYPES.map((type) => (
                  <SelectItem key={type} value={type}>
                    {type}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          <div className="space-y-2">
            <Label htmlFor="create-config-value">配置值 *</Label>
            <ConfigValueEditor
              id="create-config-value"
              valueType={form.watch("valueType")}
              value={form.watch("value")}
              onChange={(value) => form.setValue("value", value, { shouldValidate: false })}
              disabled={false}
              sensitive={false}
            />
            {form.formState.errors.value ? (
              <p className="text-xs text-destructive">{form.formState.errors.value.message}</p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="create-config-desc">说明</Label>
            <Input
              id="create-config-desc"
              placeholder="可选说明"
              {...form.register("description")}
            />
          </div>
        </>
      )}
    </FormDialog>
  );
}

export function ConfigPage() {
  const [prefix, setPrefix] = useState("");
  const [createOpen, setCreateOpen] = useState(false);
  const [editing, setEditing] = useState<SystemConfig | null>(null);
  const [resetting, setResetting] = useState<SystemConfig | null>(null);

  const { data, isLoading, error, refetch } = useConfigList(prefix.trim() || undefined);
  const resetConfig = useResetConfig();

  const configs = data ?? [];
  const groups = groupByNamespace(configs);

  const columns: DataTableColumn<SystemConfig>[] = [
    {
      key: "key",
      header: "配置键",
      className: "font-mono text-xs",
      cell: (row) => (
        <span className="flex items-center gap-2">
          <span className="break-all">{row.key}</span>
          {row.sensitive ? <Badge variant="secondary">敏感</Badge> : null}
          {row.editable ? null : <Badge variant="outline">只读</Badge>}
        </span>
      ),
    },
    {
      key: "value",
      header: "值",
      cell: (row) => (
        <div className="space-y-0.5">
          <p className="font-mono text-xs break-all">{displayValue(row)}</p>
          {row.origin === "TENANT" && row.platformValue ? (
            <p className="font-mono text-xs text-muted-foreground">
              平台默认：{row.sensitive ? SENSITIVE_MASK : row.platformValue}
            </p>
          ) : null}
        </div>
      ),
    },
    {
      key: "origin",
      header: "来源",
      headClassName: "w-28",
      cell: (row) => <ConfigOriginBadge origin={row.origin} />,
    },
    {
      key: "valueType",
      header: "类型",
      headClassName: "w-24",
      className: "font-mono text-xs text-muted-foreground",
      cell: (row) => row.valueType,
    },
    {
      key: "description",
      header: "说明",
      className: "text-sm text-muted-foreground",
      cell: (row) => row.description ?? "—",
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-44 text-right",
      className: "text-right",
      cell: (row) => (
        <Can permission={SYSTEM_PERMISSIONS.CONFIG_MANAGE}>
          <div className="flex justify-end gap-1">
            <Button variant="ghost" size="sm" onClick={() => setEditing(row)}>
              编辑
            </Button>
            {row.origin === "TENANT" && row.editable ? (
              <Button variant="ghost" size="sm" onClick={() => setResetting(row)}>
                恢复默认
              </Button>
            ) : null}
          </div>
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="text-xl font-semibold tracking-tight">系统参数</h1>
        <Can permission={SYSTEM_PERMISSIONS.CONFIG_MANAGE}>
          <Button onClick={() => setCreateOpen(true)}>新建参数</Button>
        </Can>
      </div>

      <div className="flex items-center gap-3">
        <Input
          placeholder="按键前缀过滤，如 storage."
          value={prefix}
          onChange={(event) => setPrefix(event.target.value)}
          className="max-w-64 font-mono text-xs"
        />
        {prefix ? (
          <Button variant="ghost" size="sm" onClick={() => setPrefix("")}>
            重置
          </Button>
        ) : null}
      </div>

      <DataState
        loading={isLoading}
        error={error}
        empty={configs.length === 0}
        emptyText="该范围下还没有配置项。"
        onRetry={() => void refetch()}
      >
        <div className="space-y-4">
          {groups.map((group) => (
            <Card key={group.namespace}>
              <CardHeader>
                <CardTitle className="text-sm">
                  <span className="font-mono">{group.namespace}</span>
                  <span className="pl-2 text-xs font-normal text-muted-foreground">
                    {group.configs.length} 项
                  </span>
                </CardTitle>
              </CardHeader>
              <CardContent>
                <DataTable
                  columns={columns}
                  rows={group.configs}
                  rowKey={(row) => row.key}
                  emptyText="该范围下还没有配置项。"
                />
              </CardContent>
            </Card>
          ))}
        </div>
      </DataState>

      {createOpen ? (
        <CreateConfigDialog
          onOpenChange={(open) => {
            if (!open) {
              setCreateOpen(false);
            }
          }}
        />
      ) : null}

      {editing ? (
        <ConfigFormDialog
          key={editing.key}
          config={editing}
          onOpenChange={(open) => {
            if (!open) {
              setEditing(null);
            }
          }}
          onReset={() => {
            setResetting(editing);
            setEditing(null);
          }}
        />
      ) : null}

      <ConfirmDialog
        open={resetting !== null}
        onOpenChange={(open) => {
          if (!open) {
            resetConfig.reset();
            setResetting(null);
          }
        }}
        title="恢复默认"
        description={`「${resetting?.key ?? ""}」将删除租户级覆盖，回落到平台默认值 ${
          resetting?.platformValue ?? "（平台未定义）"
        }。删除后该参数重新变为「继承」状态，而不是被写入平台值。`}
        confirmText="恢复默认"
        submitting={resetConfig.isPending}
        error={resetConfig.error}
        onConfirm={() => {
          if (resetting) {
            resetConfig.mutate(resetting.key, { onSuccess: () => setResetting(null) });
          }
        }}
      />
    </div>
  );
}
