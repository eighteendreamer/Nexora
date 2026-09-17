/**
 * 按 `fieldType` 切换字段定义的附加编辑控件。
 *
 * - `select` / `multi_select`：选项编辑器（后端要求这两种类型必须有 options）；
 * - `number` / `decimal`：范围校验（min / max）；
 * - 其余类型：只给一句格式说明，不需要额外配置。
 *
 * 刻意不做「取值语义」相关的控件（比如用户选择器）：`user` / `department` 类型的
 * 取值是否是本租户的有效对象，由使用方业务模块负责校验，本模块只管定义。
 */
import { Plus, Trash2 } from "lucide-react";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import {
  NUMERIC_FIELD_TYPES,
  OPTION_FIELD_TYPES,
  type CustomFieldOption,
  type CustomFieldType,
  type ValidationDraft,
} from "../types";

export interface FieldTypeEditorProps {
  fieldType: CustomFieldType;
  options: CustomFieldOption[];
  onOptionsChange: (options: CustomFieldOption[]) => void;
  /** 范围校验的编辑态（字符串，见 ValidationDraft 的说明）。 */
  validation: ValidationDraft;
  onValidationChange: (validation: ValidationDraft) => void;
  disabled?: boolean;
}

function typeHintOf(fieldType: CustomFieldType): string {
  switch (fieldType) {
    case "date":
      return "取值格式为 yyyy-MM-dd，由后端按类型校验格式。";
    case "datetime":
      return "取值格式为 ISO-8601 日期时间，由后端按类型校验格式。";
    case "boolean":
      return "取值只接受 true / false。";
    case "user":
    case "department":
    case "project":
    case "server":
      return "取值是目标对象的数值主键；是否为有效对象由使用方业务模块校验，本页只管定义。";
    default:
      return "取值格式由后端按字段类型校验，本页只管定义。";
  }
}

export function FieldTypeEditor({
  fieldType,
  options,
  onOptionsChange,
  validation,
  onValidationChange,
  disabled = false,
}: FieldTypeEditorProps) {
  if (OPTION_FIELD_TYPES.includes(fieldType)) {
    const updateOption = (index: number, patch: Partial<CustomFieldOption>) => {
      onOptionsChange(
        options.map((option, current) => (current === index ? { ...option, ...patch } : option)),
      );
    };

    return (
      <div className="space-y-2">
        <Label>选项</Label>
        {options.length === 0 ? (
          <p className="text-xs text-muted-foreground">
            {fieldType === "multi_select" ? "多选" : "单选"}字段必须至少有一个选项。
          </p>
        ) : (
          <div className="space-y-2">
            {options.map((option, index) => (
              <div key={index} className="flex items-center gap-2">
                <Input
                  value={option.label}
                  disabled={disabled}
                  placeholder="选项文案"
                  aria-label={`第 ${index + 1} 个选项的文案`}
                  onChange={(event) => updateOption(index, { label: event.target.value })}
                />
                <Input
                  value={option.value}
                  disabled={disabled}
                  placeholder="选项值"
                  aria-label={`第 ${index + 1} 个选项的值`}
                  className="font-mono text-xs"
                  onChange={(event) => updateOption(index, { value: event.target.value })}
                />
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  disabled={disabled}
                  aria-label={`删除第 ${index + 1} 个选项`}
                  onClick={() => onOptionsChange(options.filter((_, current) => current !== index))}
                >
                  <Trash2 className="size-3.5" />
                </Button>
              </div>
            ))}
          </div>
        )}
        <Button
          type="button"
          variant="outline"
          size="sm"
          disabled={disabled}
          onClick={() => onOptionsChange([...options, { label: "", value: "" }])}
        >
          <Plus className="size-3.5" />
          添加选项
        </Button>
      </div>
    );
  }

  if (NUMERIC_FIELD_TYPES.includes(fieldType)) {
    return (
      <div className="grid grid-cols-2 gap-4">
        <div className="space-y-2">
          <Label htmlFor="custom-field-min">最小值</Label>
          <Input
            id="custom-field-min"
            value={validation.min}
            disabled={disabled}
            inputMode="decimal"
            placeholder="不限"
            onChange={(event) => onValidationChange({ ...validation, min: event.target.value })}
          />
        </div>
        <div className="space-y-2">
          <Label htmlFor="custom-field-max">最大值</Label>
          <Input
            id="custom-field-max"
            value={validation.max}
            disabled={disabled}
            inputMode="decimal"
            placeholder="不限"
            onChange={(event) => onValidationChange({ ...validation, max: event.target.value })}
          />
        </div>
      </div>
    );
  }

  return <p className="text-xs text-muted-foreground">{typeHintOf(fieldType)}</p>;
}
