import { useState } from "react";

import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { ApiError } from "@/lib/api-client";

import {
  useCreateGroup,
  useCreateTag,
  useRemoveGroup,
  useRemoveTag,
  useServerGroups,
  useServerTagList,
  useUpdateGroup,
  useUpdateTag,
} from "../hooks/use-server-groups-tags";
import type { ServerGroup, ServerTag } from "../types";

export interface ServerGroupTagDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  canCreateGroup: boolean;
  canUpdateGroup: boolean;
  canDeleteGroup: boolean;
  canCreateTag: boolean;
  canUpdateTag: boolean;
  canDeleteTag: boolean;
}

const TAG_COLOR_PRESETS = [
  "#2563eb",
  "#16a34a",
  "#ea580c",
  "#dc2626",
  "#7c3aed",
  "#0891b2",
  "#64748b",
] as const;

function errorText(err: unknown): string | null {
  if (!err) {
    return null;
  }
  if (err instanceof ApiError) {
    return err.message;
  }
  if (err instanceof Error) {
    return err.message;
  }
  return "操作失败，请稍后重试。";
}

export function ServerGroupTagDialog({
  open,
  onOpenChange,
  canCreateGroup,
  canUpdateGroup,
  canDeleteGroup,
  canCreateTag,
  canUpdateTag,
  canDeleteTag,
}: ServerGroupTagDialogProps) {
  const groups = useServerGroups();
  const tags = useServerTagList();
  const createGroup = useCreateGroup();
  const updateGroup = useUpdateGroup();
  const removeGroup = useRemoveGroup();
  const createTag = useCreateTag();
  const updateTag = useUpdateTag();
  const removeTag = useRemoveTag();

  // 分组表单状态
  const [editingGroup, setEditingGroup] = useState<ServerGroup | null>(null);
  const [groupName, setGroupName] = useState("");
  const [groupDesc, setGroupDesc] = useState("");
  const [groupSort, setGroupSort] = useState("0");
  const [deletingGroup, setDeletingGroup] = useState<ServerGroup | null>(null);

  // 标签表单状态
  const [editingTag, setEditingTag] = useState<ServerTag | null>(null);
  const [tagName, setTagName] = useState("");
  const [tagColor, setTagColor] = useState<string>(TAG_COLOR_PRESETS[0]);
  const [tagSort, setTagSort] = useState("0");
  const [deletingTag, setDeletingTag] = useState<ServerTag | null>(null);

  const resetGroupForm = () => {
    setEditingGroup(null);
    setGroupName("");
    setGroupDesc("");
    setGroupSort("0");
    createGroup.reset();
    updateGroup.reset();
  };

  const startEditGroup = (group: ServerGroup) => {
    setEditingGroup(group);
    setGroupName(group.name);
    setGroupDesc(group.description ?? "");
    setGroupSort(String(group.sortOrder));
    createGroup.reset();
    updateGroup.reset();
  };

  const submitGroup = (event: React.FormEvent) => {
    event.preventDefault();
    const trimmedName = groupName.trim();
    if (!trimmedName) {
      return;
    }
    const sortOrder = Number.isFinite(Number(groupSort)) ? Number(groupSort) : 0;
    const trimmedDesc = groupDesc.trim();
    if (editingGroup) {
      updateGroup.mutate(
        {
          groupId: editingGroup.id,
          version: editingGroup.version,
          name: trimmedName,
          ...(trimmedDesc === ""
            ? editingGroup.description
              ? { clearDescription: true }
              : {}
            : { description: trimmedDesc }),
          sortOrder,
        },
        { onSuccess: resetGroupForm },
      );
    } else {
      createGroup.mutate(
        {
          name: trimmedName,
          description: trimmedDesc || undefined,
          sortOrder,
        },
        { onSuccess: resetGroupForm },
      );
    }
  };

  const resetTagForm = () => {
    setEditingTag(null);
    setTagName("");
    setTagColor(TAG_COLOR_PRESETS[0]);
    setTagSort("0");
    createTag.reset();
    updateTag.reset();
  };

  const startEditTag = (tag: ServerTag) => {
    setEditingTag(tag);
    setTagName(tag.name);
    setTagColor(tag.color ?? "");
    setTagSort(String(tag.sortOrder));
    createTag.reset();
    updateTag.reset();
  };

  const submitTag = (event: React.FormEvent) => {
    event.preventDefault();
    const trimmedName = tagName.trim();
    if (!trimmedName) {
      return;
    }
    const sortOrder = Number.isFinite(Number(tagSort)) ? Number(tagSort) : 0;
    const trimmedColor = tagColor.trim();
    if (editingTag) {
      updateTag.mutate(
        {
          tagId: editingTag.id,
          name: trimmedName,
          color: trimmedColor,
          sortOrder,
        },
        { onSuccess: resetTagForm },
      );
    } else {
      createTag.mutate(
        {
          name: trimmedName,
          color: trimmedColor || null,
          sortOrder,
        },
        { onSuccess: resetTagForm },
      );
    }
  };

  const groupError = errorText(createGroup.error ?? updateGroup.error);
  const tagError = errorText(createTag.error ?? updateTag.error);

  return (
    <>
      <Dialog open={open} onOpenChange={onOpenChange}>
        <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl">
          <DialogHeader>
            <DialogTitle>分组与标签管理</DialogTitle>
          </DialogHeader>

          <Tabs defaultValue="groups" className="space-y-4">
            <TabsList>
              <TabsTrigger value="groups">服务器分组（{groups.data?.length ?? 0}）</TabsTrigger>
              <TabsTrigger value="tags">服务器标签（{tags.data?.length ?? 0}）</TabsTrigger>
            </TabsList>

            <TabsContent value="groups" className="space-y-4">
              {canCreateGroup || (editingGroup && canUpdateGroup) ? (
                <form className="space-y-3 rounded-lg border p-3" onSubmit={submitGroup}>
                  <div className="grid gap-3 sm:grid-cols-3">
                    <div className="space-y-1 sm:col-span-2">
                      <Label htmlFor="srv-group-name">分组名称 *</Label>
                      <Input
                        id="srv-group-name"
                        value={groupName}
                        onChange={(e) => setGroupName(e.target.value)}
                        placeholder="如：华东生产集群"
                        maxLength={64}
                        required
                      />
                    </div>
                    <div className="space-y-1">
                      <Label htmlFor="srv-group-sort">排序</Label>
                      <Input
                        id="srv-group-sort"
                        type="number"
                        value={groupSort}
                        onChange={(e) => setGroupSort(e.target.value)}
                      />
                    </div>
                  </div>
                  <div className="space-y-1">
                    <Label htmlFor="srv-group-desc">说明</Label>
                    <Input
                      id="srv-group-desc"
                      value={groupDesc}
                      onChange={(e) => setGroupDesc(e.target.value)}
                      placeholder="可选说明"
                      maxLength={256}
                    />
                  </div>
                  {groupError ? <p className="text-xs text-destructive">{groupError}</p> : null}
                  <div className="flex justify-end gap-2">
                    {editingGroup ? (
                      <Button type="button" variant="outline" size="sm" onClick={resetGroupForm}>
                        取消编辑
                      </Button>
                    ) : null}
                    <Button
                      type="submit"
                      size="sm"
                      disabled={createGroup.isPending || updateGroup.isPending}
                    >
                      {editingGroup ? "保存分组" : "新建分组"}
                    </Button>
                  </div>
                </form>
              ) : null}

              <div className="divide-y rounded-lg border">
                {(groups.data ?? []).length === 0 ? (
                  <p className="p-4 text-center text-sm text-muted-foreground">暂无服务器分组</p>
                ) : (
                  (groups.data ?? []).map((group) => (
                    <div
                      key={group.id}
                      className="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5 text-sm"
                    >
                      <div className="min-w-0 space-y-0.5">
                        <div className="flex items-center gap-2">
                          <span className="font-medium">{group.name}</span>
                          <Badge variant="secondary">{group.serverCount} 台</Badge>
                        </div>
                        {group.description ? (
                          <p className="truncate text-xs text-muted-foreground">
                            {group.description}
                          </p>
                        ) : null}
                      </div>
                      <div className="flex items-center gap-1">
                        {canUpdateGroup ? (
                          <Button
                            variant="ghost"
                            size="sm"
                            onClick={() => startEditGroup(group)}
                          >
                            编辑
                          </Button>
                        ) : null}
                        {canDeleteGroup ? (
                          <Button
                            variant="ghost"
                            size="sm"
                            className="text-destructive"
                            onClick={() => setDeletingGroup(group)}
                          >
                            删除
                          </Button>
                        ) : null}
                      </div>
                    </div>
                  ))
                )}
              </div>
            </TabsContent>

            <TabsContent value="tags" className="space-y-4">
              {canCreateTag || (editingTag && canUpdateTag) ? (
                <form className="space-y-3 rounded-lg border p-3" onSubmit={submitTag}>
                  <div className="grid gap-3 sm:grid-cols-3">
                    <div className="space-y-1 sm:col-span-2">
                      <Label htmlFor="srv-tag-name">标签名称 *</Label>
                      <Input
                        id="srv-tag-name"
                        value={tagName}
                        onChange={(e) => setTagName(e.target.value)}
                        placeholder="如：核心网关"
                        maxLength={32}
                        required
                      />
                    </div>
                    <div className="space-y-1">
                      <Label htmlFor="srv-tag-sort">排序</Label>
                      <Input
                        id="srv-tag-sort"
                        type="number"
                        value={tagSort}
                        onChange={(e) => setTagSort(e.target.value)}
                      />
                    </div>
                  </div>
                  <div className="space-y-1.5">
                    <Label htmlFor="srv-tag-color">标签颜色</Label>
                    <div className="flex flex-wrap items-center gap-2">
                      {TAG_COLOR_PRESETS.map((preset) => (
                        <button
                          key={preset}
                          type="button"
                          className={`size-6 rounded-full border-2 ${
                            tagColor === preset ? "border-foreground" : "border-transparent"
                          }`}
                          style={{ backgroundColor: preset }}
                          title={preset}
                          onClick={() => setTagColor(preset)}
                        />
                      ))}
                      <Input
                        id="srv-tag-color"
                        value={tagColor}
                        onChange={(e) => setTagColor(e.target.value)}
                        placeholder="#2563eb"
                        className="h-8 w-28 font-mono text-xs"
                      />
                    </div>
                  </div>
                  {tagError ? <p className="text-xs text-destructive">{tagError}</p> : null}
                  <div className="flex justify-end gap-2">
                    {editingTag ? (
                      <Button type="button" variant="outline" size="sm" onClick={resetTagForm}>
                        取消编辑
                      </Button>
                    ) : null}
                    <Button
                      type="submit"
                      size="sm"
                      disabled={createTag.isPending || updateTag.isPending}
                    >
                      {editingTag ? "保存标签" : "新建标签"}
                    </Button>
                  </div>
                </form>
              ) : null}

              <div className="divide-y rounded-lg border">
                {(tags.data ?? []).length === 0 ? (
                  <p className="p-4 text-center text-sm text-muted-foreground">暂无服务器标签</p>
                ) : (
                  (tags.data ?? []).map((tag) => (
                    <div
                      key={tag.id}
                      className="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5 text-sm"
                    >
                      <div className="flex items-center gap-2">
                        <span
                          className="size-3 rounded-full border"
                          style={{ backgroundColor: tag.color ?? "#94a3b8" }}
                        />
                        <span className="font-medium">{tag.name}</span>
                        <Badge variant="secondary">{tag.serverCount} 台</Badge>
                      </div>
                      <div className="flex items-center gap-1">
                        {canUpdateTag ? (
                          <Button variant="ghost" size="sm" onClick={() => startEditTag(tag)}>
                            编辑
                          </Button>
                        ) : null}
                        {canDeleteTag ? (
                          <Button
                            variant="ghost"
                            size="sm"
                            className="text-destructive"
                            onClick={() => setDeletingTag(tag)}
                          >
                            删除
                          </Button>
                        ) : null}
                      </div>
                    </div>
                  ))
                )}
              </div>
            </TabsContent>
          </Tabs>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={deletingGroup !== null}
        onOpenChange={(next) => {
          if (!next) {
            removeGroup.reset();
            setDeletingGroup(null);
          }
        }}
        title="删除服务器分组"
        description={`确认删除分组「${deletingGroup?.name ?? ""}」？组内仍有服务器时将被后端拒绝。`}
        destructive
        confirmText="确认删除"
        submitting={removeGroup.isPending}
        error={removeGroup.error}
        onConfirm={() => {
          if (!deletingGroup) {
            return;
          }
          removeGroup.mutate(
            { groupId: deletingGroup.id, version: deletingGroup.version },
            { onSuccess: () => setDeletingGroup(null) },
          );
        }}
      />

      <ConfirmDialog
        open={deletingTag !== null}
        onOpenChange={(next) => {
          if (!next) {
            removeTag.reset();
            setDeletingTag(null);
          }
        }}
        title="删除服务器标签"
        description={`确认删除标签「${deletingTag?.name ?? ""}」？关联该标签的服务器将自动移除此标签。`}
        destructive
        confirmText="确认删除"
        submitting={removeTag.isPending}
        error={removeTag.error}
        onConfirm={() => {
          if (!deletingTag) {
            return;
          }
          removeTag.mutate(deletingTag.id, { onSuccess: () => setDeletingTag(null) });
        }}
      />
    </>
  );
}
