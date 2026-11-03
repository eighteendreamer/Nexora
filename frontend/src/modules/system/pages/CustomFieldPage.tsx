/**
 * 自定义字段 `/system/custom-fields`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.6：按 `entityType` 分组展示。
 *
 * <p>两个不能省的点：
 *
 * 1. **删除字段定义必须先看影响行数**（后端决策 D43）：删除会连带删除该字段的
 *    所有取值（外键 CASCADE）。确认框在打开时调
 *    `GET /custom-fields/{id}/impact`，写明「该字段已有 N 条取值，删除后一并丢失」；
 *    评估未完成或失败时**禁止确认**——拿不到行数就不该让人删；
 * 2. **本页只管定义，不管取值语义**：`user` / `department` 类型的值是否是本租户的
 *    有效对象，由使用方业务模块负责校验（决策 D14）。
 *
 * <p>字段类型决定附加控件：`select` / `multi_select` 给选项编辑器，
 * `number` / `decimal` 给范围校验，见 {@link FieldTypeEditor}。
 */
import { useState, type ReactNode } from "react";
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
import { Switch } from "@/components/ui/switch";
import { ApiError } from "@/lib/api-client";

import { FieldTypeEditor } from "../components/FieldTypeEditor";
import {
  useCreateCustomField,
  useCustomFieldGroups,
  useCustomFieldImpact,
  useDeleteCustomField,
  useUpdateCustomField,
} from "../hooks/use-custom-fields";
import { SYSTEM_PERMISSIONS } from "../permissions";
import {
  CUSTOM_FIELD_ENTITY_TYPES,
  FIELD_TYPE_LABELS,
  FIELD_TYPES,
  NUMERIC_FIELD_TYPES,
  OPTION_FIELD_TYPES,
  type CustomFieldDefinition,
  type CustomFieldOption,
  type CustomFieldType,
  type CustomFieldValidation,
  type ValidationDraft,
} from "../types";

const fieldSchema = z.object({
  entityType: z.string().min(1, "请选择业务对象类型").max(64, "不能超过 64 个字符"),
  code: z.string().regex(/^[a-z][a-z0-9_]{1,63}$/, "小写字母开头，由小写字母、数字与下划线组成"),
  label: z.string().min(1, "请填写字段展示名").max(64, "展示名不能超过 64 个字符"),
  fieldType: z.enum(FIELD_TYPES),
  required: z.boolean(),
  defaultValue: z.string().max(512, "默认值不能超过 512 个字符"),
  sortOrder: z.string().regex(/^-?\d+$/, "排序号必须是整数"),
  enabled: z.boolean(),
});

type FieldFormValues = z.infer<typeof fieldSchema>;

function toValidationDraft(validation: CustomFieldValidation | null): ValidationDraft {
  return {
    min: validation?.min === undefined ? "" : String(validation.min),
    max: validation?.max === undefined ? "" : String(validation.max),
  };
}

/** 编辑态（字符串）→ 提交态（数字）；两端都空时返回 null，不写一个空对象进去。 */
function fromValidationDraft(draft: ValidationDraft): CustomFieldValidation | null {
  const validation: CustomFieldValidation = {};
  const min = Number(draft.min.trim());
  const max = Number(draft.max.trim());
  if (draft.min.trim() !== "" && Number.isFinite(min)) {
    validation.min = min;
  }
  if (draft.max.trim() !== "" && Number.isFinite(max)) {
    validation.max = max;
  }
  return Object.keys(validation).length === 0 ? null : validation;
}

