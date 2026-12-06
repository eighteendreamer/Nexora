/**
 * 运行时主题变量注入（将 M04 System 白名单主题变量映射到全局 CSS custom properties）。
 *
 * 只写入受白名单约束的 5 个变量，不接受任意 CSS，保证安全与可回退。
 */
import type { ThemeVariables } from "../types";

const MANAGED_CSS_PROPS = [
  "--primary",
  "--sidebar-primary",
  "--foreground",
  "--card-foreground",
  "--muted-foreground",
  "--border",
  "--input",
  "--radius",
] as const;

/** 将租户主题变量应用到 `document.documentElement`。 */
export function applyThemeVariables(variables: ThemeVariables | null | undefined): void {
  if (typeof document === "undefined") {
    return;
  }
  const style = document.documentElement.style;
  resetThemeVariables();
  if (!variables) {
    return;
  }
  if (variables.primaryColor?.trim()) {
    const value = variables.primaryColor.trim();
    style.setProperty("--primary", value);
    style.setProperty("--sidebar-primary", value);
  }
  if (variables.textColorBase?.trim()) {
    const value = variables.textColorBase.trim();
    style.setProperty("--foreground", value);
    style.setProperty("--card-foreground", value);
  }
  if (variables.textColor2?.trim()) {
    style.setProperty("--muted-foreground", variables.textColor2.trim());
  }
  if (variables.borderColor?.trim()) {
    const value = variables.borderColor.trim();
    style.setProperty("--border", value);
    style.setProperty("--input", value);
  }
  if (variables.borderRadius?.trim()) {
    style.setProperty("--radius", variables.borderRadius.trim());
  }
}

/** 清除运行时覆盖，回退到样式表默认主题。 */
export function resetThemeVariables(): void {
  if (typeof document === "undefined") {
    return;
  }
  const style = document.documentElement.style;
  for (const prop of MANAGED_CSS_PROPS) {
    style.removeProperty(prop);
  }
}
