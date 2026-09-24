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
import { FIELD_TYPE_LABELS, type CustomFieldType } from "@/modules/system/types";

import type { TaskCustomField } from "../types";

import { TaskTextarea } from "./TaskTextarea";

/**
 * 任务自定义字段的动态表单。
 *
 * ## 与 M07 的一处**实质改进**：可以渲染真正的下拉
 *
 * M07 的 `RequirementCustomFieldForm` 只能把 `select` / `multiselect`
 * 退化为文本输入，因为 M07 的定义响应**不含选项列表**
 * （`RequirementCustomFieldDefinitionResponse` 只有 `id` / `code` / `name` / `type` / `required`）。
 *
 * M08 的 `TaskCustomFieldResponse` **带 `options`**
 * （`{ code, label }[]`），因此这里能渲染真正的单选 / 多选控件。
 * 这让「用户提交一个后端不认的取值」这条失败路径直接消失。
 *
 * ## 取值统一是字符串
 *
 * 后端把取值建模为 `Map<String, String>`（`fieldCode` → 取值），
 * 类型信息只在**定义**里。因此这里的做法是：用 `fieldType` 决定**控件形态**，
 * 提交时统一转成字符串。
 *
 * ## ⚠️ `multi_select` 的分隔符是**前端约定**
 *
 * 后端 `FieldType.MULTI_SELECT` 的 `assertParsable` 是
 * 「任何字符串都是合法取值」——**它不定义多值分隔符**。因此前端用逗号连接，
 * 并在字段下方写明这一点：**这个格式是前端与后端之间的事实约定**，
 * 如果将来有第二个客户端，必须与它对齐。**不隐瞒**这条约定，
 * 否则会出现「A 客户端写 `a,b`、B 客户端写 JSON 数组」的数据不一致。
 *
 * ## 后端会做真正的校验
 *
 * 前端这里只保证「格式大致正确」，真正的类型校验在后端
 * （`TASK_CUSTOM_FIELD_INVALID` / M04 的 `CUSTOM_FIELD_VALUE_INVALID`）。
 * 因此错误提示必须把后端错误码原样展示，而不是吞掉。
 */
export interface TaskCustomFieldFormProps {
  fields: TaskCustomField[];
  /** `fieldCode` → 取值。 */
  values: Record<string, string>;
  onChange: (fieldCode: string, value: string) => void;
  disabled?: boolean;
}

/** `multi_select` 的多值分隔符（**前端约定**，后端不定义）。 */
const MULTI_VALUE_SEPARATOR = ",";

/** 把多选取值拆成数组（容忍前后空格与空段）。 */
function splitMultiValue(value: string): string[] {
  return value
    .split(MULTI_VALUE_SEPARATOR)
    .map((item) => item.trim())
    .filter((item) => item !== "");
}

export function TaskCustomFieldForm({
  fields,
  values,
  onChange,
  disabled = false,
}: TaskCustomFieldFormProps) {
  if (fields.length === 0) {
    return (
      <p className="text-sm text-muted-foreground">
        这个租户还没有为任务定义自定义字段（在「系统 → 自定义字段」里配置）。
      </p>
    );
  }

  return (
    <div className="space-y-4">
      {fields.map((field) => {
        const value = values[field.fieldCode] ?? "";
        const id = `task-custom-field-${field.fieldCode}`;
        const typeLabel = FIELD_TYPE_LABELS[field.fieldType as CustomFieldType] ?? field.fieldType;

        return (
          <div key={field.fieldCode} className="space-y-2">
            <Label htmlFor={id}>
              {field.name}
              <span className="ml-2 text-xs font-normal text-muted-foreground">{typeLabel}</span>
            </Label>

            <FieldInput
              id={id}
              field={field}
              value={value}
              disabled={disabled}
              onChange={(next) => onChange(field.fieldCode, next)}
            />

            {field.fieldType === "multi_select" ? (
              <p className="text-xs text-muted-foreground">
                多值用英文逗号连接（例如 <code>a,b</code>）。后端把取值按字符串存储、
                <strong>不定义分隔符</strong>
                ，因此这个格式是前端约定，请勿在其它工具里改用别的写法。
              </p>
            ) : null}

            <p className="text-xs text-muted-foreground">
              字段编码 <span className="font-mono">{field.fieldCode}</span>
              {field.options.length === 0 ? null : (
                <>
                  {" · "}
                  可选值 {field.options.map((option) => option.code).join(" / ")}
                </>
              )}
            </p>
          </div>
        );
      })}
    </div>
  );
}

