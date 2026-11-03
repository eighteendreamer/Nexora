/**
 * 菜单目录 `/system/menus`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.1：左树右详情，与 M03 的部门树同构。
 *
 * <p>两个刻意的设计：
 * - **编码创建后不可修改**（编辑态禁用输入框）。它是 M03 角色关联的引用键，
 *   改码会静默打断已有角色配置，后端因此不提供改码接口；
 * - **排序用显式的上移 / 下移**而不是拖拽：排序值成对交换才稳定，拖拽落点
 *   的不确定性反而更容易把同级顺序弄乱。
 *
 * <p>删除是否放行由后端裁决（有子菜单或被角色引用时拒绝），前端只负责把
 * 「为什么可能失败」说清楚。
 */
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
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

import { MenuTree } from "../components/MenuTree";
import {
  useCreateMenu,
  useDeleteMenu,
  useMenuList,
  useMenuTree,
  useUpdateMenu,
} from "../hooks/use-menus";
import { SYSTEM_PERMISSIONS } from "../permissions";
import { MENU_TYPE_LABELS, MENU_TYPES, type Menu, type MenuType } from "../types";

const menuSchema = z
  .object({
    name: z.string().min(1, "请填写菜单名称").max(64, "名称不能超过 64 个字符"),
    code: z
      .string()
      .regex(
        /^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*)*$/,
        "小写字母开头，以冒号分段，如 organization 或 system:menu:view",
      ),
    type: z.enum(MENU_TYPES),
    path: z.string().max(255, "前端路由不能超过 255 个字符"),
    icon: z.string().max(64, "图标名不能超过 64 个字符"),
    i18nKey: z.string().max(128, "国际化 key 不能超过 128 个字符"),
    permissionCode: z.string().max(128, "权限点不能超过 128 个字符"),
    sortOrder: z.string().regex(/^-?\d+$/, "排序号必须是整数"),
    visible: z.boolean(),
  })
  .refine((values) => values.type === "DIRECTORY" || values.permissionCode.trim() !== "", {
    message: "菜单与按钮必须绑定权限点",
    path: ["permissionCode"],
  })
  .refine((values) => values.type !== "DIRECTORY" || values.permissionCode.trim() === "", {
    message: "目录不需要绑定权限点，请留空",
    path: ["permissionCode"],
  });

type MenuFormValues = z.infer<typeof menuSchema>;

/** 同级菜单（按排序值升序，同值按名称本地化比较，与后端展示顺序一致）。 */
function siblingsOf(menus: Menu[], menu: Menu): Menu[] {
  return menus
    .filter((item) => item.parentId === menu.parentId)
    .sort((a, b) => a.sortOrder - b.sortOrder || a.name.localeCompare(b.name, "zh-CN"));
}

/**
 * 计算上移 / 下移后的新排序值。
 *
 * 取「目标同级项的排序值 ± 1」而不是交换两者：交换后两个值会相等，
 * 之后再排序就只能靠名称兜底，顺序会变得不可预期。
 *
 * @param direction -1 上移，1 下移
 * @returns 新的排序值；已在边界时返回 null
 */
function nextSortOrder(menus: Menu[], menu: Menu, direction: -1 | 1): number | null {
  const siblings = siblingsOf(menus, menu);
  const index = siblings.findIndex((item) => item.id === menu.id);
  const target = siblings[index + direction];
  return target ? target.sortOrder + direction : null;
}

