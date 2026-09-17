/**
 * 按 `valueType` 切换输入控件。
 *
 * 四种类型的输入方式差异不小（布尔要选择器、JSON 要等宽字体、数字要数字键盘），
 * 把它收在一个组件里，编辑弹窗与将来的批量编辑才能共用同一套规则。
 *
 * 注意：项目未提供 Textarea 组件，JSON 用单行等宽输入框承载——
 * 与「不新增依赖」的约束一致，长 JSON 的编辑体验是已知折衷。
 */
import { Input } from "@/components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import type { ConfigValueType } from "../types";

export interface ConfigValueEditorProps {
  id: string;
  valueType: ConfigValueType;
  value: string;
  onChange: (value: string) => void;
  disabled?: boolean;
  /** 敏感项：只接受 `vault://` 引用，明文会被后端拒绝。 */
  sensitive?: boolean;
}

function hintOf(valueType: ConfigValueType, sensitive: boolean): string | null {
  if (sensitive) {
    return "敏感参数只接受 vault:// 引用，明文会被后端拒绝（SYS_CONFIG_SENSITIVE_NOT_ALLOWED）。";
  }
  switch (valueType) {
    case "NUMBER":
      return "按声明的 NUMBER 类型校验，非数字会被拒绝（SYS_CONFIG_VALUE_INVALID）。";
    case "JSON":
      return '需为合法 JSON 文本，例如 {"retentionDays":30}。';
    default:
      return null;
  }
}

export function ConfigValueEditor({
  id,
  valueType,
  value,
  onChange,
  disabled = false,
  sensitive = false,
}: ConfigValueEditorProps) {
  const hint = hintOf(valueType, sensitive);

  return (
    <div className="space-y-2">
      {/* 敏感项一律走文本输入：它只接受 vault:// 引用，选择器表达不了这个语义。 */}
      {valueType === "BOOLEAN" && !sensitive ? (
        <Select value={value === "" ? "true" : value} onValueChange={onChange} disabled={disabled}>
          <SelectTrigger id={id}>
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="true">true（开启）</SelectItem>
            <SelectItem value="false">false（关闭）</SelectItem>
          </SelectContent>
        </Select>
      ) : (
        <Input
          id={id}
          value={value}
          disabled={disabled}
          inputMode={valueType === "NUMBER" ? "decimal" : undefined}
          placeholder={sensitive ? "vault://secret/upload-key" : "请输入配置值"}
          className={valueType === "JSON" ? "font-mono text-xs" : undefined}
          onChange={(event) => onChange(event.target.value)}
        />
      )}

      {hint ? <p className="text-xs text-muted-foreground">{hint}</p> : null}
    </div>
  );
}
