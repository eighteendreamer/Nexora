/**
 * 主题变量编辑器（**仅白名单变量**）。
 *
 * 刻意不提供任意 CSS 输入：那是注入风险，也会让主题变成不可控的黑盒（决策 D42）。
 * 可编辑的键就是 {@link THEME_VARIABLE_KEYS}，越界的键后端会返回
 * `SYS_THEME_VARIABLE_NOT_ALLOWED`。
 *
 * 未设置的变量以设计基线值作为占位（`07-ui-pages.md` §1），
 * 这样「留空」的含义是「沿用基线」而不是「变成空值」。
 */
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import {
  THEME_VARIABLE_FALLBACKS,
  THEME_VARIABLE_KEYS,
  THEME_VARIABLE_LABELS,
  type ThemeVariableKey,
  type ThemeVariables,
} from "../types";

/** 颜色类变量：额外渲染一个色块，便于确认填的是不是想要的颜色。 */
const COLOR_KEYS: ThemeVariableKey[] = [
  "primaryColor",
  "textColorBase",
  "textColor2",
  "borderColor",
];

export interface ThemeVariableEditorProps {
  variables: ThemeVariables;
  onChange: (variables: ThemeVariables) => void;
  disabled?: boolean;
}

export function ThemeVariableEditor({
  variables,
  onChange,
  disabled = false,
}: ThemeVariableEditorProps) {
  return (
    <div className="space-y-4">
      {THEME_VARIABLE_KEYS.map((key) => {
        const value = variables[key] ?? "";
        return (
          <div key={key} className="space-y-2">
            <Label htmlFor={`theme-variable-${key}`}>{THEME_VARIABLE_LABELS[key]}</Label>
            <div className="flex items-center gap-2">
              {COLOR_KEYS.includes(key) ? (
                <span
                  aria-hidden
                  className="size-6 shrink-0 rounded border"
                  style={{ backgroundColor: value || THEME_VARIABLE_FALLBACKS[key] }}
                />
              ) : null}
              <Input
                id={`theme-variable-${key}`}
                value={value}
                disabled={disabled}
                placeholder={THEME_VARIABLE_FALLBACKS[key]}
                className="font-mono text-xs"
                onChange={(event) => onChange({ ...variables, [key]: event.target.value })}
              />
            </div>
            <p className="text-xs text-muted-foreground">变量名 {key}</p>
          </div>
        );
      })}

      <p className="text-xs text-muted-foreground">
        只开放白名单变量（主色、文字颜色、边框颜色、圆角）。不支持任意 CSS —— 那是注入风险，
        也会让主题变成不可控的黑盒。
      </p>
    </div>
  );
}
