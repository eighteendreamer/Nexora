import { Check, Pencil, X } from "lucide-react";
import { useState } from "react";

import { Button } from "@/components/ui/button";
import { DataState } from "@/components/data-state";

import {
  useReplaceTaskCustomFieldValues,
  useTaskCustomFields,
} from "../hooks/use-task-custom-fields";
import { describeTaskError, isVersionConflict } from "../lib/task-format";
import { TASK_PERMISSIONS } from "../permissions";
import type { TaskDetail } from "../types";

import { TaskCustomFieldForm } from "./TaskCustomFieldForm";

/**
 * 自定义字段区块（**读 + 编辑**）。
 *
 * ## 与 M07 的关键差异：读的是**独立接口**
 *
 * M07 的详情响应**已经含** `customFields`，因此它默认不调独立接口。
 * M08 的 `TaskDetailResponse` **不含**这两个字段——自定义字段只能通过
 * `GET /tasks/{taskId}/custom-fields` 拿。因此本组件在「详情」标签激活时
 * 就会请求（`enabled` 由调用方控制）。
 *
 * ## ★ 写入必须**单独一次提交**
 *
 * `PUT /tasks/{taskId}/custom-fields` 的响应是字段列表，**不含新的 `version`**。
 * 因此它**不能**与核心字段的 `PATCH` 合并成一次「保存」——
 * 第二次写入必然用过期版本（409）。本组件因此有**独立的**「编辑 / 保存」按钮，
 * 与 `TaskFormDialog` 分开。
 *
 * ## 整体替换：提交时必须带上**全部**字段
 *
 * 未出现的字段会被**清空**。因此保存时提交的是「所有字段的当前取值」
 * （含未改动的），而不是「改动的那几个」。
 *
 * ## 空列表整块不渲染
 *
 * M04 不可用时接口返回**空列表**（不是报错）。此时整块不渲染——空表格比不渲染
 * 更容易被误解成「这条任务没有自定义字段」，而真相是「这个租户没有定义字段」
 * 或「M04 挂了」。
 *
 * ## 项目已归档时只读
 *
 * `CANCELLED` / `VERIFIED` 状态的任务是**只读**的（`isReadOnlyTaskStatus`），
 * 后端会拒绝写入。调用方据此传 `disabled` 并给出原因。
 */
export interface TaskCustomFieldPanelProps {
  task: TaskDetail;
  /** 是否发请求（只在「详情」标签激活时为真）。 */
  enabled: boolean;
  /** 编辑入口是否禁用（项目已归档 / 任务只读 / 无权限）。 */
  disabled?: boolean;
  /** 禁用原因。 */
  disabledReason?: string;
}

export function TaskCustomFieldPanel({
  task,
  enabled,
  disabled = false,
  disabledReason,
}: TaskCustomFieldPanelProps) {
  const [editing, setEditing] = useState(false);
  const [values, setValues] = useState<Record<string, string>>({});

  const query = useTaskCustomFields(task.id, enabled);
  const replace = useReplaceTaskCustomFieldValues(task.id, task.version);

  const fields = query.data?.items ?? [];

  // 空列表整块不渲染（M04 不可用 / 未定义字段）
  if (!query.isLoading && !query.isError && fields.length === 0) {
    return null;
  }

  const startEditing = () => {
    const initial: Record<string, string> = {};
    for (const field of fields) {
      initial[field.fieldCode] = field.value ?? "";
    }
    setValues(initial);
    replace.reset();
    setEditing(true);
  };

  const conflict = isVersionConflict(replace.error);

  return (
    <section className="space-y-3">
      <div className="flex flex-wrap items-center gap-2">
        <h4 className="text-sm font-medium">
          自定义字段
          <span className="ml-2 text-xs font-normal text-muted-foreground">{fields.length} 项</span>
        </h4>

        {editing ? (
          <span className="ml-auto flex items-center gap-2">
            <Button
              size="sm"
              variant="ghost"
              disabled={replace.isPending}
              onClick={() => setEditing(false)}
            >
              <X />
              取消
            </Button>
            <Button
              size="sm"
              disabled={replace.isPending}
              onClick={() => {
                replace.mutate(values, { onSuccess: () => setEditing(false) });
              }}
            >
              <Check />
              {replace.isPending ? "保存中…" : "保存字段"}
            </Button>
          </span>
        ) : (
          <Button
            size="sm"
            variant="outline"
            className="ml-auto"
            disabled={disabled}
            title={disabledReason ?? "编辑自定义字段取值（整体替换）"}
            onClick={startEditing}
          >
            <Pencil />
            编辑字段
          </Button>
        )}
      </div>

      <DataState
        loading={query.isLoading}
        error={query.error}
        empty={fields.length === 0}
        emptyText="这个租户没有为任务定义自定义字段。"
        onRetry={() => void query.refetch()}
        skeletonRows={3}
      >
        {editing ? (
          <TaskCustomFieldForm
            fields={fields}
            values={values}
            onChange={(code, value) => setValues((previous) => ({ ...previous, [code]: value }))}
          />
        ) : (
          <dl className="space-y-2">
            {fields.map((field) => (
              <div key={field.fieldCode} className="flex flex-wrap gap-2 text-sm">
                <dt className="w-40 shrink-0 text-muted-foreground">{field.name}</dt>
                <dd className="whitespace-pre-wrap">
                  {field.value === null || field.value === "" ? (
                    <span className="text-muted-foreground">—</span>
                  ) : (
                    field.value
                  )}
                </dd>
              </div>
            ))}
          </dl>
        )}
      </DataState>

      <p className="text-xs text-muted-foreground">
        保存时按<strong>整体替换</strong>提交（未出现的字段会被清空），因此这里提交的是
        全部字段的当前取值。自定义字段与基本信息<strong>不能在同一次保存里改</strong>
        ——这个接口不返回新的版本号，合并提交会让第二次写入拿到过期版本。 需要权限「
        {TASK_PERMISSIONS.CUSTOM_FIELD_MANAGE}」。
      </p>

      {replace.error !== null && replace.error !== undefined ? (
        <p className={conflict ? "text-sm" : "text-sm text-destructive"}>
          {conflict
            ? "这条任务已被他人修改，你的字段修改尚未生效。你的输入仍在表单里——请关闭后刷新页面再改一次。"
            : describeTaskError(replace.error)}
        </p>
      ) : null}
    </section>
  );
}
