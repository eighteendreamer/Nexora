import { useEffect, useState } from "react";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";

import { useReplaceCustomFieldValues } from "../hooks/use-project-custom-fields";
import { describeProjectError, isCustomFieldWriteUnavailable } from "../lib/project-format";
import type { ProjectCustomField } from "../types";

/**
 * 项目级自定义字段表单（按 M04 的字段定义渲染）。
 *
 * 三个必须说清的实现事实：
 *
 * 1. **保存是整体替换**（契约 §7.2）：未出现在 `values` 里的字段被清空。
 *    因此界面**一次性提交全部字段**，不做单字段即时保存——否则两次保存会互相覆盖
 *    （后提交的那个会把另一个清空）；
 * 2. **写入依赖 M04 尚未交付的 `CustomFieldWriteFacade`**：后端在「取值非空」时
 *    返回 503（`PROJECT_DEPENDENCY_UNAVAILABLE`）。这里**识别这个情况并给出可读提示**
 *    ——而不是让用户看到一个空白错误。注意「全部清空」是能成功的，
 *    所以不要把 503 说成「保存失败」；
 * 3. **选项与引用类型的取值形态拿不到**：`ProjectCustomFieldResponse` 只有
 *    `fieldId / code / label / fieldType / value / required / enabled / sortOrder`，
 *    **不含 `options`**。因此 `select` / `multi_select` 只能退化成文本输入，
 *    并在界面上说明原因——假装能渲染下拉会比文本输入更糟（用户会以为选项丢了）。
 *
 * 无定义时**整个区块不渲染**（由调用方判断）：渲染一个空区块会让人以为「加载失败」。
 */
export interface ProjectCustomFieldFormProps {
  projectId: number;
  /** 字段定义 + 当前取值（来自 `GET /projects/{id}/custom-fields`）。 */
  fields: ProjectCustomField[];
}

/** 需要说明「取值形态由字段定义决定」的字段类型。 */
const REFERENCE_FIELD_TYPES = ["user", "department", "project", "server"];

function fieldHint(fieldType: string): string | null {
  if (fieldType === "select") {
    return "该字段的选项未随接口返回，请按字段定义填写选项值。";
  }
  if (fieldType === "multi_select") {
    return "多个取值用英文逗号分隔（该字段的选项未随接口返回）。";
  }
  if (REFERENCE_FIELD_TYPES.includes(fieldType)) {
    return "填写被引用对象的标识；引用有效性由后端校验。";
  }
  return null;
}

export function ProjectCustomFieldForm({ projectId, fields }: ProjectCustomFieldFormProps) {
  const replaceValues = useReplaceCustomFieldValues(projectId);
  const [draft, setDraft] = useState<Record<number, string>>({});

  // 取值随项目详情 / 自定义字段接口刷新时同步到草稿，
  // 否则保存后界面会继续显示旧值（用户会以为保存没生效）。
  useEffect(() => {
    const next: Record<number, string> = {};
    for (const field of fields) {
      next[field.fieldId] = field.value ?? "";
    }
    setDraft(next);
  }, [fields]);

  const unavailable = isCustomFieldWriteUnavailable(replaceValues.error);
  const mutationError = replaceValues.error;

  return (
    <div className="space-y-4 rounded-lg border p-4">
      <div>
        <h2 className="text-sm font-medium">项目级自定义字段</h2>
        <p className="text-xs text-muted-foreground">
          保存会整体替换全部取值：未填写的字段会被清空，请一次填完再保存。
        </p>
      </div>

      <div className="space-y-3">
        {fields.map((field) => {
          const value = draft[field.fieldId] ?? "";
          const hint = fieldHint(field.fieldType);
          const inputId = `project-custom-field-${field.fieldId}`;

          return (
            <div key={field.fieldId} className="space-y-2">
              <Label htmlFor={inputId}>
                {field.label}
                <span className="ml-2 font-mono text-xs text-muted-foreground">{field.code}</span>
                {field.required ? <span className="ml-1 text-destructive">*</span> : null}
              </Label>

              {field.fieldType === "boolean" ? (
                <div className="flex items-center gap-3">
                  <Switch
                    id={inputId}
                    checked={value === "true"}
                    onCheckedChange={(checked) =>
                      setDraft((current) => ({
                        ...current,
                        [field.fieldId]: checked ? "true" : "false",
                      }))
                    }
                  />
                  <span className="text-sm text-muted-foreground">
                    {value === "true" ? "是" : "否"}
                  </span>
                </div>
              ) : (
                <Input
                  id={inputId}
                  value={value}
                  inputMode={
                    field.fieldType === "number" || field.fieldType === "decimal"
                      ? "decimal"
                      : undefined
                  }
                  type={field.fieldType === "date" ? "date" : "text"}
                  placeholder={
                    field.fieldType === "datetime"
                      ? "YYYY-MM-DDTHH:mm:ss"
                      : field.fieldType === "date"
                        ? undefined
                        : "可空"
                  }
                  className={
                    field.fieldType === "number" || field.fieldType === "decimal"
                      ? "font-mono"
                      : undefined
                  }
                  onChange={(event) =>
                    setDraft((current) => ({ ...current, [field.fieldId]: event.target.value }))
                  }
                />
              )}

              {hint === null ? null : <p className="text-xs text-muted-foreground">{hint}</p>}
            </div>
          );
        })}
      </div>

      {mutationError ? (
        <div className="space-y-1">
          <p className="text-sm text-destructive">{describeProjectError(mutationError)}</p>
          {unavailable ? (
            <p className="text-xs text-muted-foreground">
              说明：项目级自定义字段的写入口依赖 M04 尚未交付的 CustomFieldWriteFacade，
              因此「填写了取值」的保存会返回「依赖服务暂时不可用」。这不是权限问题，
              也不是你填错了——能力尚未交付。清空全部取值可以保存成功。
            </p>
          ) : null}
        </div>
      ) : null}

      <Button
        size="sm"
        disabled={replaceValues.isPending}
        onClick={() => {
          const values: Record<string, string | null> = {};
          for (const field of fields) {
            const raw = (draft[field.fieldId] ?? "").trim();
            values[String(field.fieldId)] = raw === "" ? null : raw;
          }
          replaceValues.mutate({ values });
        }}
      >
        {replaceValues.isPending ? "保存中…" : "保存自定义字段"}
      </Button>
    </div>
  );
}