function FieldFormDialog({
  open,
  onOpenChange,
  definition,
  defaultEntityType,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 编辑时传入。 */
  definition?: CustomFieldDefinition | null;
  /** 新建时的默认业务对象类型。 */
  defaultEntityType: string;
}) {
  const isEdit = Boolean(definition);
  const createField = useCreateCustomField();
  const updateField = useUpdateCustomField();
  const mutation = isEdit ? updateField : createField;

  // 选项与范围校验是结构化数据，不放进 RHF 的字符串字段里；
  // 弹窗按字段 key 重新挂载，因此这里的初始化只需考虑当前字段。
  const [options, setOptions] = useState<CustomFieldOption[]>(definition?.options ?? []);
  const [validation, setValidation] = useState<ValidationDraft>(
    toValidationDraft(definition?.validation ?? null),
  );
  const [localError, setLocalError] = useState<string | null>(null);

  return (
    <FormDialog<FieldFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "修改自定义字段" : "新建自定义字段"}
      description="字段取值由各业务模块负责校验，本页只管定义；编码与字段类型创建后不可修改。"
      schema={fieldSchema}
      defaultValues={{
        entityType: definition?.entityType ?? defaultEntityType,
        code: definition?.code ?? "",
        label: definition?.label ?? "",
        fieldType: definition?.fieldType ?? "string",
        required: definition?.required ?? false,
        defaultValue: definition?.defaultValue ?? "",
        sortOrder: String(definition?.sortOrder ?? 10),
        enabled: definition?.enabled ?? true,
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        setLocalError(null);
        const needsOptions = OPTION_FIELD_TYPES.includes(values.fieldType);
        const cleanedOptions = options
          .map((option) => ({ label: option.label.trim(), value: option.value.trim() }))
          .filter((option) => option.label !== "" || option.value !== "");
        if (needsOptions && cleanedOptions.length === 0) {
          setLocalError("单选 / 多选字段必须至少有一个选项。");
          return;
        }
        if (cleanedOptions.some((option) => option.label === "" || option.value === "")) {
          setLocalError("选项的文案与值都不能为空。");
          return;
        }

        const payload = {
          label: values.label,
          required: values.required,
          defaultValue: values.defaultValue.trim() || undefined,
          options: needsOptions ? cleanedOptions : null,
          validation: NUMERIC_FIELD_TYPES.includes(values.fieldType)
            ? fromValidationDraft(validation)
            : null,
          sortOrder: Number(values.sortOrder),
          enabled: values.enabled,
        };

        if (isEdit && definition) {
          updateField.mutate(
            { fieldId: definition.id, payload },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        createField.mutate(
          {
            entityType: values.entityType,
            code: values.code,
            fieldType: values.fieldType,
            ...payload,
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="custom-field-entity">业务对象类型</Label>
              <Select
                value={form.watch("entityType")}
                onValueChange={(value) => form.setValue("entityType", value)}
                disabled={isEdit}
              >
                <SelectTrigger id="custom-field-entity">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {CUSTOM_FIELD_ENTITY_TYPES.map((entityType) => (
                    <SelectItem key={entityType} value={entityType}>
                      {entityType}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-2">
              <Label htmlFor="custom-field-code">字段编码</Label>
              <Input
                id="custom-field-code"
                placeholder="budget"
                disabled={isEdit}
                className="font-mono text-xs"
                {...form.register("code")}
              />
              {form.formState.errors.code ? (
                <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
              ) : null}
            </div>
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="custom-field-label">展示名</Label>
              <Input id="custom-field-label" placeholder="预算" {...form.register("label")} />
              {form.formState.errors.label ? (
                <p className="text-xs text-destructive">{form.formState.errors.label.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="custom-field-type">字段类型</Label>
              <Select
                value={form.watch("fieldType")}
                onValueChange={(value) => form.setValue("fieldType", value as CustomFieldType)}
                disabled={isEdit}
              >
                <SelectTrigger id="custom-field-type">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {FIELD_TYPES.map((fieldType) => (
                    <SelectItem key={fieldType} value={fieldType}>
                      {FIELD_TYPE_LABELS[fieldType]}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              <p className="text-xs text-muted-foreground">
                换类型需要新建一个字段并把取值迁过去，因此类型不可修改
              </p>
            </div>
          </div>

          <FieldTypeEditor
            fieldType={form.watch("fieldType")}
            options={options}
            onOptionsChange={setOptions}
            validation={validation}
            onValidationChange={setValidation}
          />

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="custom-field-default">默认值</Label>
              <Input
                id="custom-field-default"
                placeholder="可空"
                className="font-mono text-xs"
                {...form.register("defaultValue")}
              />
              {form.formState.errors.defaultValue ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.defaultValue.message}
                </p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="custom-field-sort">排序值</Label>
              <Input
                id="custom-field-sort"
                inputMode="numeric"
                placeholder="越小越靠前"
                {...form.register("sortOrder")}
              />
              {form.formState.errors.sortOrder ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.sortOrder.message}
                </p>
              ) : null}
            </div>
          </div>

          <div className="flex items-center gap-6">
            <div className="flex items-center gap-3">
              <Switch
                id="custom-field-required"
                checked={form.watch("required")}
                onCheckedChange={(checked) => form.setValue("required", checked)}
              />
              <Label htmlFor="custom-field-required">必填</Label>
            </div>
            <div className="flex items-center gap-3">
              <Switch
                id="custom-field-enabled"
                checked={form.watch("enabled")}
                onCheckedChange={(checked) => form.setValue("enabled", checked)}
              />
              <Label htmlFor="custom-field-enabled">启用</Label>
            </div>
          </div>

          {localError ? <p className="text-sm text-destructive">{localError}</p> : null}
        </>
      )}
    </FormDialog>
  );
}

/**
 * 删除字段定义的确认框。
 *
 * 打开时先取影响行数：拿不到就**不允许确认**——比让管理员在不知情的情况下
 * 删掉 128 条取值要好得多。
 */
function DeleteFieldDialog({
  definition,
  onOpenChange,
}: {
  definition: CustomFieldDefinition | null;
  onOpenChange: (open: boolean) => void;
}) {
  const impact = useCustomFieldImpact(definition?.id ?? null, definition !== null);
  const deleteField = useDeleteCustomField();
  const impactError = impact.error instanceof ApiError ? impact.error : undefined;

  let description: ReactNode;
  if (impact.isLoading) {
    description = "正在统计该字段的取值条数…";
  } else if (impactError) {
    description = `影响评估失败（${impactError.code}），无法确认会丢多少数据，因此禁止删除。请稍后重试。`;
  } else if (impact.data) {
    description = `该字段已有 ${impact.data.valueCount} 条取值，删除后一并丢失。此操作不可撤销。`;
  } else {
    description = "删除字段定义会连带删除该字段的所有取值。";
  }

  return (
    <ConfirmDialog
      open={definition !== null}
      onOpenChange={onOpenChange}
      title="删除自定义字段"
      description={description}
      destructive
      confirmText="确认删除"
      submitting={impact.isLoading || impact.isError || deleteField.isPending}
      error={deleteField.error}
      onConfirm={() => {
        if (definition) {
          deleteField.mutate(definition.id, { onSuccess: () => onOpenChange(false) });
        }
      }}
    />
  );
}

type DialogState =
  | { kind: "create"; entityType: string }
  | { kind: "edit"; definition: CustomFieldDefinition }
  | { kind: "delete"; definition: CustomFieldDefinition }
  | null;

export function CustomFieldPage() {
  const { groups, isLoading, error, refetch } = useCustomFieldGroups(CUSTOM_FIELD_ENTITY_TYPES);
  const updateField = useUpdateCustomField();
  const [dialog, setDialog] = useState<DialogState>(null);

  const total = groups.reduce((sum, group) => sum + group.definitions.length, 0);

  const columns: DataTableColumn<CustomFieldDefinition>[] = [
    {
      key: "code",
      header: "字段编码",
      className: "font-mono text-xs",
      cell: (row) => row.code,
    },
    { key: "label", header: "展示名", cell: (row) => row.label },
    {
      key: "fieldType",
      header: "类型",
      headClassName: "w-24",
      cell: (row) => <Badge variant="outline">{FIELD_TYPE_LABELS[row.fieldType]}</Badge>,
    },
    {
      key: "required",
      header: "必填",
      headClassName: "w-20",
      className: "text-sm text-muted-foreground",
      cell: (row) => (row.required ? "是" : "否"),
    },
    {
      key: "defaultValue",
      header: "默认值",
      className: "font-mono text-xs text-muted-foreground",
      cell: (row) => row.defaultValue ?? "—",
    },
    {
      key: "options",
      header: "选项 / 校验",
      className: "text-xs text-muted-foreground",
      cell: (row) => {
        if (row.options && row.options.length > 0) {
          return `${row.options.length} 个选项`;
        }
        if (row.validation) {
          const { min, max } = row.validation;
          return `范围 ${min ?? "-∞"} ~ ${max ?? "+∞"}`;
        }
        return "—";
      },
    },
    {
      key: "sortOrder",
      header: "排序",
      headClassName: "w-16",
      cell: (row) => row.sortOrder,
    },
    {
      key: "enabled",
      header: "状态",
      headClassName: "w-24",
      cell: (row) => (
        <Can
          permission={SYSTEM_PERMISSIONS.CUSTOM_FIELD_MANAGE}
          fallback={
            <Badge variant={row.enabled ? "default" : "secondary"}>
              {row.enabled ? "启用" : "停用"}
            </Badge>
          }
        >
          <Switch
            aria-label={`字段 ${row.code} 启用状态`}
            checked={row.enabled}
            disabled={updateField.isPending && updateField.variables?.fieldId === row.id}
            onCheckedChange={(checked) =>
              updateField.mutate({ fieldId: row.id, payload: { enabled: checked } })
            }
          />
        </Can>
      ),
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-32 text-right",
      className: "text-right",
      cell: (row) => (
        <Can permission={SYSTEM_PERMISSIONS.CUSTOM_FIELD_MANAGE}>
          <div className="flex justify-end gap-1">
            <Button
              variant="ghost"
              size="sm"
              onClick={() => setDialog({ kind: "edit", definition: row })}
            >
              编辑
            </Button>
            <Button
              variant="ghost"
              size="sm"
              className="text-destructive"
              onClick={() => setDialog({ kind: "delete", definition: row })}
            >
              删除
            </Button>
          </div>
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">自定义字段</h1>
          <p className="text-sm text-muted-foreground">
            按业务对象类型分组；字段取值由各业务模块负责校验，本页只管定义
          </p>
        </div>
        <Can permission={SYSTEM_PERMISSIONS.CUSTOM_FIELD_MANAGE}>
          <Button
            onClick={() =>
              setDialog({ kind: "create", entityType: CUSTOM_FIELD_ENTITY_TYPES[0] ?? "" })
            }
          >
            新建字段
          </Button>
        </Can>
      </div>

      <DataState
        loading={isLoading}
        error={error}
        empty={total === 0}
        emptyText="该对象还没有自定义字段。"
        emptyAction={
          <Can permission={SYSTEM_PERMISSIONS.CUSTOM_FIELD_MANAGE}>
            <Button
              size="sm"
              onClick={() =>
                setDialog({ kind: "create", entityType: CUSTOM_FIELD_ENTITY_TYPES[0] ?? "" })
              }
            >
              新建字段
            </Button>
          </Can>
        }
        onRetry={refetch}
      >
        <div className="space-y-4">
          {groups
            .filter((group) => group.definitions.length > 0)
            .map((group) => (
              <Card key={group.entityType}>
                <CardHeader>
                  <CardTitle className="flex items-center justify-between text-sm">
                    <span className="flex items-center gap-2">
                      <span className="font-mono">{group.entityType}</span>
                      <span className="text-xs font-normal text-muted-foreground">
                        {group.definitions.length} 个字段
                      </span>
                    </span>
                    <Can permission={SYSTEM_PERMISSIONS.CUSTOM_FIELD_MANAGE}>
                      <Button
                        variant="outline"
                        size="sm"
                        onClick={() => setDialog({ kind: "create", entityType: group.entityType })}
                      >
                        新建字段
                      </Button>
                    </Can>
                  </CardTitle>
                </CardHeader>
                <CardContent>
                  <DataTable
                    columns={columns}
                    rows={group.definitions}
                    rowKey={(row) => row.id}
                    emptyText="该对象还没有自定义字段。"
                  />
                </CardContent>
              </Card>
            ))}
        </div>
      </DataState>

      {dialog?.kind === "create" ? (
        <FieldFormDialog
          key={`create-${dialog.entityType}`}
          open
          onOpenChange={(open) => {
            if (!open) {
              setDialog(null);
            }
          }}
          defaultEntityType={dialog.entityType}
        />
      ) : null}

      {dialog?.kind === "edit" ? (
        <FieldFormDialog
          key={`edit-${dialog.definition.id}`}
          open
          onOpenChange={(open) => {
            if (!open) {
              setDialog(null);
            }
          }}
          defaultEntityType={dialog.definition.entityType}
          definition={dialog.definition}
        />
      ) : null}

      <DeleteFieldDialog
        definition={dialog?.kind === "delete" ? dialog.definition : null}
        onOpenChange={(open) => {
          if (!open) {
            setDialog(null);
          }
        }}
      />
    </div>
  );
}
