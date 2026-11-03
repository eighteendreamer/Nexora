/**
 * 字典 `/system/dictionaries`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.5：左字典类型、右字典项。
 *
 * - 内置字典类型带标记且**不提供删除**（后端会返回 `SYS_DICTIONARY_BUILT_IN_IMMUTABLE`）；
 * - 删除字典类型会连带删除其所有字典项（外键 CASCADE），走二次确认并写明后果；
 * - 字典项支持排序与启用 / 停用。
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
import { Switch } from "@/components/ui/switch";
import { cn } from "@/lib/utils";

import {
  useCreateDictionaryItem,
  useCreateDictionaryType,
  useDeleteDictionaryItem,
  useDeleteDictionaryType,
  useDictionaryItems,
  useDictionaryTypes,
  useUpdateDictionaryItem,
  useUpdateDictionaryType,
} from "../hooks/use-dictionaries";
import { SYSTEM_PERMISSIONS } from "../permissions";
import type { DictionaryItem, DictionaryType } from "../types";

const typeSchema = z.object({
  code: z.string().regex(/^[A-Z][A-Z0-9_]{1,63}$/, "大写字母开头，由大写字母、数字与下划线组成"),
  name: z.string().min(1, "请填写字典名称").max(64, "名称不能超过 64 个字符"),
  description: z.string().max(512, "说明不能超过 512 个字符"),
});

type TypeFormValues = z.infer<typeof typeSchema>;

const itemSchema = z.object({
  code: z.string().min(1, "请填写字典项编码").max(64, "编码不能超过 64 个字符"),
  label: z.string().min(1, "请填写展示文案").max(64, "文案不能超过 64 个字符"),
  value: z.string().max(255, "取值不能超过 255 个字符"),
  sortOrder: z.string().regex(/^-?\d+$/, "排序号必须是整数"),
  enabled: z.boolean(),
});

type ItemFormValues = z.infer<typeof itemSchema>;

function DictionaryTypeFormDialog({
  open,
  onOpenChange,
  dictionaryType,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 编辑时传入。 */
  dictionaryType?: DictionaryType | null;
}) {
  const isEdit = Boolean(dictionaryType);
  const createType = useCreateDictionaryType();
  const updateType = useUpdateDictionaryType();
  const mutation = isEdit ? updateType : createType;

  return (
    <FormDialog<TypeFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "修改字典类型" : "新建字典类型"}
      description={
        isEdit
          ? "字典编码不可修改：它是各模块引用下拉项的稳定标识。"
          : "字典编码创建后不可修改，请谨慎填写。"
      }
      schema={typeSchema}
      defaultValues={{
        code: dictionaryType?.code ?? "",
        name: dictionaryType?.name ?? "",
        description: dictionaryType?.description ?? "",
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        if (isEdit && dictionaryType) {
          updateType.mutate(
            {
              typeId: dictionaryType.id,
              payload: {
                name: values.name,
                description: values.description.trim() || undefined,
              },
            },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        createType.mutate(
          {
            code: values.code,
            name: values.name,
            description: values.description.trim() || undefined,
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="dictionary-type-code">字典编码</Label>
              <Input
                id="dictionary-type-code"
                placeholder="PROJECT_STATUS"
                disabled={isEdit}
                className="font-mono text-xs"
                {...form.register("code")}
              />
              {form.formState.errors.code ? (
                <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="dictionary-type-name">字典名称</Label>
              <Input id="dictionary-type-name" placeholder="项目状态" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor="dictionary-type-description">说明</Label>
            <Input
              id="dictionary-type-description"
              placeholder="可空"
              {...form.register("description")}
            />
          </div>
        </>
      )}
    </FormDialog>
  );
}

function DictionaryItemFormDialog({
  open,
  onOpenChange,
  typeId,
  item,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  typeId: number;
  /** 编辑时传入。 */
  item?: DictionaryItem | null;
}) {
  const isEdit = Boolean(item);
  const createItem = useCreateDictionaryItem();
  const updateItem = useUpdateDictionaryItem();
  const mutation = isEdit ? updateItem : createItem;

  return (
    <FormDialog<ItemFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "修改字典项" : "新建字典项"}
      description={isEdit ? "字典项编码不可修改。" : undefined}
      schema={itemSchema}
      defaultValues={{
        code: item?.code ?? "",
        label: item?.label ?? "",
        value: item?.value ?? "",
        sortOrder: String(item?.sortOrder ?? 10),
        enabled: item?.enabled ?? true,
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        const sortOrder = Number(values.sortOrder);
        if (isEdit && item) {
          updateItem.mutate(
            {
              typeId,
              itemId: item.id,
              payload: {
                label: values.label,
                value: values.value,
                sortOrder,
                enabled: values.enabled,
              },
            },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        createItem.mutate(
          {
            typeId,
            payload: {
              code: values.code,
              label: values.label,
              value: values.value || undefined,
              sortOrder,
              enabled: values.enabled,
            },
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="dictionary-item-code">项编码</Label>
              <Input
                id="dictionary-item-code"
                placeholder="IN_PROGRESS"
                disabled={isEdit}
                className="font-mono text-xs"
                {...form.register("code")}
              />
              {form.formState.errors.code ? (
                <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="dictionary-item-label">展示文案</Label>
              <Input id="dictionary-item-label" placeholder="进行中" {...form.register("label")} />
              {form.formState.errors.label ? (
                <p className="text-xs text-destructive">{form.formState.errors.label.message}</p>
              ) : null}
            </div>
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="dictionary-item-value">取值</Label>
              <Input
                id="dictionary-item-value"
                placeholder="可空，留空则与编码一致"
                className="font-mono text-xs"
                {...form.register("value")}
              />
              {form.formState.errors.value ? (
                <p className="text-xs text-destructive">{form.formState.errors.value.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="dictionary-item-sort">排序值</Label>
              <Input
                id="dictionary-item-sort"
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

          <div className="flex items-center gap-3">
            <Switch
              id="dictionary-item-enabled"
              checked={form.watch("enabled")}
              onCheckedChange={(checked) => form.setValue("enabled", checked)}
            />
            <Label htmlFor="dictionary-item-enabled">启用</Label>
          </div>
        </>
      )}
    </FormDialog>
  );
}

type TypeDialogState =
  | { kind: "create" }
  | { kind: "edit"; dictionaryType: DictionaryType }
  | { kind: "delete"; dictionaryType: DictionaryType }
  | null;

type ItemDialogState =
  | { kind: "create" }
  | { kind: "edit"; item: DictionaryItem }
  | { kind: "delete"; item: DictionaryItem }
  | null;

export function DictionaryPage() {
  const typesQuery = useDictionaryTypes();
  const [selectedTypeId, setSelectedTypeId] = useState<number | null>(null);
  const [typeDialog, setTypeDialog] = useState<TypeDialogState>(null);
  const [itemDialog, setItemDialog] = useState<ItemDialogState>(null);

  const types = typesQuery.data ?? [];
  // 未选中或选中的类型已被删除时，回落到第一个类型——避免右侧长期空白。
  const selectedType = types.find((item) => item.id === selectedTypeId) ?? types[0] ?? null;

  const itemsQuery = useDictionaryItems(selectedType?.id ?? null);
  const deleteType = useDeleteDictionaryType();
  const updateItem = useUpdateDictionaryItem();
  const deleteItem = useDeleteDictionaryItem();

  const items = itemsQuery.data ?? [];

  const itemColumns: DataTableColumn<DictionaryItem>[] = [
    {
      key: "code",
      header: "项编码",
      className: "font-mono text-xs",
      cell: (row) => row.code,
    },
    { key: "label", header: "展示文案", cell: (row) => row.label },
    {
      key: "value",
      header: "取值",
      className: "font-mono text-xs text-muted-foreground",
      cell: (row) => row.value ?? "—",
    },
    {
      key: "sortOrder",
      header: "排序",
      headClassName: "w-20",
      cell: (row) => row.sortOrder,
    },
    {
      key: "enabled",
      header: "状态",
      headClassName: "w-24",
      cell: (row) => (
        <Can
          permission={SYSTEM_PERMISSIONS.DICTIONARY_MANAGE}
          fallback={
            <Badge variant={row.enabled ? "default" : "secondary"}>
              {row.enabled ? "启用" : "停用"}
            </Badge>
          }
        >
          <div className="flex items-center gap-2">
            <Switch
              aria-label={`字典项 ${row.code} 启用状态`}
              checked={row.enabled}
              disabled={updateItem.isPending && updateItem.variables?.itemId === row.id}
              onCheckedChange={(checked) => {
                if (selectedType) {
                  updateItem.mutate({
                    typeId: selectedType.id,
                    itemId: row.id,
                    payload: { enabled: checked },
                  });
                }
              }}
            />
            <span className="text-xs text-muted-foreground">{row.enabled ? "启用" : "停用"}</span>
          </div>
        </Can>
      ),
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-32 text-right",
      className: "text-right",
      cell: (row) => (
        <Can permission={SYSTEM_PERMISSIONS.DICTIONARY_MANAGE}>
          <div className="flex justify-end gap-1">
            <Button
              variant="ghost"
              size="sm"
              onClick={() => setItemDialog({ kind: "edit", item: row })}
            >
              编辑
            </Button>
            <Button
              variant="ghost"
              size="sm"
              className="text-destructive"
              onClick={() => setItemDialog({ kind: "delete", item: row })}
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
          <h1 className="text-xl font-semibold tracking-tight">字典</h1>
          <p className="text-sm text-muted-foreground">
            字典为各业务模块提供统一的下拉项来源；编码创建后不可修改
          </p>
        </div>
        <Can permission={SYSTEM_PERMISSIONS.DICTIONARY_MANAGE}>
          <Button onClick={() => setTypeDialog({ kind: "create" })}>新建字典类型</Button>
        </Can>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-[minmax(280px,340px)_1fr]">
        <Card>
          <CardHeader>
            <CardTitle className="text-sm">字典类型</CardTitle>
          </CardHeader>
          <CardContent>
            <DataState
              loading={typesQuery.isLoading}
              error={typesQuery.error}
              empty={types.length === 0}
              emptyText="还没有字典类型。"
              emptyAction={
                <Can permission={SYSTEM_PERMISSIONS.DICTIONARY_MANAGE}>
                  <Button size="sm" onClick={() => setTypeDialog({ kind: "create" })}>
                    新建字典类型
                  </Button>
                </Can>
              }
              onRetry={() => void typesQuery.refetch()}
              skeletonRows={6}
            >
              <ul className="space-y-0.5">
                {types.map((dictionaryType) => (
                  <li key={dictionaryType.id}>
                    <button
                      type="button"
                      className={cn(
                        "flex w-full items-center gap-2 rounded-md px-2 py-1.5 text-left text-sm",
                        dictionaryType.id === selectedType?.id
                          ? "bg-accent text-accent-foreground"
                          : "hover:bg-accent/50",
                      )}
                      onClick={() => setSelectedTypeId(dictionaryType.id)}
                    >
                      <span className="truncate">{dictionaryType.name}</span>
                      <span className="font-mono text-xs text-muted-foreground">
                        {dictionaryType.code}
                      </span>
                      {dictionaryType.builtIn ? <Badge variant="outline">内置</Badge> : null}
                    </button>
                  </li>
                ))}
              </ul>
            </DataState>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle className="flex items-center justify-between text-sm">
              <span className="flex items-center gap-2">
                字典项
                {selectedType ? (
                  <span className="font-mono text-xs font-normal text-muted-foreground">
                    {selectedType.code}
                  </span>
                ) : null}
                {selectedType?.builtIn ? <Badge variant="outline">内置</Badge> : null}
              </span>
              {selectedType ? (
                <Can permission={SYSTEM_PERMISSIONS.DICTIONARY_MANAGE}>
                  <span className="flex gap-1">
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => setTypeDialog({ kind: "edit", dictionaryType: selectedType })}
                    >
                      修改类型
                    </Button>
                    {selectedType.builtIn ? (
                      <Button
                        variant="outline"
                        size="sm"
                        disabled
                        title="内置字典类型不可删除（SYS_DICTIONARY_BUILT_IN_IMMUTABLE）"
                      >
                        删除类型
                      </Button>
                    ) : (
                      <Button
                        variant="outline"
                        size="sm"
                        className="text-destructive"
                        onClick={() =>
                          setTypeDialog({ kind: "delete", dictionaryType: selectedType })
                        }
                      >
                        删除类型
                      </Button>
                    )}
                  </span>
                </Can>
              ) : null}
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-3">
            {selectedType ? (
              <>
                <Can permission={SYSTEM_PERMISSIONS.DICTIONARY_MANAGE}>
                  <Button size="sm" onClick={() => setItemDialog({ kind: "create" })}>
                    新建字典项
                  </Button>
                </Can>

                <DataTable
                  columns={itemColumns}
                  rows={items}
                  rowKey={(row) => row.id}
                  loading={itemsQuery.isLoading}
                  error={itemsQuery.error}
                  emptyText="该字典类型下还没有字典项。"
                  onRetry={() => void itemsQuery.refetch()}
                />
              </>
            ) : (
              <p className="text-sm text-muted-foreground">在左侧选择一个字典类型查看字典项。</p>
            )}
          </CardContent>
        </Card>
      </div>

      <DictionaryTypeFormDialog
        key={`type-create-${typeDialog?.kind ?? "none"}`}
        open={typeDialog?.kind === "create"}
        onOpenChange={(open) => {
          if (!open) {
            setTypeDialog(null);
          }
        }}
      />

      <DictionaryTypeFormDialog
        key={`type-edit-${typeDialog?.kind === "edit" ? typeDialog.dictionaryType.id : "none"}`}
        open={typeDialog?.kind === "edit"}
        onOpenChange={(open) => {
          if (!open) {
            setTypeDialog(null);
          }
        }}
        dictionaryType={typeDialog?.kind === "edit" ? typeDialog.dictionaryType : null}
      />

      <ConfirmDialog
        open={typeDialog?.kind === "delete"}
        onOpenChange={(open) => {
          if (!open) {
            deleteType.reset();
            setTypeDialog(null);
          }
        }}
        title="删除字典类型"
        description={`删除「${
          typeDialog?.kind === "delete" ? typeDialog.dictionaryType.name : ""
        }」会连带删除它的所有字典项（外键级联），引用这些字典项的下拉框会取不到值。内置字典类型不可删除。`}
        destructive
        confirmText="确认删除"
        submitting={deleteType.isPending}
        error={deleteType.error}
        onConfirm={() => {
          if (typeDialog?.kind === "delete") {
            deleteType.mutate(typeDialog.dictionaryType.id, {
              onSuccess: () => {
                setSelectedTypeId(null);
                setTypeDialog(null);
              },
            });
          }
        }}
      />

      {selectedType ? (
        <DictionaryItemFormDialog
          key={`item-create-${itemDialog?.kind ?? "none"}`}
          open={itemDialog?.kind === "create"}
          onOpenChange={(open) => {
            if (!open) {
              setItemDialog(null);
            }
          }}
          typeId={selectedType.id}
        />
      ) : null}

      {selectedType ? (
        <DictionaryItemFormDialog
          key={`item-edit-${itemDialog?.kind === "edit" ? itemDialog.item.id : "none"}`}
          open={itemDialog?.kind === "edit"}
          onOpenChange={(open) => {
            if (!open) {
              setItemDialog(null);
            }
          }}
          typeId={selectedType.id}
          item={itemDialog?.kind === "edit" ? itemDialog.item : null}
        />
      ) : null}

      <ConfirmDialog
        open={itemDialog?.kind === "delete"}
        onOpenChange={(open) => {
          if (!open) {
            deleteItem.reset();
            setItemDialog(null);
          }
        }}
        title="删除字典项"
        description={`删除「${itemDialog?.kind === "delete" ? itemDialog.item.label : ""}」后，已引用该项的业务数据仍保留原值，但下拉框里不再出现这个选项。`}
        destructive
        confirmText="确认删除"
        submitting={deleteItem.isPending}
        error={deleteItem.error}
        onConfirm={() => {
          if (itemDialog?.kind === "delete" && selectedType) {
            deleteItem.mutate(
              { typeId: selectedType.id, itemId: itemDialog.item.id },
              { onSuccess: () => setItemDialog(null) },
            );
          }
        }}
      />
    </div>
  );
}
