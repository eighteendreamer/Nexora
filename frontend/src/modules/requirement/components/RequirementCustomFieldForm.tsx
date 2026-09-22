import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";

import type { CustomFieldDefinition } from "../types";

import { RequirementTextarea } from "./RequirementTextarea";

/**
 * 需求自定义字段的动态表单（与 M06 的 `ProjectCustomFieldForm` 同构）。
 *
 * ## 字段类型来自 M04，取值统一是字符串
 *
 * 后端把取值建模为 `Map<String, String>`（字段标识 → 取值），类型信息只在
 * **定义**里（`CustomFieldDefinition.type`）。因此这里的做法是：
 * 用 `type` 决定**控件形态**，提交时统一转成字符串。
 *
 * ## 单选 / 多选只能退化为文本输入（**已知缺口**）
 *
 * `CustomFieldDefinitionResponse` **不含选项列表**
 * （只有 `id` / `code` / `name` / `type` / `required`）——这与 M06 的
 * `ProjectCustomFieldResponse` 缺 `options` 是同一处境（`types.ts` 的差异表第 6 行）。
 * 因此 `select` / `multiselect` 类型的字段**无法渲染成真正的下拉**，
 * 只能退化为文本输入，并在字段下方注明「多值请用逗号分隔」。
 *
 * 这不是「偷懒」：凭空生成选项会让用户提交一个后端不认的值，
 * 而错误码（`REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID`）不会告诉他合法值是什么。
 *
 * ## 后端会做真正的校验
 *
 * 前端这里只保证「格式大致正确」，真正的类型 / 引用 / 必填 / 敏感词校验都在后端
 * （`REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID` / `_REFERENCE_INVALID` / `_REQUIRED` /
 * `_SENSITIVE`）。因此错误提示必须把后端错误码原样展示，而不是吞掉。
 */
export interface RequirementCustomFieldFormProps {
  definitions: CustomFieldDefinition[];
  /** 字段标识（字符串形式的 id）→ 取值。 */
  values: Record<string, string>;
  onChange: (fieldId: string, value: string) => void;
  disabled?: boolean;
}

/** 取值控件按类型分支。 */
function FieldInput({
  definition,
  value,
  disabled,
  onChange,
}: {
  definition: CustomFieldDefinition;
  value: string;
  disabled: boolean;
  onChange: (value: string) => void;
}) {
  const id = `requirement-custom-field-${definition.id}`;

  if (definition.type === "boolean") {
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

  if (definition.type === "date" || definition.type === "datetime") {
    return (
      <Input
        id={id}
        type={definition.type === "date" ? "date" : "datetime-local"}
        value={value}
        disabled={disabled}
        onChange={(event) => onChange(event.target.value)}
      />
    );
  }

  if (definition.type === "number" || definition.type === "decimal") {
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

  if (definition.type === "text") {
    return (
      <RequirementTextarea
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

/** 需要提示「多值用逗号分隔」的类型（缺少选项列表的类型）。 */
function needsMultiValueHint(type: string): boolean {
  return type === "multiselect" || type === "user" || type === "department";
}

export function RequirementCustomFieldForm({
  definitions,
  values,
  onChange,
  disabled = false,
}: RequirementCustomFieldFormProps) {
  if (definitions.length === 0) {
    return (
      <p className="text-xs text-muted-foreground">
        当前没有自定义字段定义。若你确信应该有，可能是自定义字段服务暂时不可用
        ——可稍后用「重新加载自定义字段」重试，其它字段不受影响。
      </p>
    );
  }

  return (
    <div className="grid gap-3 sm:grid-cols-2">
      {definitions.map((definition) => (
        <div key={definition.id} className="space-y-2">
          <Label htmlFor={`requirement-custom-field-${definition.id}`}>
            {definition.name}
            {definition.required ? <span className="text-destructive">*</span> : null}
            <span className="ml-1 font-mono text-[11px] font-normal text-muted-foreground">
              {definition.code}
            </span>
          </Label>

          <FieldInput
            definition={definition}
            value={values[String(definition.id)] ?? ""}
            disabled={disabled}
            onChange={(next) => onChange(String(definition.id), next)}
          />

          <p className="text-xs text-muted-foreground">
            类型：{definition.type}
            {definition.required ? " · 必填" : ""}
            {needsMultiValueHint(definition.type)
              ? " · 多个值请用逗号分隔（接口未返回可选值列表，因此这里只能手填）"
              : ""}
          </p>
        </div>
      ))}
    </div>
  );
}