/** 取值控件按类型分支。 */
function FieldInput({
  id,
  field,
  value,
  disabled,
  onChange,
}: {
  id: string;
  field: TaskCustomField;
  value: string;
  disabled: boolean;
  onChange: (value: string) => void;
}) {
  if (field.fieldType === "boolean") {
    return (
      <div className="flex h-8 items-center gap-2">
        <Switch
          id={id}
          checked={value === "true"}
          disabled={disabled}
          onCheckedChange={(checked) => onChange(checked ? "true" : "false")}
        />
        <span className="text-xs text-muted-foreground">{value === "true" ? "是" : "否"}</span>
      </div>
    );
  }

  if (field.fieldType === "select") {
    if (field.options.length === 0) {
      return (
        <Input
          id={id}
          value={value}
          disabled={disabled}
          placeholder="这个字段没有配置可选值，请手工填写"
          onChange={(event) => onChange(event.target.value)}
        />
      );
    }
    return (
      <Select
        value={value === "" ? UNSET : value}
        disabled={disabled}
        onValueChange={(next) => onChange(next === UNSET ? "" : next)}
      >
        <SelectTrigger id={id} className="w-full">
          <SelectValue placeholder="请选择" />
        </SelectTrigger>
        <SelectContent>
          <SelectItem value={UNSET}>（未设置）</SelectItem>
          {field.options.map((option) => (
            <SelectItem key={option.code} value={option.code}>
              {option.label}
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    );
  }

  if (field.fieldType === "multi_select") {
    if (field.options.length === 0) {
      return (
        <Input
          id={id}
          value={value}
          disabled={disabled}
          placeholder="这个字段没有配置可选值，请手工填写（多值用逗号分隔）"
          onChange={(event) => onChange(event.target.value)}
        />
      );
    }
    const selected = new Set(splitMultiValue(value));
    return (
      <div className="max-h-48 space-y-1 overflow-y-auto rounded-lg border p-2">
        {field.options.map((option) => (
          <label key={option.code} className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              disabled={disabled}
              checked={selected.has(option.code)}
              onChange={(event) => {
                const next = new Set(selected);
                if (event.target.checked) {
                  next.add(option.code);
                } else {
                  next.delete(option.code);
                }
                onChange([...next].join(MULTI_VALUE_SEPARATOR));
              }}
            />
            {option.label}
            <span className="font-mono text-xs text-muted-foreground">{option.code}</span>
          </label>
        ))}
      </div>
    );
  }

  if (field.fieldType === "date" || field.fieldType === "datetime") {
    return (
      <Input
        id={id}
        type={field.fieldType === "date" ? "date" : "datetime-local"}
        value={value}
        disabled={disabled}
        onChange={(event) => onChange(event.target.value)}
      />
    );
  }

  if (field.fieldType === "number" || field.fieldType === "decimal") {
    return (
      <Input
        id={id}
        type="number"
        inputMode="decimal"
        value={value}
        disabled={disabled}
        onChange={(event) => onChange(event.target.value)}
      />
    );
  }

  if (
    field.fieldType === "user" ||
    field.fieldType === "department" ||
    field.fieldType === "project" ||
    field.fieldType === "server"
  ) {
    return (
      <Input
        id={id}
        inputMode="numeric"
        value={value}
        disabled={disabled}
        placeholder="填写对象的主键数字"
        onChange={(event) => onChange(event.target.value)}
      />
    );
  }

  if (field.fieldType === "text") {
    return (
      <TaskTextarea
        id={id}
        value={value}
        disabled={disabled}
        className="min-h-16"
        onChange={(event) => onChange(event.target.value)}
      />
    );
  }

  return (
    <Input
      id={id}
      value={value}
      disabled={disabled}
      onChange={(event) => onChange(event.target.value)}
    />
  );
}

/** 「未设置」的哨兵值（`SelectItem` 不接受空字符串 value）。 */
const UNSET = "__unset__";