function MenuFormDialog({
  open,
  onOpenChange,
  parentId,
  menu,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 新建时的父菜单；null 表示根菜单。 */
  parentId: number | null;
  /** 编辑时传入。 */
  menu?: Menu | null;
}) {
  const isEdit = Boolean(menu);
  const createMenu = useCreateMenu();
  const updateMenu = useUpdateMenu();
  const mutation = isEdit ? updateMenu : createMenu;

  return (
    <FormDialog<MenuFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "修改菜单" : parentId === null ? "新建根菜单" : "新建下级菜单"}
      description={
        isEdit
          ? "编码与类型创建后不可修改：编码是角色关联的引用键，改码会打断已有角色配置。"
          : "编码创建后不可修改，请谨慎填写。菜单与按钮必须绑定权限点。"
      }
      schema={menuSchema}
      defaultValues={{
        name: menu?.name ?? "",
        code: menu?.code ?? "",
        type: menu?.type ?? "MENU",
        path: menu?.path ?? "",
        icon: menu?.icon ?? "",
        i18nKey: menu?.i18nKey ?? "",
        permissionCode: menu?.permissionCode ?? "",
        sortOrder: String(menu?.sortOrder ?? 10),
        visible: menu?.visible ?? true,
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        const shared = {
          name: values.name,
          path: values.path.trim() || undefined,
          icon: values.icon.trim() || undefined,
          i18nKey: values.i18nKey.trim() || undefined,
          permissionCode: values.permissionCode.trim() || undefined,
          sortOrder: Number(values.sortOrder),
          visible: values.visible,
        };
        if (isEdit && menu) {
          updateMenu.mutate(
            { menuId: menu.id, payload: shared },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }
        createMenu.mutate(
          { parentId, code: values.code, type: values.type, ...shared },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="system-menu-name">菜单名称</Label>
              <Input id="system-menu-name" placeholder="组织人员" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="system-menu-code">菜单编码</Label>
              <Input
                id="system-menu-code"
                placeholder="organization"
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
              <Label htmlFor="system-menu-type">类型</Label>
              <Select
                value={form.watch("type")}
                onValueChange={(value) => form.setValue("type", value as MenuType)}
                disabled={isEdit}
              >
                <SelectTrigger id="system-menu-type">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {MENU_TYPES.map((type) => (
                    <SelectItem key={type} value={type}>
                      {MENU_TYPE_LABELS[type]}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-2">
              <Label htmlFor="system-menu-sort">排序值</Label>
              <Input
                id="system-menu-sort"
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

          <div className="space-y-2">
            <Label htmlFor="system-menu-permission">绑定权限点</Label>
            <Input
              id="system-menu-permission"
              placeholder="organization:view"
              className="font-mono text-xs"
              {...form.register("permissionCode")}
            />
            {form.formState.errors.permissionCode ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.permissionCode.message}
              </p>
            ) : null}
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="system-menu-path">前端路由</Label>
              <Input
                id="system-menu-path"
                placeholder="/organizations"
                className="font-mono text-xs"
                {...form.register("path")}
              />
              {form.formState.errors.path ? (
                <p className="text-xs text-destructive">{form.formState.errors.path.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="system-menu-icon">图标名</Label>
              <Input
                id="system-menu-icon"
                placeholder="Building2"
                className="font-mono text-xs"
                {...form.register("icon")}
              />
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor="system-menu-i18n">国际化 key</Label>
            <Input
              id="system-menu-i18n"
              placeholder="menu.organization"
              className="font-mono text-xs"
              {...form.register("i18nKey")}
            />
          </div>

          <div className="flex items-center gap-3">
            <Switch
              id="system-menu-visible"
              checked={form.watch("visible")}
              onCheckedChange={(checked) => form.setValue("visible", checked)}
            />
            <Label htmlFor="system-menu-visible">在侧栏显示</Label>
          </div>
        </>
      )}
    </FormDialog>
  );
}

type DialogState =
  | { kind: "create"; parentId: number | null }
  | { kind: "edit"; menu: Menu }
  | { kind: "delete"; menu: Menu }
  | null;

export function MenuPage() {
  const tree = useMenuTree();
  const flat = useMenuList();
  const updateMenu = useUpdateMenu();
  const deleteMenu = useDeleteMenu();

  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [dialog, setDialog] = useState<DialogState>(null);

  const nodes = tree.data ?? [];
  const menus = flat.data ?? [];
  const selected =
    selectedId === null ? null : (menus.find((item) => item.id === selectedId) ?? null);

  const move = (menu: Menu, direction: -1 | 1) => {
    const sortOrder = nextSortOrder(menus, menu, direction);
    if (sortOrder === null) {
      return;
    }
    updateMenu.mutate({ menuId: menu.id, payload: { sortOrder } });
  };

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">菜单目录</h1>
          <p className="text-sm text-muted-foreground">
            菜单是导航与权限的载体；编码创建后不可修改，它是角色关联的引用键
          </p>
        </div>
        <Can permission={SYSTEM_PERMISSIONS.MENU_MANAGE}>
          <Button onClick={() => setDialog({ kind: "create", parentId: null })}>新建根菜单</Button>
        </Can>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-[minmax(320px,420px)_1fr]">
        <Card>
          <CardHeader>
            <CardTitle className="text-sm">菜单结构</CardTitle>
          </CardHeader>
          <CardContent>
            <DataState
              loading={tree.isLoading}
              error={tree.error}
              empty={nodes.length === 0}
              emptyText="还没有菜单。菜单是导航与权限的载体，先建一个目录。"
              emptyAction={
                <Can permission={SYSTEM_PERMISSIONS.MENU_MANAGE}>
                  <Button size="sm" onClick={() => setDialog({ kind: "create", parentId: null })}>
                    新建根菜单
                  </Button>
                </Can>
              }
              onRetry={() => void tree.refetch()}
              skeletonRows={6}
            >
              <MenuTree
                nodes={nodes}
                selectedId={selectedId}
                onSelect={(node) => setSelectedId(node.id)}
                onCreateChild={(node) => setDialog({ kind: "create", parentId: node.id })}
                onEdit={(node) => {
                  const menu = menus.find((item) => item.id === node.id);
                  if (menu) {
                    setDialog({ kind: "edit", menu });
                  }
                }}
                onDelete={(node) => {
                  const menu = menus.find((item) => item.id === node.id);
                  if (menu) {
                    setDialog({ kind: "delete", menu });
                  }
                }}
                onMoveUp={(node) => {
                  const menu = menus.find((item) => item.id === node.id);
                  if (menu) {
                    move(menu, -1);
                  }
                }}
                onMoveDown={(node) => {
                  const menu = menus.find((item) => item.id === node.id);
                  if (menu) {
                    move(menu, 1);
                  }
                }}
              />
            </DataState>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle className="text-sm">菜单详情</CardTitle>
          </CardHeader>
          <CardContent>
            {selected ? (
              <div className="space-y-4">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-base font-semibold">{selected.name}</span>
                  <span className="font-mono text-xs text-muted-foreground">{selected.code}</span>
                  <Badge variant={selected.type === "MENU" ? "default" : "outline"}>
                    {MENU_TYPE_LABELS[selected.type]}
                  </Badge>
                  {selected.visible ? null : <Badge variant="secondary">不在侧栏显示</Badge>}
                </div>

                <dl className="grid grid-cols-2 gap-3 text-sm">
                  <div>
                    <dt className="text-xs text-muted-foreground">前端路由</dt>
                    <dd className="font-mono text-xs">{selected.path ?? "—"}</dd>
                  </div>
                  <div>
                    <dt className="text-xs text-muted-foreground">图标名</dt>
                    <dd className="font-mono text-xs">{selected.icon ?? "—"}</dd>
                  </div>
                  <div>
                    <dt className="text-xs text-muted-foreground">绑定权限点</dt>
                    <dd className="font-mono text-xs">{selected.permissionCode ?? "—"}</dd>
                  </div>
                  <div>
                    <dt className="text-xs text-muted-foreground">国际化 key</dt>
                    <dd className="font-mono text-xs">{selected.i18nKey ?? "—"}</dd>
                  </div>
                  <div>
                    <dt className="text-xs text-muted-foreground">排序值</dt>
                    <dd>{selected.sortOrder}</dd>
                  </div>
                  <div>
                    <dt className="text-xs text-muted-foreground">下级菜单数</dt>
                    <dd>{menus.filter((item) => item.parentId === selected.id).length}</dd>
                  </div>
                </dl>

                <Can permission={SYSTEM_PERMISSIONS.MENU_MANAGE}>
                  <div className="flex flex-wrap gap-2">
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => setDialog({ kind: "create", parentId: selected.id })}
                    >
                      新建下级
                    </Button>
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => setDialog({ kind: "edit", menu: selected })}
                    >
                      修改
                    </Button>
                    <Button variant="outline" size="sm" onClick={() => move(selected, -1)}>
                      上移
                    </Button>
                    <Button variant="outline" size="sm" onClick={() => move(selected, 1)}>
                      下移
                    </Button>
                    <Button
                      variant="destructive"
                      size="sm"
                      onClick={() => setDialog({ kind: "delete", menu: selected })}
                    >
                      删除
                    </Button>
                  </div>
                </Can>
              </div>
            ) : (
              <p className="text-sm text-muted-foreground">在左侧选择一个菜单查看详情。</p>
            )}
          </CardContent>
        </Card>
      </div>

      <MenuFormDialog
        key={`create-${dialog?.kind === "create" ? (dialog.parentId ?? "root") : "none"}`}
        open={dialog?.kind === "create"}
        onOpenChange={(open) => {
          if (!open) {
            setDialog(null);
          }
        }}
        parentId={dialog?.kind === "create" ? dialog.parentId : null}
      />

      <MenuFormDialog
        key={`edit-${dialog?.kind === "edit" ? dialog.menu.id : "none"}`}
        open={dialog?.kind === "edit"}
        onOpenChange={(open) => {
          if (!open) {
            setDialog(null);
          }
        }}
        parentId={null}
        menu={dialog?.kind === "edit" ? dialog.menu : null}
      />

      <ConfirmDialog
        open={dialog?.kind === "delete"}
        onOpenChange={(open) => {
          if (!open) {
            deleteMenu.reset();
            setDialog(null);
          }
        }}
        title="删除菜单"
        description={`删除「${dialog?.kind === "delete" ? dialog.menu.name : ""}」后，已配置该菜单的角色会少一个入口。若它还有下级菜单或已被角色引用，后端会拒绝删除并说明原因。`}
        destructive
        confirmText="确认删除"
        submitting={deleteMenu.isPending}
        error={deleteMenu.error}
        onConfirm={() => {
          if (dialog?.kind === "delete") {
            deleteMenu.mutate(dialog.menu.id, {
              onSuccess: () => {
                setSelectedId(null);
                setDialog(null);
              },
            });
          }
        }}
      />
    </div>
  );
}
