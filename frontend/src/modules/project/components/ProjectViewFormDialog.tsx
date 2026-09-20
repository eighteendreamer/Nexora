import { useState } from "react";
import { z } from "zod";

import { FormDialog } from "@/components/form/form-dialog";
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
import { Switch } from "@/components/ui/switch";

import { useCreateView, useUpdateView } from "../hooks/use-project-views";
import { fromFilterEntries, toFilterEntries, type FilterEntryRow } from "../lib/project-format";
import { VIEW_LAYOUTS, VIEW_LAYOUT_LABELS, type ProjectSavedView, type ViewLayout } from "../types";

/**
 * 视图表单对话框（创建 / 修改）。
 *
 * **`filter` 用通用键值对编辑器，而不是 Monaco 或表单化字段**（决策 D116）：
 *
 * | 方案 | 为什么不行 |
 * |---|---|
 * | Monaco 编辑 JSON | 把配置当代码——用户不会写 JSON，而且缩进错误会变成「保存失败」 |
 * | 表单化（下拉选字段） | 需要知道 M08 的字段语义，破坏模块边界（M06 **不解析** `filter`） |
 * | **键值对（本方案）** | 不知道语义也能编辑；值优先按 JSON 解析（`["HIGH"]`、`42` 都能存），失败则当字符串 |
 *
 * 界面上必须写明「字段名由任务模块定义」——否则用户会以为字段名拼错是系统的错。
 *
 * **视图不渲染内容**：M06 的视图是「保存的筛选配置」，内容（任务列表 / 看板）
 * 由 M08 渲染。这一点也要在页面上说清。
 */
const viewFormSchema = z.object({
  name: z.string().min(1, "请填写视图名称").max(64, "视图名称不能超过 64 个字符"),
  layout: z.enum(VIEW_LAYOUTS),
  groupBy: z.string().max(64, "分组维度不能超过 64 个字符"),
  sortSpec: z.string().max(256, "排序规格不能超过 256 个字符"),
  shared: z.boolean(),
});

type ViewFormValues = z.infer<typeof viewFormSchema>;

export interface ProjectViewFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  projectId: number;
  /** 编辑时传入；不传表示新建。 */
  view?: ProjectSavedView | null;
}

export function ProjectViewFormDialog({
  open,
  onOpenChange,
  projectId,
  view = null,
}: ProjectViewFormDialogProps) {
  const isEdit = view !== null;
  const createView = useCreateView(projectId);
  const updateView = useUpdateView(projectId);
  const mutation = isEdit ? updateView : createView;

  // filter 是结构化数据，不放进 RHF 的字符串字段里（与 M04 的自定义字段选项同一处理）
  const [rows, setRows] = useState<FilterEntryRow[]>(() => toFilterEntries(view?.filter ?? null));

  return (
    <FormDialog<ViewFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "编辑视图" : "新建视图"}
      description="视图只是「保存的筛选配置」：内容（任务列表 / 看板）由任务模块渲染，本模块不解析筛选字段的含义。"
      schema={viewFormSchema}
      defaultValues={{
        name: view?.name ?? "",
        layout: (view?.layout as ViewLayout | undefined) ?? "LIST",
        groupBy: view?.groupBy ?? "",
        sortSpec: view?.sortSpec ?? "",
        shared: view?.shared ?? false,
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        const payload = {
          name: values.name,
          layout: values.layout,
          filter: fromFilterEntries(rows),
          groupBy: values.groupBy.trim() === "" ? undefined : values.groupBy,
          sortSpec: values.sortSpec.trim() === "" ? undefined : values.sortSpec,
          shared: values.shared,
        };

        if (isEdit && view !== null) {
          updateView.mutate({ viewId: view.id, payload }, { onSuccess: () => onOpenChange(false) });
          return;
        }
        createView.mutate(payload, { onSuccess: () => onOpenChange(false) });
      }}
    >
      {(form) => (
        <>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="view-name">视图名称</Label>
              <Input id="view-name" placeholder="我的待办" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="view-layout">布局</Label>
              <Select
                value={form.watch("layout")}
                onValueChange={(value) => form.setValue("layout", value as ViewLayout)}
              >
                <SelectTrigger id="view-layout">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {VIEW_LAYOUTS.map((layout) => (
                    <SelectItem key={layout} value={layout}>
                      {VIEW_LAYOUT_LABELS[layout]}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              <p className="text-xs text-muted-foreground">布局由任务模块解释，本模块只保存它。</p>
            </div>
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-2">
              <Label htmlFor="view-group-by">分组维度</Label>
              <Input
                id="view-group-by"
                placeholder="status"
                className="font-mono text-xs"
                {...form.register("groupBy")}
              />
              {form.formState.errors.groupBy ? (
                <p className="text-xs text-destructive">{form.formState.errors.groupBy.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="view-sort-spec">排序规格</Label>
              <Input
                id="view-sort-spec"
                placeholder="priority:desc,updatedAt:desc"
                className="font-mono text-xs"
                {...form.register("sortSpec")}
              />
              {form.formState.errors.sortSpec ? (
                <p className="text-xs text-destructive">{form.formState.errors.sortSpec.message}</p>
              ) : null}
            </div>
          </div>

          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <Label>筛选条件</Label>
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={() => setRows((current) => [...current, { key: "", value: "" }])}
              >
                添加条件
              </Button>
            </div>
            <p className="text-xs text-muted-foreground">
              字段名与取值由任务模块定义，本模块不解析含义；取值支持 JSON （如{" "}
              <span className="font-mono">[&quot;HIGH&quot;]</span>、
              <span className="font-mono">42</span>），不是合法 JSON 时按字符串保存。
            </p>
            {rows.length === 0 ? (
              <p className="text-xs text-muted-foreground">暂无筛选条件（表示不过滤）。</p>
            ) : null}
            <div className="space-y-2">
              {rows.map((row, index) => (
                <div key={index} className="flex items-center gap-2">
                  <Input
                    aria-label={`筛选字段 ${index + 1}`}
                    value={row.key}
                    placeholder="字段名"
                    className="font-mono text-xs"
                    onChange={(event) =>
                      setRows((current) =>
                        current.map((item, itemIndex) =>
                          itemIndex === index ? { ...item, key: event.target.value } : item,
                        ),
                      )
                    }
                  />
                  <Input
                    aria-label={`筛选取值 ${index + 1}`}
                    value={row.value}
                    placeholder="取值"
                    className="font-mono text-xs"
                    onChange={(event) =>
                      setRows((current) =>
                        current.map((item, itemIndex) =>
                          itemIndex === index ? { ...item, value: event.target.value } : item,
                        ),
                      )
                    }
                  />
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    className="text-destructive"
                    onClick={() =>
                      setRows((current) => current.filter((_, itemIndex) => itemIndex !== index))
                    }
                  >
                    删除
                  </Button>
                </div>
              ))}
            </div>
          </div>

          <div className="flex items-center gap-3">
            <Switch
              id="view-shared"
              checked={form.watch("shared")}
              onCheckedChange={(checked) => form.setValue("shared", checked)}
            />
            <Label htmlFor="view-shared">团队共享</Label>
          </div>
          <p className="text-xs text-muted-foreground">
            不共享时只有你（以及项目负责人）能看到这个视图；创建后归属不可转移。
          </p>
        </>
      )}
    </FormDialog>
  );
}
